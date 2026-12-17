package trainer.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** What the rest timer is doing. [endsAt] is wall-clock millis. */
data class RestState(val endsAt: Long, val totalSec: Int, val label: String)

/**
 * The rest timer. It runs in a foreground service so it survives the app being in the background,
 * schedules an exact alarm so it fires with the screen off, and rings on the ALARM audio stream:
 * that stream ignores media mute and the ringer switch, and other audio (YouTube, music) is ducked
 * for a moment instead of stopped.
 */
object RestTimer {
    private val _state = MutableStateFlow<RestState?>(null)
    val state: StateFlow<RestState?> = _state

    fun start(context: Context, seconds: Int, label: String) {
        if (seconds <= 0) return
        val s = RestState(System.currentTimeMillis() + seconds * 1000L, seconds, label)
        _state.value = s
        send(context, RestTimerService.ACTION_START)
    }

    fun addSeconds(context: Context, delta: Int) {
        val s = _state.value ?: return
        val endsAt = s.endsAt + delta * 1000L
        // Shortened to nothing: the rest is over and you're looking at the phone, so end it quietly.
        if (endsAt <= System.currentTimeMillis() + 1000) return skip(context)
        _state.value = s.copy(endsAt = endsAt, totalSec = maxOf(1, s.totalSec + delta))
        send(context, RestTimerService.ACTION_START)
    }

    fun skip(context: Context) {
        // Disarm first, synchronously, so an alarm already on its way can't ring.
        Armed.set(context, 0L)
        if (_state.value == null) return
        _state.value = null
        send(context, RestTimerService.ACTION_STOP)
    }

    /** Plays the chime once, for the "test sound" button. */
    fun test(context: Context) = Chime.play(context)

    internal fun clear() {
        _state.value = null
    }

    private fun send(context: Context, action: String) {
        val i = Intent(context, RestTimerService::class.java).setAction(action)
        if (action == RestTimerService.ACTION_START) context.startForegroundService(i) else context.startService(i)
    }
}

/**
 * The one end time allowed to ring, saved on disk so it survives the app being killed.
 * Every way a rest can end (ringing, Skip, a new or changed timer) replaces or clears it, so a
 * stale alarm or the backup firing a second time finds no match and stays silent.
 */
internal object Armed {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("rest_timer", Context.MODE_PRIVATE)
    fun get(c: Context): Long = prefs(c).getLong("endsAt", 0L)
    fun set(c: Context, endsAt: Long) { prefs(c).edit().putLong("endsAt", endsAt).commit() }

    /** True exactly once for the armed end time, then disarms. */
    @Synchronized
    fun claim(c: Context, endsAt: Long): Boolean {
        if (endsAt <= 0L || get(c) != endsAt) return false
        set(c, 0L)
        return true
    }
}

class RestTimerService : Service() {
    companion object {
        const val ACTION_START = "start"
        const val ACTION_STOP = "stop"
        const val ACTION_ADD = "add15"
        const val ACTION_FIRE = "fire"
        const val EXTRA_ENDS_AT = "endsAt"
        private const val CHANNEL = "rest_timer"
        private const val NOTIF_ID = 42
    }

    private val handler = Handler(Looper.getMainLooper())
    private val backup = Runnable { fire(RestTimer.state.value?.endsAt ?: 0L) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            val ch = NotificationChannel(CHANNEL, "Rest timer", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Countdown between sets. The ding itself plays on the alarm volume."
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Every start must promote to foreground quickly, whatever the action.
        val state = RestTimer.state.value
        goForeground(state)
        when (intent?.action) {
            ACTION_START -> state?.let { schedule(it.endsAt) } ?: stop()
            ACTION_ADD -> RestTimer.addSeconds(this, 15)
            ACTION_STOP -> { Armed.set(this, 0L); RestTimer.clear(); stop() }
            ACTION_FIRE -> fire(intent.getLongExtra(EXTRA_ENDS_AT, 0L))
            else -> if (state == null) stop()
        }
        return START_NOT_STICKY
    }

    private fun goForeground(state: RestState?) {
        val n = buildNotification(state)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun buildNotification(state: RestState?): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STOPWATCH)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
        if (state == null) return b.setContentTitle("Rest timer").build()
        val add = PendingIntent.getService(
            this, 1, Intent(this, RestTimerService::class.java).setAction(ACTION_ADD), PendingIntent.FLAG_IMMUTABLE,
        )
        val skip = PendingIntent.getService(
            this, 2, Intent(this, RestTimerService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return b.setContentTitle("Rest · next: ${state.label}")
            .setWhen(state.endsAt)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "+15 s", add).build())
            .addAction(Notification.Action.Builder(null, "Skip", skip).build())
            .build()
    }

