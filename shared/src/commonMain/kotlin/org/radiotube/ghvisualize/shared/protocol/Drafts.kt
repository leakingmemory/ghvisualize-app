package org.radiotube.ghvisualize.shared.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * The user's drafts on the desktop (`phone_drafts.rs`): questions and tasks
 * for agents that were not sent yet, so no agent sees them. The desktop sends
 * the whole list as `{"v":1,"type":"drafts","drafts":{…}}` when it changed,
 * once the phone asked for it; a draft that was sent or deleted is not in the
 * next one. Drafts never come as conversations: those are open work.
 */

/** Bytes of a draft's text at most (UTF-8); the desktop refuses more. */
const val MAX_DRAFT_TEXT = 64 * 1024

@Serializable
data class Draft(
    /** "t5"; the conversation's id once it is sent. */
    val id: String,
    /** The version: a change names the one it was made to, and the desktop refuses it when that is not the current one. */
    val rev: String = "",
    val kind: ConvKind = ConvKind.Question,
    val title: String = "",
    /** The agent it is meant for; empty for any. */
    val to: String = "",
    val context: QuestionContext? = null,
    val text: String = "",
    /** The text is longer than this: it can be sent and deleted here, not changed. */
    val cut: Boolean = false,
    /** Files attached on the desktop, as full paths there. */
    val attachments: List<String> = emptyList(),
    @SerialName("saved_at") val savedAt: String = "",
)

/** A request of this phone that the desktop handled. */
@Serializable
data class DoneRequest(
    val request: String,
    /** Why the desktop did not carry it out; null when it did. */
    val refused: String? = null,
)

@Serializable
data class DraftList(
    /** Oldest first. */
    val list: List<Draft> = emptyList(),
    /** Older drafts that did not fit in the message. */
    val more: Int = 0,
    val done: List<DoneRequest> = emptyList(),
)

/** Why [text] cannot be a draft's text (the desktop's `check_text`); null if it can. */
fun checkDraftText(text: String): String? = when {
    text.isBlank() -> "Write a message first."
    text.trim().encodeToByteArray().size > MAX_DRAFT_TEXT -> "The text is longer than ${MAX_DRAFT_TEXT / 1024} KiB."
    else -> null
}
