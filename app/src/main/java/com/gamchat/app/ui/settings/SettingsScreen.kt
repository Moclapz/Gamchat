package com.gamchat.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.gamchat.app.AppContainer
import com.gamchat.app.data.Languages
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(container: AppContainer) {
    val settings by container.settings.state.collectAsState()
    val installedPacks by container.models.installed.collectAsState()
    val scope = rememberCoroutineScope()

    var baseUrl by rememberSaveable(settings.baseUrl) { mutableStateOf(settings.baseUrl) }
    var apiKey by rememberSaveable(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var model by rememberSaveable(settings.model) { mutableStateOf(settings.model) }
    var language by rememberSaveable(settings.languageCode) { mutableStateOf(settings.languageCode) }
    var autoSpeak by rememberSaveable(settings.autoSpeak) { mutableStateOf(settings.autoSpeak) }
    var showKey by rememberSaveable { mutableStateOf(false) }

    var testResult by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    val permissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { }

    val toolPermissions = arrayOf(
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.READ_CALENDAR,
        Manifest.permission.WRITE_CALENDAR,
        Manifest.permission.SEND_SMS,
        Manifest.permission.CALL_PHONE,
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    val dirty = baseUrl != settings.baseUrl ||
        apiKey != settings.apiKey ||
        model != settings.model ||
        language != settings.languageCode ||
        autoSpeak != settings.autoSpeak

    fun save() {
        val url = baseUrl.trim()
        val key = apiKey.trim()
        val name = model.trim()
        container.settings.update {
            it.copy(
                baseUrl = url,
                apiKey = key,
                model = name,
                languageCode = language,
                autoSpeak = autoSpeak,
            )
        }
        baseUrl = url
        apiKey = key
        model = name
        testResult = "Saved."
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Agent", style = MaterialTheme.typography.titleMedium)

        Text(
            "Any OpenAI-compatible API works: OpenAI, OpenRouter, Groq, Together, " +
                "Fireworks, Ollama, vLLM or your own gateway.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = { Text("Base URL") },
            placeholder = { Text("https://api.openai.com/v1") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("API key") },
            singleLine = true,
            visualTransformation = if (showKey) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                TextButton(onClick = { showKey = !showKey }) {
                    Text(if (showKey) "Hide" else "Show")
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            label = { Text("Model") },
            placeholder = { Text("gpt-4o-mini") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                enabled = baseUrl.isNotBlank() && !testing,
                onClick = {
                    testing = true
                    testResult = null
                    scope.launch {
                        testResult = probe(baseUrl, apiKey)
                        testing = false
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
                Text(if (testing) "Checking…" else "Test connection")
            }
            Button(
                enabled = dirty,
                onClick = { save() },
                modifier = Modifier.weight(1f),
            ) {
                Text("Save")
            }
        }

        testResult?.let { message ->
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        Text("Voice", style = MaterialTheme.typography.titleMedium)

        Text(
            "The agent replies in the selected language. Voice input uses the device " +
                "recognizer; voice output prefers an installed on-device pack.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text("Default language", style = MaterialTheme.typography.labelLarge)

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Languages.all.forEach { option ->
                FilterChip(
                    selected = option.code == language,
                    onClick = { language = option.code },
                    label = { Text(option.englishName) },
                )
            }
        }

        val hasVoicePack = installedPacks.any { it.pack.isTts && it.pack.language == language }
        if (!hasVoicePack) {
            Text(
                "No on-device voice pack installed for " +
                    Languages.byCode(language).englishName +
                    ". Install one in Models; otherwise replies use the device TTS, which " +
                    "may not support this language.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Speak replies automatically", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "In voice mode, read each answer aloud when it arrives.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = autoSpeak, onCheckedChange = { autoSpeak = it })
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        Text("Device tools", style = MaterialTheme.typography.titleMedium)

        Text(
            "GamChat can search contacts, read the calendar, create events, send SMS, " +
                "place calls, read location and set alarms. Each capability stays off until " +
                "you grant its permission, and every write action shows an approval card.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedButton(
            onClick = { permissionsLauncher.launch(toolPermissions) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Grant tool permissions")
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        Text("Privacy", style = MaterialTheme.typography.titleMedium)

        Text(
            "The API key is encrypted with a key held in the Android Keystore and is " +
                "never backed up. Conversations stay in this app's private storage. " +
                "Tool calls are sent to your chosen model provider, so review its data policy.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(24.dp))
    }
}

private suspend fun probe(baseUrl: String, apiKey: String): String = withContext(Dispatchers.IO) {
    runCatching {
        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url(baseUrl.trim().trimEnd('/') + "/models")
            .addHeader("Authorization", "Bearer ${apiKey.trim()}")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                "Connection OK (HTTP ${response.code})."
            } else {
                "Server answered HTTP ${response.code}. Check the key, URL and model."
            }
        }
    }.getOrElse { throwable ->
        "Failed: ${throwable.message ?: throwable.javaClass.simpleName}"
    }
}
