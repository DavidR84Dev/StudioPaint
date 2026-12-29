// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.account

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException

/** The "play" flavour: sign in through Google Play services (identity only). */
class GoogleBackend(context: Context) {
    class Account(val id: String, val name: String, val email: String)

    val available = true

    private val client = GoogleSignIn.getClient(
        context, GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).requestEmail().requestProfile().build())

    fun signInIntent(): Intent = client.signInIntent

    /** Throws when the user cancelled or Google reported an error. */
    fun parse(data: Intent?): Account {
        val a = GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException::class.java)
        val id = a.id ?: throw IllegalStateException("no id")
        return Account(id, a.displayName ?: "", a.email ?: "")
    }

    fun signOut() { client.signOut() }

    fun kindOf(e: Throwable): AccountController.ErrorKind = when (e) {
        is ApiException -> when (e.statusCode) {
            10, 12500 -> AccountController.ErrorKind.SETUP
            12501, 16 -> AccountController.ErrorKind.CANCELLED
            7, 15 -> AccountController.ErrorKind.NETWORK
            1, 2, 3, 17 -> AccountController.ErrorKind.PLAY
            else -> AccountController.ErrorKind.OTHER
        }
        else -> AccountController.ErrorKind.OTHER
    }

    fun detailOf(e: Throwable): String = if (e is ApiException) e.statusCode.toString() else e.message ?: e.javaClass.simpleName
}
