// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.account

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Local database for accounts and sessions (private to the app, never uploaded).
 * No tokens or passwords are stored, only the name and email Google returned.
 *
 * users      one row per person that signed in on this tablet ('google' or 'local')
 * sessions   one row per sign-in; the open one (ended_at IS NULL) is the current session
 */
class AccountDb(ctx: Context) : SQLiteOpenHelper(ctx, "accounts.db", null, 2) {

    class User(val id: Long, val provider: String, val subject: String, val displayName: String,
               val email: String)

    override fun onConfigure(db: SQLiteDatabase) { db.setForeignKeyConstraintsEnabled(true) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE users(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            provider TEXT NOT NULL CHECK(provider IN ('google','local')),
            subject TEXT NOT NULL,
            display_name TEXT NOT NULL DEFAULT '',
            email TEXT NOT NULL DEFAULT '',
            created_at INTEGER NOT NULL,
            last_login_at INTEGER NOT NULL,
            UNIQUE(provider, subject))""")
        db.execSQL("""CREATE TABLE sessions(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            started_at INTEGER NOT NULL,
            ended_at INTEGER,
            device TEXT NOT NULL DEFAULT '')""")
        db.execSQL("CREATE INDEX idx_sessions_user ON sessions(user_id, ended_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v2: Drive sync was removed. users.last_sync_at stays as an unused column.
        if (oldVersion < 2) {
            db.execSQL("DROP TABLE IF EXISTS sync_items")
            db.execSQL("DROP TABLE IF EXISTS tombstones")
        }
    }

    private fun userFrom(c: android.database.Cursor) = User(c.getLong(0), c.getString(1), c.getString(2),
        c.getString(3), c.getString(4))

    private val userCols = "id, provider, subject, display_name, email"

    /** Creates or updates the user, closes any open session and starts a new one. */
    @Synchronized
    fun signIn(provider: String, subject: String, name: String, email: String): User {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            db.execSQL("UPDATE sessions SET ended_at = ? WHERE ended_at IS NULL", arrayOf<Any>(now))
            var id = db.rawQuery("SELECT id FROM users WHERE provider = ? AND subject = ?", arrayOf(provider, subject))
                .use { if (it.moveToFirst()) it.getLong(0) else -1L }
            if (id < 0) {
                id = db.insertOrThrow("users", null, ContentValues().apply {
                    put("provider", provider); put("subject", subject); put("display_name", name)
                    put("email", email); put("created_at", now); put("last_login_at", now)
                })
            } else {
                db.update("users", ContentValues().apply {
                    put("display_name", name); put("email", email); put("last_login_at", now)
                }, "id = ?", arrayOf(id.toString()))
            }
            db.insertOrThrow("sessions", null, ContentValues().apply {
                put("user_id", id); put("started_at", now)
                put("device", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL)
            })
            db.setTransactionSuccessful()
            return db.rawQuery("SELECT $userCols FROM users WHERE id = ?", arrayOf(id.toString())).use { it.moveToFirst(); userFrom(it) }
        } finally { db.endTransaction() }
    }

    /** The user of the open session, if any. This is how a session survives closing the app. */
    @Synchronized
    fun activeUser(): User? = readableDatabase.rawQuery(
        "SELECT u.id, u.provider, u.subject, u.display_name, u.email FROM users u " +
        "JOIN sessions s ON s.user_id = u.id WHERE s.ended_at IS NULL ORDER BY s.started_at DESC LIMIT 1", null
    ).use { if (it.moveToFirst()) userFrom(it) else null }

    @Synchronized
    fun signOut() {
        writableDatabase.execSQL("UPDATE sessions SET ended_at = ? WHERE ended_at IS NULL", arrayOf<Any>(System.currentTimeMillis()))
    }
}
