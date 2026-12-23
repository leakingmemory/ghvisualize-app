package org.radiotube.ghvisualize.shared.pairing

import org.radiotube.ghvisualize.shared.crypto.Crypto
import org.radiotube.ghvisualize.shared.dropbox.BlobStore
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.identity.PublicKey
import org.radiotube.ghvisualize.shared.s3.BucketSettings
import org.radiotube.ghvisualize.shared.s3.S3Credentials
import org.radiotube.ghvisualize.shared.s3.formDecode
import org.radiotube.ghvisualize.shared.s3.formEncode
import org.radiotube.ghvisualize.shared.wire.B64
import org.radiotube.ghvisualize.shared.wire.FormatException
import org.radiotube.ghvisualize.shared.wire.WireReader
import org.radiotube.ghvisualize.shared.wire.WireWriter
import org.radiotube.ghvisualize.shared.wire.constantTimeEquals
import org.radiotube.ghvisualize.shared.wire.toHex

private const val URI_SCHEME = "ghvisualize-pair:1"
private const val REQUEST_LABEL = "ghvisualize-pair-request-v1"

/** Something wrong with a pairing code or step; the text says what. */
class PairingException(message: String) : Exception(message)

/**
 * What the desktop's pairing QR code carries (`pairing.rs`):
 * `ghvisualize-pair:1?e=…&r=…&b=…&ps=0&p=…&fp=…&s=…[&ak=…&sk=…]` with the
 * bucket's endpoint, region, name and URL style, the pairing's folder
 * (prefix), the desktop's fingerprint, a one-time 32-byte secret and,
 * optionally, bucket keys for the phone.
 */
class PairingOffer(
    val endpoint: String,
    val region: String,
    val bucket: String,
    val pathStyle: Boolean,
    val prefix: String,
    fingerprint: ByteArray,
    secret: ByteArray,
    val phoneAccessKey: String? = null,
    phoneSecretKey: String? = null,
) {
    /** SHA-256 of the desktop's public key blob. */
    val fingerprint: ByteArray = fingerprint.copyOf()
    private val secret: ByteArray = secret.copyOf()
    private val phoneSecretKey: String? = phoneSecretKey

    init {
        if (fingerprint.size != 32) throw PairingException("fp is not 32 bytes")
        if (secret.size != 32) throw PairingException("s is not 32 bytes")
    }

    val bucketSettings: BucketSettings get() = BucketSettings(endpoint, region, bucket, pathStyle)

    /** The bucket keys the code carries for the phone, if any. */
    val phoneCredentials: S3Credentials?
        get() = if (phoneAccessKey != null && phoneSecretKey != null) S3Credentials(phoneAccessKey, phoneSecretKey) else null

    /** `SHA256:…`, to show next to the desktop's own display. */
    fun fingerprintText(): String = "SHA256:" + B64.standardNoPad.encode(fingerprint)

    fun toUri(): String {
        val q = mutableListOf(
            "e" to endpoint, "r" to region, "b" to bucket, "ps" to if (pathStyle) "1" else "0", "p" to prefix,
            "fp" to B64.urlNoPad.encode(fingerprint), "s" to B64.urlNoPad.encode(secret),
        )
        if (phoneAccessKey != null && phoneSecretKey != null) {
            q += "ak" to phoneAccessKey
            q += "sk" to phoneSecretKey
        }
        return "$URI_SCHEME?" + q.joinToString("&") { (k, v) -> "${formEncode(k)}=${formEncode(v)}" }
    }

    /** Where the desktop published its full public key. */
    fun desktopKeyObject(): String = "$prefix/keys/${fingerprint.copyOfRange(0, 16).toHex()}.pub"

    fun requestObject(phone: PublicKey): String = "$prefix/pairing/${phone.shortId()}.req"

    internal fun mac(body: ByteArray): ByteArray = Crypto.hmacSha256(secret, body)

    /** Never shows the secret or the phone's secret key. */
    override fun toString() = "PairingOffer(bucket=$bucket, prefix=$prefix, desktop=${fingerprintText()})"

    override fun equals(other: Any?): Boolean = other is PairingOffer && other.toUri() == toUri()

    override fun hashCode(): Int = prefix.hashCode()

    companion object {
        fun fromUri(uri: String): PairingOffer {
            val trimmed = uri.trim()
            if (!trimmed.startsWith("$URI_SCHEME?")) throw PairingException("not a ghvisualize pairing code")
            val query = trimmed.substring(URI_SCHEME.length + 1)
            val get = HashMap<String, String>()
            for (part in query.split('&')) {
                if (part.isEmpty()) continue
                val eq = part.indexOf('=')
                val (k, v) = if (eq < 0) part to "" else part.substring(0, eq) to part.substring(eq + 1)
                get[formDecode(k)] = formDecode(v)
            }
            fun field(k: String) = get[k] ?: throw PairingException("no $k in the code")
            fun bytes32(k: String): ByteArray {
                val b = try {
                    B64.urlNoPad.decode(field(k))
                } catch (_: IllegalArgumentException) {
                    throw PairingException("$k is not base64")
                }
                if (b.size != 32) throw PairingException("$k is not 32 bytes")
                return b
            }
            return PairingOffer(
                endpoint = field("e"),
                region = field("r"),
                bucket = field("b"),
                pathStyle = field("ps") == "1",
                prefix = field("p"),
                fingerprint = bytes32("fp"),
                secret = bytes32("s"),
                phoneAccessKey = get["ak"],
                phoneSecretKey = get["sk"],
            )
        }
    }
}

