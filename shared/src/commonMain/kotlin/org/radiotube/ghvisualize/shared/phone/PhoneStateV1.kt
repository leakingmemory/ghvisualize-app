package org.radiotube.ghvisualize.shared.phone

import kotlinx.serialization.Serializable
import org.radiotube.ghvisualize.shared.dropbox.SeenIds
import org.radiotube.ghvisualize.shared.s3.BucketSettings

/** The state as apps for a single desktop saved it: that desktop's data beside the phone's identity. */
@Serializable
internal class PhoneStateV1(
    val identity: StoredIdentity? = null,
    val receivingKeys: List<StoredReceivingKey> = emptyList(),
    val publishedKeyId: String? = null,
    val bucket: BucketSettings = BucketSettings(),
    val credentials: StoredCredentials? = null,
    val pairing: PairingState? = null,
    val seen: SeenIds = SeenIds(),
    val items: List<InboxItem> = emptyList(),
    val draftOps: List<DraftOp> = emptyList(),
    val draftsOfferSeen: Long? = null,
) {
    fun upgrade(): PhoneState {
        val access = BucketAccess(bucket, credentials)
        // Unpaired: the receiving keys are not needed, since the folder with
        // what could be sealed to them was forgotten, and a new pairing
        // publishes a new one.
        val pairing = pairing ?: return PhoneState(identity = identity, access = access)
        val desktop = Desktop(
            pairing, access,
            receivingKeys = receivingKeys, publishedKeyId = publishedKeyId,
            seen = seen, items = items, draftOps = draftOps, draftsOfferSeen = draftsOfferSeen,
        )
        return PhoneState(identity = identity, desktops = listOf(desktop), open = desktop.id)
    }
}