    private fun schedule(endsAt: Long) {
        Armed.set(this, endsAt)
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(RestTimer.state.value))
        val am = getSystemService(AlarmManager::class.java)
        val pi = firePendingIntent(endsAt)
        val canExact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (canExact) {
            val show = PendingIntent.getActivity(this, 3, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            am.setAlarmClock(AlarmManager.AlarmClockInfo(endsAt, show), pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endsAt, pi)
        }
        // In-process backup in case the alarm is delayed; whichever comes first rings, once.
        handler.removeCallbacks(backup)
        handler.postAtTime(backup, SystemClock.uptimeMillis() + (endsAt - System.currentTimeMillis()))
    }

    private fun firePendingIntent(endsAt: Long): PendingIntent = PendingIntent.getForegroundService(
        this, 4,
        Intent(this, RestTimerService::class.java).setAction(ACTION_FIRE).putExtra(EXTRA_ENDS_AT, endsAt),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun fire(endsAt: Long) {
        // Rings only for the armed end time, and only once, even if the alarm and the backup
        // arrive together or the app was killed and restarted in between.
        if (!Armed.claim(this, endsAt)) {
            if (RestTimer.state.value == null) stop()
            return
        }
        handler.removeCallbacks(backup)
        Chime.play(this)
        RestTimer.clear()
        stop()
    }

    private fun stop() {
        handler.removeCallbacks(backup)
        getSystemService(AlarmManager::class.java).cancel(firePendingIntent(0L))
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(backup)
        super.onDestroy()
    }
}

/**
 * One soft, quick three-note chime: D6 → F#6 → A6, played on the alarm stream. No vibration.
 * Synthesized in code (a sine with a faint overtone and a gentle attack), so there is no sound file.
 */
object Chime {
    private const val RATE = 44100

    /** (start time s, frequency Hz, decay rate): the last note rings a little longer. */
    private val NOTES = listOf(
        Triple(0.00, 1174.66, 11.0), // D6
        Triple(0.09, 1479.98, 11.0), // F#6
        Triple(0.18, 1760.00, 5.5),  // A6
    )
    private const val LENGTH_S = 1.0
    private const val LOUDNESS = 0.55 // of full scale: soft, but still clear in a gym

    private val pcm: ShortArray by lazy { synth() }

    private fun synth(): ShortArray {
        val total = (RATE * LENGTH_S).toInt()
        val out = DoubleArray(total)
        for ((start, f, decay) in NOTES) {
            val s0 = (start * RATE).toInt()
            for (idx in s0 until total) {
                val t = (idx - s0).toDouble() / RATE
                val attack = minOf(1.0, t / 0.008) // 8 ms fade-in: no click
                val env = attack * exp(-t * decay)
                out[idx] += env * (sin(2 * PI * f * t) + 0.08 * sin(2 * PI * 2 * f * t))
            }
        }
        // Fade the very end to silence.
        val tail = (RATE * 0.05).toInt()
        for (i in 0 until tail) out[total - 1 - i] *= i.toDouble() / tail
        val peak = out.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1e-6)
        return ShortArray(total) { (out[it] / peak * LOUDNESS * Short.MAX_VALUE).toInt().toShort() }
    }

    fun play(context: Context) {
        val app = context.applicationContext
        val pm = app.getSystemService(PowerManager::class.java)
        val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gammaprogram:chime").apply { acquire(3000) }
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val am = app.getSystemService(AudioManager::class.java)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .build()
        am.requestAudioFocus(focus)
        val data = pcm
        val track = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(data.size * 2)
            .build()
        track.write(data, 0, data.size)
        track.play()
        Handler(Looper.getMainLooper()).postDelayed({
            runCatching { track.stop() }
            track.release()
            am.abandonAudioFocusRequest(focus)
            if (wl.isHeld) wl.release()
        }, (LENGTH_S * 1000).toLong() + 150)
    }
}
