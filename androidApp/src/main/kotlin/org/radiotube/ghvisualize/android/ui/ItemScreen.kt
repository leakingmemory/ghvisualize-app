package org.radiotube.ghvisualize.android.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.radiotube.ghvisualize.android.AppViewModel
import org.radiotube.ghvisualize.android.UiState
import org.radiotube.ghvisualize.shared.phone.Desktop
import org.radiotube.ghvisualize.shared.phone.InboxItem
import org.radiotube.ghvisualize.shared.phone.PairingStatus
import org.radiotube.ghvisualize.shared.protocol.Author
import org.radiotube.ghvisualize.shared.protocol.Conversation
import org.radiotube.ghvisualize.shared.protocol.Question
import org.radiotube.ghvisualize.shared.protocol.QuestionContext
import org.radiotube.ghvisualize.shared.protocol.QuestionStatus
import org.radiotube.ghvisualize.shared.protocol.TextAnswer

@Composable
fun ItemScreen(ui: UiState, model: AppViewModel, desktop: Desktop, key: String) {
    val item = desktop.items.firstOrNull { it.key == key }
    LaunchedEffect(desktop.id, key, item?.unread) { if (item?.unread == true) model.markRead(desktop.id, key) }
    // Nothing of a finished one: it shows the desktop's final version.
    val unconfirmed = remember(desktop, key) { desktop.unconfirmed[key].orEmpty() }
    val (kind, title) = item?.let { describe(it, unconfirmed.isNotEmpty()) } ?: ("" to "")
    Page(kind.ifEmpty { "Item" }, ui, model) {
        if (item == null) {
            Text("This item is gone.")
            return@Page
        }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
        Text(
            (if (item.outgoing) "Sent " else "Sent by the desktop ") + formatTime(item.sentAt),
            style = MaterialTheme.typography.bodySmall,
        )
        // Enough to send something: the desktop trusts this phone, and nothing else is going on.
        val canSend = desktop.pairing.status == PairingStatus.Paired && !ui.busy
        val e = item.envelope()
        when {
            item.outgoing -> Text(item.payload, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 12.dp))
            e.question != null -> QuestionView(e.question!!, unconfirmed, model, desktop, canSend)
            e.conversation != null -> ConversationView(e.conversation!!, unconfirmed, model, desktop, canSend)
            else -> NoteView(e.body ?: item.payload, model, desktop, canSend)
        }
    }
}

