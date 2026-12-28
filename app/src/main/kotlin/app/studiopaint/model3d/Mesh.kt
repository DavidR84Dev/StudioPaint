// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.model3d

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class Vec(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec) = Vec(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec) = Vec(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = Vec(x * k, y * k, z * k)
    fun dot(o: Vec) = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec) = Vec(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun length() = sqrt(dot(this))
    fun unit(): Vec { val l = length(); return if (l < 1e-6f) Vec(0f, 1f, 0f) else this * (1f / l) }
}

/** A triangle mesh with per-vertex normals. Positions and normals are flat x,y,z lists; indices are triples. */
class Mesh {
    val positions = ArrayList<Float>()
    val normals = ArrayList<Float>()
    val indices = ArrayList<Int>()
    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3

    fun addVertex(p: Vec, n: Vec): Int {
        positions += p.x; positions += p.y; positions += p.z
        val u = n.unit(); normals += u.x; normals += u.y; normals += u.z
        return vertexCount - 1
    }
    fun addTriangle(a: Int, b: Int, c: Int) { indices += a; indices += b; indices += c }

    /** A UV sphere. */
    fun sphere(c: Vec, r: Float, seg: Int = 16, rings: Int = 10) {
        val base = vertexCount
        for (i in 0..rings) {
            val phi = PI * i / rings - PI / 2
            for (j in 0..seg) {
                val th = 2 * PI * j / seg
                val n = Vec((cos(phi) * cos(th)).toFloat(), sin(phi).toFloat(), (cos(phi) * sin(th)).toFloat())
                addVertex(c + n * r, n)
            }
        }
        grid(base, rings, seg)
    }

    /** A capsule (cylinder with rounded ends) from a to b. */
    fun capsule(a: Vec, b: Vec, r: Float, seg: Int = 12, capRings: Int = 4) {
        val d = (b - a).unit()
        val helper = if (kotlin.math.abs(d.y) < 0.9f) Vec(0f, 1f, 0f) else Vec(1f, 0f, 0f)
        val u = d.cross(helper).unit(); val v = d.cross(u).unit()
        val base = vertexCount
        // rings from the far end of cap A, over the body, to the far end of cap B
        val rings = ArrayList<Pair<Vec, Float>>()     // centre of ring, sphere-centre used for normals' axis offset
        val profile = ArrayList<Triple<Vec, Float, Float>>()   // ring centre, ring radius, axial normal component
        for (i in 0..capRings) {
            val phi = -PI / 2 + (PI / 2) * i / capRings
            profile += Triple(a + d * (r * sin(phi).toFloat()), r * cos(phi).toFloat(), sin(phi).toFloat())
        }
        for (i in 0..capRings) {
            val phi = (PI / 2) * i / capRings
            profile += Triple(b + d * (r * sin(phi).toFloat()), r * cos(phi).toFloat(), sin(phi).toFloat())
        }
        for ((centre, rad, axial) in profile) {
            for (j in 0..seg) {
                val th = 2 * PI * j / seg
                val radial = u * cos(th).toFloat() + v * sin(th).toFloat()
                val ringN = radial * kotlin.math.sqrt((1f - axial * axial).coerceAtLeast(0f)) + d * axial
                addVertex(centre + radial * rad, ringN)
            }
        }
        grid(base, profile.size - 1, seg)
    }

    /** A heightmap-style grid of quads: vertices must already be added row by row (rows+1 rows of cols+1 vertices). */
    fun grid(base: Int, rows: Int, cols: Int) {
        for (i in 0 until rows) for (j in 0 until cols) {
            val a = base + i * (cols + 1) + j; val b = a + 1; val c = a + cols + 1; val d = c + 1
            addTriangle(a, c, b); addTriangle(b, c, d)
        }
    }
}
