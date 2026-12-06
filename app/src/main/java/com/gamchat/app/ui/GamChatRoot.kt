package com.gamchat.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gamchat.app.AppContainer
import com.gamchat.app.tools.ApprovalRequest
import com.gamchat.app.ui.chat.ChatScreen
import com.gamchat.app.ui.chat.ChatViewModel
import com.gamchat.app.ui.models.ModelsScreen
import com.gamchat.app.ui.settings.SettingsScreen
import com.gamchat.app.ui.voice.VoiceScreen

private enum class Tab(val label: String, val icon: ImageVector) {
    Chat("Chat", Icons.Filled.Chat),
    Voice("Voice", Icons.Filled.Mic),
    Models("Models", Icons.Filled.Download),
    Settings("Settings", Icons.Filled.Settings),
}

@Composable
fun GamChatRoot(container: AppContainer) {
    val factory = remember(container) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ChatViewModel(container) as T
            }
        }
    }
    val chat: ChatViewModel = viewModel(factory = factory)

    var tab by rememberSaveable { mutableStateOf(Tab.Chat) }
    val approval by container.approvals.pending.collectAsState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { entry ->
                    NavigationBarItem(
                        selected = tab == entry,
                        onClick = { tab = entry },
                        icon = { Icon(entry.icon, contentDescription = entry.label) },
                        label = { Text(entry.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (tab) {
                Tab.Chat -> ChatScreen(container, chat)
                Tab.Voice -> VoiceScreen(container, chat)
                Tab.Models -> ModelsScreen(container)
                Tab.Settings -> SettingsScreen(container)
            }
        }
    }

    approval?.let { request ->
        ApprovalDialog(request) { approved ->
            container.approvals.resolve(approved)
        }
    }
}

@Composable
private fun ApprovalDialog(request: ApprovalRequest, onDecision: (Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { onDecision(false) },
        title = { Text("Approve action?") },
        text = {
            androidx.compose.foundation.layout.Column(
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                Text(request.summary, style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Tool: ${request.tool}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    request.args.toString().take(400),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "The app will not run this action unless you approve.",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onDecision(true) }) { Text("Approve") }
        },
        dismissButton = {
            TextButton(onClick = { onDecision(false) }) { Text("Deny") }
        },
    )
}
