package org.radiotube.ghvisualize.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import org.radiotube.ghvisualize.android.AppViewModel
import org.radiotube.ghvisualize.android.Route
import org.radiotube.ghvisualize.android.UiState
import org.radiotube.ghvisualize.shared.phone.Desktop
import org.radiotube.ghvisualize.shared.protocol.Checks
import org.radiotube.ghvisualize.shared.protocol.CloneStatus
import org.radiotube.ghvisualize.shared.protocol.CommitStatus
import org.radiotube.ghvisualize.shared.protocol.PrStatus
import org.radiotube.ghvisualize.shared.protocol.RepoSnapshot
import org.radiotube.ghvisualize.shared.protocol.RepoStatus
import org.radiotube.ghvisualize.shared.protocol.ReviewState
import org.radiotube.ghvisualize.shared.protocol.formatAge

/*
 * The repository status the desktop sends (read-only): a compact list with
 * summary badges, a "failing" view with only failing checks and conflicts,
 * and a screen per repository with its pull requests, local clone and
 * recent commits. Details are behind a tap, for small screens.
 */

// The desktop window's colours.
private val Green = Color(0xFF3CAA50)
private val Orange = Color(0xFFE68C28)
private val Yellow = Color(0xFFC8B428)

private fun nowSeconds() = System.currentTimeMillis() / 1000

/** Appends parts separated by " · ". */
private class Badges(private val b: AnnotatedString.Builder) {
    fun add(text: String, color: Color? = null, bold: Boolean = false) {
        if (b.length > 0) b.append(" · ")
        if (color == null && !bold) {
            b.append(text)
        } else {
            b.withStyle(SpanStyle(color = color ?: Color.Unspecified, fontWeight = if (bold) FontWeight.SemiBold else null)) { append(text) }
        }
    }
}

private fun badges(block: Badges.() -> Unit): AnnotatedString = buildAnnotatedString { Badges(this).block() }

private fun Badges.checks(c: Checks?, fail: Color) {
    when (c) {
        Checks.Success -> add("✔ pass", Green)
        Checks.Failure -> add("✘ fail", fail, bold = true)
        Checks.Pending -> add("● running", Orange)
        null -> {}
    }
}

/** A repository's name, with its clone's folder when another clone has the same name. */
fun repoTitle(r: RepoStatus, all: List<RepoStatus>): String =
    if (all.count { it.name == r.name } > 1) "${r.name} (${r.dirName})" else r.name

@Composable
private fun repoBadges(r: RepoStatus): AnnotatedString {
    val fail = MaterialTheme.colorScheme.error
    return badges {
        add(if (r.openPrs == 1) "1 PR" else "${r.openPrs} PRs")
        r.failingPrs.size.takeIf { it > 0 }?.let { add("✘ $it failing", fail, bold = true) }
        r.conflictingPrs.size.takeIf { it > 0 }?.let { add("⚠ $it conflicting", fail, bold = true) }
        r.commits.firstOrNull()?.checks?.let { c ->
            val branch = r.defaultBranch.ifBlank { "default branch" }
            when (c) {
                Checks.Success -> add("$branch ✔", Green)
                Checks.Failure -> add("$branch ✘", fail, bold = true)
                Checks.Pending -> add("$branch ●", Orange)
            }
        }
        r.local?.takeIf { it.error == null }?.let { l ->
            if (l.dirty > 0) add("✎${l.dirty}", Orange)
            if (l.ahead > 0) add("↑${l.ahead}")
            if (l.behind > 0) add("↓${l.behind}", Yellow)
        }
    }
}

@Composable
private fun prBadges(p: PrStatus): AnnotatedString {
    val fail = MaterialTheme.colorScheme.error
    val weak = MaterialTheme.colorScheme.onSurfaceVariant
    return badges {
        add(p.author)
        if (p.draft) {
            add("draft", weak)
        } else {
            when (p.review) {
                ReviewState.Approved -> add("✔ approved", Green)
                ReviewState.ChangesRequested -> add("✘ changes", fail)
                ReviewState.ReviewRequired -> add("needs review", Yellow)
                null -> {}
            }
        }
        checks(p.checks, fail)
        if (p.conflicting) add("⚠ conflicts", fail, bold = true)
    }
}

