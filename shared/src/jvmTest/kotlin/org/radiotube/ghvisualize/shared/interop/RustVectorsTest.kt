package org.radiotube.ghvisualize.shared.interop

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.boolean
import org.junit.Assume.assumeTrue
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.identity.PublicKey
import org.radiotube.ghvisualize.shared.pairing.Pairing
import org.radiotube.ghvisualize.shared.pairing.PairingOffer
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.protocol.REPOS_VECTOR
import org.radiotube.ghvisualize.shared.s3.BucketSettings
import org.radiotube.ghvisualize.shared.s3.S3Credentials
import org.radiotube.ghvisualize.shared.s3.S3Location
import org.radiotube.ghvisualize.shared.s3.SigV4Authorizer
import org.radiotube.ghvisualize.shared.sealed.KemCert
import org.radiotube.ghvisualize.shared.sealed.ReceivingKey
import org.radiotube.ghvisualize.shared.sealed.ReceivingKeys
import org.radiotube.ghvisualize.shared.sealed.Sealed
import org.radiotube.ghvisualize.shared.wire.B64
import org.radiotube.ghvisualize.shared.wire.hexToBytes
import org.radiotube.ghvisualize.shared.wire.toHex

/**
 * Vectors made by the desktop's own Rust code (the ghvisualize crate and
 * rusty-s3), from fixed seeds: see `tools/xcheck` in the README. The Kotlin
 * code must make the same bytes where the desktop is deterministic, and open
 * what the desktop sealed.
 */
class RustVectorsTest {
    private val v: JsonObject? = javaClass.getResource("/rust-vectors.json")?.readText()?.let {
        Json.parseToJsonElement(it).jsonObject
    }

    private fun need(): JsonObject {
        assumeTrue("rust-vectors.json not generated (run the xcheck tool)", v != null)
        return v!!
    }

    private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content
    private fun JsonObject.o(k: String) = this[k]!!.jsonObject

    private fun instance(side: JsonObject) =
        InstanceKey.fromSeeds(hexToBytes(side.s("ed25519_seed")), hexToBytes(side.s("mldsa65_seed")))

    private fun receivingKeys(side: JsonObject, owner: InstanceKey, t: Long): ReceivingKeys {
        val key = ReceivingKey.create(owner, t, hexToBytes(side.s("kem_seed")))
        // Deterministic signatures: the Kotlin certificate is the Rust one, byte for byte.
        assertEquals(side.s("cert_b64"), B64.standard.encode(key.cert.toBytes()))
        assertEquals(side.s("cert_key_id"), key.cert.keyId().toHex())
        return ReceivingKeys(listOf(key))
    }

    @Test
    fun identities_match() {
        val v = need()
        val msg = v.s("signed_message").encodeToByteArray()
        for (name in listOf("desktop", "phone")) {
            val side = v.o(name)
            val key = instance(side)
            assertEquals(side.s("blob_b64"), B64.standard.encode(key.public.toBlob()), name)
            assertEquals(side.s("fingerprint"), key.public.fingerprint(), name)
            assertEquals(side.s("short_id"), key.public.shortId(), name)
            assertEquals(side.s("line"), key.public.toLine("ghvisualize"), name)
            assertEquals(key.public, PublicKey.parseLine(side.s("line")))
            assertEquals(side.s("signature_b64"), B64.standard.encode(key.sign(msg)), name)
            val cert = KemCert.fromBytes(B64.standard.decode(side.s("cert_b64")))
            cert.verify(key.public, v["t"]!!.jsonPrimitive.long)
        }
    }

