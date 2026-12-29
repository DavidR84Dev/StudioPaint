// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.model3d

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Basic solids for drawing reference: unit-sized, centred on the origin, y up. */
fun Mesh.box(w: Float, h: Float, d: Float) {
    val ax = arrayOf(Vec(1f, 0f, 0f), Vec(0f, 1f, 0f), Vec(0f, 0f, 1f)); val ext = floatArrayOf(w / 2f, h / 2f, d / 2f)
    for (a in 0..2) for (sign in listOf(-1f, 1f)) {
        val u = ax[(a + 1) % 3]; val v = ax[(a + 2) % 3]; val eu = ext[(a + 1) % 3]; val ev = ext[(a + 2) % 3]
        val n = ax[a] * sign; val centre = n * ext[a]
        val i0 = addVertex(centre - u * eu - v * ev, n); val i1 = addVertex(centre + u * eu - v * ev, n)
        val i2 = addVertex(centre + u * eu + v * ev, n); val i3 = addVertex(centre - u * eu + v * ev, n)
        addTriangle(i0, i1, i2); addTriangle(i0, i2, i3)
    }
}

fun Mesh.cylinder(r: Float, h: Float, seg: Int = 36) {
    val y0 = -h / 2f; val y1 = h / 2f
    val base = vertexCount
    for (j in 0..seg) {
        val a = 2 * PI * j / seg; val n = Vec(cos(a).toFloat(), 0f, sin(a).toFloat())
        addVertex(Vec(n.x * r, y1, n.z * r), n); addVertex(Vec(n.x * r, y0, n.z * r), n)
    }
    for (j in 0 until seg) { val a = base + j * 2; addTriangle(a, a + 1, a + 2); addTriangle(a + 2, a + 1, a + 3) }
    for ((y, ny) in listOf(y1 to 1f, y0 to -1f)) {
        val c = addVertex(Vec(0f, y, 0f), Vec(0f, ny, 0f)); val ring = vertexCount
        for (j in 0..seg) { val a = 2 * PI * j / seg; addVertex(Vec(cos(a).toFloat() * r, y, sin(a).toFloat() * r), Vec(0f, ny, 0f)) }
        for (j in 0 until seg) addTriangle(c, ring + j, ring + j + 1)
    }
}

fun Mesh.cone(r: Float, h: Float, seg: Int = 36) {
    val y0 = -h / 2f; val y1 = h / 2f
    val slope = r / h
    for (j in 0 until seg) {
        val a0 = 2 * PI * j / seg; val a1 = 2 * PI * (j + 1) / seg; val am = (a0 + a1) / 2
        val tip = addVertex(Vec(0f, y1, 0f), Vec(cos(am).toFloat(), slope, sin(am).toFloat()))
        val p0 = addVertex(Vec(cos(a0).toFloat() * r, y0, sin(a0).toFloat() * r), Vec(cos(a0).toFloat(), slope, sin(a0).toFloat()))
        val p1 = addVertex(Vec(cos(a1).toFloat() * r, y0, sin(a1).toFloat() * r), Vec(cos(a1).toFloat(), slope, sin(a1).toFloat()))
        addTriangle(tip, p0, p1)
    }
    val c = addVertex(Vec(0f, y0, 0f), Vec(0f, -1f, 0f)); val ring = vertexCount
    for (j in 0..seg) { val a = 2 * PI * j / seg; addVertex(Vec(cos(a).toFloat() * r, y0, sin(a).toFloat() * r), Vec(0f, -1f, 0f)) }
    for (j in 0 until seg) addTriangle(c, ring + j, ring + j + 1)
}

/** A copy stretched along each axis; normals use the inverse scale so shading stays right. */
fun Mesh.scaled(sx: Float, sy: Float, sz: Float): Mesh {
    val m = Mesh()
    for (i in 0 until vertexCount) m.addVertex(Vec(positions[i * 3] * sx, positions[i * 3 + 1] * sy, positions[i * 3 + 2] * sz),
        Vec(normals[i * 3] / sx, normals[i * 3 + 1] / sy, normals[i * 3 + 2] / sz))
    var t = 0
    while (t < indices.size) { m.addTriangle(indices[t], indices[t + 1], indices[t + 2]); t += 3 }
    return m
}
