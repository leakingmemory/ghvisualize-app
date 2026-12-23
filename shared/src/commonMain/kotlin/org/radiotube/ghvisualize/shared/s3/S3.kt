package org.radiotube.ghvisualize.shared.s3

import kotlinx.serialization.Serializable
import org.radiotube.ghvisualize.shared.dropbox.BlobStore

/** A setting that cannot work; the message says which and why. */
class S3ConfigException(message: String) : Exception(message)

/** A failed S3 request: what was being done, the status and S3's error code. */
class S3Exception(message: String, val status: Int, val code: String) : Exception(message)

/** An access key pair. [toString] never shows the secret. */
data class S3Credentials(val accessKey: String, val secretKey: String, val sessionToken: String? = null) {
    override fun toString() = "S3Credentials(accessKey=$accessKey, secretKey=…)"
}

/**
 * Where the bucket is, as in the desktop's `S3Config` minus the keys:
 * the endpoint (`https://s3.eu-north-1.amazonaws.com`, or an R2/B2/MinIO
 * one), the region, the bucket, and whether to use path-style URLs.
 */
@Serializable
data class BucketSettings(
    val endpoint: String = "",
    val region: String = "us-east-1",
    val bucket: String = "",
    val pathStyle: Boolean = false,
)

/**
 * The bucket's name from what a user may paste: the name itself, an ARN
 * (`arn:aws:s3:::name`) or an `s3://name` URL. Checked against S3's naming
 * rules, like the desktop's `bucket_name`.
 */
