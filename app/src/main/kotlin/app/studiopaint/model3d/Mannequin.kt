// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.model3d

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * An articulated mannequin: a tree of joints with local rotations (degrees), solved by forward kinematics.
 * Axes: x to the figure's left (right of the screen when it faces you), y up, z towards the viewer.
 * Each joint has rx (bend forward/back), ry (twist) and rz (swing sideways); the matrix is Ry * Rx * Rz.
 */
object Mannequin {
    /** The joints the user can pose, in the order they are listed. */
    val joints = listOf("pelvis", "spine", "neck", "head", "shoulderL", "elbowL", "shoulderR", "elbowR", "hipL", "kneeL", "hipR", "kneeR")

    class Node(val name: String, val parent: String?, val offset: Vec)
    private val nodes = listOf(
        Node("pelvis", null, Vec(0f, 0f, 0f)),
        Node("spine", "pelvis", Vec(0f, 0.26f, 0f)),
        Node("neck", "spine", Vec(0f, 0.30f, 0f)),
        Node("head", "neck", Vec(0f, 0.10f, 0f)),
        Node("headC", "head", Vec(0f, 0.11f, 0f)),
        Node("shoulderL", "spine", Vec(0.20f, 0.24f, 0f)),
        Node("elbowL", "shoulderL", Vec(0f, -0.29f, 0f)),
        Node("wristL", "elbowL", Vec(0f, -0.26f, 0f)),
        Node("shoulderR", "spine", Vec(-0.20f, 0.24f, 0f)),
        Node("elbowR", "shoulderR", Vec(0f, -0.29f, 0f)),
        Node("wristR", "elbowR", Vec(0f, -0.26f, 0f)),
        Node("hipL", "pelvis", Vec(0.09f, -0.06f, 0f)),
        Node("kneeL", "hipL", Vec(0f, -0.43f, 0f)),
        Node("ankleL", "kneeL", Vec(0f, -0.42f, 0f)),
        Node("toeL", "ankleL", Vec(0f, -0.07f, 0.14f)),
        Node("hipR", "pelvis", Vec(-0.09f, -0.06f, 0f)),
        Node("kneeR", "hipR", Vec(0f, -0.43f, 0f)),
        Node("ankleR", "kneeR", Vec(0f, -0.42f, 0f)),
        Node("toeR", "ankleR", Vec(0f, -0.07f, 0.14f)),
    )

    class Pose(val angles: Map<String, FloatArray> = emptyMap(), val rootY: Float = STAND_Y) {
        fun with(joint: String, rx: Float, ry: Float, rz: Float): Pose =
            Pose(angles + (joint to floatArrayOf(rx, ry, rz)), rootY)
        fun angle(joint: String): FloatArray = angles[joint] ?: floatArrayOf(0f, 0f, 0f)
    }
    const val STAND_Y = 0.98f

    /** Posed joint positions by node name. */
    fun solve(pose: Pose): Map<String, Vec> {
        val pos = HashMap<String, Vec>(); val rot = HashMap<String, FloatArray>()
        for (n in nodes) {
            val local = rotation(pose.angle(n.name))
            if (n.parent == null) { pos[n.name] = Vec(0f, pose.rootY, 0f); rot[n.name] = local }
            else {
                val pr = rot.getValue(n.parent)
                pos[n.name] = pos.getValue(n.parent) + apply(pr, n.offset)
                rot[n.name] = mul(pr, local)
            }
        }
        return pos
    }

    class Part(val a: Vec, val b: Vec, val r: Float, val sphere: Boolean)

    /** The solid pieces of the figure: capsules between joints and spheres (head, hands). */
    fun parts(pose: Pose): List<Part> {
        val p = solve(pose)
        fun cap(a: String, b: String, r: Float) = Part(p.getValue(a), p.getValue(b), r, false)
        fun ball(a: String, r: Float) = Part(p.getValue(a), p.getValue(a), r, true)
        return listOf(
            cap("hipR", "hipL", 0.075f), cap("pelvis", "spine", 0.125f), cap("spine", "neck", 0.14f),
            cap("neck", "head", 0.045f), ball("headC", 0.105f),
            cap("neck", "shoulderL", 0.045f), cap("neck", "shoulderR", 0.045f),
            cap("shoulderL", "elbowL", 0.042f), cap("elbowL", "wristL", 0.036f), ball("wristL", 0.045f),
            cap("shoulderR", "elbowR", 0.042f), cap("elbowR", "wristR", 0.036f), ball("wristR", 0.045f),
            cap("hipL", "kneeL", 0.062f), cap("kneeL", "ankleL", 0.048f), cap("ankleL", "toeL", 0.04f),
            cap("hipR", "kneeR", 0.062f), cap("kneeR", "ankleR", 0.048f), cap("ankleR", "toeR", 0.04f),
        )
    }