    @Test
    fun sealed_messages_from_rust_open() {
        val v = need()
        val t = v["t"]!!.jsonPrimitive.long
        val desktop = instance(v.o("desktop"))
        val phone = instance(v.o("phone"))
        val toPhone = v.o("sealed_to_phone")
        val opened = Sealed.open(receivingKeys(v.o("phone"), phone, t), desktop.public, B64.standard.decode(toPhone.s("b64")))
        assertEquals(toPhone.s("plaintext"), opened.plaintext.decodeToString())
        assertEquals(toPhone["sent_at"]!!.jsonPrimitive.long, opened.sentAt)
        assertEquals(toPhone.s("message_id"), opened.messageId.toHex())
        val toDesktop = v.o("sealed_to_desktop")
        val o2 = Sealed.open(receivingKeys(v.o("desktop"), desktop, t), phone.public, B64.standard.decode(toDesktop.s("b64")))
        assertEquals(toDesktop.s("plaintext"), o2.plaintext.decodeToString())
    }

    @Test
    fun pairing_matches() {
        val v = need()
        val p = v.o("pairing")
        val offer = PairingOffer.fromUri(p.s("uri_in"))
        assertEquals(p.s("uri_out"), offer.toUri())
        assertEquals("phone/secret+x y", offer.phoneCredentials!!.secretKey)
        assertEquals(p.s("key_object"), offer.desktopKeyObject())
        assertEquals(instance(v.o("desktop")).public, PublicKey.parseLine(p.s("key_file")))
        val phone = instance(v.o("phone"))
        assertEquals(p.s("request_object"), offer.requestObject(phone.public))
        // HMAC under the one-time secret, and deterministic signatures: identical bytes.
        assertEquals(p.s("request_b64"), B64.standard.encode(Pairing.requestBytes(offer, phone)))
        assertEquals(phone.public, Pairing.checkRequest(B64.standard.decode(p.s("request_b64")), offer))
    }

    @Test
    fun the_repository_status_is_the_desktops() {
        val v = need()
        assumeTrue("rust-vectors.json predates the repository status", v["repos_message"] != null)
        // ReposTest's vector is exactly what the desktop's repos_message() writes.
        assertEquals(REPOS_VECTOR, v.s("repos_message"))
        assertEquals(2, Envelope.decode(v.s("repos_message").encodeToByteArray()).repos!!.repos.size)
    }

    @Test
    fun presigned_urls_match_rusty_s3() {
        val v = need()
        val p = v.o("presigned")
        val t = p["t"]!!.jsonPrimitive.long
        val auth = SigV4Authorizer(S3Credentials(p.s("access_key"), p.s("secret_key")), p["expires"]!!.jsonPrimitive.long)
        for (u in p["urls"]!!.jsonArray.map { it.jsonObject }) {
            val loc = S3Location.of(BucketSettings(u.s("endpoint"), u.s("region"), u.s("bucket"), u["path_style"]!!.jsonPrimitive.boolean))
            val key = u.s("key")
            val prefix = "ghvisualize/00112233445566778899aabbccddeeff/to-0123456789abcdef0123456789abcdef/"
            assertEquals(u.s("put"), auth.url(loc, "PUT", key, emptyList(), t))
            assertEquals(u.s("get"), auth.url(loc, "GET", key, emptyList(), t))
            assertEquals(u.s("delete"), auth.url(loc, "DELETE", key, emptyList(), t))
            assertEquals(u.s("list"), auth.url(loc, "GET", null, listOf("list-type" to "2", "encoding-type" to "url", "prefix" to prefix), t))
            assertEquals(
                u.s("list_token"),
                auth.url(
                    loc, "GET", null,
                    listOf("list-type" to "2", "encoding-type" to "url", "prefix" to "ghvisualize/x/",
                        "continuation-token" to "1ueGcxLPRx1Tr/XYExHnhbYLgveDs2J/wm36Hy4vbOwM="),
                    t,
                ),
            )
        }
    }

    @Test
    fun the_kotlin_side_opens_its_own_rust_compatible_certificate() {
        val v = need()
        val t = v["t"]!!.jsonPrimitive.long
        val phone = instance(v.o("phone"))
        val keys = receivingKeys(v.o("phone"), phone, t)
        assertContentEquals(B64.standard.decode(v.o("phone").s("cert_b64")), keys.current.toBytes())
    }
}
