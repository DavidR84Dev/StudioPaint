// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.project

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.studiopaint.canvas.DrawingState
import app.studiopaint.canvas.Layer
import app.studiopaint.canvas.TileGrid
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Projects live as one ZIP each: manifest.json, layers/<layerId>/<x>_<y>.png (one PNG per non-empty 256 px tile),
 * thumb.png. Format 1 (one PNG per layer) is still read and is rewritten as format 2 on the next save.
 * The file is written to a temp name and renamed, so a crash mid-write never destroys the previous save.
 *
 * Saving is incremental: while a project is open the store keeps the PNG bytes of every tile (a [Session]);
 * a save only encodes the tiles that changed since the previous one and re-packs the rest as they are.
 * Undo history is not stored: after reopening, the last saved pixels are the starting point.
 */
class ProjectStore(ctx: Context) {
    private val dir = File(ctx.filesDir, "projects").apply { mkdirs() }
    private val io = Executors.newSingleThreadExecutor()

    class Info(val id: String, val name: String, val mode: String, val updatedAt: Long, val dirty: Boolean, val thumb: Bitmap?)
    class TileSnap(val key: Long, val bitmap: Bitmap)
    class LayerSnap(val id: Int, val name: String, val visible: Boolean, val opacity: Float, val tiles: List<TileSnap>)
    class Snapshot(
        val id: String, val name: String, val mode: String, val createdAt: Long,
        val width: Int, val height: Int, val activeIndex: Int, val layers: List<LayerSnap>, val dirty: Boolean,
        /** true: carries every tile and replaces the cache; false: only the tiles that changed. */
        val full: Boolean, val thumb: Bitmap?,
    )
    class Loaded(val name: String, val mode: String, val createdAt: Long, val state: DrawingState)

    /** Encoded tiles per layer, plus the thumbnail, for one open project. */
    private class Session {
        val tiles = HashMap<Int, HashMap<Long, ByteArray>>()
        var thumb: ByteArray? = null
    }
    private val sessions = HashMap<String, Session>()

    fun newId(): String = UUID.randomUUID().toString()
    private fun file(id: String) = File(dir, "$id.spaint")

    /** Copies only the changed tiles (all of them on the first save), so the writer can run while drawing continues. */
    fun snapshot(id: String, name: String, mode: String, createdAt: Long, st: DrawingState, dirty: Boolean): Snapshot {
        val (full, haveThumb) = synchronized(sessions) { val s = sessions[id]; Pair(s == null, s?.thumb != null) }
        val layers = st.layers.map { l ->
            LayerSnap(l.id, l.name, l.visible, l.opacity, l.takeTiles(full).map { TileSnap(it.first, it.second) })
        }
        // the thumbnail is redrawn when leaving the drawing, not on every autosave
        val thumb = if (full || !haveThumb || !dirty) st.thumbnail(320) else null
        return Snapshot(id, name, mode, createdAt, st.width, st.height, st.activeIndex, layers, dirty, full, thumb)
    }

    fun saveAsync(s: Snapshot) { io.execute { saveNow(s) } }
    fun saveBlocking(s: Snapshot) { io.submit { saveNow(s) }.get() }

    /** Forget the cached tiles of a project that was closed (its file is the source of truth again). */
    fun release(id: String) { synchronized(sessions) { sessions.remove(id) } }

    private fun saveNow(s: Snapshot) {
        // if anything fails, drop the cache: the next snapshot then carries every tile again
        if (runCatching { write(s) }.isFailure) synchronized(sessions) { sessions.remove(s.id) }
    }

