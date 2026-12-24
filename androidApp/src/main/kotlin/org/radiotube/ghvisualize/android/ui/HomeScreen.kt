package org.radiotube.ghvisualize.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import org.radiotube.ghvisualize.shared.phone.InboxItem
import org.radiotube.ghvisualize.shared.phone.PairingStatus
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.protocol.QuestionStatus

private val Orange = Color(0xFFE68C28)

@Composable
fun HomeScreen(ui: UiState, model: AppViewModel) {
    Page(
        "ghvisualize", ui, model, top = true,
        actions = {
            TextButton(onClick = { model.open(Route.Pairing) }) { Text("Pair") }
            TextButton(onClick = { model.open(Route.Settings) }) { Text("Settings") }
        },
    ) {
        val pairing = ui.state.pairing
        when {
            !ui.loaded -> Text("Loading…")
            pairing == null -> Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Not paired", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "On the desktop, open Settings → Phone pairing… and show a pairing code, then scan it here.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = { model.open(Route.Pairing) }, Modifier.padding(top = 8.dp)) { Text("Pair with a desktop") }
                }
            }
            pairing.status == PairingStatus.Requested -> Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Waiting for the desktop", style = MaterialTheme.typography.titleMedium)
                    Text("Trust this phone on the desktop if it shows this fingerprint:", style = MaterialTheme.typography.bodyMedium)
                    Fingerprint(ui.fingerprint)
                }
            }
            else -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "Paired with ${pairing.desktopFingerprint.take(20)}…" + (ui.lastPoll?.let { " · checked ${formatTime(it)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f).padding(top = 12.dp),
                )
                TextButton(onClick = model::poll) { Text("Refresh") }
            }
        }

        if (pairing?.status == PairingStatus.Paired) {
            ReposSummaryCard(ui, model)
            DraftsSummaryCard(ui, model)
            var note by rememberSaveable { mutableStateOf("") }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                OutlinedTextField(note, { note = it }, Modifier.weight(1f), label = { Text("Note to the desktop") }, singleLine = true)
                OutlinedButton(
                    onClick = { model.sendText(note); note = "" },
                    enabled = note.isNotBlank() && !ui.busy,
                    modifier = Modifier.padding(start = 8.dp, top = 8.dp),
                ) { Text("Send") }
            }
        }

        val items = remember(ui.state) { ui.state.inbox.sortedByDescending { it.sentAt } }
        val unconfirmed = remember(ui.state) { ui.state.unconfirmed }
        if (items.isEmpty() && pairing?.status == PairingStatus.Paired) {
            Text("Nothing is open. Questions from agents and conversations appear here until they are finished.", Modifier.padding(top = 16.dp))
        }
        for (item in items) {
            // Shown on what was sent and on the question or conversation it is about.
            val waiting = (unconfirmed[item.key] ?: unconfirmed[item.about]?.filter { it.key == item.key })?.lastOrNull()
            ItemRow(item, waiting) { model.open(Route.Item(item.key)) }
        }
    }
}

/** What was done in [sent] and when, while the desktop has not confirmed it. */
fun unconfirmedText(sent: InboxItem): String {
    val e = sent.envelope()
    val done = when {
        e.type == Envelope.REPLY -> "Replied"
        e.type == Envelope.DISMISS -> "Dismissed"
        e.status == QuestionStatus.Declined -> "Declined"
        else -> "Answered"
    }
    return "$done here ${formatTime(sent.sentAt)}; waiting for the desktop to confirm."
}

/** A headline and a kind for an item, for lists and titles; [waiting] if the desktop has yet to confirm what was done about it. */
fun describe(item: InboxItem, waiting: Boolean = false): Pair<String, String> {
    val e = item.envelope()
    return when {
        item.outgoing -> "Sent" to when (e.type) {
            Envelope.ANSWER -> {
                val parts = listOfNotNull(e.choices?.takeIf { it.isNotEmpty() }?.joinToString(), e.text?.takeIf { it.isNotBlank() })
                "Answer to ${e.questionId}: " + parts.joinToString(" — ").ifEmpty { e.status?.name?.lowercase().orEmpty() }
            }
            Envelope.REPLY -> "Reply in ${e.conversationId}: ${e.body}"
            Envelope.DISMISS -> "Dismissed ${e.conversationId}"
            else -> e.body ?: item.payload
        }
        e.question != null -> {
            val q = e.question!!
            "Question${if (q.status != QuestionStatus.Pending) " (${q.status.name.lowercase()})" else ""}" to q.title.ifBlank { q.body.lineSequence().firstOrNull().orEmpty() }
        }
        e.conversation != null -> {
            val c = e.conversation!!
            (if (c.waitingForUser && !waiting) "Conversation (your turn)" else "Conversation") to c.title
        }
        else -> "Note" to (e.body ?: item.payload)
    }
}

@Composable
private fun ItemRow(item: InboxItem, waiting: InboxItem?, onClick: () -> Unit) {
    val (kind, title) = describe(item, waiting != null)
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    (if (item.unread) "● " else "") + kind,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (item.unread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(formatTime(item.sentAt), style = MaterialTheme.typography.labelSmall)
            }
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (item.unread) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            waiting?.let { Text(unconfirmedText(it), color = Orange, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
