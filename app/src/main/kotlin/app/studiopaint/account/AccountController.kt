// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.account

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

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

    private val google = GoogleBackend(context)

    /** False in the foss build: the UI then hides every Google button. */
    val googleAvailable: Boolean get() = google.available

    fun useLocal() { user = db.signIn("local", "local", "", "") }

    fun signOut() { db.signOut(); user = null; status = Status.Idle; google.signOut() }

    fun signInGoogle() {
        val l = launch ?: return
        if (!google.available) return
        status = Status.Working
        try { l(google.signInIntent()) } catch (e: Throwable) { fail(e) }
    }

    /** Called by the Activity with the result of the account chooser. */
    fun onSignInResult(data: Intent?) {
        try {
            val a = google.parse(data)
            user = db.signIn("google", a.id, a.name, a.email)
            status = Status.Idle
        } catch (e: Throwable) { fail(e) }
    }

    private fun fail(e: Throwable) {
        status = Status.Failed(google.kindOf(e), google.detailOf(e))
    }
}
