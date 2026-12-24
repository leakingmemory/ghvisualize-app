package org.radiotube.ghvisualize.android.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import org.radiotube.ghvisualize.android.AppViewModel
import org.radiotube.ghvisualize.android.Route
import org.radiotube.ghvisualize.android.UiState
import org.radiotube.ghvisualize.shared.phone.Desktop
import org.radiotube.ghvisualize.shared.phone.MAX_NAME
import org.radiotube.ghvisualize.shared.phone.PairingStatus
import org.radiotube.ghvisualize.shared.phone.cleanName
import org.radiotube.ghvisualize.shared.s3.S3Credentials

@Composable
fun PairingScreen(ui: UiState, model: AppViewModel) {
    Page("Pairing", ui, model) {
        SectionTitle("This phone")
        Text("Its fingerprint, to compare with what the desktop shows:", style = MaterialTheme.typography.bodyMedium)
        Fingerprint(ui.fingerprint)

        val desktop = ui.desktop
        val pending = ui.pendingOffer
        when {
            pending != null -> {
                SectionTitle("Pairing code")
                Text("Desktop: ${pending.fingerprintText()}", style = MaterialTheme.typography.bodySmall)
                Text("Bucket: ${pending.bucket} (${pending.region})", style = MaterialTheme.typography.bodySmall)
                Text(
                    "The code carries no bucket keys. Enter this phone's own keys (best an IAM user limited to " +
                        "this bucket, or to the pairing's folder ${pending.prefix}).",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
                var ak by rememberSaveable { mutableStateOf("") }
                var sk by rememberSaveable { mutableStateOf("") }
                OutlinedTextField(ak, { ak = it }, Modifier.fillMaxWidth(), label = { Text("Access key") }, singleLine = true)
                OutlinedTextField(
                    sk, { sk = it }, Modifier.fillMaxWidth(), label = { Text("Secret key") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Button(
                    onClick = { model.pair(pending, S3Credentials(ak.trim(), sk.trim())) },
                    enabled = ak.isNotBlank() && sk.isNotBlank() && !ui.busy,
                    modifier = Modifier.padding(top = 8.dp),
                ) { Text("Pair") }
            }
            desktop != null -> DesktopView(ui, model, desktop)
        }

        SectionTitle(if (desktop == null) "Pair with a desktop" else "Pair another desktop")
        Text(
            "On the desktop: Settings → Phone pairing… → Show pairing code. Then scan it, or paste the code " +
                "the desktop copies as text." +
                if (desktop == null) "" else " The ones paired already stay. The code of one of them pairs with it again and keeps its messages.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = { model.open(Route.Scanner) }, enabled = !ui.busy, modifier = Modifier.padding(vertical = 8.dp)) {
            Text("Scan pairing code")
        }
        var code by rememberSaveable { mutableStateOf("") }
        Row(Modifier.fillMaxWidth()) {
            OutlinedTextField(
                code, { code = it }, Modifier.weight(1f), label = { Text("…or paste the code") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), // it holds a secret
            )
            OutlinedButton(
                onClick = { model.codeEntered(code); code = "" },
                enabled = code.isNotBlank() && !ui.busy,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp),
            ) { Text("Use") }
        }
    }
}

/** The open desktop: what it is called, its key, the pairing, and the way to end that. */
@Composable
private fun DesktopView(ui: UiState, model: AppViewModel, desktop: Desktop) {
    val pairing = desktop.pairing
    SectionTitle(if (ui.state.desktops.size > 1) "Open desktop: ${desktop.label}" else "Desktop")
    Fingerprint(desktop.id)
    Text("Folder in the bucket: ${pairing.prefix}", style = MaterialTheme.typography.bodySmall)
    if (pairing.status == PairingStatus.Requested) {
        Text(
            "Requested ${formatTime(pairing.requestedAt)}. On the desktop, check that the phone's " +
                "fingerprint there is exactly the one above, then choose \"Trust this phone\".",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp),
        )
    } else {
        Text("Paired ${pairing.pairedAt?.let(::formatTime) ?: ""}.", Modifier.padding(top = 8.dp))
    }
    var name by rememberSaveable(desktop.name) { mutableStateOf(desktop.name) }
    Row(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            name, { name = it.take(MAX_NAME) }, Modifier.weight(1f),
            label = { Text("Your name for it") }, supportingText = { Text("Only on this phone.") }, singleLine = true,
        )
        OutlinedButton(
            onClick = { model.rename(desktop.id, name) },
            enabled = cleanName(name) != desktop.name && !ui.busy,
            modifier = Modifier.padding(start = 8.dp, top = 8.dp),
        ) { Text("Save") }
    }
    var ask by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { ask = true }, enabled = !ui.busy, modifier = Modifier.padding(top = 8.dp)) { Text("Unpair") }
    if (ask) {
        Confirm(
            "Unpair ${desktop.label}?",
            "This phone forgets the desktop ${desktop.shortFingerprint} with everything that came from it, and what it has not got from " +
                "this phone yet. Other desktops stay. If you pair with it again, it sends only what has changed since.",
            "Unpair", "Keep",
            onYes = { ask = false; model.unpair(desktop.id) },
            onNo = { ask = false },
        )
    }
}

/** Instead of everything else, when the saved data cannot be read: it is not replaced unless the user says so. */
@Composable
fun UnreadableScreen(ui: UiState, model: AppViewModel) {
    var ask by rememberSaveable { mutableStateOf(false) }
    Page("ghvisualize", ui, model, top = true) {
        SectionTitle("The saved data could not be read")
        Text("Reason: ${ui.unreadable}", style = MaterialTheme.typography.bodyMedium)
        Text(
            "Nothing was changed. It holds this phone's identity, its desktops and their messages. Restarting the phone or " +
                "installing the newest version of the app may help.",
            modifier = Modifier.padding(vertical = 8.dp),
        )
        Row {
            Button(onClick = model::readAgain) { Text("Try again") }
            OutlinedButton(onClick = { ask = true }, Modifier.padding(start = 8.dp)) { Text("Start afresh") }
        }
    }
    if (ask) {
        Confirm(
            "Start afresh?",
            "The phone gets a new identity and must be paired with each desktop again. The old data is kept in the app's folder under another name.",
            "Start afresh", "Cancel",
            onYes = { ask = false; model.startAfresh() },
            onNo = { ask = false },
        )
    }
}
