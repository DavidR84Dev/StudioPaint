// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.account

import android.app.Activity
import android.content.Intent
import android.content.IntentSender
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.studiopaint.project.ProjectStore
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import java.io.IOException
import java.util.concurrent.Executors

/**
 * Holds the signed-in user and the sync state for the UI.
 * Sign-in = Google's own authorization dialog for the drive.file scope; no password ever reaches this app.
 * The session itself lives in AccountDb, so it is still there after the app is closed.
 */
class AccountController(
    private val activity: Activity,
    val db: AccountDb,
    private val store: ProjectStore,
) {
    enum class ErrorKind { SETUP, PLAY, CANCELLED, NETWORK, OTHER }
    sealed interface Status {
        data object Idle : Status
        data object Working : Status
        class Done(val uploaded: Int, val downloaded: Int) : Status
        class Failed(val kind: ErrorKind, val detail: String) : Status
    }

    var user by mutableStateOf(db.activeUser()); private set
    var status by mutableStateOf<Status>(Status.Idle); private set

    /** Set by the Activity: starts Google's consent screen when it is needed. */
    var launch: ((IntentSender) -> Unit)? = null

    private var pendingToken: ((String) -> Unit)? = null
    private val worker = Executors.newSingleThreadExecutor()

    fun useLocal() { user = db.signIn("local", "local", "", "") }

    fun signOut() { db.signOut(); user = null; status = Status.Idle }

    fun signInGoogle() = requestToken { token ->
        worker.execute {
            try {
                val me = DriveClient(token).about()
                user = db.signIn("google", me.id, me.name, me.email)
                runSync(token)
            } catch (e: Throwable) { fail(e) }
        }
    }

    fun sync() {
        if (user?.provider != "google" || status == Status.Working) return
        requestToken { token -> worker.execute { runSync(token) } }
    }

    private fun runSync(token: String) {
        val u = user ?: return
        status = Status.Working
        try {
            val r = SyncManager.run(token, u, db, store)
            user = db.activeUser()
            status = Status.Done(r.uploaded, r.downloaded)
        } catch (e: Throwable) { fail(e) }
    }

    private fun requestToken(onToken: (String) -> Unit) {
        status = Status.Working
        val req = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file"))).build()
        Identity.getAuthorizationClient(activity).authorize(req)
            .addOnSuccessListener { res ->
                val pi = res.pendingIntent
                if (res.hasResolution() && pi != null) {
                    val l = launch
                    if (l == null) fail(IllegalStateException("no UI")) else { pendingToken = onToken; l(pi.intentSender) }
                } else {
                    val t = res.accessToken
                    if (t == null) fail(IllegalStateException("no token")) else onToken(t)
                }
            }
            .addOnFailureListener { fail(it) }
    }

    /** Called by the Activity with the result of Google's consent screen. */
    fun onAuthResult(resultCode: Int, data: Intent?) {
        val cb = pendingToken ?: return
        pendingToken = null
        // Even when the result is not OK, Google puts the real reason (an ApiException) in the intent: read it.
        try {
            val t = Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data).accessToken
            if (t != null && resultCode == Activity.RESULT_OK) cb(t)
            else status = Status.Failed(ErrorKind.CANCELLED, "result=$resultCode, no token")
        } catch (e: ApiException) {
            fail(e)
        } catch (e: Throwable) {
            status = Status.Failed(ErrorKind.CANCELLED, "result=$resultCode, data=${if (data == null) "null" else "present"}, ${e.javaClass.simpleName}")
        }
    }

    private fun fail(e: Throwable) {
        val kind = when (e) {
            is ApiException -> when (e.statusCode) {
                10, 12500 -> ErrorKind.SETUP            // DEVELOPER_ERROR / SIGN_IN_FAILED: OAuth client not configured
                12501, 16 -> ErrorKind.CANCELLED
                7, 15 -> ErrorKind.NETWORK
                1, 2, 3, 17 -> ErrorKind.PLAY
                else -> ErrorKind.OTHER
            }
            is DriveClient.DriveException -> ErrorKind.OTHER
            is IOException -> ErrorKind.NETWORK
            else -> ErrorKind.OTHER
        }
        status = Status.Failed(kind, e.message ?: e.javaClass.simpleName)
    }
}
