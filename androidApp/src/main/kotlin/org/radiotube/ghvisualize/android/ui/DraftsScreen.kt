package org.radiotube.ghvisualize.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.radiotube.ghvisualize.android.AppViewModel
import org.radiotube.ghvisualize.android.Route
import org.radiotube.ghvisualize.android.UiState
import org.radiotube.ghvisualize.shared.phone.DraftEntry
import org.radiotube.ghvisualize.shared.phone.DraftOp
import org.radiotube.ghvisualize.shared.phone.Drafts
import org.radiotube.ghvisualize.shared.phone.PairingStatus
import org.radiotube.ghvisualize.shared.phone.PhoneClient
import org.radiotube.ghvisualize.shared.phone.drafts
import org.radiotube.ghvisualize.shared.protocol.ConvKind
import org.radiotube.ghvisualize.shared.protocol.Draft
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.protocol.checkDraftText

/*
 * The user's drafts: questions and tasks for agents that were not sent yet.
 * They have screens of their own, apart from what waits for the user or for
 * agents, and what the desktop has not confirmed says so.
 */

private val Orange = Color(0xFFE68C28)

@Composable
private fun rememberDrafts(ui: UiState): Drafts = remember(ui.state) { ui.state.drafts() }

private fun sendLabel(kind: ConvKind) = if (kind == ConvKind.Task) "Give task" else "Send"

