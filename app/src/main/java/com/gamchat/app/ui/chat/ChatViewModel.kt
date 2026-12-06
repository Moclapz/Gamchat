package com.gamchat.app.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gamchat.app.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class ChatViewModel(private val container: AppContainer) : ViewModel() {

    val conversations = container.conversations.state

    var selectedId by mutableStateOf<String?>(null)
        private set

    val streaming = MutableStateFlow("")
    val status = MutableStateFlow<String?>(null)
    val error = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    val speaking = MutableStateFlow(false)

    fun select(id: String) {
        selectedId = id
    }

    fun newChat() {
        selectedId = container.conversations.create().id
        streaming.value = ""
        status.value = null
        error.value = null
    }

    fun clearError() {
        error.value = null
    }

    /**
     * Sends one user turn. [speak] reads the final answer aloud with the best
     * installed voice (on-device pack first, platform TTS second).
     */
    fun send(
        text: String,
        speak: Boolean = false,
        onReply: ((String) -> Unit)? = null,
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || busy.value) return

        val id = selectedId
            ?: conversations.value.firstOrNull()?.id
            ?: container.conversations.create().id
        selectedId = id
        streaming.value = ""
        status.value = null
        error.value = null

        viewModelScope.launch {
            busy.value = true
            val result = container.agent.send(
                conversationId = id,
                userText = trimmed,
                onDelta = { delta -> streaming.value = streaming.value + delta },
                onStatus = { label -> status.value = label },
            )
            busy.value = false
            streaming.value = ""
            status.value = null

            result.onFailure { throwable ->
                error.value = throwable.message ?: "Request failed"
            }

            result.onSuccess { reply ->
                onReply?.invoke(reply)
                val config = container.settings.value()
                if (speak && config.autoSpeak) {
                    speaking.value = true
                    try {
                        container.tts.speak(reply, config.language)
                    } finally {
                        speaking.value = false
                    }
                }
            }
        }
    }

    fun stopSpeaking() {
        container.tts.stop()
        speaking.value = false
    }

    override fun onCleared() {
        container.tts.stop()
        super.onCleared()
    }
}
