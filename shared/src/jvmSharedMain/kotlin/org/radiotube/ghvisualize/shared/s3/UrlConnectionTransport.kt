package org.radiotube.ghvisualize.shared.s3

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

/**
 * [HttpTransport] over `HttpURLConnection` (JVM and Android, no extra
 * dependency). Redirects are not followed: S3 answers a bucket asked in the
 * wrong region with a redirect, which is reported instead.
 */
class UrlConnectionTransport(private val timeoutMillis: Int = 60_000) : HttpTransport {
    override fun execute(method: String, url: String, body: ByteArray?, maxResponseBytes: Int): HttpResponse {
        val c = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.instanceFollowRedirects = false
            c.connectTimeout = timeoutMillis
            c.readTimeout = timeoutMillis
            c.useCaches = false
            if (body != null) {
                c.doOutput = true
                c.setFixedLengthStreamingMode(body.size)
                c.outputStream.use { it.write(body) }
            }
            val status = c.responseCode
            val headers = c.headerFields.filterKeys { it != null }.mapValues { it.value.joinToString(",") }
            val stream = if (status >= 400) c.errorStream else c.inputStream
            val data = stream?.use { readLimited(it, maxResponseBytes) } ?: ByteArray(0)
            return HttpResponse(status, headers, data)
        } finally {
            c.disconnect()
        }
    }

    private fun readLimited(input: InputStream, max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (out.size() + n > max) throw IOException("the response is larger than $max bytes")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