fun bucketName(input: String): String {
    var s = input.trim()
    s = s.removePrefix("arn:aws:s3:::")
    s = s.removePrefix("s3://")
    s = s.trimEnd('/')
    val valid = s.length in 3..63 &&
        s.all { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-' } &&
        s.first().let { it in 'a'..'z' || it in '0'..'9' } &&
        s.last().let { it in 'a'..'z' || it in '0'..'9' }
    if (!valid) {
        throw S3ConfigException(
            "\"$input\" is not a bucket name: use the bucket's name (3 to 63 lowercase letters, " +
                "digits, dots and hyphens), not a path, ARN of another kind or URL",
        )
    }
    return s
}

/** A checked endpoint: scheme, lowercase host, and a port only when not the default. */
class Endpoint(val scheme: String, val host: String, val port: Int?) {
    val authority: String get() = if (port == null) host else "$host:$port"

    companion object {
        fun parse(input: String): Endpoint {
            val s = input.trim()
            val bad = { S3ConfigException("the endpoint \"$input\" is not a URL (e.g. https://s3.eu-north-1.amazonaws.com)") }
            val schemeEnd = s.indexOf("://")
            if (schemeEnd <= 0) throw bad()
            val scheme = s.substring(0, schemeEnd).lowercase()
            if (scheme != "https" && scheme != "http") throw bad()
            val rest = s.substring(schemeEnd + 3)
            val authEnd = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
            val authority = rest.substring(0, authEnd)
            val tail = rest.substring(authEnd)
            if (tail != "" && tail != "/") {
                throw S3ConfigException(
                    "the endpoint \"$input\" should be just the service address, without a path " +
                        "(the bucket goes in its own field)",
                )
            }
            if (authority.isEmpty() || '@' in authority) throw bad()
            val (host, port) = if (authority.startsWith("[")) {
                val close = authority.indexOf(']')
                if (close < 0) throw bad()
                val h = authority.substring(0, close + 1)
                val p = authority.substring(close + 1).removePrefix(":")
                h to p.ifEmpty { null }
            } else {
                val colon = authority.lastIndexOf(':')
                if (colon < 0) authority to null else authority.substring(0, colon) to authority.substring(colon + 1)
            }
            if (host.isEmpty()) throw bad()
            val portNum = port?.let { it.toIntOrNull()?.takeIf { n -> n in 1..65535 } ?: throw bad() }
            val default = if (scheme == "https") 443 else 80
            val e = Endpoint(scheme, host.lowercase(), portNum?.takeIf { it != default })
            if (scheme != "https" && e.host !in setOf("localhost", "127.0.0.1", "[::1]")) {
                throw S3ConfigException("the endpoint must use https (plain http only for localhost)")
            }
            return e
        }
    }
}

/** A bucket's base URL, like rusty-s3's `Bucket`. */
class S3Location(val endpoint: Endpoint, val bucket: String, val region: String, val pathStyle: Boolean) {
    val hostHeader: String
    val baseUrl: String
    private val basePath: String

    init {
        if (pathStyle) {
            hostHeader = endpoint.authority
            basePath = "/" + SigV4.uriEncode(bucket) + "/"
        } else {
            hostHeader = "$bucket.${endpoint.authority}"
            basePath = "/"
        }
        baseUrl = "${endpoint.scheme}://$hostHeader"
    }

    /** The encoded path of an object (or of the bucket, for a null key). */
    fun path(key: String?): String = basePath + (key?.let { SigV4.uriEncode(it, keepSlash = true) } ?: "")

    companion object {
        fun of(settings: BucketSettings): S3Location {
            if (settings.region.isBlank()) throw S3ConfigException("the region is empty (e.g. eu-north-1)")
            return S3Location(Endpoint.parse(settings.endpoint), bucketName(settings.bucket), settings.region.trim(), settings.pathStyle)
        }
    }
}

/**
 * Makes the URLs the store calls. [SigV4Authorizer] presigns them with the
 * phone's own keys; another implementation could get presigned URLs from
 * elsewhere (e.g. from the desktop) without the phone holding keys.
 */
interface S3Authorizer {
    /** A URL for [method] on [key] (null: the bucket itself) with [query]. */
    fun url(location: S3Location, method: String, key: String?, query: List<Pair<String, String>>, now: Long): String
}

/** Presigns with an access key pair, valid for [expiresSeconds] (the desktop uses 120). */
class SigV4Authorizer(private val credentials: S3Credentials, private val expiresSeconds: Long = 120) : S3Authorizer {
    override fun url(location: S3Location, method: String, key: String?, query: List<Pair<String, String>>, now: Long): String =
        SigV4.presign(
            credentials, method, location.baseUrl, location.hostHeader, location.path(key),
            query, now, expiresSeconds, location.region,
        )

    override fun toString() = "SigV4Authorizer($credentials)"
}

class HttpResponse(val status: Int, val headers: Map<String, String>, val body: ByteArray) {
    /** A header, by case-insensitive name. */
    fun header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
}

/** A blocking HTTP client; it must not follow redirects. */
interface HttpTransport {
    fun execute(method: String, url: String, body: ByteArray?, maxResponseBytes: Int): HttpResponse
}

/**
 * An S3-compatible bucket as a [BlobStore], through presigned requests,
 * like the desktop's `S3Store`.
 */
class S3Store(
    private val location: S3Location,
    private val authorizer: S3Authorizer,
    private val http: HttpTransport,
    private val clock: () -> Long,
) : BlobStore {
    private fun call(method: String, key: String?, query: List<Pair<String, String>> = emptyList(), body: ByteArray? = null, max: Int = 1 shl 20) =
        http.execute(method, authorizer.url(location, method, key, query, clock()), body, max)

    override fun put(key: String, data: ByteArray) {
        val r = call("PUT", key, body = data)
        if (r.status !in 200..299) throw failure("uploading to the bucket", r)
    }

    override fun get(key: String): ByteArray? {
        // Messages are small; refuse anything absurd.
        val r = call("GET", key, max = 16 shl 20)
        if (r.status == 404) return null
        if (r.status !in 200..299) throw failure("downloading from the bucket", r)
        return r.body
    }

    override fun list(prefix: String): List<String> {
        val out = mutableListOf<String>()
        var token: String? = null
        while (true) {
            val query = buildList {
                add("list-type" to "2")
                add("encoding-type" to "url")
                add("prefix" to prefix)
                token?.let { add("continuation-token" to it) }
            }
            val r = call("GET", null, query, max = 8 shl 20)
            if (r.status !in 200..299) throw failure("listing the bucket", r)
            val page = ListResult.parse(r.body.decodeToString())
            out += page.keys
            token = page.nextToken ?: break
        }
        return out
    }

    override fun delete(key: String) {
        val r = call("DELETE", key)
        if (r.status !in 200..299 && r.status != 404) throw failure("deleting from the bucket", r)
    }

    private fun failure(what: String, r: HttpResponse) =
        s3Error(what, r.status, r.body.decodeToString(), r.header("x-amz-bucket-region"))

    /**
     * Writes, lists, reads and deletes a test object under [prefix]; the
     * answer is a sentence for the user. Throws on errors.
     */
    fun testConnection(prefix: String, random: String): String {
        val key = "${prefix.trimEnd('/')}/connection-test-$random"
        put(key, "ok".encodeToByteArray())
        val listed = key in list("${prefix.trimEnd('/')}/connection-test-")
        val read = get(key)?.decodeToString() == "ok"
        delete(key)
        return if (listed && read) {
            "The bucket works: write, list, read and delete succeeded."
        } else {
            "The bucket answered, but the test object did not come back."
        }
    }
}

/**
 * An error from a failed S3 response: its status and error code (S3 errors
 * are XML with a <Code>), and, when S3 says the bucket lives in another
 * region, which settings to use. Never includes the URL (it is signed).
 */
fun s3Error(what: String, status: Int, body: String, region: String?): S3Exception {
    val code = body.substringAfter("<Code>", "").substringBefore("</Code>", "")
    val wrongRegion = status in setOf(301, 307, 400) || code == "PermanentRedirect" || code == "AuthorizationHeaderMalformed"
    val message = if (region != null && wrongRegion) {
        "$what: HTTP $status $code: the bucket is in region $region; set Region to $region " +
            "and Endpoint to https://s3.$region.amazonaws.com"
    } else {
        "$what: HTTP $status $code"
    }
    return S3Exception(message, status, code)
}

/** One page of a ListObjectsV2 answer. */
class ListResult(val keys: List<String>, val nextToken: String?) {
    companion object {
        fun parse(xml: String): ListResult {
            val urlEncoded = tag(xml, "EncodingType") == "url"
            val keys = Regex("<Contents>(.*?)</Contents>", RegexOption.DOT_MATCHES_ALL).findAll(xml).mapNotNull { m ->
                tag(m.groupValues[1], "Key")?.let { if (urlEncoded) formDecode(it) else it }
            }.toList()
            val truncated = tag(xml, "IsTruncated")
            val token = tag(xml, "NextContinuationToken")?.takeIf { it.isNotEmpty() }
            val next = when {
                truncated == "false" -> null
                token != null -> token
                truncated == "true" -> throw S3Exception("listing the bucket: a truncated listing without a continuation token", 200, "")
                else -> null
            }
            return ListResult(keys, next)
        }

        private fun tag(xml: String, name: String): String? {
            val start = xml.indexOf("<$name>")
            if (start < 0) return null
            val end = xml.indexOf("</$name>", start)
            if (end < 0) return null
            return xmlUnescape(xml.substring(start + name.length + 2, end))
        }
    }
}

internal fun xmlUnescape(s: String): String {
    if ('&' !in s) return s
    return Regex("&(#x[0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos);").replace(s) { m ->
        val e = m.groupValues[1]
        when {
            e == "amp" -> "&"
            e == "lt" -> "<"
            e == "gt" -> ">"
            e == "quot" -> "\""
            e == "apos" -> "'"
            e.startsWith("#x") -> codePointString(e.substring(2).toInt(16))
            else -> codePointString(e.substring(1).toInt())
        }
    }
}

private fun codePointString(cp: Int): String =
    if (cp < 0x10000) cp.toChar().toString()
    else {
        val v = cp - 0x10000
        charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3ff)).toChar()).concatToString()
    }

