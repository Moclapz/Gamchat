package com.gamchat.app.agent

import com.gamchat.app.data.ChatMessage
import com.gamchat.app.data.ConversationStore
import com.gamchat.app.data.SettingsStore
import com.gamchat.app.tools.ToolRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Runs one user turn:
 *   history + user text -> streamed model -> tool calls -> approval -> tool result -> model ...
 * The final assistant text is persisted; intermediate tool messages stay in memory.
 */
class AgentRepository(
    private val settings: SettingsStore,
    private val conversations: ConversationStore,
    private val tools: ToolRegistry,
) {

    private val client = AgentClient(settings)

    suspend fun send(
        conversationId: String,
        userText: String,
        onDelta: (String) -> Unit,
        onStatus: (String) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val conversation = conversations.get(conversationId)
                ?: error("Conversation not found")

            conversations.append(
                conversationId,
                ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = ChatMessage.ROLE_USER,
                    text = userText,
                    createdAt = System.currentTimeMillis(),
                ),
            )

            val wire = mutableListOf<WireMessage>()
            wire += WireMessage("system", Prompts.system(settings.value().language))
            conversation.messages
                .takeLast(30)
                .filter { it.text.isNotBlank() }
                .forEach { wire += WireMessage(it.role, it.text) }
            wire += WireMessage("user", userText)

            val answer = StringBuilder()
            var rounds = 0

            while (rounds < MAX_TOOL_ROUNDS) {
                rounds++
                val result = client.stream(wire, tools.specs(), onDelta)
                if (result.text.isNotBlank()) answer.append(result.text)
                if (result.toolCalls.isEmpty()) break

                wire += WireMessage(
                    role = "assistant",
                    content = result.text.ifBlank { null },
                    toolCalls = client.serializeCalls(result.toolCalls),
                )

                for (call in result.toolCalls) {
                    onStatus("Using ${call.name}…")
                    val output = tools.execute(call.name, call.arguments)
                    wire += WireMessage(role = "tool", content = output, toolCallId = call.id)
                }
            }

            val finalText = answer.toString().trim().ifBlank { "Done." }
            conversations.append(
                conversationId,
                ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = ChatMessage.ROLE_ASSISTANT,
                    text = finalText,
                    createdAt = System.currentTimeMillis(),
                ),
            )
            Result.success(finalText)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private companion object {
        const val MAX_TOOL_ROUNDS = 4
    }
}
