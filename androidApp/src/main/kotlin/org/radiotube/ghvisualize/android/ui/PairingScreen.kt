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
import org.radiotube.ghvisualize.shared.phone.PairingStatus
import org.radiotube.ghvisualize.shared.s3.S3Credentials

@Composable
fun PairingScreen(ui: UiState, model: AppViewModel) {
    Page("Pairing", ui, model) {
        SectionTitle("This phone")
        Text("Its fingerprint, to compare with what the desktop shows:", style = MaterialTheme.typography.bodyMedium)
        Fingerprint(ui.fingerprint)

        val pairing = ui.state.pairing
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
            pairing != null -> {
                SectionTitle("Desktop")
                Fingerprint(pairing.desktopFingerprint)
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
                OutlinedButton(onClick = model::unpair, enabled = !ui.busy, modifier = Modifier.padding(top = 8.dp)) {
                    Text("Unpair")
                }
            }
        }

        SectionTitle(if (pairing == null) "Pair with a desktop" else "Pair again")
        Text(
            "On the desktop: Settings → Phone pairing… → Show pairing code. Then scan it, or paste the code " +
                "the desktop copies as text.",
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