    fun mesh(pose: Pose): Mesh {
        val m = Mesh()
        for (pt in parts(pose)) if (pt.sphere) m.sphere(pt.a, pt.r) else m.capsule(pt.a, pt.b, pt.r)
        return m
    }

    // ---- 3x3 matrices, row-major ----
    fun rotation(deg: FloatArray): FloatArray {
        val rx = Math.toRadians(deg[0].toDouble()); val ry = Math.toRadians(deg[1].toDouble()); val rz = Math.toRadians(deg[2].toDouble())
        val cx = cos(rx).toFloat(); val sx = sin(rx).toFloat(); val cy = cos(ry).toFloat(); val sy = sin(ry).toFloat()
        val cz = cos(rz).toFloat(); val sz = sin(rz).toFloat()
        val rX = floatArrayOf(1f, 0f, 0f, 0f, cx, -sx, 0f, sx, cx)
        val rY = floatArrayOf(cy, 0f, sy, 0f, 1f, 0f, -sy, 0f, cy)
        val rZ = floatArrayOf(cz, -sz, 0f, sz, cz, 0f, 0f, 0f, 1f)
        return mul(rY, mul(rX, rZ))
    }
    fun mul(a: FloatArray, b: FloatArray): FloatArray {
        val o = FloatArray(9)
        for (i in 0 until 3) for (j in 0 until 3) o[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j]
        return o
    }
    fun apply(m: FloatArray, v: Vec) = Vec(m[0] * v.x + m[1] * v.y + m[2] * v.z, m[3] * v.x + m[4] * v.y + m[5] * v.z, m[6] * v.x + m[7] * v.y + m[8] * v.z)

    // ---- presets ----
    val presets: List<Pair<String, Pose>> = listOf(
        "stand" to Pose().with("shoulderL", 0f, 0f, 8f).with("shoulderR", 0f, 0f, -8f),
        "walk" to Pose().with("hipL", -25f, 0f, 0f).with("kneeL", 10f, 0f, 0f).with("hipR", 20f, 0f, 0f).with("kneeR", 30f, 0f, 0f)
            .with("shoulderL", 25f, 0f, 6f).with("elbowL", -15f, 0f, 0f).with("shoulderR", -25f, 0f, -6f).with("elbowR", -25f, 0f, 0f),
        "run" to Pose(rootY = 0.95f).with("spine", 15f, 0f, 0f).with("hipL", -65f, 0f, 0f).with("kneeL", 95f, 0f, 0f)
            .with("hipR", 30f, 0f, 0f).with("kneeR", 70f, 0f, 0f).with("shoulderL", 50f, 0f, 8f).with("elbowL", -90f, 0f, 0f)
            .with("shoulderR", -50f, 0f, -8f).with("elbowR", -90f, 0f, 0f),
        "sit" to Pose(rootY = 0.50f).with("hipL", -90f, 0f, 0f).with("kneeL", 90f, 0f, 0f).with("hipR", -90f, 0f, 0f).with("kneeR", 90f, 0f, 0f)
            .with("shoulderL", -20f, 0f, 10f).with("elbowL", -60f, 0f, 0f).with("shoulderR", -20f, 0f, -10f).with("elbowR", -60f, 0f, 0f),
        "cheer" to Pose().with("shoulderL", 0f, 0f, 160f).with("shoulderR", 0f, 0f, -160f).with("head", -10f, 0f, 0f)
            .with("hipL", 0f, 0f, 6f).with("hipR", 0f, 0f, -6f),
        "tpose" to Pose().with("shoulderL", 0f, 0f, 90f).with("shoulderR", 0f, 0f, -90f),
    )

    /** Camera: rotate by yaw about y, then pitch about x (degrees). Returns the rotated point. */
    fun view(p: Vec, yaw: Float, pitch: Float): Vec {
        val m = mul(rotation(floatArrayOf(pitch, 0f, 0f)), rotation(floatArrayOf(0f, yaw, 0f)))
        return apply(m, Vec(p.x, p.y - 0.9f, p.z))
    }
    @Suppress("unused") private val unused = PI
}
