// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.account

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Local database for accounts, sessions and sync bookkeeping (private to the app, never uploaded).
 * No tokens are stored: Google issues a fresh short-lived token on every sync through the system
 * authorization dialog, so a stolen database file cannot be used to reach anyone's Drive.
 *
 * users      one row per person that signed in on this tablet ('google' or 'local')
 * sessions   one row per sign-in; the open one (ended_at IS NULL) is the current session
 * sync_items per user and drawing: which Drive file it maps to and the version last synced
 * tombstones drawings deleted on this tablet, so sync does not bring them back
 */
class AccountDb(ctx: Context) : SQLiteOpenHelper(ctx, "accounts.db", null, 1) {

    class User(val id: Long, val provider: String, val subject: String, val displayName: String,
               val email: String, val lastSyncAt: Long)
    class SyncItem(val driveFileId: String?, val syncedUpdatedAt: Long)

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
            last_sync_at INTEGER NOT NULL DEFAULT 0,
            UNIQUE(provider, subject))""")
        db.execSQL("""CREATE TABLE sessions(
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            started_at INTEGER NOT NULL,
            ended_at INTEGER,
            device TEXT NOT NULL DEFAULT '')""")
        db.execSQL("CREATE INDEX idx_sessions_user ON sessions(user_id, ended_at)")
        db.execSQL("""CREATE TABLE sync_items(
            user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            project_id TEXT NOT NULL,
            drive_file_id TEXT,
            synced_updated_at INTEGER NOT NULL DEFAULT 0,
            PRIMARY KEY(user_id, project_id))""")
        db.execSQL("CREATE TABLE tombstones(project_id TEXT PRIMARY KEY, deleted_at INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    private fun userFrom(c: android.database.Cursor) = User(c.getLong(0), c.getString(1), c.getString(2),
        c.getString(3), c.getString(4), c.getLong(5))

    private val userCols = "id, provider, subject, display_name, email, last_sync_at"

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
        "SELECT u.id, u.provider, u.subject, u.display_name, u.email, u.last_sync_at FROM users u " +
        "JOIN sessions s ON s.user_id = u.id WHERE s.ended_at IS NULL ORDER BY s.started_at DESC LIMIT 1", null
    ).use { if (it.moveToFirst()) userFrom(it) else null }

    @Synchronized
    fun signOut() {
        writableDatabase.execSQL("UPDATE sessions SET ended_at = ? WHERE ended_at IS NULL", arrayOf<Any>(System.currentTimeMillis()))
    }

    @Synchronized
    fun setLastSync(userId: Long, at: Long) {
        writableDatabase.execSQL("UPDATE users SET last_sync_at = ? WHERE id = ?", arrayOf<Any>(at, userId))
    }

    @Synchronized
    fun syncItem(userId: Long, projectId: String): SyncItem? = readableDatabase.rawQuery(
        "SELECT drive_file_id, synced_updated_at FROM sync_items WHERE user_id = ? AND project_id = ?",
        arrayOf(userId.toString(), projectId)
    ).use { if (it.moveToFirst()) SyncItem(it.getString(0), it.getLong(1)) else null }

    @Synchronized
    fun putSyncItem(userId: Long, projectId: String, driveFileId: String, syncedUpdatedAt: Long) {
        writableDatabase.execSQL(
            "INSERT OR REPLACE INTO sync_items(user_id, project_id, drive_file_id, synced_updated_at) VALUES(?,?,?,?)",
            arrayOf<Any>(userId, projectId, driveFileId, syncedUpdatedAt))
    }

    @Synchronized
    fun addTombstone(projectId: String) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO tombstones(project_id, deleted_at) VALUES(?,?)",
            arrayOf<Any>(projectId, System.currentTimeMillis()))
    }

    @Synchronized
    fun tombstones(): Set<String> = readableDatabase.rawQuery("SELECT project_id FROM tombstones", null)
        .use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
}
