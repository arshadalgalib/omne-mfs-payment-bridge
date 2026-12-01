package com.omneverse.mfspaymentbridge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.omneverse.mfspaymentbridge.data.db.DiagnosticEntity
import com.omneverse.mfspaymentbridge.data.db.TransactionEntity
import com.omneverse.mfspaymentbridge.util.Money

/** Transaction history — every row is a parsed payment SMS stored locally. */
@Composable
fun HistoryScreen(
    transactions: List<TransactionEntity>,
    diagnostics: List<DiagnosticEntity>,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Text("Transaction history", style = MaterialTheme.typography.headlineSmall) }
        if (transactions.isEmpty()) {
            item { Text("No payment SMS detected yet. When bKash/Nagad sends a credit SMS, it will appear here first, then sync to WordPress.") }
        }
        items(transactions, key = { it.id }) { tx ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("${tx.provider.uppercase()}  •  ${tx.txnId}", style = MaterialTheme.typography.titleMedium)
                    Text("Amount: ${Money.formatPoisha(tx.amountPoisha)}")
                    Text("From: ${tx.payerNumber ?: tx.sender}")
                    tx.reference?.let { Text("Ref: $it") }
                    Text("SMS time: ${formatTime(tx.txnTimestampMillis)}")
                    Text("Sync: ${tx.syncStatus}  •  Match: ${tx.matchingStatus}")
                    tx.lastError?.let { Text("Error: $it", color = MaterialTheme.colorScheme.error) }
                    if (tx.retryCount > 0) Text("Retries: ${tx.retryCount}")
                }
            }
        }
        if (diagnostics.isNotEmpty()) {
            item { Text("Unsupported SMS (local diagnostics only — never uploaded)", style = MaterialTheme.typography.titleMedium) }
            items(diagnostics, key = { it.id }) { d ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("From ${d.sender} — ${formatTime(d.receivedMillis)}")
                        Text(d.reason)
                    }
                }
            }
        }
    }
}
