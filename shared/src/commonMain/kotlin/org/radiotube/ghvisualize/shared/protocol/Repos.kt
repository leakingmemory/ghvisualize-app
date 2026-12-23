package org.radiotube.ghvisualize.shared.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * The desktop's repository status (`repo_status.rs`), sent as
 * `{"v":1,"type":"repos","repos":{…}}` when it changes, and at most hourly
 * when only its time did. Read-only: the phone sends nothing back about it.
 *
 * For each repository the desktop monitors: its most recently updated open
 * pull requests (at most 20) and how many are open in all, the default
 * branch's last commits (at most 5), and the local clone's state. Times are
 * Unix seconds; 0 means unknown. Unknown fields are ignored and unknown enum
 * values read as null (or Unknown), so newer desktops stay readable.
 */

/** GitHub's review decision. */
@Serializable
enum class ReviewState {
    @SerialName("approved") Approved,
    @SerialName("changes-requested") ChangesRequested,
    @SerialName("review-required") ReviewRequired,
}

/** The combined CI state, as the desktop's pull request window shows it. */
@Serializable
enum class Checks {
    @SerialName("success") Success,

    /** Failed or errored. */
    @SerialName("failure") Failure,

    /** Running or expected. */
    @SerialName("pending") Pending,
}

@Serializable
enum class Mergeable {
    @SerialName("mergeable") Mergeable,

    /** Has merge conflicts. */
    @SerialName("conflicting") Conflicting,

    /** GitHub has not worked it out (yet). */
    @SerialName("unknown") Unknown,
}

@Serializable
data class PrStatus(
    val number: Long,
    val title: String = "",
    val author: String = "",
    val draft: Boolean = false,
    /** Null when the repository requires no review. */
    val review: ReviewState? = null,
    /** Null without checks. */
    val checks: Checks? = null,
    val mergeable: Mergeable = Mergeable.Unknown,
    /** The head branch. */
    val branch: String = "",
    @SerialName("updated_at") val updatedAt: Long = 0,
) {
    val failing: Boolean get() = checks == Checks.Failure
    val conflicting: Boolean get() = mergeable == Mergeable.Conflicting
}

@Serializable
data class CommitStatus(
    /** Abbreviated. */
    val oid: String,
    val title: String = "",
    val author: String = "",
    val at: Long = 0,
    val checks: Checks? = null,
)

@Serializable
data class CloneStatus(
    /** The checked-out branch ("(detached)" when none). */
    val branch: String = "",
    /** E.g. `origin/master`; null without an upstream. */
    val upstream: String? = null,
    val ahead: Int = 0,
    val behind: Int = 0,
    /** Uncommitted and untracked files. */
    val dirty: Int = 0,
    /** When the clone last fetched; null if it never did or the time cannot be read. */
    @SerialName("last_fetch") val lastFetch: Long? = null,
    /** Why the clone's state is missing, when it is. */
    val error: String? = null,
)

@Serializable
data class RepoStatus(
    /** `owner/name`, or `host:owner/name` off github.com. */
    val name: String,
    /** The repository on GitHub. */
    val url: String = "",
    /** The local clone's directory on the desktop: the repository's identity there. */
    val path: String = "",
    @SerialName("fetched_at") val fetchedAt: Long = 0,
    /** Why the pull requests and commits are missing, when they are. */
    val error: String? = null,
    @SerialName("default_branch") val defaultBranch: String = "",
    /** Open pull requests in all; [prs] has the most recently updated. */
    @SerialName("open_prs") val openPrs: Int = 0,
    val prs: List<PrStatus> = emptyList(),
    /** The default branch's latest commits, newest first. */
    val commits: List<CommitStatus> = emptyList(),
    val local: CloneStatus? = null,
) {
    val failingPrs: List<PrStatus> get() = prs.filter { it.failing }
    val conflictingPrs: List<PrStatus> get() = prs.filter { it.conflicting }

    /** The pull requests the "failing" view lists: failing checks or conflicts. */
    val alertPrs: List<PrStatus> get() = prs.filter { it.failing || it.conflicting }

    /** The default branch's latest commit failed its checks. */
    val branchFailing: Boolean get() = commits.firstOrNull()?.checks == Checks.Failure

    /** Something failing or conflicting: the repository shows in the "failing" view. */
    val needsAttention: Boolean get() = alertPrs.isNotEmpty() || branchFailing

    /** The clone directory's last part, telling two clones of one repository apart. */
    val dirName: String get() = path.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\')

    fun prUrl(number: Long): String = "$url/pull/$number"

    fun commitUrl(oid: String): String = "$url/commit/$oid"
}

@Serializable
data class RepoSnapshot(
    /** When the desktop made it. */
    val at: Long = 0,
    val repos: List<RepoStatus> = emptyList(),
) {
    /** The repositories the "failing" view lists. */
    val alerts: List<RepoStatus> get() = repos.filter { it.needsAttention }

    /** The repository whose clone is at [path] on the desktop. */
    fun repo(path: String): RepoStatus? = repos.firstOrNull { it.path == path }
}

/** How long ago [then] was at [now] (seconds), for people: "just now", "5 min ago", "3 h ago", "2 days ago". */
fun formatAge(now: Long, then: Long): String {
    val s = now - then
    return when {
        s < 60 -> "just now"
        s < 3600 -> "${s / 60} min ago"
        s < 48 * 3600 -> "${s / 3600} h ago"
        else -> "${s / 86400} days ago"
    }
}
