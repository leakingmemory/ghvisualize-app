package org.radiotube.ghvisualize.shared.phone

import kotlinx.serialization.Serializable
import org.radiotube.ghvisualize.shared.protocol.ConvKind
import org.radiotube.ghvisualize.shared.protocol.DoneRequest
import org.radiotube.ghvisualize.shared.protocol.Draft
import org.radiotube.ghvisualize.shared.protocol.DraftList
import org.radiotube.ghvisualize.shared.protocol.Envelope

/*
 * Drafts on the phone: the desktop's list, and what the user did here that
 * the desktop has not carried out. The phone never changes its copy of the
 * list itself, so nothing looks done before the desktop did it.
 */

/** Something the user did with a draft here, kept until the desktop did it. */
@Serializable
data class DraftOp(
    /** Its id for the desktop, which carries out one request once however often it gets it. */
    val request: String,
    /** The message: an [Envelope] as JSON. */
    val payload: String,
    val madeAt: Long,
    /** When it was put in the bucket; null while it could not be. */
    val sentAt: Long? = null,
    /** Why the desktop did not do it; null while it has not answered. */
    val refused: String? = null,
) {
    fun envelope(): Envelope = Envelope.decode(payload.encodeToByteArray())

    /** Neither done nor refused yet. */
    val waiting: Boolean get() = refused == null

    companion object {
        fun of(envelope: Envelope, now: Long) =
            DraftOp(requireNotNull(envelope.request) { "a request id" }, envelope.encode().decodeToString(), now)

        /** [ops] after the desktop reported on some: what it did is over, what it refused stays, with why. */
        fun settle(ops: List<DraftOp>, done: List<DoneRequest>): List<DraftOp> {
            val answers = done.associateBy { it.request }
            return ops.mapNotNull { op ->
                val answer = answers[op.request] ?: return@mapNotNull op
                answer.refused?.let { op.copy(refused = it) }
            }
        }
    }
}

/** A draft as the user sees it here. */
data class DraftEntry(
    /** The desktop's version; null when it has none (yet, or any more). */
    val draft: Draft?,
    /** What the user did with it here last, unless the desktop did it. */
    val op: DraftOp?,
) {
    private val envelope: Envelope? = op?.envelope()

    val key: String get() = draft?.id ?: op!!.request

    /** What was written here and is not on the desktop; null when [op] is something else. */
    val written: Envelope? get() = envelope?.takeIf { it.type == Envelope.DRAFT_SAVE }

    /** Nothing more can be done with it until the desktop answers. */
    val waiting: Boolean get() = op?.waiting == true

    val kind: ConvKind get() = written?.kind ?: draft?.kind ?: ConvKind.Question

    val text: String get() = written?.body ?: draft?.text.orEmpty()

    /** One line for lists; a title the user gave it stays. */
    val title: String
        get() {
            val own = draft?.title?.takeIf { it.isNotBlank() && it != firstLine(draft.text) }
            return own ?: firstLine(text)
        }

    fun matches(key: String) = this.key == key || op?.request == key || envelope?.conversationId == key

    private fun firstLine(s: String) = s.trim().lineSequence().first().take(100)
}

/** The drafts to show. */
class Drafts(
    /**
     * Whether the desktop's version of ghvisualize has drafts for phones;
     * null while nothing came from it that says so.
     */
    val supported: Boolean?,
    /** The desktop's list; null while it has not come. */
    val list: DraftList?,
    /** The desktop's drafts, oldest first, then what only this phone has. */
    val entries: List<DraftEntry>,
) {
    fun find(key: String): DraftEntry? = entries.firstOrNull { it.matches(key) }

    /** How many wait for the desktop. */
    val waiting: Int get() = entries.count { it.waiting }

    /** How many the desktop refused to change as asked. */
    val refused: Int get() = entries.count { it.op?.refused != null }
}

fun PhoneState.drafts(): Drafts {
    val supported = items.firstOrNull { it.key == REPOS_ITEM }?.let { it.envelope().draftsOn != null }
    // A desktop put back to an older version says nothing about drafts any more: the list is outdated.
    val list = if (supported == true) items.firstOrNull { it.key == DRAFTS_ITEM }?.envelope()?.drafts else null
    val byDraft = draftOps.associateBy { it.envelope().conversationId ?: it.request }
    val known = list?.list.orEmpty().map { DraftEntry(it, byDraft[it.id]) }
    val shown = known.mapNotNull { it.op?.request }.toSet()
    return Drafts(supported, list, known + draftOps.filter { it.request !in shown }.map { DraftEntry(null, it) })
}
