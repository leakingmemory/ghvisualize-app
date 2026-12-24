package org.radiotube.ghvisualize.android.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import org.radiotube.ghvisualize.android.AppViewModel
import org.radiotube.ghvisualize.android.UiState
import org.radiotube.ghvisualize.shared.s3.BucketSettings

@Composable
fun SettingsScreen(ui: UiState, model: AppViewModel) {
    Page("Settings", ui, model) {
        // Each desktop has its own; without one, they are for pairing.
        val desktop = ui.desktop
        val access = desktop?.access ?: ui.state.access
        val saved = access.bucket
        var endpoint by rememberSaveable(saved) { mutableStateOf(saved.endpoint) }
        var region by rememberSaveable(saved) { mutableStateOf(saved.region) }
        var bucket by rememberSaveable(saved) { mutableStateOf(saved.bucket) }
        var pathStyle by rememberSaveable(saved) { mutableStateOf(saved.pathStyle) }
        var accessKey by rememberSaveable(access.credentials) { mutableStateOf(access.credentials?.accessKey ?: "") }
        // The secret is never shown again; leave it empty to keep the saved one.
        var secretKey by rememberSaveable { mutableStateOf("") }

        SectionTitle(if (ui.state.desktops.size > 1) "Bucket of ${desktop?.label}" else "Bucket")
        Text(
            "Filled in by the pairing code. The phone should have its own keys: an IAM user (or R2/B2/MinIO " +
                "key) limited to this bucket, or better to the pairing's folder.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(endpoint, { endpoint = it }, Modifier.fillMaxWidth(), label = { Text("Endpoint") },
            placeholder = { Text("https://s3.eu-north-1.amazonaws.com") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        OutlinedTextField(region, { region = it }, Modifier.fillMaxWidth(), label = { Text("Region") }, singleLine = true)
        OutlinedTextField(bucket, { bucket = it }, Modifier.fillMaxWidth(), label = { Text("Bucket") }, singleLine = true)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
            Switch(pathStyle, { pathStyle = it })
            Text("Path-style URLs (MinIO, some others)", Modifier.padding(start = 8.dp))
        }
        OutlinedTextField(accessKey, { accessKey = it }, Modifier.fillMaxWidth(), label = { Text("Access key") }, singleLine = true)
        OutlinedTextField(
            secretKey, { secretKey = it }, Modifier.fillMaxWidth(),
            label = { Text(if (access.credentials != null) "Secret key (saved; type to replace)" else "Secret key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        Text(
            "Saved encrypted with a key in the Android Keystore.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(Modifier.padding(top = 8.dp)) {
            Button(
                onClick = {
                    val secret = secretKey.ifBlank { access.credentials?.secretKey ?: "" }
                    model.saveSettings(desktop?.id, BucketSettings(endpoint.trim(), region.trim(), bucket.trim(), pathStyle), accessKey, secret)
                    secretKey = ""
                },
                enabled = !ui.busy,
            ) { Text("Save") }
            OutlinedButton(
                onClick = { model.testConnection(desktop?.id) },
                enabled = !ui.busy && access.credentials != null,
                modifier = Modifier.padding(start = 8.dp),
            ) { Text("Test connection") }
        }
        Text(
            "Test connection writes, lists, reads and deletes a small object (in the pairing's folder when paired).",
            style = MaterialTheme.typography.bodySmall,
        )

        SectionTitle("This phone")
        Fingerprint(ui.fingerprint)
        Text(
            "Its instance key (Ed25519 + ML-DSA-65) and receiving keys (X-Wing) stay on the phone, encrypted.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
