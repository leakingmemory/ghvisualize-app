package org.radiotube.ghvisualize.shared.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.radiotube.ghvisualize.shared.dropbox.Received
import org.radiotube.ghvisualize.shared.phone.BucketAccess
import org.radiotube.ghvisualize.shared.phone.Desktop
import org.radiotube.ghvisualize.shared.phone.PairingState
import org.radiotube.ghvisualize.shared.phone.PairingStatus
import org.radiotube.ghvisualize.shared.phone.PhoneClient
import org.radiotube.ghvisualize.shared.phone.PhoneState
import org.radiotube.ghvisualize.shared.phone.REPOS_ITEM

/**
 * The desktop's repository status message, byte for byte as its
 * `phone_sync.rs` writes it: the test there (`REPOS_VECTOR`,
 * `the_repository_status_is_an_envelope`) asserts the same string.
 */
const val REPOS_VECTOR =
    """{"v":1,"type":"repos","repos":{"at":1800000000,"repos":[""" +
        """{"name":"o/app","url":"https://github.com/o/app","path":"/home/u/src/app",""" +
        """"fetched_at":1799999990,"default_branch":"master","open_prs":2,"prs":[""" +
        """{"number":7,"title":"Fix the \"flaky\" test ✓","author":"alice",""" +
        """"review":"changes-requested","checks":"failure","mergeable":"mergeable",""" +
        """"branch":"fix-flaky","updated_at":1799990000},""" +
        """{"number":8,"title":"Bump serde","author":"dependabot[bot]","draft":true,""" +
        """"mergeable":"conflicting","branch":"deps","updated_at":1799980000}],""" +
        """"commits":[{"oid":"f728ddc01234","title":"Select and copy text",""" +
        """"author":"sigsegv","at":1799970000,"checks":"success"}],""" +
        """"local":{"branch":"master","upstream":"origin/master","ahead":1,"behind":2,""" +
        """"dirty":3,"last_fetch":1799900000}},""" +
        """{"name":"ghe.example.com:o/lib","url":"https://ghe.example.com/o/lib",""" +
        """"path":"/home/u/src/lib","fetched_at":1799999990,"error":"HTTP 502",""" +
        """"open_prs":4,"prs":[],"commits":[],""" +
        """"local":{"branch":"","ahead":0,"behind":0,"dirty":0,"error":"not a git repository"}}]}}"""

class ReposTest {
    @Test
    fun the_desktops_status_parses() {
        val e = Envelope.decode(REPOS_VECTOR.encodeToByteArray())
        assertEquals(Envelope.REPOS, e.type)
        val s = e.repos!!
        assertEquals(1800000000L, s.at)
        assertEquals(2, s.repos.size)

        val app = s.repos[0]
        assertEquals("o/app", app.name)
        assertEquals("app", app.dirName)
        assertEquals(1799999990L, app.fetchedAt)
        assertNull(app.error)
        assertEquals("master", app.defaultBranch)
        assertEquals(2, app.openPrs)
        val (p7, p8) = app.prs
        assertEquals(7L, p7.number)
        assertEquals("Fix the \"flaky\" test ✓", p7.title)
        assertEquals(ReviewState.ChangesRequested, p7.review)
        assertEquals(Checks.Failure, p7.checks)
        assertEquals(Mergeable.Mergeable, p7.mergeable)
        assertEquals("fix-flaky", p7.branch)
        assertEquals(1799990000L, p7.updatedAt)
        assertFalse(p7.draft)
        assertTrue(p8.draft)
        assertNull(p8.review)
        assertNull(p8.checks)
        assertEquals(Mergeable.Conflicting, p8.mergeable)
        assertEquals("https://github.com/o/app/pull/8", app.prUrl(8))

        val c = app.commits.single()
        assertEquals(CommitStatus("f728ddc01234", "Select and copy text", "sigsegv", 1799970000, Checks.Success), c)
        assertEquals("https://github.com/o/app/commit/f728ddc01234", app.commitUrl(c.oid))
        assertEquals(CloneStatus("master", "origin/master", 1, 2, 3, 1799900000, null), app.local)

        val lib = s.repos[1]
        assertEquals("HTTP 502", lib.error)
        assertEquals(4, lib.openPrs)
        assertTrue(lib.prs.isEmpty() && lib.commits.isEmpty())
        assertEquals("not a git repository", lib.local!!.error)
        assertEquals(lib, s.repo("/home/u/src/lib"))
    }

