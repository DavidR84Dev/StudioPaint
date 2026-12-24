// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.account

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException

/**
 * Holds the signed-in user for the UI.
 * Sign-in = Google's own account chooser (name and email only); no password and no token is kept by this app.
 * The session itself lives in AccountDb, so it is still there after the app is closed.
 */
class AccountController(
    context: Context,
    val db: AccountDb,
) {
    enum class ErrorKind { SETUP, PLAY, CANCELLED, NETWORK, OTHER }
    sealed interface Status {
        data object Idle : Status
        data object Working : Status
        class Failed(val kind: ErrorKind, val detail: String) : Status
    }

    var user by mutableStateOf(db.activeUser()); private set
    var status by mutableStateOf<Status>(Status.Idle); private set

    /** Set by the Activity: launches Google's account chooser. */
    var launch: ((Intent) -> Unit)? = null

    private val client = GoogleSignIn.getClient(
        context, GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).requestEmail().requestProfile().build())

    fun useLocal() { user = db.signIn("local", "local", "", "") }

    fun signOut() { db.signOut(); user = null; status = Status.Idle; client.signOut() }

    fun signInGoogle() {
        val l = launch ?: return
        status = Status.Working
        try { l(client.signInIntent) } catch (e: Throwable) { fail(e) }
    }

    /** Called by the Activity with the result of the account chooser. */
    fun onSignInResult(data: Intent?) {
        try {
            val a = GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException::class.java)
            val id = a.id
            if (id == null) { fail(IllegalStateException("no id")); return }
            user = db.signIn("google", id, a.displayName ?: "", a.email ?: "")
            status = Status.Idle
        } catch (e: Throwable) { fail(e) }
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
            else -> ErrorKind.OTHER
        }
        val detail = if (e is ApiException) e.statusCode.toString() else e.message ?: e.javaClass.simpleName
        status = Status.Failed(kind, detail)
    }
}
