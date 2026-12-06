package com.gamchat.app.ui.voice

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.gamchat.app.AppContainer
import com.gamchat.app.data.Languages
import com.gamchat.app.ui.chat.ChatViewModel

@Composable
fun VoiceScreen(container: AppContainer, chat: ChatViewModel) {
    val context = LocalContext.current
    val settings by container.settings.state.collectAsState()
    val busy by chat.busy.collectAsState()
    val speaking by chat.speaking.collectAsState()
    val streaming by chat.streaming.collectAsState()
    val chatError by chat.error.collectAsState()

    var listening by remember { mutableStateOf(false) }
    var partial by remember { mutableStateOf("") }
    var transcript by remember { mutableStateOf("") }
    var lastReply by remember { mutableStateOf("") }
    var voiceError by remember { mutableStateOf<String?>(null) }
    var permissionDenied by remember { mutableStateOf(false) }

    fun startListening() {
        permissionDenied = false
        voiceError = null
        chat.clearError()
        chat.stopSpeaking()
        partial = ""
        transcript = ""
        listening = true
        container.asr.listen(
            languageTag = settings.language.bcp47,
            onPartial = { text -> partial = text },
            onResult = { text ->
                listening = false
                partial = ""
                if (text.isNullOrBlank()) {
                    voiceError = "Didn't catch that. Tap the mic and try again."
                } else {
                    transcript = text
                    chat.send(text, speak = true, onReply = { reply -> lastReply = reply })
                }
            },
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startListening()
        } else {
            permissionDenied = true
        }
    }

    DisposableEffect(Unit) {
        onDispose { container.asr.cancel() }
    }

    val granted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED

    val status = when {
        listening -> "Listening…"
        busy -> "Thinking…"
        speaking -> "Speaking…"
        else -> "Tap the mic to talk"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Voice", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Speak in your language. GamChat answers out loud.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            Languages.all.forEach { language ->
                FilterChip(
                    selected = language.code == settings.languageCode,
                    onClick = {
                        container.asr.cancel()
                        listening = false
                        partial = ""
                        container.settings.setLanguage(language.code)
                    },
                    label = { Text(language.nativeName) },
                )
            }
        }

        Spacer(Modifier.height(28.dp))

        Surface(
            onClick = {
                when {
                    listening -> {
                        container.asr.cancel()
                        listening = false
                        partial = ""
                    }
                    busy -> Unit
                    granted -> startListening()
                    else -> permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            shape = CircleShape,
            color = when {
                listening -> MaterialTheme.colorScheme.error
                busy -> MaterialTheme.colorScheme.surfaceVariant
                else -> MaterialTheme.colorScheme.primary
            },
            modifier = Modifier.size(120.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (listening) Icons.Filled.Stop else Icons.Filled.Mic,
                    contentDescription = if (listening) "Stop listening" else "Start listening",
                    tint = when {
                        listening -> MaterialTheme.colorScheme.onError
                        busy -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onPrimary
                    },
                    modifier = Modifier.size(48.dp),
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Text(
            text = status,
            style = MaterialTheme.typography.titleMedium,
            color = if (listening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )

        if (speaking) {
            TextButton(onClick = { chat.stopSpeaking() }) {
                Text("Stop speaking")
            }
        }

        Spacer(Modifier.height(8.dp))

        when {
            partial.isNotBlank() -> Text(
                text = partial,
                style = MaterialTheme.typography.bodyLarge,
                fontStyle = FontStyle.Italic,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            !granted || permissionDenied -> Text(
                text = "Microphone permission is needed for voice input.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )

            else -> Text(
                text = "Speech input uses the device recognizer. Install a voice pack in " +
                    "Models for offline speech output.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(Modifier.height(20.dp))

        transcript.takeIf { it.isNotBlank() }?.let { said ->
            Bubble(title = "You said", text = said, user = true)
            Spacer(Modifier.height(10.dp))
        }

        if (streaming.isNotBlank()) {
            Bubble(title = "GamChat", text = streaming, user = false)
        } else {
            lastReply.takeIf { it.isNotBlank() }?.let { reply ->
                Bubble(title = "GamChat", text = reply, user = false)
            }
        }

        val message = voiceError ?: chatError
        message?.let { text ->
            Spacer(Modifier.height(12.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
            TextButton(
                onClick = {
                    voiceError = null
                    chat.clearError()
                },
            ) {
                Text("Dismiss")
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Bubble(title: String, text: String, user: Boolean) {
    Surface(
        color = if (user) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = if (user) {
                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                },
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = if (user) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
