package org.radiotube.ghvisualize.shared.s3

import org.radiotube.ghvisualize.shared.crypto.Crypto
import org.radiotube.ghvisualize.shared.wire.civil
import org.radiotube.ghvisualize.shared.wire.pad
import org.radiotube.ghvisualize.shared.wire.toHex

/**
 * AWS Signature Version 4 (the general algorithm, header and query
 * forms). The S3 store uses query presigning with `UNSIGNED-PAYLOAD`, as
 * the desktop does through rusty-s3.
 */
object SigV4 {
    const val ALGORITHM = "AWS4-HMAC-SHA256"
    const val UNSIGNED_PAYLOAD = "UNSIGNED-PAYLOAD"
    val EMPTY_PAYLOAD_SHA256: String = Crypto.sha256(ByteArray(0)).toHex()

    /** `20130524T000000Z` */
    fun amzDate(epochSeconds: Long): String {
        val c = civil(epochSeconds)
        return "${c.year.pad(4)}${c.month.pad(2)}${c.day.pad(2)}T${c.hour.pad(2)}${c.minute.pad(2)}${c.second.pad(2)}Z"
    }

    /**
     * RFC 3986 percent-encoding as SigV4 wants it: everything but
     * `A-Z a-z 0-9 - . _ ~` (and `/` when [keepSlash]) as `%XX`, of the UTF-8 bytes.
     */
    fun uriEncode(value: String, keepSlash: Boolean = false): String {
        val out = StringBuilder()
        for (b in value.encodeToByteArray()) {
            val c = (b.toInt() and 0xff)
            val ch = c.toChar()
            val unreserved = ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' ||
                ch == '-' || ch == '.' || ch == '_' || ch == '~'
            if (unreserved || (keepSlash && ch == '/')) {
                out.append(ch)
            } else {
                out.append('%').append("0123456789ABCDEF"[c ushr 4]).append("0123456789ABCDEF"[c and 0xf])
            }
        }
        return out.toString()
    }

    fun signingKey(secretKey: String, yyyymmdd: String, region: String, service: String): ByteArray {
        val kDate = Crypto.hmacSha256(("AWS4$secretKey").encodeToByteArray(), yyyymmdd.encodeToByteArray())
        val kRegion = Crypto.hmacSha256(kDate, region.encodeToByteArray())
        val kService = Crypto.hmacSha256(kRegion, service.encodeToByteArray())
        return Crypto.hmacSha256(kService, "aws4_request".encodeToByteArray())
    }

    /** The canonical query string: encoded names and values, sorted by name then value. */
    fun canonicalQuery(query: List<Pair<String, String>>): String =
        query.map { (k, v) -> uriEncode(k) to uriEncode(v) }
            .sortedWith(compareBy<Pair<String, String>> { it.first }.thenBy { it.second })
            .joinToString("&") { (k, v) -> "$k=$v" }

    /** Lowercase names, trimmed values with inner runs of spaces collapsed, sorted by name. */
    fun canonicalHeaders(headers: List<Pair<String, String>>): List<Pair<String, String>> =
        headers.groupBy({ it.first.lowercase() }, { it.second.trim().replace(Regex(" +"), " ") })
            .map { (k, vs) -> k to vs.joinToString(",") }
            .sortedBy { it.first }

    fun canonicalRequest(
        method: String,
        canonicalPath: String,
        canonicalQuery: String,
        canonicalHeaders: List<Pair<String, String>>,
        payloadHash: String,
    ): String = buildString {
        append(method).append('\n')
        append(canonicalPath).append('\n')
        append(canonicalQuery).append('\n')
        for ((k, v) in canonicalHeaders) append(k).append(':').append(v).append('\n')
        append('\n')
        append(canonicalHeaders.joinToString(";") { it.first }).append('\n')
        append(payloadHash)
    }

    fun stringToSign(amzDate: String, scope: String, canonicalRequest: String): String =
        "$ALGORITHM\n$amzDate\n$scope\n${Crypto.sha256(canonicalRequest.encodeToByteArray()).toHex()}"

    fun scope(epochSeconds: Long, region: String, service: String) =
        "${amzDate(epochSeconds).substring(0, 8)}/$region/$service/aws4_request"

    fun signature(secretKey: String, epochSeconds: Long, region: String, service: String, stringToSign: String): String {
        val key = signingKey(secretKey, amzDate(epochSeconds).substring(0, 8), region, service)
        return Crypto.hmacSha256(key, stringToSign.encodeToByteArray()).toHex()
    }

    /**
     * The `Authorization` header for a request signed in headers. [headers]
     * must include `host` and `x-amz-date`; [canonicalPath] is already encoded.
     */
    fun authorizationHeader(
        credentials: S3Credentials,
        method: String,
        canonicalPath: String,
        query: List<Pair<String, String>>,
        headers: List<Pair<String, String>>,
        payloadHash: String,
        epochSeconds: Long,
        region: String,
        service: String,
    ): String {
        val ch = canonicalHeaders(headers)
        val creq = canonicalRequest(method, canonicalPath, canonicalQuery(query), ch, payloadHash)
        val scope = scope(epochSeconds, region, service)
        val sts = stringToSign(amzDate(epochSeconds), scope, creq)
        val sig = signature(credentials.secretKey, epochSeconds, region, service, sts)
        return "$ALGORITHM Credential=${credentials.accessKey}/$scope, " +
            "SignedHeaders=${ch.joinToString(";") { it.first }}, Signature=$sig"
    }

    /**
     * A presigned URL: the `X-Amz-*` parameters join [query], only `host` is
     * signed, the payload is not. [baseUrl] is `scheme://host[:port]`, and
     * [canonicalPath] the already encoded path.
     */
    fun presign(
        credentials: S3Credentials,
        method: String,
        baseUrl: String,
        hostHeader: String,
        canonicalPath: String,
        query: List<Pair<String, String>>,
        epochSeconds: Long,
        expiresSeconds: Long,
        region: String,
        service: String = "s3",
        payloadHash: String = UNSIGNED_PAYLOAD,
    ): String {
        val scope = scope(epochSeconds, region, service)
        val all = buildList {
            add("X-Amz-Algorithm" to ALGORITHM)
            add("X-Amz-Credential" to "${credentials.accessKey}/$scope")
            add("X-Amz-Date" to amzDate(epochSeconds))
            add("X-Amz-Expires" to expiresSeconds.toString())
            credentials.sessionToken?.takeIf { it.isNotEmpty() }?.let { add("X-Amz-Security-Token" to it) }
            add("X-Amz-SignedHeaders" to "host")
            addAll(query)
        }
        val cq = canonicalQuery(all)
        val creq = canonicalRequest(method, canonicalPath, cq, listOf("host" to hostHeader), payloadHash)
        val sts = stringToSign(amzDate(epochSeconds), scope, creq)
        val sig = signature(credentials.secretKey, epochSeconds, region, service, sts)
        return "$baseUrl$canonicalPath?$cq&X-Amz-Signature=$sig"
    }
}
