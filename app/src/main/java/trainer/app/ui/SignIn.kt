package trainer.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import trainer.app.GoogleAuth
import trainer.app.Repository

/**
 * Returns the action for a "Sign in with Google" button: shows Google's account picker and consent
 * screen, then hands the result to the repository, which finds or makes the sheet.
 */
@Composable
fun rememberGoogleSignIn(repo: Repository?): () -> Unit {
    if (repo == null || LocalInspectionMode.current) return {}
    val context = LocalContext.current
    fun finish(r: AuthorizationResult) {
        val token = r.accessToken
        @Suppress("DEPRECATION")
        val email = runCatching { r.toGoogleSignInAccount()?.email }.getOrNull()
        if (token == null) repo.signInFailed("Google didn't give access. Try again.") else repo.finishGoogleSignIn(token, email)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        runCatching { Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(res.data) }
            .onSuccess { finish(it) }
            .onFailure { repo.signInFailed("Sign-in cancelled.") }
    }
    return {
        repo.signInFailed("Opening Google…")
        Identity.getAuthorizationClient(context).authorize(GoogleAuth.request(null))
            .addOnSuccessListener { r ->
                val pi = r.pendingIntent
                if (r.hasResolution() && pi != null) launcher.launch(IntentSenderRequest.Builder(pi.intentSender).build()) else finish(r)
            }
            .addOnFailureListener { e -> repo.signInFailed("Google sign-in isn't available: ${e.message}") }
    }
}