@Composable
fun ContextView(c: QuestionContext?) {
    c ?: return
    val repo = listOf(c.host, "${c.owner}/${c.name}").filter { it.isNotBlank() && it != "/" }.joinToString(" ")
    Text(repo + (c.pr?.let { " · PR #$it" } ?: ""), style = MaterialTheme.typography.bodySmall)
    for (r in c.refs) Text(r.display(), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun QuestionView(q: Question, unconfirmed: List<InboxItem>, model: AppViewModel, desktop: Desktop, canSend: Boolean) {
    if (q.askedBy.isNotBlank()) Text("Asked by ${q.askedBy}", style = MaterialTheme.typography.bodySmall)
    ContextView(q.context)
    Text(q.body, modifier = Modifier.padding(vertical = 12.dp))
    when {
        q.finished -> {
            Text("Status: ${q.status.name.lowercase()}", style = MaterialTheme.typography.titleSmall)
            q.answer?.let { a ->
                if (a.choices.isNotEmpty()) Text("Chosen: ${a.choices.joinToString()}")
                if (a.text.isNotBlank()) Text(a.text)
            }
        }
        unconfirmed.isNotEmpty() -> Text(unconfirmedText(unconfirmed.last()), style = MaterialTheme.typography.titleSmall)
        else -> AnswerForm(q, model, desktop, canSend)
    }
}

@Composable
private fun AnswerForm(q: Question, model: AppViewModel, desktop: Desktop, canSend: Boolean) {
    var chosen by rememberSaveable(q.id) { mutableStateOf(listOf<String>()) }
    var text by rememberSaveable(q.id) { mutableStateOf("") }
    var problem by rememberSaveable(q.id) { mutableStateOf<String?>(null) }
    for (o in q.options) {
        val on = o.label in chosen
        val toggle = { chosen = if (q.multiple) (if (on) chosen - o.label else chosen + o.label) else listOf(o.label) }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().let {
                if (q.multiple) it.toggleable(on, onValueChange = { toggle() }) else it.selectable(on, onClick = toggle)
            },
        ) {
            if (q.multiple) Checkbox(on, null) else RadioButton(on, null)
            Column(Modifier.padding(start = 8.dp)) {
                Text(o.label)
                if (o.description.isNotBlank()) Text(o.description, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (q.text != TextAnswer.None) {
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth().padding(top = 8.dp),
            label = { Text(if (q.text == TextAnswer.Required) "Answer (required)" else "Answer (optional)") },
            minLines = 3,
        )
    }
    problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Row(Modifier.padding(top = 8.dp)) {
        Button(
            onClick = {
                problem = q.checkAnswer(chosen, text)
                if (problem == null) model.answer(desktop.id, q.id, QuestionStatus.Answered, chosen, text)
            },
            enabled = canSend,
        ) { Text("Answer") }
        OutlinedButton(
            onClick = { model.answer(desktop.id, q.id, QuestionStatus.Declined, emptyList(), text) },
            enabled = canSend,
            modifier = Modifier.padding(start = 8.dp),
        ) { Text("Decline") }
    }
    Text("Declining lets the agent decide itself; the text goes along as the reason.", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ConversationView(c: Conversation, unconfirmed: List<InboxItem>, model: AppViewModel, desktop: Desktop, canSend: Boolean) {
    Text(
        "${c.kind.name} · ${c.status.name.lowercase()}" + (c.takenBy?.let { " · taken by ${it.name}" } ?: ""),
        style = MaterialTheme.typography.bodySmall,
    )
    ContextView(c.context)
    for (m in c.messages) {
        val mine = m.from == Author.User
        Card(
            Modifier.fillMaxWidth().padding(vertical = 4.dp, horizontal = 0.dp).padding(start = if (mine) 32.dp else 0.dp, end = if (mine) 0.dp else 32.dp),
            colors = if (mine) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.cardColors(),
        ) {
            Column(Modifier.padding(10.dp)) {
                Text(
                    (if (mine) "You" else m.name.ifBlank { "Agent" }) + (m.report?.let { " · ${it.name.lowercase()}" } ?: "") + " · ${m.at}",
                    style = MaterialTheme.typography.labelSmall,
                )
                Text(m.body)
                for (a in m.attachments) Text("📎 $a", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    for (s in unconfirmed) {
        Text(
            unconfirmedText(s) + (s.envelope().body?.let { "\n$it" } ?: ""),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    if (!c.finished) {
        var reply by rememberSaveable(c.id) { mutableStateOf("") }
        OutlinedTextField(reply, { reply = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Ask further") }, minLines = 2)
        Row(Modifier.padding(top = 8.dp)) {
            Button(onClick = { model.reply(desktop.id, c.id, reply); reply = "" }, enabled = canSend && reply.isNotBlank()) { Text("Send") }
            OutlinedButton(onClick = { model.dismiss(desktop.id, c.id) }, enabled = canSend, modifier = Modifier.padding(start = 8.dp)) {
                Text("Dismiss")
            }
        }
    }
}

@Composable
private fun NoteView(body: String, model: AppViewModel, desktop: Desktop, canSend: Boolean) {
    Text(body, modifier = Modifier.padding(vertical = 12.dp))
    var reply by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(reply, { reply = it }, Modifier.fillMaxWidth(), label = { Text("Reply") }, minLines = 2)
    Button(
        onClick = { model.sendText(desktop.id, reply); reply = "" },
        enabled = canSend && reply.isNotBlank(),
        modifier = Modifier.padding(top = 8.dp),
    ) { Text("Send") }
}
