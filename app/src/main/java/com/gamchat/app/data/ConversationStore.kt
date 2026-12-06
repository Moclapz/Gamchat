package com.gamchat.app.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * File-backed conversation store.
 *
 * One JSON file per conversation under filesDir/conversations. Simple on purpose:
 * a scaffold you can replace with Room without touching the UI.
 */
class ConversationStore(context: Context) {

    private val dir = File(context.filesDir, "conversations").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val _state = MutableStateFlow<List<Conversation>>(emptyList())
    val state: StateFlow<List<Conversation>> = _state.asStateFlow()

    init {
        scope.launch { load() }
    }

    fun get(id: String): Conversation? = _state.value.firstOrNull { it.id == id }

    fun create(): Conversation {
        val now = System.currentTimeMillis()
        val conversation = Conversation(
            id = UUID.randomUUID().toString(),
            title = "New chat",
            createdAt = now,
            updatedAt = now,
            messages = emptyList(),
        )
        _state.value = listOf(conversation) + _state.value
        persist(conversation)
        return conversation
    }

    fun append(id: String, message: ChatMessage) {
        val current = get(id) ?: return
        val title = if (current.messages.none { it.role == ChatMessage.ROLE_USER } &&
            message.role == ChatMessage.ROLE_USER
        ) {
            message.text.take(48).ifBlank { "New chat" }
        } else {
            current.title
        }
        val updated = current.copy(
            title = title,
            updatedAt = System.currentTimeMillis(),
            messages = current.messages + message,
        )
        _state.value = _state.value.map { if (it.id == id) updated else it }
            .sortedByDescending { it.updatedAt }
        persist(updated)
    }

    fun delete(id: String) {
        _state.value = _state.value.filterNot { it.id == id }
        scope.launch {
            runCatching { File(dir, "$id.json").delete() }
        }
    }

    private fun load() {
        val files = dir.listFiles { file -> file.extension == "json" } ?: return
        val loaded = files.mapNotNull { file ->
            runCatching { json.decodeFromString<Conversation>(file.readText()) }.getOrNull()
        }.sortedByDescending { it.updatedAt }
        _state.value = loaded
    }

    private fun persist(conversation: Conversation) {
        scope.launch {
            runCatching {
                File(dir, "${conversation.id}.json").writeText(
                    json.encodeToString(Conversation.serializer(), conversation),
                )
            }
        }
    }
}
