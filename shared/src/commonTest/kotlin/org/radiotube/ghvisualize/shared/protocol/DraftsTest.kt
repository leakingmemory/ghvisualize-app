package org.radiotube.ghvisualize.shared.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The desktop's list of drafts with every field, byte for byte as its
 * `phone_sync.rs` writes it (`DRAFTS_VECTOR` in its tests).
 */
const val DRAFTS_VECTOR =
    """{"v":1,"type":"drafts","drafts":{"list":[""" +
        """{"id":"t5","rev":"0f1e2d3c4b5a69788796a5b4c3d2e1f0","kind":"task",""" +
        """"title":"Split the \"net\" lock ✓","to":"claude",""" +
        """"context":{"host":"github.com","owner":"o","name":"app","path":"/home/u/src/app",""" +
        """"pr":42,"refs":[{"path":"src/net.rs","start_line":80,"line":95}]},""" +
        """"text":"Split the lock\nand test it","cut":true,"attachments":["/home/u/shot.png"],""" +
        """"saved_at":"2027-01-15T08:00:00Z"},""" +
        """{"id":"t6","rev":"00112233445566778899aabbccddeeff","kind":"question",""" +
        """"title":"Why?","text":"Why?","saved_at":"2027-01-15T08:01:00Z"}],"more":3,""" +
        """"done":[{"request":"aaaa1111bbbb2222"},""" +
        """{"request":"cccc3333dddd4444","refused":"A draft was not sent."}]}}"""

class DraftsTest {
    @Test
    fun the_desktops_list_parses() {
        val list = Envelope.decode(DRAFTS_VECTOR.encodeToByteArray()).drafts!!
        val (t5, t6) = list.list
        assertEquals("t5" to ConvKind.Task, t5.id to t5.kind)
        assertEquals("0f1e2d3c4b5a69788796a5b4c3d2e1f0", t5.rev)
        assertEquals("Split the \"net\" lock ✓", t5.title)
        assertEquals("claude", t5.to)
        assertEquals(42L, t5.context!!.pr)
        assertEquals("src/net.rs:80-95", t5.context.refs.single().display())
        assertEquals("Split the lock\nand test it", t5.text)
        assertTrue(t5.cut && !t6.cut)
        assertEquals(listOf("/home/u/shot.png"), t5.attachments)
        assertEquals("2027-01-15T08:00:00Z", t5.savedAt)
        assertEquals(Draft("t6", "00112233445566778899aabbccddeeff", title = "Why?", text = "Why?", savedAt = "2027-01-15T08:01:00Z"), t6)
        assertEquals(3, list.more)
        assertEquals(listOf(DoneRequest("aaaa1111bbbb2222"), DoneRequest("cccc3333dddd4444", "A draft was not sent.")), list.done)
    }

    /** The desktop's `the_phones_draft_messages_parse` reads exactly these. */
    @Test
    fun the_phones_messages_encode_as_documented() {
        val request = "aaaa1111bbbb2222"
        val rev = "0f1e2d3c4b5a69788796a5b4c3d2e1f0"
        val draft = Draft("t5", rev)
        val messages = listOf(
            Envelope.draftsOn() to """{"v":1,"type":"drafts-on"}""",
            Envelope.newDraft(request, ConvKind.Task, " Fix it\n", "o/app", "app2", send = false) to
                """{"v":1,"type":"draft-save","body":"Fix it","request":"$request","kind":"task","repo":"o/app","clone":"app2","send":false}""",
            Envelope.newDraft(request, ConvKind.Question, "Why?", null, null, send = true) to
                """{"v":1,"type":"draft-save","body":"Why?","request":"$request","kind":"question","send":true}""",
            Envelope.changeDraft(request, "t5", rev, ConvKind.Task, "Fix\nboth", send = false) to
                """{"v":1,"type":"draft-save","body":"Fix\nboth","conversation_id":"t5","request":"$request","rev":"$rev","kind":"task","send":false}""",
            Envelope.sendDraft(request, draft) to
                """{"v":1,"type":"draft-send","conversation_id":"t5","request":"$request","rev":"$rev"}""",
            Envelope.deleteDraft(request, draft) to
                """{"v":1,"type":"draft-delete","conversation_id":"t5","request":"$request","rev":"$rev"}""",
        )
        for ((envelope, json) in messages) assertEquals(json, envelope.encode().decodeToString())
    }

    @Test
    fun newer_desktops_stay_readable() {
        val json = """{"v":1,"type":"drafts","later":1,"drafts":{"x":[],"list":[{"id":"t1","kind":"poem","pinned":true}]}}"""
        val d = Envelope.decode(json.encodeToByteArray()).drafts!!
        assertEquals(Draft("t1"), d.list.single())
        assertEquals(0 to emptyList(), d.more to d.done)
        // A message about drafts without them is shown as text.
        assertEquals(Envelope.TEXT, Envelope.decode("""{"v":1,"type":"drafts"}""".encodeToByteArray()).type)
    }

    /**
     * App versions from before drafts (their envelope as of 1e1a8f7, the
     * parts that matter): they read the repository status with the offer as
     * before, and only from a version that asks does the desktop send more.
     */
    @Test
    fun older_apps_read_the_repository_status_as_before() {
        @Serializable
        data class OldEnvelope(val v: Int = 1, val type: String, val body: String? = null, val repos: RepoSnapshot? = null)
        val old = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true; coerceInputValues = true }
        for (on in listOf(false, true)) {
            val offered = REPOS_VECTOR.dropLast(1) + ""","drafts_on":$on}"""
            val e = old.decodeFromString(OldEnvelope.serializer(), offered)
            assertEquals(Envelope.decode(REPOS_VECTOR.encodeToByteArray()).repos, e.repos)
            val now = Envelope.decode(offered.encodeToByteArray())
            assertEquals(e.repos to on, now.repos to now.draftsOn)
        }
        assertNull(Envelope.decode(REPOS_VECTOR.encodeToByteArray()).draftsOn)
    }

    @Test
    fun texts_are_checked_like_on_the_desktop() {
        assertEquals("Write a message first.", checkDraftText(" \n"))
        // 64 KiB of UTF-8, not of characters.
        val most = "å".repeat(MAX_DRAFT_TEXT / 2)
        assertNull(checkDraftText(" $most\n"))
        assertEquals("The text is longer than 64 KiB.", checkDraftText(most + "x"))
    }
}
