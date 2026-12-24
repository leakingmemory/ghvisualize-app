package org.radiotube.ghvisualize.shared.phone

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import org.radiotube.ghvisualize.shared.dropbox.BlobStore
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.pairing.PairingException
import org.radiotube.ghvisualize.shared.pairing.PairingOffer
import org.radiotube.ghvisualize.shared.s3.BucketSettings
import org.radiotube.ghvisualize.shared.s3.S3Credentials

/** Where the phone's state is saved. */
interface StateFile {
    /** Null when nothing was saved yet; throws when what is there cannot be read. */
    fun read(): ByteArray?

    fun write(bytes: ByteArray)

    /** Put what is there aside under another name, so that [read] finds nothing; it is not deleted. */
    fun setAside()
}

/**
 * The phone's state while the app runs, for operations on several threads.
 *
 * What takes a connection runs on one desktop ([onDesktop]): one operation at
 * a time for each, and for different ones side by side, so that a bucket out
 * of reach holds up nothing else. Its result goes to the desktop it was
 * started for, whichever is open by then, into the state as it is by then.
 *
 * Every change is saved before it is seen; [onChange] gets each new state, in
 * order. The constructor throws if the saved state cannot be read, and then
 * changes nothing: see [StateFile.setAside] for starting afresh.
 */
class Phone(
    private val file: StateFile,
    storeFor: (BucketSettings, S3Credentials) -> BlobStore,
    clock: () -> Long,
    private val onChange: (PhoneState) -> Unit = {},
) {
    /** Guards [state] and the file; never held while waiting for the network. */
    private val lock = ReentrantLock()

    /** One for each desktop by id, held during an operation on it. */
    private val operations = ConcurrentHashMap<String, ReentrantLock>()

    @Volatile
    var state: PhoneState
        private set

    private val client: PhoneClient

    init {
        val saved = file.read()?.let { PhoneState.decode(it) }
        val start = saved ?: PhoneState()
        state = if (start.identity != null) start else start.copy(identity = StoredIdentity.of(InstanceKey.generate()))
        client = PhoneClient(state.identity!!.key(), storeFor, clock, persist = { d -> update { it.replacing(d) } })
        if (state != saved) file.write(state.encode())
    }

    /** The phone's fingerprint, the same for all desktops. */
    val fingerprint: String = client.fingerprint

    /** Change what needs no connection. */
    fun update(change: (PhoneState) -> PhoneState) {
        lock.withLock {
            val next = change(state)
            if (next != state) {
                file.write(next.encode())
                state = next
                onChange(next)
            }
        }
    }

    private fun <T> alone(id: String, block: () -> T): T = operations.getOrPut(id) { ReentrantLock() }.withLock(block)

    /** Run [block] on the desktop [id] as it is now, and keep the desktop it returns. */
    fun <T> onDesktop(id: String, block: PhoneClient.(Desktop) -> Pair<Desktop, T>): T = alone(id) {
        val desktop = state.desktop(id) ?: throw PairingException("This phone is not paired with that desktop any more.")
        val (next, result) = client.block(desktop)
        check(next.id == id) { "a result for another desktop" }
        update { it.replacing(next) }
        result
    }

    /** Pair with the desktop that shows [offer], again if it is known already, and open it. */
    fun pair(offer: PairingOffer, credentials: S3Credentials? = null) {
        val id = offer.fingerprintText()
        alone(id) {
            val desktop = client.pair(state.desktop(id), offer, credentials ?: state.savedCredentials(offer))
            update { it.paired(desktop) }
        }
    }

    /** Forget the desktop [id]; an operation on it that still runs changes nothing any more. */
    fun unpair(id: String) = update { it.unpaired(id) }

    /** See [PhoneClient.testConnection]; without [id], with the settings kept while no desktop is paired. */
    fun testConnection(id: String?): String {
        val desktop = state.desktop(id)
        return client.testConnection(desktop?.access ?: state.access, desktop?.pairing)
    }
}
