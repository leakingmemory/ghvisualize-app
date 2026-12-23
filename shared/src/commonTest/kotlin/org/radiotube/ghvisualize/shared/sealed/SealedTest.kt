package org.radiotube.ghvisualize.shared.sealed

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.radiotube.ghvisualize.shared.identity.InstanceKey

const val T: Long = 1_800_000_000

class SealedTest {
    class Peer(now: Long = T) {
        val instance = InstanceKey.generate()
        val keys = ReceivingKeys.rotate(emptyList(), instance, now).first
    }

    @Test
    fun a_message_round_trips_and_binds_everything() {
        val desktop = Peer()
        val phone = Peer()
        val cert = KemCert.fromBytes(phone.keys.current.toBytes())
        val ek = cert.verify(phone.instance.public, T)
        val msg = Sealed.seal(desktop.instance, cert, ek, "hello phone".encodeToByteArray(), T)

        val opened = Sealed.open(phone.keys, desktop.instance.public, msg)
        assertEquals("hello phone", opened.plaintext.decodeToString())
        assertEquals(T, opened.sentAt)
        assertEquals(16, opened.messageId.size)

        // Every byte matters: flipping any one makes it fail.
        for (i in msg.indices step 97) {
            val bad = msg.copyOf()
            bad[i] = (bad[i].toInt() xor 0x20).toByte()
            assertFailsWith<Exception>("byte $i") { Sealed.open(phone.keys, desktop.instance.public, bad) }
        }
        // Not from the claimed sender; not for another recipient.
        assertFailsWith<SealedException> { Sealed.open(phone.keys, phone.instance.public, msg) }
        assertFailsWith<SealedException> { Sealed.open(desktop.keys, desktop.instance.public, msg) }
        // Two seals of the same text differ (fresh KEM randomness and id).
        val again = Sealed.seal(desktop.instance, cert, ek, "hello phone".encodeToByteArray(), T)
        assertFalse(again.contentEquals(msg))
    }

    @Test
    fun deterministic_inputs_give_the_same_message() {
        val desktop = Peer()
        val phone = Peer()
        val cert = phone.keys.current
        val ek = cert.verify(phone.instance.public, T)
        val id = ByteArray(16) { 7 }
        val r = ByteArray(64) { 9 }
        val a = Sealed.seal(desktop.instance, cert, ek, "x".encodeToByteArray(), T, id, r)
        val b = Sealed.seal(desktop.instance, cert, ek, "x".encodeToByteArray(), T, id, r)
        assertTrue(a.contentEquals(b))
    }

    @Test
    fun certificates_are_checked() {
        val phone = Peer()
        val other = Peer()
        val cert = phone.keys.current
        assertEquals(T + VALID_FOR, cert.expires)
        cert.verify(phone.instance.public, T)
        assertFailsWith<SealedException> { cert.verify(other.instance.public, T) } // wrong owner
        assertFailsWith<SealedException> { cert.verify(phone.instance.public, cert.expires) } // expired
        assertFailsWith<SealedException> { cert.verify(phone.instance.public, T - 601) } // from the future
        val forged = KemCert(cert.public, cert.created, cert.expires + 3600, cert.signature)
        assertFailsWith<SealedException> { forged.verify(phone.instance.public, T) }
        assertEquals(cert, KemCert.fromBytes(cert.toBytes()))
    }

    @Test
    fun receiving_keys_rotate_and_old_ones_still_open() {
        val desktop = Peer()
        val phone = Peer()
        val first = phone.keys.current
        val early = Sealed.seal(
            desktop.instance, first, first.verify(phone.instance.public, T), "sent before rotation".encodeToByteArray(), T,
        )

        // Before rotation is due: the same key.
        val (same, created) = ReceivingKeys.rotate(phone.keys.keys, phone.instance, T + 3600)
        assertFalse(created)
        assertEquals(first, same.current)

        // After ROTATE_AFTER a new key is current; the old one still opens.
        val (rotated, made) = ReceivingKeys.rotate(phone.keys.keys, phone.instance, T + ROTATE_AFTER)
        assertTrue(made)
        assertNotEquals(first, rotated.current)
        assertEquals(2, rotated.keys.size)
        assertEquals("sent before rotation", Sealed.open(rotated, desktop.instance.public, early).plaintext.decodeToString())

        // Past KEEP_FOR the old key is dropped, and its messages no longer open.
        val (pruned, _) = ReceivingKeys.rotate(rotated.keys, phone.instance, T + KEEP_FOR + 1)
        assertTrue(pruned.keys.none { it.cert == first })
        val e = assertFailsWith<SealedException> { Sealed.open(pruned, desktop.instance.public, early) }
        assertTrue(e.message!!.contains("no longer has"))
    }

    @Test
    fun a_key_of_another_instance_is_noticed() {
        val a = Peer()
        val b = Peer()
        assertTrue(a.keys.keys[0].belongsTo(a.instance.public))
        assertFalse(b.keys.keys[0].belongsTo(a.instance.public))
        // A seed that does not make the certified key.
        val swapped = ReceivingKey(b.keys.keys[0].seed(), a.keys.current)
        assertFalse(swapped.belongsTo(a.instance.public))
    }
}
