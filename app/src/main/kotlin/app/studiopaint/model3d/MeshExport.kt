// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.model3d

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.Locale

/** Writes meshes as Wavefront OBJ text or glTF 2.0 JSON (buffer embedded as base64, so it is a single file). */
object MeshExport {
    private fun f(v: Float) = String.format(Locale.US, "%.5f", v)

    fun obj(m: Mesh, name: String = "StudioPaint"): String {
        val sb = StringBuilder()
        sb.append("# StudioPaint\no ").append(name).append('\n')
        for (i in 0 until m.vertexCount) sb.append("v ").append(f(m.positions[i * 3])).append(' ').append(f(m.positions[i * 3 + 1])).append(' ').append(f(m.positions[i * 3 + 2])).append('\n')
        for (i in 0 until m.vertexCount) sb.append("vn ").append(f(m.normals[i * 3])).append(' ').append(f(m.normals[i * 3 + 1])).append(' ').append(f(m.normals[i * 3 + 2])).append('\n')
        var t = 0
        while (t < m.indices.size) {
            val a = m.indices[t] + 1; val b = m.indices[t + 1] + 1; val c = m.indices[t + 2] + 1
            sb.append("f ").append(a).append("//").append(a).append(' ').append(b).append("//").append(b).append(' ').append(c).append("//").append(c).append('\n')
            t += 3
        }
        return sb.toString()
    }

    fun gltf(m: Mesh, name: String = "StudioPaint"): String {
        val vc = m.vertexCount
        val buf = ByteBuffer.allocate(vc * 12 * 2 + m.indices.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (v in m.positions) buf.putFloat(v)
        for (v in m.normals) buf.putFloat(v)
        for (i in m.indices) buf.putInt(i)
        val b64 = Base64.getEncoder().encodeToString(buf.array())
        val min = FloatArray(3) { Float.MAX_VALUE }; val max = FloatArray(3) { -Float.MAX_VALUE }
        for (i in 0 until vc) for (k in 0 until 3) { val v = m.positions[i * 3 + k]; if (v < min[k]) min[k] = v; if (v > max[k]) max[k] = v }
        if (vc == 0) { for (k in 0 until 3) { min[k] = 0f; max[k] = 0f } }
        val posBytes = vc * 12
        return """{"asset":{"version":"2.0","generator":"StudioPaint"},"scene":0,"scenes":[{"nodes":[0]}],""" +
            """"nodes":[{"mesh":0,"name":"$name"}],""" +
            """"materials":[{"name":"clay","pbrMetallicRoughness":{"baseColorFactor":[0.78,0.74,0.68,1.0],"metallicFactor":0.0,"roughnessFactor":0.8},"doubleSided":true}],""" +
            """"meshes":[{"primitives":[{"attributes":{"POSITION":0,"NORMAL":1},"indices":2,"material":0,"mode":4}]}],""" +
            """"accessors":[{"bufferView":0,"componentType":5126,"count":$vc,"type":"VEC3","min":[${f(min[0])},${f(min[1])},${f(min[2])}],"max":[${f(max[0])},${f(max[1])},${f(max[2])}]},""" +
            """{"bufferView":1,"componentType":5126,"count":$vc,"type":"VEC3"},""" +
            """{"bufferView":2,"componentType":5125,"count":${m.indices.size},"type":"SCALAR"}],""" +
            """"bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":$posBytes,"target":34962},""" +
            """{"buffer":0,"byteOffset":$posBytes,"byteLength":$posBytes,"target":34962},""" +
            """{"buffer":0,"byteOffset":${posBytes * 2},"byteLength":${m.indices.size * 4},"target":34963}],""" +
            """"buffers":[{"byteLength":${buf.capacity()},"uri":"data:application/octet-stream;base64,$b64"}]}"""
    }
}
