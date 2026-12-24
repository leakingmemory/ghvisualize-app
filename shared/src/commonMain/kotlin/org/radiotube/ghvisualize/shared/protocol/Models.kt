package org.radiotube.ghvisualize.shared.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * The desktop's data models, as its JSON files store them (serde, snake_case
 * fields, kebab-case enums): `question.rs` (questions agents ask the user)
 * and `conversation.rs` (questions and tasks the user gives agents).
 * Unknown fields are ignored, so newer desktops stay readable.
 */

@Serializable
enum class TextAnswer {
    /** No text field. */
    @SerialName("none") None,

    /** A text field the user may leave empty. */
    @SerialName("optional") Optional,

    /** The user must write something. */
    @SerialName("required") Required,
}

@Serializable
enum class QuestionStatus {
    @SerialName("pending") Pending,
    @SerialName("answered") Answered,

    /** The user chose not to answer (the agent decides itself). */
    @SerialName("declined") Declined,

    /** The agent took the question back. */
    @SerialName("withdrawn") Withdrawn,
}

@Serializable
data class Choice(val label: String, val description: String = "")

@Serializable
data class FileRef(
    val path: String,
    @SerialName("start_line") val startLine: Int? = null,
    val line: Int? = null,
) {
    fun display(): String = when {
        startLine != null && line != null -> "$path:$startLine-$line"
        line != null -> "$path:$line"
        else -> path
    }
}

@Serializable
data class QuestionContext(
    val host: String = "",
    val owner: String = "",
    val name: String = "",
    val path: String = "",
    val pr: Long? = null,
    val refs: List<FileRef> = emptyList(),
)

@Serializable
data class Answer(val choices: List<String> = emptyList(), val text: String = "", val at: String = "")

@Serializable
data class Question(
    val version: Int = 1,
    /** "q1", "q2", … */
    val id: String,
    val title: String = "",
    /** The question in full (Markdown). */
    val body: String = "",
    @SerialName("asked_by") val askedBy: String = "",
    val options: List<Choice> = emptyList(),
    val multiple: Boolean = false,
    val text: TextAnswer = TextAnswer.Optional,
    val context: QuestionContext? = null,
    val note: String = "",
    /** The conversation ("t3") this question came up in. */
    val task: String? = null,
    val status: QuestionStatus = QuestionStatus.Pending,
    val answer: Answer? = null,
    @SerialName("created_at") val createdAt: String = "",
) {
    /** Answered, declined or withdrawn: nobody waits for an answer any more. */
    val finished: Boolean get() = status != QuestionStatus.Pending

    /** Whether an answer fits the question (the desktop's `check_answer`); null if it does. */
    fun checkAnswer(choices: List<String>, text: String): String? {
        if (options.isNotEmpty()) {
            if (choices.isEmpty()) return "Choose an option."
            if (!multiple && choices.size > 1) return "Choose only one option."
            choices.firstOrNull { c -> options.none { it.label == c } }?.let { return "\"$it\" is not one of the options." }
        }
        if (this.text == TextAnswer.Required && text.isBlank()) return "This question needs a written answer."
        return null
    }
}

@Serializable
enum class ConvKind {
    /** The user expects a reply. */
    @SerialName("question") Question,

    /** The user expects the agent to do something and report when done. */
    @SerialName("task") Task,
}

@Serializable
enum class ConvStatus {
    @SerialName("open") Open,
    @SerialName("dismissed") Dismissed,
}

@Serializable
enum class Author {
    @SerialName("user") User,
    @SerialName("agent") Agent,
}

@Serializable
enum class Report {
    @SerialName("done") Done,
    @SerialName("failed") Failed,
}

@Serializable
data class Taken(val name: String, val at: String = "")

@Serializable
data class Message(
    val from: Author,
    val name: String = "",
    val body: String = "",
    val at: String = "",
    @SerialName("seen_at") val seenAt: String? = null,
    val report: Report? = null,
    val attachments: List<String> = emptyList(),
)

@Serializable
data class Conversation(
    val version: Int = 1,
    /** "t1", "t2", … */
    val id: String,
    val title: String = "",
    val to: String = "",
    val context: QuestionContext? = null,
    val kind: ConvKind = ConvKind.Question,
    @SerialName("taken_by") val takenBy: Taken? = null,
    val messages: List<Message> = emptyList(),
    val status: ConvStatus = ConvStatus.Open,
    @SerialName("created_at") val createdAt: String = "",
) {
    /** Open, and an agent replied last: the user's turn. */
    val waitingForUser: Boolean get() = status == ConvStatus.Open && messages.lastOrNull()?.from == Author.Agent

    /** Dismissed, here or on the desktop. */
    val finished: Boolean get() = status == ConvStatus.Dismissed

    /** How many of the user's messages say just [text]. */
    fun timesSaid(text: String): Int = messages.count { it.from == Author.User && it.body.trim() == text.trim() }
}
