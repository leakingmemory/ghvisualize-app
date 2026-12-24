package org.radiotube.ghvisualize.shared.phone

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.radiotube.ghvisualize.shared.dropbox.Mailbox
import org.radiotube.ghvisualize.shared.dropbox.MemoryBlobStore
import org.radiotube.ghvisualize.shared.dropbox.MemorySeenIdsStore
import org.radiotube.ghvisualize.shared.identity.InstanceKey
import org.radiotube.ghvisualize.shared.pairing.PairingOffer
import org.radiotube.ghvisualize.shared.pairing.TestDesktop
import org.radiotube.ghvisualize.shared.protocol.Author
import org.radiotube.ghvisualize.shared.protocol.ConvStatus
import org.radiotube.ghvisualize.shared.protocol.Conversation
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.protocol.Message
import org.radiotube.ghvisualize.shared.protocol.Question
import org.radiotube.ghvisualize.shared.protocol.QuestionStatus
import org.radiotube.ghvisualize.shared.sealed.ReceivingKeys
import org.radiotube.ghvisualize.shared.sealed.T

/** What the inbox lists: a question or conversation goes once the desktop's version says it is finished, no earlier. */
class PhoneInboxTest {
    private var now = T
    private val store = MemoryBlobStore()
    private val me = InstanceKey.generate()
    private val client = PhoneClient(me, { _, _ -> store }, { now })
    private lateinit var desktop: Mailbox

    private val q3 = Question(id = "q3", title = "Ship it?")
    private val t3 = conversation("t3", "Look at the CI" to Author.User, "It fails" to Author.Agent)

    private fun conversation(id: String, vararg messages: Pair<String, Author>) =
        Conversation(id = id, messages = messages.map { (body, from) -> Message(from, body = body) })

    private fun Conversation.with(vararg said: String) = copy(messages = messages + said.map { Message(Author.User, body = it) })

    private val dismissed = t3.copy(status = ConvStatus.Dismissed)

    /** A phone that a desktop trusts, with the question q3 and the conversation t3. */
    private fun phone(): Desktop {
        val d = TestDesktop(store, "AKIDPHONE", "phone-secret")
        d.publishOffer()
        val s = client.pair(null, PairingOffer.fromUri(d.offer.toUri()))
        val keys = ReceivingKeys.rotate(emptyList(), d.instance, now).first
        desktop = Mailbox(store, d.offer.prefix, d.instance, keys, me.public, MemorySeenIdsStore())
        desktop.publishCert()
        return s.gets(q3).gets(t3)
    }

    private fun Desktop.poll(vararg sent: Envelope): PollResult {
        for (e in sent) desktop.send(e.encode(), ++now)
        return client.poll(this)
    }

    private fun Desktop.gets(q: Question) = poll(Envelope(type = Envelope.QUESTION, question = q)).desktop

    private fun Desktop.gets(c: Conversation) = poll(Envelope(type = Envelope.CONVERSATION, conversation = c)).desktop

    private fun Desktop.getsNote(body: String) = poll(Envelope.text(body)).desktop

    private fun Desktop.sends(e: Envelope): Desktop {
        now += 1
        return client.send(this, e)
    }

    /** [desktop] saved, [changed], and read again. */
    private fun saved(desktop: Desktop, changed: (String) -> String): Desktop =
        PhoneState.decode(changed(PhoneState(desktops = listOf(desktop)).encode().decodeToString()).encodeToByteArray()).current!!

    private val answer = Envelope.answer("q3", QuestionStatus.Answered, emptyList(), "Yes")
    private val dismissal = Envelope.dismiss("t3")

    /** The list: the keys of what came from the desktop and the types of what was sent, sorted. */
    private fun Desktop.list(): List<String> =
        inbox.map { i -> if (i.outgoing) i.envelope().type else i.key.replace(Regex("message:.*"), "note") }.sorted()

    private fun Desktop.waiting(): Map<String, List<String>> = unconfirmed.mapValues { (_, sent) -> sent.map { it.envelope().type } }

    @Test
    fun an_answered_question_stays_until_the_desktop_confirms() {
        var s = phone()
        assertEquals(listOf("conversation:t3", "question:q3"), s.list())
        s = s.sends(answer)
        val waiting = listOf("answer", "conversation:t3", "question:q3")
        assertEquals(waiting, s.list())
        assertEquals(mapOf("question:q3" to listOf("answer")), s.waiting())
        // Also over polls that bring nothing, or a newer version that is still open.
        s = s.poll().desktop
        s = s.gets(q3.copy(title = "Ship it now?"))
        assertEquals(waiting, s.list())
        assertEquals(mapOf("question:q3" to listOf("answer")), s.waiting())

        s = s.gets(q3.copy(status = QuestionStatus.Answered))
        assertEquals(listOf("conversation:t3"), s.list())
        assertTrue(s.waiting().isEmpty())
        // It is still there for a screen that shows it, in its final version, and so is the answer.
        assertEquals(QuestionStatus.Answered, s.items.single { it.key == "question:q3" }.envelope().question!!.status)
        assertTrue(s.items.single { it.outgoing }.confirmed)
        assertEquals(s, saved(s) { it })
    }

    @Test
    fun a_declined_question_goes_when_the_desktop_confirms() {
        var s = phone().sends(Envelope.answer("q3", QuestionStatus.Declined, emptyList(), "You decide"))
        assertEquals(listOf("answer", "conversation:t3", "question:q3"), s.list())
        s = s.gets(q3.copy(status = QuestionStatus.Declined))
        assertEquals(listOf("conversation:t3"), s.list())
    }

