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
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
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
        val endsAt = maxOf(System.currentTimeMillis() + 1000, s.endsAt + delta * 1000L)
        _state.value = s.copy(endsAt = endsAt, totalSec = maxOf(1, s.totalSec + delta))
        send(context, RestTimerService.ACTION_START)
    }

    fun skip(context: Context) {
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
    private var firedFor = 0L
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
            ACTION_STOP -> { RestTimer.clear(); stop() }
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
        val current = RestTimer.state.value
        // If the app process was killed mid-rest, the alarm still arrives: ring if it's on time.
        val orphan = current == null && endsAt > 0 && System.currentTimeMillis() - endsAt < 60_000
        // Otherwise ignore stale alarms (timer was extended or skipped since).
        if (firedFor == endsAt || (!orphan && (current == null || current.endsAt != endsAt))) {
            if (current == null) stop()
            return
        }
        firedFor = endsAt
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

/** A short synthesized two-note chime on the alarm stream, plus a vibration. */
object Chime {
    private const val RATE = 44100
    private val pcm: ShortArray by lazy { synth() }

    private fun synth(): ShortArray {
        val notes = listOf(0.0 to 1318.5, 0.18 to 1760.0, 0.6 to 1318.5, 0.78 to 1760.0) // E6, A6, twice
        val total = (RATE * 1.5).toInt()
        val out = DoubleArray(total)
        for ((start, f) in notes) {
            val s0 = (start * RATE).toInt()
            for (i in 0 until (RATE * 0.6).toInt()) {
                val idx = s0 + i
                if (idx >= total) break
                val t = i.toDouble() / RATE
                val env = exp(-t * 7) * minOf(1.0, t * 400)
                out[idx] += env * (sin(2 * PI * f * t) + 0.3 * sin(2 * PI * 2 * f * t))
            }
        }
        val peak = out.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1e-6)
        return ShortArray(total) { (out[it] / peak * 0.9 * Short.MAX_VALUE).toInt().toShort() }
    }

    fun play(context: Context) {
        val app = context.applicationContext
        val pm = app.getSystemService(PowerManager::class.java)
        val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gammaprogram:chime").apply { acquire(5000) }
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val am = app.getSystemService(AudioManager::class.java)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .build()
        am.requestAudioFocus(focus)
        vibrate(app)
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
        }, 1700)
    }

    private fun vibrate(context: Context) {
        val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 250, 150, 250), -1)
        if (Build.VERSION.SDK_INT >= 33) {
            v.vibrate(effect, android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }
}
