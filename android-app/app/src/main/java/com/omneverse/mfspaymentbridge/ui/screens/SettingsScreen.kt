package com.omneverse.mfspaymentbridge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.omneverse.mfspaymentbridge.data.AppSettings

/**
 * Settings — real flows, no placeholders:
 * site URL + pairing, provider toggles, sender allow-lists, auto-sync,
 * unlink/revoke. No bKash/Nagad PIN, OTP or password is ever asked for.
 */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    isPaired: Boolean,
    onPair: (siteUrl: String, code: String) -> Unit,
    onSaveSettings: ((AppSettings) -> AppSettings) -> Unit,
    onTestConnection: () -> Unit,
    onRevoke: () -> Unit,
) {
    var siteUrl by remember(settings.siteUrl) { mutableStateOf(settings.siteUrl) }
    var pairingCode by remember { mutableStateOf("") }
    var bkashSenders by remember(settings.bkashSenders) { mutableStateOf(settings.bkashSenders) }
    var nagadSenders by remember(settings.nagadSenders) { mutableStateOf(settings.nagadSenders) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("WordPress pairing", style = MaterialTheme.typography.titleMedium)
                Text(if (isPaired) "Status: Paired ✓" else "Status: Not paired")
                OutlinedTextField(
                    value = siteUrl, onValueChange = { siteUrl = it },
                    label = { Text("Site URL (https://…)") }, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = pairingCode, onValueChange = { pairingCode = it },
                    label = { Text("One-time pairing code (from WP admin)") }, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onPair(siteUrl, pairingCode) }) { Text("Pair device") }
                    OutlinedButton(onClick = onTestConnection, enabled = isPaired) { Text("Test connection") }
                }
                Text("Pairing: generate a one-time code in WordPress admin → OMNEVERVE → Devices, enter it here once. The device secret is stored in Android Keystore-backed storage.")
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("SMS monitoring", style = MaterialTheme.typography.titleMedium)
                ToggleRow("bKash monitoring", settings.bkashEnabled) {
                    onSaveSettings { it.copy(bkashEnabled = it.bkashEnabled.not()) }
                }
                ToggleRow("Nagad monitoring", settings.nagadEnabled) {
                    onSaveSettings { it.copy(nagadEnabled = it.nagadEnabled.not()) }
                }
                OutlinedTextField(
                    value = bkashSenders, onValueChange = { bkashSenders = it },
                    label = { Text("bKash sender IDs (comma-separated)") }, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = nagadSenders, onValueChange = { nagadSenders = it },
                    label = { Text("Nagad sender IDs (comma-separated)") }, modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = {
                    onSaveSettings { it.copy(siteUrl = siteUrl.trim(), bkashSenders = bkashSenders, nagadSenders = nagadSenders) }
                }) { Text("Save settings") }
                Text("Only SMS from these sender IDs are parsed. Confirm the exact sender IDs on your phone — they can vary by operator.")
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sync", style = MaterialTheme.typography.titleMedium)
                ToggleRow("Auto-sync when online", settings.autoSync) {
                    onSaveSettings { it.copy(autoSync = it.autoSync.not()) }
                }
                Text("Pending transactions are stored in the local database and retried with exponential backoff (max 5 attempts).")
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Unlink device", style = MaterialTheme.typography.titleMedium)
                Text("Revokes this device on the server (when online) and wipes its credential from this phone.")
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onRevoke, enabled = isPaired) { Text("Revoke & unlink") }
            }
        }
        Text("Privacy: only parsed payment fields are uploaded. Raw SMS bodies, OTPs and unrelated messages never leave this phone.")
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onToggle: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label)
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}