    @Test
    fun the_failing_view() {
        val s = Envelope.decode(REPOS_VECTOR.encodeToByteArray()).repos!!
        val app = s.repos[0]
        // #7 fails its checks, #8 has conflicts; the default branch passes.
        assertEquals(listOf(7L), app.failingPrs.map { it.number })
        assertEquals(listOf(8L), app.conflictingPrs.map { it.number })
        assertEquals(listOf(7L, 8L), app.alertPrs.map { it.number })
        assertFalse(app.branchFailing)
        // The second repository failed to load: that is not a CI failure.
        assertEquals(listOf("o/app"), s.alerts.map { it.name })

        val red = RepoStatus("o/x", commits = listOf(CommitStatus("abc", checks = Checks.Failure), CommitStatus("def", checks = Checks.Success)))
        assertTrue(red.branchFailing && red.needsAttention && red.alertPrs.isEmpty())
        val green = RepoStatus("o/y", prs = listOf(PrStatus(1, checks = Checks.Pending, mergeable = Mergeable.Unknown)))
        assertFalse(green.needsAttention)
    }

    @Test
    fun newer_desktops_stay_readable() {
        val json = """{"v":1,"type":"repos","repos":{"at":5,"later":1,"repos":[{"name":"o/r","stars":3,
            "prs":[{"number":1,"checks":"cancelled","review":"something-new","mergeable":"maybe","x":[]}],
            "commits":[{"oid":"a","checks":"skipped"}],"local":{"branch":"b","stash":2}}]}}"""
        val r = Envelope.decode(json.encodeToByteArray()).repos!!.repos.single()
        val p = r.prs.single()
        assertNull(p.checks)
        assertNull(p.review)
        assertEquals(Mergeable.Unknown, p.mergeable)
        assertNull(r.commits.single().checks)
        assertEquals("b", r.local!!.branch)
        // A repos message without its content is shown as text.
        assertEquals(Envelope.TEXT, Envelope.decode("""{"v":1,"type":"repos"}""".encodeToByteArray()).type)
    }

    @Test
    fun the_phone_keeps_the_newest_status_out_of_the_inbox() {
        fun received(at: Long, json: String) = Received(json.encodeToByteArray(), at, byteArrayOf(at.toByte()))
        var s = Desktop(PairingState("p", "", "SHA256:…", "", PairingStatus.Paired, 0), BucketAccess())
        s = PhoneClient.addReceived(s, received(100, REPOS_VECTOR), 101)
        s = PhoneClient.addReceived(s, received(100, """{"v":1,"type":"text","body":"hi"}"""), 101)
        val item = s.items.single { it.key == REPOS_ITEM }
        assertFalse(item.unread)
        assertEquals(listOf("hi"), s.inbox.map { it.envelope().body })
        assertEquals(2, s.repoSnapshot()!!.repos.size)

        val newer = REPOS_VECTOR.replace("\"at\":1800000000", "\"at\":1800000900")
        s = PhoneClient.addReceived(s, received(200, newer), 201)
        assertEquals(1800000900L, s.repoSnapshot()!!.at)
        // An older one arriving late does not replace it.
        s = PhoneClient.addReceived(s, received(150, REPOS_VECTOR), 202)
        assertEquals(1800000900L, s.repoSnapshot()!!.at)
        assertEquals(1, s.items.count { it.key == REPOS_ITEM })
        // It survives the state's encoding.
        assertEquals(s.repoSnapshot(), PhoneState.decode(PhoneState(desktops = listOf(s)).encode()).current!!.repoSnapshot())
    }

    @Test
    fun ages() {
        assertEquals("just now", formatAge(1000, 990))
        assertEquals("just now", formatAge(1000, 1010)) // a clock slightly ahead
        assertEquals("5 min ago", formatAge(1000, 700))
        assertEquals("3 h ago", formatAge(20000, 20000 - 3 * 3600 - 5))
        assertEquals("47 h ago", formatAge(200000, 200000 - 47 * 3600))
        assertEquals("2 days ago", formatAge(200000, 200000 - 49 * 3600))
    }
}
