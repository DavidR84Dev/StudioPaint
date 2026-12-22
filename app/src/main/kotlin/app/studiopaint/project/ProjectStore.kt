// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.project

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import app.studiopaint.canvas.DrawingState
import app.studiopaint.canvas.Layer
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Projects live as one ZIP each: manifest.json, layers/<id>.png, thumb.png (the open format from architecture.md).
 * The file is written to a temp name and renamed, so a crash mid-write never destroys the previous save.
 * Undo history is not stored: after reopening, the last saved pixels are the starting point.
 */
class ProjectStore(ctx: Context) {
    private val dir = File(ctx.filesDir, "projects").apply { mkdirs() }
    private val io = Executors.newSingleThreadExecutor()

    class Info(val id: String, val name: String, val mode: String, val updatedAt: Long, val dirty: Boolean, val thumb: Bitmap?)
    class LayerSnap(val id: Int, val name: String, val visible: Boolean, val opacity: Float, val bitmap: Bitmap)
    class Snapshot(
        val id: String, val name: String, val mode: String, val createdAt: Long,
        val width: Int, val height: Int, val activeIndex: Int, val layers: List<LayerSnap>, val dirty: Boolean,
    )
    class Loaded(val name: String, val mode: String, val createdAt: Long, val state: DrawingState)

    fun newId(): String = UUID.randomUUID().toString()
    private fun file(id: String) = File(dir, "$id.spaint")

    /** Copies the pixels on the calling thread so the writer can run while drawing continues. */
    fun snapshot(id: String, name: String, mode: String, createdAt: Long, st: DrawingState, dirty: Boolean): Snapshot =
        Snapshot(id, name, mode, createdAt, st.width, st.height, st.activeIndex,
            st.layers.map { LayerSnap(it.id, it.name, it.visible, it.opacity, it.bitmap.copy(Bitmap.Config.ARGB_8888, false)) }, dirty)

    fun saveAsync(s: Snapshot) { io.execute { runCatching { write(s) } } }
    fun saveBlocking(s: Snapshot) { io.submit { runCatching { write(s) } }.get() }

    private fun write(s: Snapshot) {
        val tmp = File(dir, s.id + ".tmp")
        ZipOutputStream(BufferedOutputStream(FileOutputStream(tmp))).use { zip ->
            val m = JSONObject()
                .put("format", 1).put("name", s.name).put("mode", s.mode)
                .put("width", s.width).put("height", s.height)
                .put("createdAt", s.createdAt).put("updatedAt", System.currentTimeMillis())
                .put("dirty", s.dirty).put("activeIndex", s.activeIndex)
            val arr = JSONArray()
            for (l in s.layers) arr.put(JSONObject().put("id", l.id).put("name", l.name)
                .put("visible", l.visible).put("opacity", l.opacity.toDouble()).put("file", "layers/" + l.id + ".png"))
            m.put("layers", arr)
            zip.putNextEntry(ZipEntry("manifest.json")); zip.write(m.toString().toByteArray()); zip.closeEntry()
            for (l in s.layers) {
                zip.putNextEntry(ZipEntry("layers/" + l.id + ".png"))
                l.bitmap.compress(Bitmap.CompressFormat.PNG, 100, zip); zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("thumb.png"))
            thumbnail(s).compress(Bitmap.CompressFormat.PNG, 90, zip); zip.closeEntry()
        }
        if (!tmp.renameTo(file(s.id))) { file(s.id).delete(); tmp.renameTo(file(s.id)) }
    }

    private fun thumbnail(s: Snapshot): Bitmap {
        val scale = 320f / maxOf(s.width, s.height)
        val tw = maxOf(1, (s.width * scale).toInt()); val th = maxOf(1, (s.height * scale).toInt())
        val out = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.drawColor(Color.WHITE); c.scale(scale, scale)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        for (l in s.layers) if (l.visible) { p.alpha = (l.opacity.coerceIn(0f, 1f) * 255).toInt(); c.drawBitmap(l.bitmap, 0f, 0f, p) }
        return out
    }

