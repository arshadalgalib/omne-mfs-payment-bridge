package com.omneverse.mfspaymentbridge

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.omneverse.mfspaymentbridge.ui.screens.DashboardScreen
import com.omneverse.mfspaymentbridge.ui.screens.HistoryScreen
import com.omneverse.mfspaymentbridge.ui.screens.SettingsScreen
import com.omneverse.mfspaymentbridge.ui.theme.Theme
import com.omneverse.mfspaymentbridge.ui.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    private var hasSmsPermission by mutableStateOf(false)

    private val smsPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasSmsPermission = granted }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hasSmsPermission = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECEIVE_SMS
        ) == PackageManager.PERMISSION_GRANTED

        setContent {
            Theme {
                val snackbarHostState = remember { SnackbarHostState() }
                val dashboard by viewModel.dashboard.collectAsState()
                val settings by viewModel.settings.collectAsState()
                val transactions by viewModel.transactions.collectAsState()
                val diagnostics by viewModel.diagnostics.collectAsState()
                val paired by viewModel.paired.collectAsState()
                val message by viewModel.message.collectAsState()
                var tab by remember { mutableStateOf(0) }

                LaunchedEffect(message) {
                    message?.let {
                        snackbarHostState.showSnackbar(it.text)
                        viewModel.clearMessage()
                    }
                }

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(selected = tab == 0, onClick = { tab = 0 },
                                icon = { Icon(Icons.Default.Dashboard, contentDescription = null) }, label = { Text("Dashboard") })
                            NavigationBarItem(selected = tab == 1, onClick = { tab = 1 },
                                icon = { Icon(Icons.Default.History, contentDescription = null) }, label = { Text("History") })
                            NavigationBarItem(selected = tab == 2, onClick = { tab = 2 },
                                icon = { Icon(Icons.Default.Settings, contentDescription = null) }, label = { Text("Settings") })
                        }
                    }
                ) { padding ->
                    androidx.compose.foundation.layout.Box(Modifier.padding(padding)) {
                    when (tab) {
                        0 -> DashboardScreen(
                            state = dashboard,
                            hasSmsPermission = hasSmsPermission,
                            onRequestSmsPermission = { smsPermissionLauncher.launch(Manifest.permission.RECEIVE_SMS) },
                            onSyncNow = { viewModel.syncNow() },
                            onTestConnection = { viewModel.testConnection() },
                        )
                        1 -> HistoryScreen(transactions = transactions, diagnostics = diagnostics)
                        2 -> SettingsScreen(
                            settings = settings,
                            isPaired = paired,
                            onPair = { url, code -> viewModel.pair(url, code) },
                            onSaveSettings = { viewModel.saveSettings(it) },
                            onTestConnection = { viewModel.testConnection() },
                            onRevoke = { viewModel.revokeAndUnlink() },
                        )
                    }
                    }
                    }
                }
            }
        }
    }
}
