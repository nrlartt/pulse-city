package com.pulsecity.app.data

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

internal data class JsonResponse(val body: JSONObject, val content: ByteArray, val isStale: Boolean)

internal class HttpStatusException(val status: Int, val retryAfterSeconds: Long?) :
    IOException("HTTP $status")

/** Blocking HTTP. Call on Dispatchers.IO. */
internal fun requestJson(url: String, payload: JSONObject? = null): JsonResponse {
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 7_000
        connection.readTimeout = 10_000
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.setRequestProperty("Accept", "application/json")
        if (payload != null) {
            val bytes = payload.toString().toByteArray(Charsets.UTF_8)
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
        }
        val status = connection.responseCode
        if (status !in 200..299) {
            connection.errorStream?.close()
            throw HttpStatusException(
                status,
                connection.getHeaderField("Retry-After")?.toLongOrNull()?.coerceIn(1, 900),
            )
        }
        val bytes = connection.inputStream.use { stream ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8_192)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                if (output.size() + count > 4_194_304) throw IOException("JSON response is too large")
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
        return JsonResponse(
            body = JSONObject(bytes.toString(Charsets.UTF_8)),
            content = bytes,
            isStale = connection.getHeaderField("X-Pulse-Cache").equals("stale", ignoreCase = true),
        )
    } finally {
        connection.disconnect()
    }
}