    fun list(): List<Info> = (dir.listFiles { f -> f.name.endsWith(".spaint") } ?: emptyArray()).mapNotNull { f ->
        runCatching {
            ZipFile(f).use { z ->
                val m = JSONObject(z.getInputStream(z.getEntry("manifest.json")).bufferedReader().readText())
                val thumb = z.getEntry("thumb.png")?.let { BitmapFactory.decodeStream(z.getInputStream(it)) }
                Info(f.name.removeSuffix(".spaint"), m.getString("name"), m.optString("mode", "STUDIO"),
                    m.getLong("updatedAt"), m.optBoolean("dirty", false), thumb)
            }
        }.getOrNull()
    }.sortedByDescending { it.updatedAt }

    fun load(id: String): Loaded? = runCatching {
        ZipFile(file(id)).use { z ->
            val m = JSONObject(z.getInputStream(z.getEntry("manifest.json")).bufferedReader().readText())
            val w = m.getInt("width"); val h = m.getInt("height")
            val st = DrawingState(w, h)
            val opts = BitmapFactory.Options().apply { inMutable = true; inPreferredConfig = Bitmap.Config.ARGB_8888 }
            val layers = ArrayList<Layer>()
            val arr = m.getJSONArray("layers")
            for (i in 0 until arr.length()) {
                val lj = arr.getJSONObject(i)
                val l = Layer(lj.getInt("id"), lj.getString("name"), w, h)
                l.visible = lj.getBoolean("visible"); l.opacity = lj.getDouble("opacity").toFloat()
                BitmapFactory.decodeStream(z.getInputStream(z.getEntry(lj.getString("file"))), null, opts)?.let { l.adopt(it) }
                layers += l
            }
            st.restore(layers, m.optInt("activeIndex", 0))
            Loaded(m.getString("name"), m.optString("mode", "STUDIO"), m.optLong("createdAt", 0L), st)
        }
    }.getOrNull()

    fun delete(id: String) { io.submit { file(id).delete() }.get() }

    // ---- used by Drive sync ----
    class Meta(val id: String, val updatedAt: Long)

    fun fileOf(id: String): File = file(id)
    fun tempFile(id: String): File = File(dir, "$id.dl")

    /** Reads only the manifests (no bitmaps), so it is cheap enough to call before every sync. */
    fun metas(): List<Meta> = io.submit<List<Meta>> {
        (dir.listFiles { f -> f.name.endsWith(".spaint") } ?: emptyArray()).mapNotNull { f ->
            runCatching {
                ZipFile(f).use { z ->
                    val m = JSONObject(z.getInputStream(z.getEntry("manifest.json")).bufferedReader().readText())
                    Meta(f.name.removeSuffix(".spaint"), m.getLong("updatedAt"))
                }
            }.getOrNull()
        }
    }.get()

    /**
     * Replaces (or creates) a project with a downloaded file after checking it is a readable project.
     * With backup = true the current local file is copied to projects/backups first.
     */
    fun importFile(id: String, src: File, backup: Boolean): Boolean = io.submit<Boolean> {
        val ok = runCatching {
            ZipFile(src).use { z ->
                val m = JSONObject(z.getInputStream(z.getEntry("manifest.json")).bufferedReader().readText())
                m.getLong("updatedAt"); m.getInt("width"); m.getInt("height"); m.getJSONArray("layers")
            }
        }.isSuccess
        if (!ok) return@submit false
        val target = file(id)
        if (backup && target.exists()) {
            val b = File(dir, "backups").apply { mkdirs() }
            target.copyTo(File(b, id + "-" + System.currentTimeMillis() + ".spaint.bak"), overwrite = true)
        }
        if (!src.renameTo(target)) { target.delete(); src.renameTo(target) } else true
    }.get()
}
