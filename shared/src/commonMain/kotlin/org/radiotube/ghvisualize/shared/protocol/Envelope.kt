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
 *   it changes;
 * - `{"v":1,"type":"text","body":"…"}`: a plain note.
 *
 * Phone to desktop:
 *
 * - `{"v":1,"type":"answer","question_id":"q3","status":"answered","choices":["…"],"text":"…"}`
 *   (status `answered` or `declined`);
 * - `{"v":1,"type":"reply","body":"…","conversation_id":"t3"}`: the user asks further;
 * - `{"v":1,"type":"dismiss","conversation_id":"t3"}`;
 * - `{"v":1,"type":"text","body":"…"}`.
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
    @SerialName("question_id") val questionId: String? = null,
    @SerialName("conversation_id") val conversationId: String? = null,
    val status: QuestionStatus? = null,
    val choices: List<String>? = null,
    val text: String? = null,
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

        /** The envelope in [plaintext]; a plaintext that is not one becomes a text envelope. */
        fun decode(plaintext: ByteArray): Envelope {
            val s = plaintext.decodeToString()
            return try {
                val e = json.decodeFromString(serializer(), s)
                when {
                    e.type == QUESTION && e.question == null -> text(s)
                    e.type == CONVERSATION && e.conversation == null -> text(s)
                    e.type == REPOS && e.repos == null -> text(s)
                    else -> e
                }
            } catch (_: Exception) {
                text(s)
            }
        }
    }
}