/**
 * `application/x-www-form-urlencoded` decoding: `+` is a space, `%XX` a
 * byte of UTF-8. Malformed escapes are kept as they are.
 */
fun formDecode(s: String): String {
    val bytes = ArrayList<Byte>(s.length)
    var i = 0
    while (i < s.length) {
        val c = s[i]
        when {
            c == '+' -> { bytes += ' '.code.toByte(); i++ }
            c == '%' && i + 2 < s.length && s[i + 1].isHexDigitChar() && s[i + 2].isHexDigitChar() -> {
                bytes += s.substring(i + 1, i + 3).toInt(16).toByte()
                i += 3
            }
            else -> {
                for (b in c.toString().encodeToByteArray()) bytes += b
                i++
            }
        }
    }
    return bytes.toByteArray().decodeToString()
}

/** Form encoding as Rust's `form_urlencoded::Serializer`: `*-._` and alphanumerics kept, space as `+`. */
fun formEncode(s: String): String {
    val out = StringBuilder()
    for (b in s.encodeToByteArray()) {
        val c = b.toInt() and 0xff
        val ch = c.toChar()
        when {
            ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '*' || ch == '-' || ch == '.' || ch == '_' -> out.append(ch)
            ch == ' ' -> out.append('+')
            else -> out.append('%').append("0123456789ABCDEF"[c ushr 4]).append("0123456789ABCDEF"[c and 0xf])
        }
    }
    return out.toString()
}

private fun Char.isHexDigitChar() = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
