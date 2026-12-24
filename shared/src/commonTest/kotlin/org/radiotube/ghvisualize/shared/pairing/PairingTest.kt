package org.radiotube.ghvisualize.shared.pairing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.radiotube.ghvisualize.shared.crypto.Crypto
import org.radiotube.ghvisualize.shared.dropbox.BlobStore
import org.radiotube.ghvisualize.shared.dropbox.MemoryBlobStore
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.wire.toHex

/** A desktop's side of pairing, as `pairing.rs` does it, for tests. */
class TestDesktop(
    val store: BlobStore,
    phoneAk: String? = null,
    phoneSk: String? = null,
    val instance: InstanceKey = InstanceKey.generate(),
    bucket: String = "my-bucket",
) {
    val offer = PairingOffer(
        endpoint = "https://s3.eu-north-1.amazonaws.com",
        region = "eu-north-1",
        bucket = bucket,
        pathStyle = false,
        prefix = "ghvisualize/${Crypto.randomBytes(16).toHex()}",
        fingerprint = instance.public.fingerprintBytes(),
        secret = Crypto.randomBytes(32),
        phoneAccessKey = phoneAk,
        phoneSecretKey = phoneSk,
    )

    fun publishOffer() = store.put("${offer.prefix}/keys/${instance.public.shortId()}.pub", instance.public.toLine("ghvisualize").encodeToByteArray())

    /** `find_requests`: the valid requests; invalid ones are deleted. */
    fun findRequests(): List<Pair<String, org.radiotube.ghvisualize.shared.identity.PublicKey>> =
        store.list("${offer.prefix}/pairing/").mapNotNull { obj ->
            val bytes = store.get(obj) ?: return@mapNotNull null
            try {
                obj to Pairing.checkRequest(bytes, offer)
            } catch (_: Exception) {
                store.delete(obj)
                null
            }
        }
}

class PairingTest {
    @Test
    fun the_code_round_trips_and_hides_secrets() {
        val d = TestDesktop(MemoryBlobStore(), "AKIDPHONE", "phone/secret+x")
        val uri = d.offer.toUri()
        assertTrue(uri.startsWith("ghvisualize-pair:1?e=https%3A%2F%2Fs3.eu-north-1.amazonaws.com&r=eu-north-1&b=my-bucket&ps=0&p=ghvisualize%2F"))
        assertTrue(uri.endsWith("&ak=AKIDPHONE&sk=phone%2Fsecret%2Bx"), uri)
        assertTrue(uri.length < 400)
        val back = PairingOffer.fromUri(uri)
        assertEquals(d.offer, back)
        assertEquals("phone/secret+x", back.phoneCredentials!!.secretKey)
        assertFalse("secret" in back.toString())
        assertFailsWith<PairingException> { PairingOffer.fromUri("https://example.com") }
        assertFailsWith<PairingException> { PairingOffer.fromUri("ghvisualize-pair:1?e=x") }
        assertFailsWith<PairingException> { PairingOffer.fromUri(uri.replace("&s=", "&s=AA")) }
        assertNull(PairingOffer.fromUri(TestDesktop(MemoryBlobStore()).offer.toUri()).phoneCredentials)
    }

    @Test
    fun a_phone_pairs_only_with_the_code() {
        val store = MemoryBlobStore()
        val desktop = TestDesktop(store)
        val phone = InstanceKey.generate()
        val mallory = InstanceKey.generate()
        desktop.publishOffer()

        // The phone scans the code and pins the desktop's key.
        val scanned = PairingOffer.fromUri(desktop.offer.toUri())
        assertEquals(desktop.instance.public, Pairing.fetchDesktopKey(store, scanned))
        Pairing.makeRequest(store, scanned, phone)
        assertEquals("${desktop.offer.prefix}/pairing/${phone.public.shortId()}.req", scanned.requestObject(phone.public))

        // Someone without the code: a guessed secret does not verify.
        val guessed = PairingOffer(
            scanned.endpoint, scanned.region, scanned.bucket, scanned.pathStyle, scanned.prefix,
            scanned.fingerprint, ByteArray(32) { 7 },
        )
        Pairing.makeRequest(store, guessed, mallory)

        val found = desktop.findRequests()
        assertEquals(listOf(phone.public), found.map { it.second })
        assertEquals(1, store.list("${desktop.offer.prefix}/pairing/").size) // the forgery was deleted

        // A key swapped in the bucket is caught by the fingerprint.
        store.put(scanned.desktopKeyObject(), mallory.public.toLine().encodeToByteArray())
        val e = assertFailsWith<PairingException> { Pairing.fetchDesktopKey(store, scanned) }
        assertTrue(e.message!!.contains("does not match"))
        store.delete(scanned.desktopKeyObject())
        assertFailsWith<PairingException> { Pairing.fetchDesktopKey(store, scanned) }
    }

    @Test
    fun requests_are_deterministic_and_bound_to_the_desktop() {
        val desktop = TestDesktop(MemoryBlobStore())
        val phone = InstanceKey.generate()
        val req = Pairing.requestBytes(desktop.offer, phone)
        assertTrue(req.contentEquals(Pairing.requestBytes(desktop.offer, phone)))
        val other = TestDesktop(MemoryBlobStore())
        assertFailsWith<PairingException> { Pairing.checkRequest(req, other.offer) }
    }
}
