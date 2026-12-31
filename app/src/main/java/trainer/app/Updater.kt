package trainer.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A build on GitHub newer than the one installed. [apiUrl] is the asset's API address. */
data class UpdateInfo(val versionCode: Long, val versionName: String, val apiUrl: String, val downloading: Boolean = false)

/**
 * Checks the "latest" release of the app's GitHub repository and installs a newer APK.
 * The CI build writes "versionCode: N" into the release notes, which is what gets compared.
 * Android still shows its own "Update this app?" screen: an app can't replace itself silently.
 */
object Updater {
    const val REPO = "JJAnonyme/gamma-program"
    private const val ASSET = "Gamma-Program.apk"
    private const val CHECK_EVERY_MS = 6 * 60 * 60 * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastCheck = 0L

    private fun repo(context: Context) = (context.applicationContext as TrainingApp).repo

    fun installedVersion(context: Context): Pair<Long, String> {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return info.longVersionCode to (info.versionName ?: "?")
    }

    /** Called on resume (throttled) and from Settings (forced). */
    fun check(context: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastCheck < CHECK_EVERY_MS) return
        lastCheck = now
        val app = context.applicationContext
        val repo = repo(app)
        scope.launch {
            try {
                val token = repo.state.value.settings.githubToken
                val conn = open("https://api.github.com/repos/$REPO/releases/tags/latest", token, "application/vnd.github+json")
                val code = conn.responseCode
                if (code == 404 || code == 401 || code == 403) {
                    repo.setUpdate(null, if (token.isBlank()) "Can't see the releases: the repository is private, so add a GitHub token below." else "GitHub refused the token (HTTP $code). Check it can read gamma-program.")
                    return@launch
                }
                if (code != 200) throw Exception("GitHub answered HTTP $code")
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                val remote = Regex("""versionCode:\s*(\d+)""").find(json.optString("body"))?.groupValues?.get(1)?.toLong()
                val name = Regex("""versionName:\s*(\S+)""").find(json.optString("body"))?.groupValues?.get(1) ?: "?"
                val assets = json.getJSONArray("assets")
                val asset = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name") == ASSET }
                val (installed, _) = installedVersion(app)
                if (remote != null && asset != null && remote > installed) {
                    repo.setUpdate(UpdateInfo(remote, name, asset.getString("url")), "Version $name is ready to install.")
                } else {
                    repo.setUpdate(null, "You have the newest version.")
                }
            } catch (e: Exception) {
                repo.setUpdate(repo.state.value.update, "Couldn't check for updates: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /** Downloads the APK and hands it to Android's installer. */
    fun install(context: Context) {
        val app = context.applicationContext
        val repo = repo(app)
        val info = repo.state.value.update ?: return
        // Android asks once for "Install unknown apps" permission for this app.
        if (!app.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        repo.setUpdate(info.copy(downloading = true))
        scope.launch {
            try {
                val dir = File(app.cacheDir, "updates").apply { mkdirs() }
                val file = File(dir, ASSET)
                download(info.apiUrl, repo.state.value.settings.githubToken, file)
                repo.setUpdate(info.copy(downloading = false), "Installing… the app closes when it's done; tap the notification to reopen it.")
                installSession(app, file)
            } catch (e: Exception) {
                repo.setUpdate(info.copy(downloading = false), "Download failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /**
     * Installs through a PackageInstaller session. On Android 12+, once this app installed the version on
     * the phone, Android updates it without asking ("Do you want to update this app?"). Otherwise Android
     * asks once, through [InstallResultReceiver]. The app closes when the update lands; a notification
     * (see [UpdatedReceiver]) reopens it.
     */
    private fun installSession(app: Context, file: File) {
        val installer = app.packageManager.packageInstaller
        val params = android.content.pm.PackageInstaller.SessionParams(android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            if (android.os.Build.VERSION.SDK_INT >= 31) setRequireUserAction(android.content.pm.PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            if (android.os.Build.VERSION.SDK_INT >= 34) setRequestUpdateOwnership(true)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            file.inputStream().use { input ->
                s.openWrite("app.apk", 0, file.length()).use { out -> input.copyTo(out); s.fsync(out) }
            }
            val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                (if (android.os.Build.VERSION.SDK_INT >= 31) android.app.PendingIntent.FLAG_MUTABLE else 0)
            val pending = android.app.PendingIntent.getBroadcast(app, id, Intent(app, InstallResultReceiver::class.java), flags)
            s.commit(pending.intentSender)
        }
    }

    private fun open(url: String, token: String?, accept: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 20_000
            readTimeout = 120_000
            setRequestProperty("Accept", accept)
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
        }

    /** The asset API answers with a redirect to a signed download URL, which must be fetched without the token. */
    private fun download(apiUrl: String, token: String, into: File) {
        var conn = open(apiUrl, token, "application/octet-stream")
        var hops = 0
        while (conn.responseCode in 300..399 && hops++ < 5) {
            val next = conn.getHeaderField("Location") ?: break
            conn.disconnect()
            conn = open(next, null, "application/octet-stream")
        }
        if (conn.responseCode != 200) throw Exception("HTTP ${conn.responseCode}")
        val tmp = File(into.parentFile, into.name + ".part")
        conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
        if (!tmp.renameTo(into)) { tmp.copyTo(into, overwrite = true); tmp.delete() }
    }
}

/** The installer's answer: ask the person if Android needs it (first time), or report a failure. */
class InstallResultReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, -999)) {
            android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            android.content.pm.PackageInstaller.STATUS_SUCCESS -> Unit
            else -> {
                val repo = (context.applicationContext as TrainingApp).repo
                repo.setUpdate(repo.state.value.update, "Update not installed: " + (intent.getStringExtra(android.content.pm.PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "cancelled"))
            }
        }
    }
}

/** After an update the app has been closed; a notification brings it back with one tap. */
class UpdatedReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        if (nm.getNotificationChannel("updates") == null) {
            nm.createNotificationChannel(android.app.NotificationChannel("updates", "App updates", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = android.app.PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        val version = runCatching { Updater.installedVersion(context).second }.getOrDefault("")
        nm.notify(
            77,
            android.app.Notification.Builder(context, "updates")
                .setSmallIcon(R.drawable.ic_timer)
                .setContentTitle("Gamma Program updated" + if (version.isNotBlank()) " to $version" else "")
                .setContentText("Tap to open.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}
