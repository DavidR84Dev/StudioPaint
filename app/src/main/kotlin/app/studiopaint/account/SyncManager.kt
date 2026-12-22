// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.account

import app.studiopaint.project.ProjectStore

/**
 * Two-way sync of the project ZIPs with the "StudioPaint" folder in the user's Drive.
 * Rule: the newest version wins. If a drawing was edited on both sides, the loser is not thrown away:
 * the local copy is kept in projects/backups before it is replaced.
 * Deletions are never propagated: deleting here keeps the Drive copy and stops it coming back here.
 */
object SyncManager {
    class Result(val uploaded: Int, val downloaded: Int)

    fun run(token: String, user: AccountDb.User, db: AccountDb, store: ProjectStore): Result {
        val api = DriveClient(token)
        val folder = api.findOrCreateFolder("StudioPaint")
        val remote = api.list(folder).associateBy { it.projectId }
        val local = store.metas().associateBy { it.id }
        val gone = db.tombstones()
        var up = 0; var down = 0

        for ((id, meta) in local) {
            val r = remote[id]
            val item = db.syncItem(user.id, id)
            when {
                r == null -> {
                    val fid = api.upload(folder, null, id, meta.updatedAt, store.fileOf(id))
                    db.putSyncItem(user.id, id, fid, meta.updatedAt); up++
                }
                meta.updatedAt > r.updatedAt -> {
                    val fid = api.upload(folder, r.fileId, id, meta.updatedAt, store.fileOf(id))
                    db.putSyncItem(user.id, id, fid, meta.updatedAt); up++
                }
                r.updatedAt > meta.updatedAt -> {
                    val editedHere = item == null || meta.updatedAt > item.syncedUpdatedAt
                    if (fetch(api, store, id, r, backup = editedHere)) { db.putSyncItem(user.id, id, r.fileId, r.updatedAt); down++ }
                }
                else -> db.putSyncItem(user.id, id, r.fileId, meta.updatedAt)
            }
        }
        for ((id, r) in remote) if (id !in local && id !in gone) {
            if (fetch(api, store, id, r, backup = false)) { db.putSyncItem(user.id, id, r.fileId, r.updatedAt); down++ }
        }
        db.setLastSync(user.id, System.currentTimeMillis())
        return Result(up, down)
    }

    private fun fetch(api: DriveClient, store: ProjectStore, id: String, r: DriveClient.Remote, backup: Boolean): Boolean {
        val tmp = store.tempFile(id)
        try {
            api.download(r.fileId, tmp)
            return store.importFile(id, tmp, backup)
        } finally { tmp.delete() }
    }
}
