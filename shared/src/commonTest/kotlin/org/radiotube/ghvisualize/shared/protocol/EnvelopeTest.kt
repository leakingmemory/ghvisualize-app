package org.radiotube.ghvisualize.shared.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EnvelopeTest {
    /** A question as the desktop's question.rs writes it (serde_json, pretty). */
    private val questionJson = """
        {
          "version": 1,
          "id": "q3",
          "title": "Which database?",
          "body": "Pick one **please**.",
          "asked_by": "claude",
          "options": [
            {"label": "SQLite", "description": "embedded"},
            {"label": "Postgres"}
          ],
          "multiple": false,
          "text": "required",
          "context": {"host": "github.com", "owner": "o", "name": "r", "pr": 12,
                      "refs": [{"path": "src/a.rs", "start_line": 3, "line": 9}, {"path": "b.rs"}]},
          "note": "resume at step 4",
          "task": "t2",
          "status": "pending",
          "created_at": "2026-12-20T18:00:00Z",
          "something_new": [1, 2]
        }
    """.trimIndent()

    private val conversationJson = """
        {"version":1,"id":"t2","title":"Build the app","kind":"task",
         "taken_by":{"name":"claude","at":"2026-12-20T18:01:00Z"},
         "messages":[{"from":"user","body":"Please build it","at":"2026-12-20T18:00:00Z","attachments":["/tmp/a.png"]},
                     {"from":"agent","name":"claude","body":"Done.","at":"2026-12-20T19:00:00Z","report":"done"}],
         "status":"open","created_at":"2026-12-20T18:00:00Z"}
    """.trimIndent()

    @Test
    fun desktop_models_parse() {
        val e = Envelope.decode("""{"v":1,"type":"question","question":$questionJson}""".encodeToByteArray())
        val q = e.question!!
        assertEquals("q3", q.id)
        assertEquals(TextAnswer.Required, q.text)
        assertEquals("src/a.rs:3-9", q.context!!.refs[0].display())
        assertEquals("b.rs", q.context.refs[1].display())
        assertEquals(12L, q.context.pr)
        assertEquals(QuestionStatus.Pending, q.status)
        assertEquals("Choose an option.", q.checkAnswer(emptyList(), "x"))
        assertEquals("Choose only one option.", q.checkAnswer(listOf("SQLite", "Postgres"), "x"))
        assertEquals("\"Oracle\" is not one of the options.", q.checkAnswer(listOf("Oracle"), "x"))
        assertEquals("This question needs a written answer.", q.checkAnswer(listOf("SQLite"), " "))
        assertNull(q.checkAnswer(listOf("SQLite"), "because"))

        val c = Envelope.decode("""{"v":1,"type":"conversation","conversation":$conversationJson}""".encodeToByteArray()).conversation!!
        assertEquals(ConvKind.Task, c.kind)
        assertEquals(Report.Done, c.messages[1].report)
        assertTrue(c.waitingForUser)
    }

    @Test
    fun phone_messages_encode_as_documented() {
        assertEquals(
            """{"v":1,"type":"answer","question_id":"q3","status":"answered","choices":["SQLite"],"text":"because"}""",
            Envelope.answer("q3", QuestionStatus.Answered, listOf("SQLite"), " because ").encode().decodeToString(),
        )
        assertEquals(
            """{"v":1,"type":"reply","body":"and tests?","conversation_id":"t2"}""",
            Envelope.reply("t2", "and tests?").encode().decodeToString(),
        )
        assertEquals("""{"v":1,"type":"dismiss","conversation_id":"t2"}""", Envelope.dismiss("t2").encode().decodeToString())
        assertEquals("""{"v":1,"type":"text","body":"hi"}""", Envelope.text("hi").encode().decodeToString())
    }

    @Test
    fun anything_else_is_text() {
        assertEquals("plain words", Envelope.decode("plain words".encodeToByteArray()).body)
        val broken = """{"v":1,"type":"question"}"""
        assertEquals(Envelope.TEXT, Envelope.decode(broken.encodeToByteArray()).type)
        assertEquals("future", Envelope.decode("""{"v":2,"type":"future","x":1}""".encodeToByteArray()).type)
    }
}
