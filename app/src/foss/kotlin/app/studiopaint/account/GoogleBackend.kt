// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.account

import android.content.Context
import android.content.Intent

/** The "foss" flavour: no Google code, no network. The app is used on this tablet without an online account. */
@Suppress("UNUSED_PARAMETER")
class GoogleBackend(context: Context) {
    class Account(val id: String, val name: String, val email: String)

    val available = false

    fun signInIntent(): Intent = throw UnsupportedOperationException("Google sign-in is not part of this build")
    fun parse(data: Intent?): Account = throw UnsupportedOperationException("Google sign-in is not part of this build")
    fun signOut() {}
    fun kindOf(e: Throwable): AccountController.ErrorKind = AccountController.ErrorKind.OTHER
    fun detailOf(e: Throwable): String = e.message ?: e.javaClass.simpleName
}
