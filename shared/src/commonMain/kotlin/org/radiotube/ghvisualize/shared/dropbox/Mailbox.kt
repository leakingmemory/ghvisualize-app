package org.radiotube.ghvisualize.shared.dropbox

import kotlinx.serialization.Serializable
import org.radiotube.ghvisualize.shared.crypto.Crypto
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.identity.PublicKey
import org.radiotube.ghvisualize.shared.sealed.KEEP_FOR
import org.radiotube.ghvisualize.shared.sealed.KemCert
import org.radiotube.ghvisualize.shared.sealed.ReceivingKeys
import org.radiotube.ghvisualize.shared.sealed.Sealed
import org.radiotube.ghvisualize.shared.wire.toHex

/**
 * The storage a mailbox uses: four object operations. Calls block (they
 * may go to the network); run them off the main thread.
 */
interface BlobStore {
    fun put(key: String, data: ByteArray)

    /** Null when there is no such object. */
    fun get(key: String): ByteArray?

    /** The keys starting with [prefix]. */
    fun list(prefix: String): List<String>

    /** Deleting a missing object is not an error. */
    fun delete(key: String)
}

/** A blob store in memory, for tests. */
class MemoryBlobStore : BlobStore {
    val objects = linkedMapOf<String, ByteArray>()

    override fun put(key: String, data: ByteArray) {
        objects[key] = data.copyOf()
    }

    override fun get(key: String): ByteArray? = objects[key]?.copyOf()

    override fun list(prefix: String): List<String> = objects.keys.filter { it.startsWith(prefix) }.sorted()

    override fun delete(key: String) {
        objects.remove(key)
    }
}

/** Allowed clock difference for messages dated in the future. */
const val MAX_SKEW: Long = 600

/**
 * The message ids already accepted from a peer, with when they were sent,
 * so replays are rejected. Kept for [KEEP_FOR] plus a day; older messages
 * are rejected outright, so forgetting their ids is safe.
 */
@Serializable
data class SeenIds(val ids: Map<String, Long> = emptyMap()) {
    /** The ids after accepting a message, or why it is refused. */
    fun accept(id: ByteArray, sentAt: Long, now: Long): Result<SeenIds> {
        if (sentAt > now + MAX_SKEW) return Result.failure(IllegalStateException("dated in the future"))
        if (now - sentAt > KEEP_FOR) return Result.failure(IllegalStateException("too old"))
        val key = id.toHex()
        if (key in ids) return Result.failure(IllegalStateException("already received (replayed)"))
        val horizon = now - (KEEP_FOR + 24 * 3600)
        return Result.success(SeenIds((ids + (key to sentAt)).filterValues { it >= horizon }))
    }
}

/** Where a mailbox keeps its [SeenIds] between calls. */
interface SeenIdsStore {
    fun load(): SeenIds

    fun save(ids: SeenIds)
}

class MemorySeenIdsStore(var ids: SeenIds = SeenIds()) : SeenIdsStore {
    override fun load() = ids

    override fun save(ids: SeenIds) {
        this.ids = ids
    }
}

/** A message taken from the mailbox. */
class Received(val plaintext: ByteArray, val sentAt: Long, val messageId: ByteArray)

/** What one [Mailbox.receive] found. */
class Delivery(
    val messages: List<Received>,
    /** Objects that did not verify or were replays; deleted, with the reason. */
    val rejected: List<String>,
)

class PeerKeyMissingException : Exception("the peer has not published a receiving key yet")

/**
 * One side of a pairing, as the desktop's `dropbox.rs` lays it out under
 * the pairing's prefix:
 *
 *   <prefix>/certs/<id>.cert        each side's current receiving-key certificate
 *   <prefix>/to-<id>/<random>.bin   sealed messages waiting for the instance <id>
 *
 * `<id>` is [PublicKey.shortId]. The store is not trusted: everything read
 * from it is verified; anything that does not verify is deleted and
 * reported, never returned.
 */
class Mailbox(
    private val store: BlobStore,
    prefix: String,
    private val me: InstanceKey,
    private val keys: ReceivingKeys,
    private val peer: PublicKey,
    private val seen: SeenIdsStore,
) {
    val prefix: String = prefix.trim('/')

    fun certKey(who: PublicKey) = "$prefix/certs/${who.shortId()}.cert"

    fun inboxOf(who: PublicKey) = "$prefix/to-${who.shortId()}/"

    /** Publish this side's current receiving-key certificate. */
    fun publishCert() = store.put(certKey(me.public), keys.current.toBytes())

    /** The peer's certificate as published, unverified; null if there is none. */
    fun peerCertBytes(): ByteArray? = store.get(certKey(peer))

    /** The peer's current receiving key, verified against its pinned key. */
    fun peerKey(now: Long): Pair<KemCert, ByteArray> {
        val bytes = peerCertBytes() ?: throw PeerKeyMissingException()
        val cert = KemCert.fromBytes(bytes)
        return cert to cert.verify(peer, now)
    }

    /** Seal [plaintext] for the peer and drop it in its inbox. */
    fun send(plaintext: ByteArray, now: Long) {
        val (cert, key) = peerKey(now)
        val message = Sealed.seal(me, cert, key, plaintext, now)
        store.put("${inboxOf(peer)}${Crypto.randomBytes(16).toHex()}.bin", message)
    }

    /**
     * Take every message waiting for this side: verify, check for replays,
     * delete it from the store, and return the good ones oldest first.
     * [onAccepted] sees each good message before its id is saved and the
     * object deleted, so the caller can keep it safely.
     */
    fun receive(now: Long, onAccepted: (Received) -> Unit = {}): Delivery {
        var ids = seen.load()
        val messages = mutableListOf<Received>()
        val rejected = mutableListOf<String>()
        for (obj in store.list(inboxOf(me.public))) {
            val bytes = store.get(obj) ?: continue // deleted meanwhile
            val opened = try {
                Sealed.open(keys, peer, bytes)
            } catch (e: Exception) {
                rejected += "$obj: ${e.message}"
                null
            }
            if (opened != null) {
                ids.accept(opened.messageId, opened.sentAt, now).fold(
                    onSuccess = {
                        ids = it
                        val received = Received(opened.plaintext, opened.sentAt, opened.messageId)
                        // If the caller cannot keep it, stop before anything is deleted.
                        onAccepted(received)
                        messages += received
                    },
                    onFailure = { rejected += "$obj: ${it.message}" },
                )
            }
            // Save before deleting: a crash then can't let a replay in.
            seen.save(ids)
            store.delete(obj)
        }
        return Delivery(messages.sortedBy { it.sentAt }, rejected)
    }

    /** Move what the peer has not taken from here to the mailbox [to], with the same peer: it is sealed for it wherever it is. */
    fun moveUntaken(to: Mailbox) {
        for (obj in store.list(inboxOf(peer))) {
            val bytes = store.get(obj) ?: continue // taken meanwhile
            to.store.put(to.inboxOf(peer) + obj.substringAfterLast('/'), bytes)
            store.delete(obj)
        }
    }
}
