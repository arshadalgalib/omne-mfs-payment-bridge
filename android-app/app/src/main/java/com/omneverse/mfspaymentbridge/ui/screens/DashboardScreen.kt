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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.omneverse.mfspaymentbridge.ui.viewmodel.DashboardState
import com.omneverse.mfspaymentbridge.util.Money
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    state: DashboardState,
    hasSmsPermission: Boolean,
    onRequestSmsPermission: () -> Unit,
    onSyncNow: () -> Unit,
    onTestConnection: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("OMNEVERVE Payment Monitor", style = MaterialTheme.typography.headlineSmall)
        if (!hasSmsPermission) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("SMS permission required", style = MaterialTheme.typography.titleMedium)
                    Text("The app needs RECEIVE_SMS to detect bKash/Nagad payment SMS. It never reads your inbox.")
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onRequestSmsPermission) { Text("Grant SMS permission") }
                }
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Connection", style = MaterialTheme.typography.titleMedium)
                Text(if (state.isPaired) "Paired ✓  ${state.siteUrl}" else "Not paired — go to Settings to pair with WordPress.")
                Text("bKash monitoring: ${if (state.bkashEnabled) "ON" else "OFF"}")
                Text("Nagad monitoring: ${if (state.nagadEnabled) "ON" else "OFF"}")
                Text("Last sync: ${formatTime(state.lastSyncMillis)}")
                Text("Last heartbeat: ${formatTime(state.lastHeartbeatMillis)}")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onSyncNow) { Text("Sync now") }
                    OutlinedButton(onClick = onTestConnection) { Text("Test connection") }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("Today", "${state.todayCount} txns\n${Money.formatPoisha(state.todayAmountPoisha)}", Modifier.weight(1f))
            StatCard("Matched", state.matchedCount.toString(), Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("Unmatched / review", state.unmatchedCount.toString(), Modifier.weight(1f))
            StatCard("Pending sync", state.pendingCount.toString(), Modifier.weight(1f))
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Failed sync: ${state.failedCount}", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Failed rows stop after 5 retries and stay in History with their error. " +
                    "Fix the cause (pairing, site URL, network) and tap Sync now. " +
                    "SMS-based matching is not official provider verification — " +
                    "keep automatic order completion off in WordPress unless you have accepted that risk."
                )
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.titleLarge)
        }
    }
}

fun formatTime(millis: Long): String =
    if (millis <= 0) "never"
    else SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(millis))
