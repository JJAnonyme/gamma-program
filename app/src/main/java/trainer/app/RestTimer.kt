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
import android.media.AudioDeviceInfo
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
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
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

/**
 * One foreground service for the whole workout. While a workout is in progress it keeps an ongoing
 * notification: workout clock, next set, Pause/Resume, and a tap that opens the workout. During a rest
 * the same notification shows the rest countdown with +15 s and Skip, and the service rings the
 * chime when the rest ends (exact alarm plus an in-process backup, see [Armed]).
 * It stops itself when there is neither a workout nor a rest running.
 */
class RestTimerService : Service() {
    companion object {
        const val ACTION_START = "start"
        const val ACTION_STOP = "stop"
        const val ACTION_ADD = "add15"
        const val ACTION_FIRE = "fire"
        const val ACTION_PAUSE = "pause"
        const val ACTION_SYNC = "sync"
        const val EXTRA_ENDS_AT = "endsAt"
        const val EXTRA_OPEN_WORKOUT = "openWorkout"
        private const val CHANNEL = "rest_timer"
        private const val NOTIF_ID = 42

        @Volatile var running = false
            private set
    }

    private val handler = Handler(Looper.getMainLooper())
    private val backup = Runnable { fire(RestTimer.state.value?.endsAt ?: 0L) }
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)

    /** Refreshes the text once a second while resting, since it shows the workout clock as text then. */
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            if (RestTimer.state.value != null && repo().state.value.active != null) handler.postDelayed(this, 1000)
        }
    }

    private fun repo() = (application as TrainingApp).repo

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            val ch = NotificationChannel(CHANNEL, "Workout and rest timer", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows the workout in progress and the rest countdown. The chime itself plays on the alarm volume."
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(ch)
        }
        // Keep the notification in step with the app: sets logged, pause, rest started or skipped.
        scope.launch {
            kotlinx.coroutines.flow.combine(repo().state, RestTimer.state) { s, r -> Triple(s.active, s.data.logs.size, r) }
                .collect { (_, _, r) ->
                    refresh()
                    handler.removeCallbacks(tick)
                    if (r != null) handler.postDelayed(tick, 1000)
                    stopIfIdle()
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Every start must promote to foreground quickly, whatever the action.
        goForeground()
        val state = RestTimer.state.value
        when (intent?.action) {
            ACTION_START -> if (state != null) schedule(state.endsAt) else stopIfIdle()
            ACTION_ADD -> RestTimer.addSeconds(this, 15)
            ACTION_STOP -> { Armed.set(this, 0L); RestTimer.clear(); endRest() }
            ACTION_FIRE -> fire(intent.getLongExtra(EXTRA_ENDS_AT, 0L))
            ACTION_PAUSE -> repo().togglePause()
            else -> stopIfIdle()
        }
        return START_NOT_STICKY
    }

    private fun goForeground() {
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun refresh() {
        if (repo().state.value.active == null && RestTimer.state.value == null) return
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
    }

    private fun action(code: Int, label: String, act: String) = Notification.Action.Builder(
        null, label,
        PendingIntent.getService(this, code, Intent(this, RestTimerService::class.java).setAction(act), PendingIntent.FLAG_IMMUTABLE),
    ).build()

    private fun clock(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    private fun buildNotification(): Notification {
        val rest = RestTimer.state.value
        val app = repo().state.value
        val active = app.active
        // Tapping opens the workout; the notification stays (it's ongoing and not auto-cancelled).
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(EXTRA_OPEN_WORKOUT, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setAutoCancel(false)
            .setCategory(Notification.CATEGORY_STOPWATCH)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(0xFFD0363E.toInt())

        if (active == null) {
            // Rest without a workout (the 5-second test in Settings).
            if (rest == null) return b.setContentTitle("Rest timer").build()
            return b.setContentTitle("Rest · next: ${rest.label}")
                .setWhen(rest.endsAt).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
                .addAction(action(1, "+15 s", ACTION_ADD)).addAction(action(2, "Skip", ACTION_STOP))
                .build()
        }

        val now = System.currentTimeMillis()
        val elapsed = active.elapsedMs(now)
        val next = active.nextUp(app.data.logs)?.let { (ex, set) -> "Next: $ex · set $set" } ?: "All sets done · tap to finish"
        return when {
            rest != null -> b.setContentTitle("Rest · Workout ${active.workout}")
                .setContentText("Workout ${clock(elapsed)}${if (active.paused) " (paused)" else ""}  ·  $next")
                .setWhen(rest.endsAt).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
                .addAction(action(1, "+15 s", ACTION_ADD)).addAction(action(2, "Skip rest", ACTION_STOP))
                .build()
            active.paused -> b.setContentTitle("Workout ${active.workout} · paused at ${clock(elapsed)}")
                .setContentText(next)
                .setShowWhen(false)
                .addAction(action(5, "Resume", ACTION_PAUSE))
                .build()
            else -> b.setContentTitle("Workout ${active.workout} in progress")
                .setContentText(next)
                .setWhen(now - elapsed).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(false)
                .addAction(action(5, "Pause", ACTION_PAUSE))
                .build()
        }
    }

    private fun schedule(endsAt: Long) {
        Armed.set(this, endsAt)
        refresh()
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
            if (RestTimer.state.value == null) endRest()
            return
        }
        handler.removeCallbacks(backup)
        Chime.play(this)
        RestTimer.clear()
        endRest()
    }

    /** The rest is over: cancel its alarm, and keep running only if a workout is still on. */
    private fun endRest() {
        handler.removeCallbacks(backup)
        getSystemService(AlarmManager::class.java).cancel(firePendingIntent(0L))
        refresh()
        stopIfIdle()
    }

    private fun stopIfIdle() {
        if (RestTimer.state.value != null || repo().state.value.active != null) return
        handler.removeCallbacks(backup)
        handler.removeCallbacks(tick)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(backup)
        handler.removeCallbacks(tick)
        scope.cancel()
        super.onDestroy()
    }
}

/** Starts the workout notification when a workout begins, and lets the service stop when it ends. */
object WorkoutNotification {
    fun sync(context: Context, workoutActive: Boolean) {
        val i = Intent(context, RestTimerService::class.java).setAction(RestTimerService.ACTION_SYNC)
        when {
            workoutActive -> runCatching { context.startForegroundService(i) }
            RestTimerService.running -> runCatching { context.startService(i) }
        }
    }
}

/**
 * One soft, quick three-note chime: D6 → F#6 → A6. No vibration. Quiet on calls and in headphones (see Route).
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

    /**
     * Where the chime goes, and how loud:
     * - on a call: a quiet tick in the call's earpiece or headset, at call volume;
     * - headphones or Bluetooth: the media stream, so it follows the volume you listen at;
     * - phone speaker: the alarm stream, so it's heard in the gym even with media muted.
     */
    private enum class Route(val usage: Int, val gain: Float) {
        CALL(AudioAttributes.USAGE_VOICE_COMMUNICATION, 0.2f),
        HEADPHONES(AudioAttributes.USAGE_MEDIA, 0.45f),
        SPEAKER(AudioAttributes.USAGE_ALARM, 1f),
    }

    private val HEADPHONE_TYPES = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID,
        26, // TYPE_BLE_HEADSET (Android 12+)
    )

    private fun routeOf(am: AudioManager): Route {
        val inCall = am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION ||
            am.mode == AudioManager.MODE_RINGTONE
        if (inCall) return Route.CALL
        val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return if (outs.any { it.type in HEADPHONE_TYPES }) Route.HEADPHONES else Route.SPEAKER
    }

    fun play(context: Context) {
        val app = context.applicationContext
        val pm = app.getSystemService(PowerManager::class.java)
        val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gammaprogram:chime").apply { acquire(3000) }
        val am = app.getSystemService(AudioManager::class.java)
        val route = routeOf(am)
        val attrs = AudioAttributes.Builder()
            .setUsage(route.usage)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        // Music and video are lowered for the one-second chime (Android sets how much, about a fifth of
        // the volume; apps can't choose a gentler level). Speech (audiobooks, podcasts) would pause instead
        // of dipping, so with speech playing, or on a call, the chime plays on top without asking.
        val speech = runCatching {
            am.activePlaybackConfigurations.any { it.audioAttributes.contentType == AudioAttributes.CONTENT_TYPE_SPEECH }
        }.getOrDefault(true)
        val focus = if (route == Route.CALL || speech) null else AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .build()
        focus?.let { am.requestAudioFocus(it) }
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
        track.setVolume(route.gain)
        track.play()
        Handler(Looper.getMainLooper()).postDelayed({
            runCatching { track.stop() }
            track.release()
            focus?.let { am.abandonAudioFocusRequest(it) }
            if (wl.isHeld) wl.release()
        }, (LENGTH_S * 1000).toLong() + 150)
    }
}
