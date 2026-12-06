package com.gamchat.app.ui.models

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gamchat.app.AppContainer
import com.gamchat.app.data.Languages
import com.gamchat.app.models.ModelPack
import kotlinx.coroutines.launch

@Composable
fun ModelsScreen(container: AppContainer) {
    val models = container.models
    val catalog by models.catalog.collectAsState()
    val installed by models.installed.collectAsState()
    val progress by models.progress.collectAsState()
    val scope = rememberCoroutineScope()

    var showUrlDialog by remember { mutableStateOf(false) }
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<ModelPack?>(null) }

    val installedIds = installed.map { it.pack.id }.toSet()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Offline models", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Voice packs add on-device speech for a language. The app itself stays " +
                        "small; packs download once and work without a connection.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showUrlDialog = true }) {
                        Text("Install from URL")
                    }
                }
                error?.let { message ->
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        if (catalog.isEmpty()) {
            item("empty") {
                Text(
                    "No model catalog found in assets/model_catalog.json.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        items(catalog, key = { it.id }) { pack ->
            ModelCard(
                pack = pack,
                languageName = Languages.byCode(pack.language).let { "${it.englishName} · ${it.nativeName}" },
                installed = pack.id in installedIds,
                fraction = progress[pack.id],
                onInstall = {
                    error = null
                    scope.launch {
                        models.install(pack).onFailure { throwable ->
                            error = throwable.message ?: "Install failed"
                        }
                    }
                },
                onDelete = { pendingDelete = pack },
            )
        }

        item("footer") {
            Text(
                "Only packs marked for commercial use may ship in a store build. " +
                    "Some research voices (for example Meta MMS) are non-commercial.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text("Install from manifest URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Paste a hosted pack manifest (JSON). Files are SHA-256 verified " +
                            "before they are used.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("https://…/manifest.json") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = url.isNotBlank(),
                    onClick = {
                        val target = url.trim()
                        showUrlDialog = false
                        error = null
                        scope.launch {
                            models.installFromManifestUrl(target).onFailure { throwable ->
                                error = throwable.message ?: "Install failed"
                            }
                        }
                    },
                ) {
                    Text("Install")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUrlDialog = false }) { Text("Cancel") }
            },
        )
    }

    pendingDelete?.let { pack ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${pack.name}?") },
            text = { Text("The pack will be removed from this device. You can download it again later.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        models.delete(pack.id)
                        pendingDelete = null
                    },
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ModelCard(
    pack: ModelPack,
    languageName: String,
    installed: Boolean,
    fraction: Float?,
    onInstall: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(pack.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "$languageName · ${pack.type.uppercase()} · ${pack.downloadSizeMb} MB",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (installed) {
                    Text(
                        "Installed",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Text(
                pack.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            if (!pack.commercialUse) {
                Text(
                    "License check required before store release",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            when {
                fraction != null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { fraction.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "${(fraction * 100).toInt()}% · ${pack.downloadSizeMb} MB",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }

                installed -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDelete) { Text("Delete") }
                    }
                }

                else -> {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            enabled = pack.available &&
                                pack.files.isNotEmpty() &&
                                pack.files.all { it.url.isNotBlank() },
                            onClick = onInstall,
                        ) {
                            Text("Install")
                        }
                        if (!pack.available || pack.files.isEmpty()) {
                            Spacer(Modifier.width(2.dp))
                            Text(
                                "Not published yet",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
