package com.pulsecity.app.city

import android.content.res.AssetManager
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

internal object GltfMesh {
    private const val MAX_VERTICES = 65_536
    private const val MAX_BYTES = 4 * 1024 * 1024

    fun load(assets: AssetManager, name: String): FloatArray = try {
        val root = assets.open("models/$name.gltf").bufferedReader().use { JSONObject(it.readText()) }
        decode(assets, root)
    } catch (error: Exception) {
        Log.w("PulseCity", "Using built-in geometry for $name", error)
        cube()
    }

    private fun decode(assets: AssetManager, root: JSONObject): FloatArray {
        val buffers = root.getJSONArray("buffers").objects().map { entry ->
            val length = entry.getInt("byteLength")
            require(length in 1..MAX_BYTES)
            val uri = entry.getString("uri")
            val bytes = if (uri.startsWith("data:") && ";base64," in uri) {
                Base64.decode(uri.substringAfter(","), Base64.DEFAULT)
            } else {
                require(uri.matches(Regex("[a-zA-Z0-9_.-]+\\.bin")))
                assets.open("models/$uri").use { stream ->
                    val output = ByteArray(length)
                    var offset = 0
                    while (offset < length) {
                        val read = stream.read(output, offset, length - offset)
                        require(read > 0)
                        offset += read
                    }
                    output
                }
            }
            require(bytes.size >= length)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        }.toList()
        val accessors = root.getJSONArray("accessors")
        val views = root.getJSONArray("bufferViews")
        fun accessor(index: Int): Accessor {
            val spec = accessors.getJSONObject(index)
            val view = views.getJSONObject(spec.getInt("bufferView"))
            val start = view.optInt("byteOffset") + spec.optInt("byteOffset")
            val count = spec.getInt("count")
            require(count in 1..MAX_VERTICES)
            return Accessor(buffers[view.getInt("buffer")], start, count, spec.getInt("componentType"), view.optInt("byteStride"))
        }
        val output = ArrayList<Float>()
        val primitives = root.getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives")
        for (primitive in primitives.objects()) {
            require(primitive.optInt("mode", 4) == 4)
            val attributes = primitive.getJSONObject("attributes")
            val positions = accessor(attributes.getInt("POSITION"))
            val normals = attributes.optInt("NORMAL", -1).takeIf { it >= 0 }?.let(::accessor)
            val indices = primitive.optInt("indices", -1).takeIf { it >= 0 }?.let(::accessor)
            val count = indices?.count ?: positions.count
            require(count % 3 == 0 && output.size / 6 + count <= MAX_VERTICES)
            for (first in 0 until count step 3) {
                val triangle = (first until first + 3).map { indices?.index(it) ?: it }
                val coordinates = triangle.map(positions::vector)
                val faceNormal = normal(coordinates[0], coordinates[1], coordinates[2])
                for ((corner, position) in coordinates.withIndex()) {
                    position.forEach(output::add)
                    (normals?.vector(triangle[corner]) ?: faceNormal).forEach(output::add)
                }
            }
        }
        require(output.isNotEmpty())
        // Assets are normalized independently per axis, so data still controls width, depth, and height.
        for (axis in 0..2) {
            val range = (axis until output.size step 6)
            val minimum = range.minOf { output[it] }
            val maximum = range.maxOf { output[it] }
            require(maximum.isFinite() && minimum.isFinite() && maximum - minimum > .00001f)
            val size = maximum - minimum
            for (index in range) output[index] = (output[index] - minimum) / size - .5f
            // Normals transform by the inverse transpose of the position scaling.
            for (index in axis + 3 until output.size step 6) output[index] = output[index] * size
        }
        return output.toFloatArray()
    }

    private data class Accessor(val buffer: ByteBuffer, val offset: Int, val count: Int, val type: Int, val stride: Int) {
        fun vector(index: Int): FloatArray {
            require(type == 5126 && index in 0 until count)
            val at = offset + index * (if (stride > 0) stride else 12)
            return FloatArray(3) { lane -> buffer.getFloat(at + lane * 4) }
        }

        fun index(index: Int): Int {
            val width = when (type) {
                5121 -> 1
                5123 -> 2
                5125 -> 4
                else -> error("Unsupported glTF index type")
            }
            val at = offset + index * (if (stride > 0) stride else width)
            return when (width) {
                1 -> buffer.get(at).toInt() and 255
                2 -> buffer.getShort(at).toInt() and 65_535
                else -> buffer.getInt(at)
            }
        }
    }

    fun cube(): FloatArray {
        val corners = arrayOf(
            floatArrayOf(-.5f, -.5f, -.5f), floatArrayOf(.5f, -.5f, -.5f),
            floatArrayOf(.5f, .5f, -.5f), floatArrayOf(-.5f, .5f, -.5f),
            floatArrayOf(-.5f, -.5f, .5f), floatArrayOf(.5f, -.5f, .5f),
            floatArrayOf(.5f, .5f, .5f), floatArrayOf(-.5f, .5f, .5f),
        )
        val faces = arrayOf(
            intArrayOf(0, 3, 2, 1), intArrayOf(4, 5, 6, 7), intArrayOf(0, 4, 7, 3),
            intArrayOf(1, 2, 6, 5), intArrayOf(3, 7, 6, 2), intArrayOf(0, 1, 5, 4),
        )
        return faces.flatMap { face ->
            val n = normal(corners[face[0]], corners[face[1]], corners[face[2]])
            intArrayOf(0, 1, 2, 0, 2, 3).flatMap { index -> (corners[face[index]] + n).toList() }
        }.toFloatArray()
    }

    private fun normal(a: FloatArray, b: FloatArray, c: FloatArray): FloatArray {
        val ux = b[0] - a[0]
        val uy = b[1] - a[1]
        val uz = b[2] - a[2]
        val vx = c[0] - a[0]
        val vy = c[1] - a[1]
        val vz = c[2] - a[2]
        val x = uy * vz - uz * vy
        val y = uz * vx - ux * vz
        val z = ux * vy - uy * vx
        val magnitude = sqrt(x * x + y * y + z * z).coerceAtLeast(.000001f)
        return floatArrayOf(x / magnitude, y / magnitude, z / magnitude)
    }

    private fun JSONArray.objects() = (0 until length()).asSequence().map(::getJSONObject)
}