    @Test
    fun a_dismissed_conversation_goes_with_all_that_was_sent_about_it() {
        var s = phone().sends(Envelope.reply("t3", "Thanks")).sends(dismissal)
        assertEquals(listOf("conversation:t3", "dismiss", "question:q3", "reply"), s.list())
        assertEquals(mapOf("conversation:t3" to listOf("reply", "dismiss")), s.waiting())
        s = s.gets(dismissed.with("Thanks"))
        assertEquals(listOf("question:q3"), s.list())
        assertTrue(s.waiting().isEmpty())
    }

    @Test
    fun what_was_finished_on_the_desktop_goes_too() {
        var s = phone().gets(q3.copy(status = QuestionStatus.Answered))
        assertEquals(listOf("conversation:t3"), s.list())
        s = s.gets(dismissed)
        assertEquals(emptyList(), s.list())
        // An agent that no longer needs an answer takes its question back.
        s = s.gets(q3.copy(id = "q4"))
        assertEquals(listOf("question:q4"), s.list())
        s = s.gets(q3.copy(id = "q4", status = QuestionStatus.Withdrawn))
        assertEquals(emptyList(), s.list())
    }

    @Test
    fun what_the_desktop_refuses_stays_with_its_note() {
        var s = phone().sends(answer).sends(dismissal)
        s = s.getsNote("Not done on the desktop: the answer to q3 does not fit.")
        assertEquals(listOf("answer", "conversation:t3", "dismiss", "note", "question:q3"), s.list())

        // Refused because it was answered on the desktop meanwhile: finished, and the note stays.
        s = s.poll(
            Envelope.text("Not done on the desktop: q3 is already answered."),
            Envelope(type = Envelope.QUESTION, question = q3.copy(status = QuestionStatus.Answered)),
        ).desktop
        assertEquals(listOf("conversation:t3", "dismiss", "note", "note"), s.list())
    }

    @Test
    fun a_conversation_opened_again_comes_back_without_what_was_sent_before() {
        var s = phone().sends(dismissal).gets(dismissed)
        assertEquals(listOf("question:q3"), s.list())
        // An older, open version that arrives late does not bring it back.
        desktop.send(Envelope(type = Envelope.CONVERSATION, conversation = t3).encode(), now - 2)
        s = s.poll().desktop
        assertEquals(listOf("question:q3"), s.list())

        s = s.gets(t3.with("One more thing"))
        assertEquals(listOf("conversation:t3", "question:q3"), s.list())
        assertTrue(s.waiting().isEmpty())
        assertTrue(s.inbox.single { it.key == "conversation:t3" }.unread)
        // Dismissing it again waits again.
        s = s.sends(dismissal)
        assertEquals(mapOf("conversation:t3" to listOf("dismiss")), s.waiting())
        s = s.gets(dismissed)
        assertEquals(listOf("question:q3"), s.list())
    }

    @Test
    fun a_reply_goes_when_the_conversation_has_it() {
        var s = phone().gets(t3.with("Go on")).sends(Envelope.reply("t3", " Go on\n"))
        val waiting = listOf("conversation:t3", "question:q3", "reply")
        assertEquals(waiting, s.list())
        // The one from before is not this one, and other messages are not either.
        s = s.gets(t3.with("Go on", "Something else"))
        assertEquals(waiting, s.list())
        assertEquals(mapOf("conversation:t3" to listOf("reply")), s.waiting())
        // The same once more, while the first is on its way: one after the other.
        s = s.sends(Envelope.reply("t3", "Go on"))
        s = s.gets(t3.with("Go on", "Something else", "Go on"))
        assertEquals(waiting, s.list())
        s = s.gets(t3.with("Go on", "Something else", "Go on", "Go on"))
        assertEquals(listOf("conversation:t3", "question:q3"), s.list())
        // An agent that says it does not confirm it.
        s = s.sends(Envelope.reply("t3", "Done?"))
        val c = t3.with("Go on", "Something else", "Go on", "Go on")
        s = s.gets(c.copy(messages = c.messages + Message(Author.Agent, body = "Done?")))
        assertEquals(waiting, s.list())
    }

    @Test
    fun items_of_earlier_app_versions_go_as_well() {
        // As they were kept before: finished ones and what was sent, without marks.
        fun old(s: Desktop) = saved(s) { json ->
            json.replace(",\"confirmed\":false", "").replace(",\"confirmed\":true", "").replace(Regex(",\"saidBefore\":(null|\\d+)"), "")
                .also { assertFalse("confirmed" in it || "saidBefore" in it) }
        }
        var s = old(phone().sends(answer).gets(q3.copy(status = QuestionStatus.Answered)).sends(Envelope.reply("t3", "Thanks")))
        // Whether the desktop has the reply cannot be told: it stays, but nothing says that it waits.
        s = s.gets(t3.with("Thanks"))
        assertEquals(listOf("conversation:t3", "reply"), s.list())
        assertTrue(s.waiting().isEmpty())
        s = old(s.sends(dismissal).gets(dismissed))
        assertEquals(emptyList(), s.list())
        s = s.gets(t3).gets(q3)
        assertEquals(listOf("conversation:t3", "question:q3"), s.list())
    }

    @Test
    fun notes_stay_and_only_what_is_listed_counts_as_new() {
        var s = phone().sends(Envelope.text("Hello")).getsNote("Hi")
        assertEquals(listOf("conversation:t3", "note", "question:q3", "text"), s.list())
        assertNull(s.inbox.single { it.outgoing }.about)

        val r = s.sends(answer).poll(
            Envelope(type = Envelope.QUESTION, question = q3.copy(status = QuestionStatus.Answered)),
            Envelope(type = Envelope.QUESTION, question = q3.copy(id = "q4")),
            Envelope(type = Envelope.CONVERSATION, conversation = dismissed),
        )
        assertEquals(1, r.newItems)
        s = r.desktop
        assertEquals(listOf("note", "question:q4", "text"), s.list())
    }
}
