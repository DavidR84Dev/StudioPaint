// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.account

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Minimal Google Drive v3 REST client over HttpURLConnection (official, public API; no extra libraries).
 * Scope used: drive.file, so the app can only see files it created itself.
 * Every call blocks: run it off the main thread.
 */
class DriveClient(private val token: String) {

    class DriveException(val code: Int, message: String) : IOException("HTTP $code: $message")
    class Me(val id: String, val name: String, val email: String)
    class Remote(val fileId: String, val projectId: String, val updatedAt: Long)

    private val api = "https://www.googleapis.com/drive/v3"
    private val upload = "https://www.googleapis.com/upload/drive/v3"

    private fun q(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun open(url: String, method: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000; readTimeout = 60_000
            setRequestProperty("Authorization", "Bearer $token")
        }

    private fun body(c: HttpURLConnection): String {
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) throw DriveException(code, text.take(300))
        return text
    }

    private fun getJson(url: String): JSONObject {
        val c = open(url, "GET")
        try { return JSONObject(body(c)) } finally { c.disconnect() }
    }

    private fun postJson(url: String, json: JSONObject): JSONObject {
        val c = open(url, "POST")
        try {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            c.outputStream.use { it.write(json.toString().toByteArray()) }
            return JSONObject(body(c))
        } finally { c.disconnect() }
    }

    fun about(): Me {
        val u = getJson("$api/about?fields=" + q("user(displayName,emailAddress,permissionId)")).getJSONObject("user")
        return Me(u.getString("permissionId"), u.optString("displayName"), u.optString("emailAddress"))
    }

    fun findOrCreateFolder(name: String): String {
        val query = "name = '$name' and mimeType = 'application/vnd.google-apps.folder' and trashed = false"
        val found = getJson("$api/files?q=" + q(query) + "&fields=" + q("files(id)") + "&pageSize=1").getJSONArray("files")
        if (found.length() > 0) return found.getJSONObject(0).getString("id")
        return postJson("$api/files?fields=id", JSONObject().put("name", name)
            .put("mimeType", "application/vnd.google-apps.folder")).getString("id")
    }

    fun list(folderId: String): List<Remote> {
        val out = ArrayList<Remote>()
        var page: String? = null
        do {
            val url = "$api/files?q=" + q("'$folderId' in parents and trashed = false") +
                "&fields=" + q("nextPageToken,files(id,appProperties)") + "&pageSize=100" +
                (page?.let { "&pageToken=" + q(it) } ?: "")
            val j = getJson(url)
            val files = j.getJSONArray("files")
            for (i in 0 until files.length()) {
                val f = files.getJSONObject(i)
                val p = f.optJSONObject("appProperties") ?: continue
                val pid = p.optString("spId", ""); val upd = p.optString("updatedAt", "").toLongOrNull()
                if (pid.isNotEmpty() && upd != null) out += Remote(f.getString("id"), pid, upd)
            }
            page = j.optString("nextPageToken", "").ifEmpty { null }
        } while (page != null)
        return out
    }

    /** Resumable upload: creates the file (existingId == null) or replaces its content. Returns the Drive file id. */
    fun upload(folderId: String, existingId: String?, projectId: String, updatedAt: Long, file: File): String {
        val meta = JSONObject().put("appProperties", JSONObject().put("spId", projectId).put("updatedAt", updatedAt.toString()))
        if (existingId == null) meta.put("name", "$projectId.spaint").put("parents", org.json.JSONArray().put(folderId))
        val start = open(if (existingId == null) "$upload/files?uploadType=resumable&fields=id"
                         else "$upload/files/$existingId?uploadType=resumable&fields=id", "POST")
        val session: String
        try {
            if (existingId != null) start.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            start.doOutput = true
            start.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            start.setRequestProperty("X-Upload-Content-Type", "application/octet-stream")
            start.setRequestProperty("X-Upload-Content-Length", file.length().toString())
            start.outputStream.use { it.write(meta.toString().toByteArray()) }
            val code = start.responseCode
            if (code !in 200..299) throw DriveException(code, start.errorStream?.bufferedReader()?.use { it.readText() }?.take(300) ?: "")
            session = start.getHeaderField("Location") ?: throw IOException("Drive gave no upload location")
        } finally { start.disconnect() }

        val put = (URL(session).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"; doOutput = true
            connectTimeout = 15_000; readTimeout = 120_000
            setRequestProperty("Content-Type", "application/octet-stream")
            setFixedLengthStreamingMode(file.length())
        }
        try {
            put.outputStream.use { out -> file.inputStream().use { it.copyTo(out) } }
            return JSONObject(body(put)).getString("id")
        } finally { put.disconnect() }
    }

    fun download(fileId: String, dest: File) {
        val c = open("$api/files/$fileId?alt=media", "GET")
        try {
            val code = c.responseCode
            if (code !in 200..299) throw DriveException(code, c.errorStream?.bufferedReader()?.use { it.readText() }?.take(300) ?: "")
            c.inputStream.use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
        } finally { c.disconnect() }
    }
}