/** The phone's side of pairing, and the desktop's checks (for tests and symmetry). */
object Pairing {
    private fun requestBody(phone: PublicKey, desktopFp: ByteArray): ByteArray =
        WireWriter().string(REQUEST_LABEL).string(phone.toBlob()).string(desktopFp).toByteArray()

    /** Phone: fetch the desktop's key and check it against the code (this pins it). */
    fun fetchDesktopKey(store: BlobStore, offer: PairingOffer): PublicKey {
        val bytes = store.get(offer.desktopKeyObject())
            ?: throw PairingException("the desktop's key is not in the bucket")
        val key = PublicKey.parseLine(bytes.decodeToString())
        if (!constantTimeEquals(key.fingerprintBytes(), offer.fingerprint)) {
            throw PairingException("the key in the bucket does not match the pairing code")
        }
        return key
    }

    /**
     * The pairing request: the phone's public key and the desktop's
     * fingerprint, authenticated with the code's secret and signed by the phone.
     */
    fun requestBytes(offer: PairingOffer, phone: InstanceKey): ByteArray {
        val body = requestBody(phone.public, offer.fingerprint)
        return WireWriter().raw(body).string(offer.mac(body)).string(phone.sign(body)).toByteArray()
    }

    /** Phone: drop a pairing request for the desktop. */
    fun makeRequest(store: BlobStore, offer: PairingOffer, phone: InstanceKey) =
        store.put(offer.requestObject(phone.public), requestBytes(offer, phone))

    /** Desktop's check of a request (mirrors `check_request`): the phone's key. */
    fun checkRequest(bytes: ByteArray, offer: PairingOffer): PublicKey {
        val r = WireReader(bytes)
        if (!r.string().contentEquals(REQUEST_LABEL.encodeToByteArray())) throw FormatException("not a pairing request")
        val phone = PublicKey.fromBlob(r.string())
        if (!r.string().contentEquals(offer.fingerprint)) throw PairingException("for another desktop")
        val bodyLength = r.position
        val tag = r.string()
        val signature = r.string()
        r.requireEnd("the request")
        val body = bytes.copyOfRange(0, bodyLength)
        if (!constantTimeEquals(offer.mac(body), tag)) throw PairingException("not made with this pairing code")
        if (!phone.verify(body, signature)) throw PairingException("the phone's signature does not verify")
        return phone
    }
}