    private fun encode(b: Bitmap): ByteArray {
        val o = ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.PNG, 100, o); return o.toByteArray()
    }

    private fun isEmpty(b: Bitmap): Boolean {
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return px.all { it == 0 }
    }

    private fun write(s: Snapshot) {
        val sess = synchronized(sessions) { sessions.getOrPut(s.id) { Session() } }
        if (s.full) sess.tiles.clear()
        sess.tiles.keys.retainAll(s.layers.map { it.id }.toSet())
        for (l in s.layers) {
            val m = sess.tiles.getOrPut(l.id) { HashMap() }
            for (t in l.tiles) {
                if (isEmpty(t.bitmap)) m.remove(t.key) else m[t.key] = encode(t.bitmap)
                t.bitmap.recycle()
            }
        }
        s.thumb?.let { sess.thumb = encode(it); it.recycle() }

        val tmp = File(dir, s.id + ".tmp")
        ZipOutputStream(BufferedOutputStream(FileOutputStream(tmp))).use { zip ->
            zip.setLevel(1)    // tiles are PNG already
            val m = JSONObject()
                .put("format", 2).put("name", s.name).put("mode", s.mode)
                .put("width", s.width).put("height", s.height)
                .put("createdAt", s.createdAt).put("updatedAt", System.currentTimeMillis())
                .put("dirty", s.dirty).put("activeIndex", s.activeIndex).put("tileSize", TileGrid.SIZE)
            val arr = JSONArray()
            for (l in s.layers) {
                val keys = sess.tiles.getValue(l.id).keys.sorted()
                val ta = JSONArray()
                for (k in keys) ta.put(JSONObject().put("x", TileGrid.tx(k)).put("y", TileGrid.ty(k)))
                arr.put(JSONObject().put("id", l.id).put("name", l.name)
                    .put("visible", l.visible).put("opacity", l.opacity.toDouble()).put("tiles", ta))
            }
            m.put("layers", arr)
            zip.putNextEntry(ZipEntry("manifest.json")); zip.write(m.toString().toByteArray()); zip.closeEntry()
            for (l in s.layers) for ((k, bytes) in sess.tiles.getValue(l.id)) {
                zip.putNextEntry(ZipEntry("layers/" + l.id + "/" + TileGrid.tx(k) + "_" + TileGrid.ty(k) + ".png"))
                zip.write(bytes); zip.closeEntry()
            }
            sess.thumb?.let { zip.putNextEntry(ZipEntry("thumb.png")); zip.write(it); zip.closeEntry() }
        }
        if (!tmp.renameTo(file(s.id))) { file(s.id).delete(); tmp.renameTo(file(s.id)) }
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
            val format = m.optInt("format", 1)
            val st = DrawingState(w, h)
            val sess = Session()
            val opts = BitmapFactory.Options().apply { inMutable = true; inPreferredConfig = Bitmap.Config.ARGB_8888 }
            val layers = ArrayList<Layer>()
            val arr = m.getJSONArray("layers")
            for (i in 0 until arr.length()) {
                val lj = arr.getJSONObject(i)
                val l = Layer(lj.getInt("id"), lj.getString("name"), w, h)
                l.visible = lj.getBoolean("visible"); l.opacity = lj.getDouble("opacity").toFloat()
                if (format >= 2) {
                    val ta = lj.getJSONArray("tiles")
                    val bytesByKey = HashMap<Long, ByteArray>()
                    for (j in 0 until ta.length()) {
                        val t = ta.getJSONObject(j)
                        val x = t.getInt("x"); val y = t.getInt("y")
                        val bytes = z.getInputStream(z.getEntry("layers/" + l.id + "/" + x + "_" + y + ".png")).use { it.readBytes() }
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw java.io.IOException("bad tile")
                        l.pasteTile(TileGrid.key(x, y), bmp)
                        bytesByKey[TileGrid.key(x, y)] = bytes
                    }
                    l.changed.clear()
                    sess.tiles[l.id] = bytesByKey
                } else {
                    BitmapFactory.decodeStream(z.getInputStream(z.getEntry(lj.getString("file"))), null, opts)?.let { l.adopt(it) }
                }
                layers += l
            }
            st.restore(layers, m.optInt("activeIndex", 0))
            if (format >= 2) {
                sess.thumb = z.getEntry("thumb.png")?.let { e -> z.getInputStream(e).use { it.readBytes() } }
                synchronized(sessions) { sessions[id] = sess }
            }   // format 1: no session, so the first save writes every tile in the new format
            Loaded(m.getString("name"), m.optString("mode", "STUDIO"), m.optLong("createdAt", 0L), st)
        }
    }.getOrNull()

    fun delete(id: String) { release(id); io.submit { file(id).delete() }.get() }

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
        release(id)
        val target = file(id)
        if (backup && target.exists()) {
            val b = File(dir, "backups").apply { mkdirs() }
            target.copyTo(File(b, id + "-" + System.currentTimeMillis() + ".spaint.bak"), overwrite = true)
        }
        if (!src.renameTo(target)) { target.delete(); src.renameTo(target) } else true
    }.get()
}