/** The repository status on the home screen: a card that opens the list. */
@Composable
fun ReposSummaryCard(model: AppViewModel, desktop: Desktop) {
    val snapshot = desktop.repoSnapshot()
    val fail = MaterialTheme.colorScheme.error
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { model.open(Route.Repos) }) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Repositories", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                snapshot?.let { Text(formatAge(nowSeconds(), it.at), style = MaterialTheme.typography.labelSmall) }
            }
            if (snapshot == null) {
                Text("No status from the desktop yet", style = MaterialTheme.typography.bodyLarge)
            } else {
                val n = snapshot.alerts.size
                Text(
                    badges {
                        add(if (snapshot.repos.size == 1) "1 repository" else "${snapshot.repos.size} repositories")
                        add(if (n == 0) "nothing failing" else "$n failing", if (n == 0) Green else fail, bold = n > 0)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

@Composable
fun ReposScreen(ui: UiState, model: AppViewModel, desktop: Desktop) {
    val snapshot = desktop.repoSnapshot()
    Page("Repositories", ui, model, actions = { TextButton(onClick = { model.poll(desktop.id) }) { Text("Refresh") } }) {
        if (snapshot == null) {
            Text(
                "No repository status yet. The desktop sends it after its next refresh while this phone is paired " +
                    "(F5 in the ghvisualize window refreshes now).",
                Modifier.padding(top = 16.dp),
            )
            return@Page
        }
        val now = nowSeconds()
        Text(
            "As of ${formatTime(snapshot.at)} (${formatAge(now, snapshot.at)})",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(Modifier.padding(vertical = 8.dp)) {
            FilterChip(
                selected = !ui.reposFailingOnly,
                onClick = { model.showFailingReposOnly(false) },
                label = { Text("All (${snapshot.repos.size})") },
            )
            FilterChip(
                selected = ui.reposFailingOnly,
                onClick = { model.showFailingReposOnly(true) },
                label = { Text("Failing (${snapshot.alerts.size})") },
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        if (ui.reposFailingOnly) {
            if (snapshot.alerts.isEmpty()) {
                Text("Nothing failing: no failing checks or conflicts in the listed pull requests and default branches.")
            }
            for (r in snapshot.alerts) AlertCard(r, snapshot) { model.open(Route.Repo(r.path)) }
            Text(
                "Lists the pull requests with failing checks or merge conflicts, and default branches whose latest commit failed, " +
                    "among the most recently updated pull requests the desktop sends.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        } else {
            for (r in snapshot.repos) RepoCard(r, snapshot) { model.open(Route.Repo(r.path)) }
        }
    }
}

@Composable
private fun RepoCard(r: RepoStatus, snapshot: RepoSnapshot, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            Text(
                repoTitle(r, snapshot.repos),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(repoBadges(r), style = MaterialTheme.typography.bodyMedium)
            r.error?.let {
                Text("GitHub: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2)
            }
        }
    }
}

/** A repository in the failing view: only what fails or conflicts. */
@Composable
private fun AlertCard(r: RepoStatus, snapshot: RepoSnapshot, onClick: () -> Unit) {
    val fail = MaterialTheme.colorScheme.error
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            Text(repoTitle(r, snapshot.repos), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (r.branchFailing) {
                val c = r.commits.first()
                Text(
                    badges {
                        add("${r.defaultBranch.ifBlank { "default branch" }} ✘", fail, bold = true)
                        add(c.title)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            for (p in r.alertPrs) {
                Text(
                    badges {
                        if (p.failing) add("✘ CI", fail, bold = true)
                        if (p.conflicting) add("⚠ conflicts", fail, bold = true)
                        add("#${p.number} ${p.title}")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
fun RepoScreen(ui: UiState, model: AppViewModel, desktop: Desktop, path: String) {
    val snapshot = desktop.repoSnapshot()
    val r = snapshot?.repo(path)
    val uri = LocalUriHandler.current
    val name = r?.let { repoTitle(it, snapshot.repos) } ?: "Repository"
    Page(name, ui, model, actions = { TextButton(onClick = { model.poll(desktop.id) }) { Text("Refresh") } }) {
        if (r == null) {
            Text("The desktop no longer sends this repository.", Modifier.padding(top = 16.dp))
            return@Page
        }
        val now = nowSeconds()
        Text(r.path, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        if (r.fetchedAt > 0) Text("Fetched ${formatAge(now, r.fetchedAt)}", style = MaterialTheme.typography.bodySmall)
        r.error?.let {
            Text("Pull requests and commits could not be loaded: $it", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
        }
        if (r.url.isNotBlank()) {
            OutlinedButton(onClick = { uri.openUri(r.url) }, Modifier.padding(top = 8.dp)) { Text("Open on GitHub") }
        }

        SectionTitle(
            when {
                r.prs.isEmpty() -> "Pull requests (${r.openPrs})"
                r.openPrs > r.prs.size -> "Pull requests (${r.prs.size} most recent of ${r.openPrs})"
                else -> "Pull requests (${r.openPrs})"
            },
        )
        if (r.prs.isEmpty()) {
            Text(
                if (r.openPrs == 0) "No open pull requests." else "Not listed (see the error above).",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        var expanded by rememberSaveable(path) { mutableStateOf(listOf<Long>()) }
        for (p in r.prs) {
            val open = p.number in expanded
            PrCard(p, open, now, onOpen = { uri.openUri(r.prUrl(p.number)) }) {
                expanded = if (open) expanded - p.number else expanded + p.number
            }
        }

        SectionTitle("Local clone")
        CloneView(r.local, now)

        SectionTitle(if (r.defaultBranch.isBlank()) "Recent commits" else "Recent commits on ${r.defaultBranch}")
        if (r.commits.isEmpty()) Text("None listed.", style = MaterialTheme.typography.bodyMedium)
        for (c in r.commits) CommitRow(c, now) { uri.openUri(r.commitUrl(c.oid)) }
    }
}

@Composable
private fun PrCard(p: PrStatus, expanded: Boolean, now: Long, onOpen: () -> Unit, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            Text(
                "#${p.number} ${p.title}",
                style = MaterialTheme.typography.bodyLarge,
                color = if (p.draft) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(prBadges(p), style = MaterialTheme.typography.bodyMedium)
            if (expanded) {
                Text(
                    badges {
                        if (p.branch.isNotBlank()) add("branch ${p.branch}")
                        if (p.updatedAt > 0) add("updated ${formatAge(now, p.updatedAt)}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
                TextButton(onClick = onOpen) { Text("Open on GitHub") }
            }
        }
    }
}

@Composable
private fun CloneView(l: CloneStatus?, now: Long) {
    when {
        l == null -> Text("Not known.", style = MaterialTheme.typography.bodyMedium)
        l.error != null -> Text(l.error!!, color = MaterialTheme.colorScheme.error)
        else -> {
            Text(l.branch + (l.upstream?.let { " → $it" } ?: ""), fontFamily = FontFamily.Monospace)
            Text(
                badges {
                    if (l.dirty == 0) add("✔ clean", Green) else add("✎ ${l.dirty} uncommitted", Orange)
                    when {
                        l.upstream == null -> add("no upstream")
                        l.ahead == 0 && l.behind == 0 -> add("up to date with ${l.upstream}")
                        else -> {
                            if (l.ahead > 0) add("↑${l.ahead} ahead")
                            if (l.behind > 0) add("↓${l.behind} behind", Yellow)
                        }
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                l.lastFetch?.let { "Last fetch ${formatAge(now, it)} (${formatTime(it)}); ahead/behind are as of then." }
                    ?: "Last fetch not known.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun CommitRow(c: CommitStatus, now: Long, onClick: () -> Unit) {
    val fail = MaterialTheme.colorScheme.error
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp)) {
        Text(c.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            badges {
                add(c.oid.take(7))
                add(c.author)
                if (c.at > 0) add(formatAge(now, c.at))
                checks(c.checks, fail)
            },
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
