package org.radiotube.ghvisualize.shared.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What goes inside a sealed message: UTF-8 JSON, one object with a `type`,
 * as the desktop's `phone_sync.rs` sends and reads it. Desktop to phone:
 *
 * - `{"v":1,"type":"question","question":{…question.rs JSON…}}`: a
 *   question an agent asks, sent again whenever it changes;
 * - `{"v":1,"type":"conversation","conversation":{…conversation.rs JSON…}}`:
 *   a conversation, sent again whenever an agent replies or reports;
 * - `{"v":1,"type":"repos","repos":{…repo_status.rs JSON…}}`: the status of
 *   the repositories the desktop monitors ([RepoSnapshot]), sent again when
 *   it changes; with `"drafts_on":false` when the desktop has drafts for
 *   phones but was not asked for them, `true` when it sends them;
 * - `{"v":1,"type":"drafts","drafts":{…phone_drafts.rs JSON…}}`: the user's
 *   drafts ([DraftList]) and which of this phone's requests are done, sent
 *   again when it changes;
 * - `{"v":1,"type":"text","body":"…"}`: a plain note.
 *
 * Phone to desktop:
 *
 * - `{"v":1,"type":"answer","question_id":"q3","status":"answered","choices":["…"],"text":"…"}`
 *   (status `answered` or `declined`);
 * - `{"v":1,"type":"reply","body":"…","conversation_id":"t3"}`: the user asks further;
 * - `{"v":1,"type":"dismiss","conversation_id":"t3"}`;
 * - `{"v":1,"type":"text","body":"…"}`;
 * - `{"v":1,"type":"drafts-on"}`: asks for the drafts, once the desktop
 *   offered them;
 * - `{"v":1,"type":"draft-save","body":"…","request":"…","kind":"task","repo":"o/app","send":false}`:
 *   a new question or task, kept as a draft or (`send`) sent to the agents;
 * - `{"v":1,"type":"draft-save","body":"…","conversation_id":"t5","request":"…","rev":"…","kind":"task","send":false}`:
 *   changes the draft t5, and sends it if `send`;
 * - `{"v":1,"type":"draft-send","conversation_id":"t5","request":"…","rev":"…"}`;
 * - `{"v":1,"type":"draft-delete","conversation_id":"t5","request":"…","rev":"…"}`.
 *
 * `request` is an id the phone makes up: the desktop carries a request out
 * once, and its next list says so. `rev` is the version of the draft the
 * phone has; the desktop does nothing when it has another one by now.
 *
 * A plaintext that is not such JSON is shown as text.
 */
@Serializable
data class Envelope(
    val v: Int = 1,
    val type: String,
    val body: String? = null,
    val question: Question? = null,
    val conversation: Conversation? = null,
    val repos: RepoSnapshot? = null,
    /** With [repos]: whether the desktop sends this phone the drafts; null from one that cannot. */
    @SerialName("drafts_on") val draftsOn: Boolean? = null,
    val drafts: DraftList? = null,
    @SerialName("question_id") val questionId: String? = null,
    @SerialName("conversation_id") val conversationId: String? = null,
    val status: QuestionStatus? = null,
    val choices: List<String>? = null,
    val text: String? = null,
    val request: String? = null,
    val rev: String? = null,
    val kind: ConvKind? = null,
    /** A repository's name, as the desktop's status has it. */
    val repo: String? = null,
    /** The folder of the repository's clone, when the desktop has several. */
    val clone: String? = null,
    val send: Boolean? = null,
) {
    fun encode(): ByteArray = json.encodeToString(serializer(), this).encodeToByteArray()

    companion object {
        const val TEXT = "text"
        const val QUESTION = "question"
        const val CONVERSATION = "conversation"
        const val REPOS = "repos"
        const val ANSWER = "answer"
        const val REPLY = "reply"
        const val DISMISS = "dismiss"
        const val DRAFTS = "drafts"
        const val DRAFTS_ON = "drafts-on"
        const val DRAFT_SAVE = "draft-save"
        const val DRAFT_SEND = "draft-send"
        const val DRAFT_DELETE = "draft-delete"

        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
            coerceInputValues = true
        }

        fun text(body: String) = Envelope(type = TEXT, body = body)

        fun answer(questionId: String, status: QuestionStatus, choices: List<String>, text: String) =
            Envelope(type = ANSWER, questionId = questionId, status = status, choices = choices, text = text.trim())

        fun reply(conversationId: String, body: String) = Envelope(type = REPLY, conversationId = conversationId, body = body.trim())

        fun dismiss(conversationId: String) = Envelope(type = DISMISS, conversationId = conversationId)

        fun draftsOn() = Envelope(type = DRAFTS_ON)

        /** A new question or task: a draft, or sent to the agents if [send]. */
        fun newDraft(request: String, kind: ConvKind, text: String, repo: String?, clone: String?, send: Boolean) =
            Envelope(type = DRAFT_SAVE, body = text.trim(), request = request, kind = kind, repo = repo, clone = clone, send = send)

        /** Changes the version [rev] of the draft [id], and sends it if [send]. */
        fun changeDraft(request: String, id: String, rev: String, kind: ConvKind, text: String, send: Boolean) =
            Envelope(type = DRAFT_SAVE, body = text.trim(), conversationId = id, request = request, rev = rev, kind = kind, send = send)

        fun sendDraft(request: String, draft: Draft) = Envelope(type = DRAFT_SEND, conversationId = draft.id, request = request, rev = draft.rev)

        fun deleteDraft(request: String, draft: Draft) = Envelope(type = DRAFT_DELETE, conversationId = draft.id, request = request, rev = draft.rev)

        /** The envelope in [plaintext]; a plaintext that is not one becomes a text envelope. */
        fun decode(plaintext: ByteArray): Envelope {
            val s = plaintext.decodeToString()
            return try {
                val e = json.decodeFromString(serializer(), s)
                when {
                    e.type == QUESTION && e.question == null -> text(s)
                    e.type == CONVERSATION && e.conversation == null -> text(s)
                    e.type == REPOS && e.repos == null -> text(s)
                    e.type == DRAFTS && e.drafts == null -> text(s)
                    else -> e
                }
            } catch (_: Exception) {
                text(s)
            }
        }
    }
}