private fun count(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"

/** Whether the desktop can be told about drafts at all. */
private fun canAct(ui: UiState, drafts: Drafts) =
    ui.state.pairing?.status == PairingStatus.Paired && drafts.supported == true && !ui.busy

/** Why there are no drafts from the desktop, if so. */
private fun unavailable(drafts: Drafts): String? = when {
    drafts.supported == null -> "Nothing from the desktop about drafts yet."
    drafts.supported == false -> "Drafts need a newer version of ghvisualize on the desktop."
    drafts.list == null -> "Asked the desktop for the drafts; they come with its next sync."
    else -> null
}

/** What the user did in [op], and that it is not done yet or why it was refused. */
private fun state(op: DraftOp): String {
    op.refused?.let { return "Not done on the desktop: $it" }
    val e = op.envelope()
    val what = when {
        e.type == Envelope.DRAFT_DELETE -> "You deleted it"
        e.type == Envelope.DRAFT_SEND || e.conversationId == null && e.send == true -> "You sent it to the agents"
        e.conversationId == null -> "You wrote it here"
        e.send == true -> "You changed it and sent it to the agents"
        else -> "You changed it"
    }
    val sent = op.sentAt
        ?: return "$what (${formatTime(op.madeAt)}). NOT ON THE DESKTOP YET: this phone could not send it, and tries again while the app is open."
    return "$what (${formatTime(sent)}). NOT ON THE DESKTOP YET: waiting for it to confirm."
}

@Composable
private fun StateLine(op: DraftOp) {
    Text(
        state(op),
        style = MaterialTheme.typography.bodySmall,
        color = if (op.waiting) Orange else MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** The drafts on the home screen: a card that opens the list, and the way to a new message. */
@Composable
fun DraftsSummaryCard(ui: UiState, model: AppViewModel) {
    val drafts = rememberDrafts(ui)
    OutlinedCard(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { model.open(Route.Drafts) }) {
        Column(Modifier.padding(12.dp)) {
            Text("Drafts (not sent to agents)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val why = unavailable(drafts)
            if (why != null && drafts.entries.isEmpty()) {
                Text(why, style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(count(drafts.entries.size, "draft", "drafts"), style = MaterialTheme.typography.bodyLarge)
                if (drafts.waiting > 0) {
                    Text(count(drafts.waiting, "change", "changes") + " not on the desktop yet", color = Orange, style = MaterialTheme.typography.bodyMedium)
                }
                if (drafts.refused > 0) {
                    Text(
                        count(drafts.refused, "change", "changes") + " refused by the desktop",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            NewButton(ui, model, drafts)
        }
    }
}

@Composable
private fun NewButton(ui: UiState, model: AppViewModel, drafts: Drafts) {
    OutlinedButton(
        onClick = { model.open(Route.EditDraft()) },
        enabled = canAct(ui, drafts),
        modifier = Modifier.padding(top = 4.dp),
    ) { Text("New question or task…") }
}

@Composable
fun DraftsScreen(ui: UiState, model: AppViewModel) {
    val drafts = rememberDrafts(ui)
    Page("Drafts", ui, model, actions = { TextButton(onClick = model::poll) { Text("Refresh") } }) {
        Text(
            "Questions and tasks you have not sent. Only you see them, here and in the ghvisualize window; agents do not.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
        NewButton(ui, model, drafts)
        unavailable(drafts)?.let { Text(it, Modifier.padding(top = 12.dp)) }
        if (drafts.list != null && drafts.entries.isEmpty()) Text("No drafts.", Modifier.padding(top = 12.dp))
        for (entry in drafts.entries) DraftCard(entry) { model.open(Route.Draft(entry.key)) }
        drafts.list?.more?.takeIf { it > 0 }?.let {
            Text(
                count(it, "older draft is", "older drafts are") + " only on the desktop: there are too many to send.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun DraftLabel(entry: DraftEntry) {
    Text("DRAFT · ${entry.kind.name}", color = Orange, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun DraftCard(entry: DraftEntry, onClick: () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            DraftLabel(entry)
            Text(entry.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            entry.draft?.context?.takeIf { it.name.isNotBlank() }?.let { c ->
                Text("${c.owner}/${c.name}" + (c.pr?.let { " · PR #$it" } ?: ""), style = MaterialTheme.typography.bodySmall)
            }
            entry.op?.let { StateLine(it) }
        }
    }
}

/** A question before something that cannot be taken back. */
@Composable
private fun Confirm(title: String, text: String, yes: String, no: String, onYes: () -> Unit, onNo: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onYes) { Text(yes, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onNo) { Text(no) } },
    )
}

/** What a draft has besides its text, from the desktop: only shown here. */
@Composable
private fun DraftDetails(draft: Draft) {
    if (draft.to.isNotBlank()) Text("For the agent ${draft.to}", style = MaterialTheme.typography.bodySmall)
    ContextView(draft.context)
    for (a in draft.attachments) Text("📎 $a", style = MaterialTheme.typography.bodySmall)
}

@Composable
fun DraftScreen(ui: UiState, model: AppViewModel, key: String) {
    val drafts = rememberDrafts(ui)
    val entry = drafts.find(key)
    var confirm by rememberSaveable(key) { mutableStateOf(false) }
    Page("Draft", ui, model) {
        if (entry == null) {
            Text("This draft is not here any more: it was sent or deleted, or the desktop has it now and it is in the list.", Modifier.padding(top = 16.dp))
            return@Page
        }
        val draft = entry.draft
        val op = entry.op
        val written = entry.written
        Column(Modifier.padding(top = 8.dp)) { DraftLabel(entry) }
        Text(entry.title, style = MaterialTheme.typography.titleLarge)
        if (op != null) OpCard(op, written, ui, model)
        if (draft == null) return@Page

        if (written != null) SectionTitle("On the desktop")
        Text("${draft.kind.name} · saved ${draft.savedAt} · not sent", style = MaterialTheme.typography.bodySmall)
        DraftDetails(draft)
        Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) { Text(draft.text, Modifier.padding(10.dp)) }
        if (draft.cut) {
            Text("The text is longer than this. You can send or delete the draft here, and change it on the desktop.", style = MaterialTheme.typography.bodySmall)
        }
        if (entry.waiting) return@Page
        val enabled = canAct(ui, drafts)
        Row(Modifier.padding(top = 4.dp)) {
            Button(onClick = { model.draftAction(Envelope.sendDraft(PhoneClient.newRequest(), draft)) }, enabled = enabled) {
                Text(sendLabel(draft.kind))
            }
            OutlinedButton(
                onClick = { model.open(Route.EditDraft(id = draft.id)) },
                enabled = enabled && !draft.cut,
                modifier = Modifier.padding(start = 8.dp),
            ) { Text("Edit") }
            OutlinedButton(onClick = { confirm = true }, enabled = enabled, modifier = Modifier.padding(start = 8.dp)) { Text("Delete") }
        }
        if (confirm) {
            Confirm(
                "Delete this draft?", "It is deleted on the desktop too, for good. It was never sent.", "Delete", "Keep",
                onYes = { confirm = false; model.draftAction(Envelope.deleteDraft(PhoneClient.newRequest(), draft)) },
                onNo = { confirm = false },
            )
        }
    }
}

/** What the user did here that the desktop has not done, and what can be done about it. */
@Composable
private fun OpCard(op: DraftOp, written: Envelope?, ui: UiState, model: AppViewModel) {
    var discard by rememberSaveable(op.request) { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(10.dp)) {
            StateLine(op)
            if (written != null) {
                Text("${written.kind?.name.orEmpty()}, as you wrote it here:", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
                written.repo?.let { Text("About $it", style = MaterialTheme.typography.bodySmall) }
                Text(written.body.orEmpty())
            }
            Row(Modifier.padding(top = 4.dp)) {
                if (op.waiting) {
                    OutlinedButton(onClick = { model.sendDraftActionAgain(op.request) }, enabled = !ui.busy) { Text("Send again") }
                } else if (written != null) {
                    Button(onClick = { model.open(Route.EditDraft(request = op.request)) }, enabled = !ui.busy) { Text("Go on writing") }
                }
                // A refused deletion or sending has nothing to lose.
                val ask = op.waiting || written != null
                OutlinedButton(
                    onClick = { if (ask) discard = true else model.forgetDraftAction(op.request) },
                    enabled = !ui.busy,
                    modifier = Modifier.padding(start = 8.dp),
                ) { Text(if (ask) "Discard" else "OK") }
            }
        }
    }
    if (discard) {
        Confirm(
            if (written != null) "Discard what you wrote?" else "Forget this?",
            if (op.sentAt != null && op.waiting) {
                "This phone forgets it. The desktop still does it if the message reaches it."
            } else {
                "It is not on the desktop; this phone forgets it."
            },
            "Discard", "Keep",
            onYes = { discard = false; model.forgetDraftAction(op.request) },
            onNo = { discard = false },
        )
    }
}

/** Writing a new question or task, or changing a draft. */
@Composable
fun DraftEditor(ui: UiState, model: AppViewModel, route: Route.EditDraft) {
    val drafts = rememberDrafts(ui)
    val from = remember(route) { ui.state.draftOps.firstOrNull { it.request == route.request }?.envelope() }
    val id = route.id ?: from?.conversationId
    // The desktop's version now; [rev] is the one this text is a change to.
    val current = drafts.list?.list?.firstOrNull { it.id == id }
    val first = remember(route) { current }
    val repos = remember(ui.state) { ui.state.repoSnapshot()?.repos.orEmpty() }

    // The same for a second press of the button.
    val request = rememberSaveable(route) { PhoneClient.newRequest() }
    var rev by rememberSaveable(route) { mutableStateOf(from?.rev ?: first?.rev) }
    val startText = remember(route) { from?.body ?: first?.text.orEmpty() }
    val startKind = remember(route) { from?.kind ?: first?.kind ?: ConvKind.Question }
    var text by rememberSaveable(route) { mutableStateOf(startText) }
    var kind by rememberSaveable(route) { mutableStateOf(startKind) }
    var repoPath by rememberSaveable(route) {
        mutableStateOf(from?.repo?.let { name -> repos.firstOrNull { it.name == name && (from.clone == null || it.dirName == from.clone) } }?.path)
    }
    var problem by rememberSaveable(route) { mutableStateOf<String?>(null) }
    var leave by rememberSaveable(route) { mutableStateOf(false) }

    val changed = text != startText || kind != startKind
    BackHandler(enabled = changed) { leave = true }

    fun save(send: Boolean) {
        problem = checkDraftText(text)
        if (problem != null) return
        val envelope = if (current != null) {
            Envelope.changeDraft(request, current.id, rev.orEmpty(), kind, text, send)
        } else {
            val repo = repos.firstOrNull { it.path == repoPath }
            val clone = repo?.dirName?.takeIf { repos.count { r -> r.name == repo.name } > 1 }
            Envelope.newDraft(request, kind, text, repo?.name, clone, send)
        }
        model.draftAction(envelope, replaces = route.request)
    }

    val title = if (current != null) "Edit draft" else "New question or task"
    Page(title, ui, model, onBack = { if (changed) leave = true else model.back() }) {
        val outdated = current != null && current.rev != rev
        when {
            outdated -> OutlinedCard(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Column(Modifier.padding(10.dp)) {
                    Text("This draft was changed on the desktop. It reads there now:", color = MaterialTheme.colorScheme.error)
                    Text(current.text, Modifier.padding(vertical = 8.dp))
                    OutlinedButton(onClick = { rev = current.rev }, enabled = !current.cut) { Text("Replace it with mine") }
                }
            }
            id != null && current == null -> Text(
                "This draft was sent or deleted on the desktop. Your text becomes a new one, without its files and what it was about.",
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        Row(Modifier.padding(top = 4.dp)) {
            FilterChip(kind == ConvKind.Question, { kind = ConvKind.Question }, { Text("Question") })
            FilterChip(kind == ConvKind.Task, { kind = ConvKind.Task }, { Text("Task") }, Modifier.padding(start = 8.dp))
        }
        Text(
            if (kind == ConvKind.Question) "An agent replies." else "An agent does the work and reports when it is done.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth().padding(top = 8.dp),
            label = { Text(if (kind == ConvKind.Question) "Your question" else "What should the agent do?") },
            minLines = 5,
        )
        if (current != null) {
            Column(Modifier.padding(top = 8.dp)) {
                DraftDetails(current)
                if (current.context != null || current.attachments.isNotEmpty() || current.to.isNotBlank()) {
                    Text("This stays with the draft; change it on the desktop.", style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            var open by rememberSaveable { mutableStateOf(false) }
            val chosen = repos.firstOrNull { it.path == repoPath }
            Box(Modifier.padding(top = 8.dp)) {
                OutlinedButton(onClick = { open = true }) { Text("Repository: " + (chosen?.let { repoTitle(it, repos) } ?: "none")) }
                DropdownMenu(open, { open = false }) {
                    DropdownMenuItem({ Text("None") }, { repoPath = null; open = false })
                    for (r in repos) DropdownMenuItem({ Text(repoTitle(r, repos)) }, { repoPath = r.path; open = false })
                }
            }
        }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val enabled = canAct(ui, drafts) && text.isNotBlank() && !outdated
        Row(Modifier.padding(top = 8.dp)) {
            Button(onClick = { save(send = false) }, enabled = enabled) { Text(if (current != null) "Save draft" else "Save as draft") }
            OutlinedButton(onClick = { save(send = true) }, enabled = enabled, modifier = Modifier.padding(start = 8.dp)) { Text(sendLabel(kind)) }
        }
        Text(
            "A draft is kept on the desktop, where agents do not see it until you send it.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    if (leave) {
        Confirm(
            "Discard what you wrote?", "Save it as a draft to keep it for later.", "Discard", "Go on writing",
            onYes = { leave = false; model.back() },
            onNo = { leave = false },
        )
    }
}
