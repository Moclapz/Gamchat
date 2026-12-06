package com.gamchat.app.agent

import com.gamchat.app.data.SettingsStore
import com.gamchat.app.util.arr
import com.gamchat.app.util.asObjectOrNull
import com.gamchat.app.util.obj
import com.gamchat.app.util.str
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

data class WireMessage(
    val role: String,
    val content: String? = null,
    val toolCalls: JsonArray? = null,
    val toolCallId: String? = null,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("role", role)
        if (content == null) put("content", JsonNull) else put("content", content)
        toolCalls?.let { put("tool_calls", it) }
        toolCallId?.let { put("tool_call_id", it) }
    }
}

data class ToolCall(
    val id: String,
    val name: String,
    val arguments: JsonObject,
)

data class StreamResult(
    val text: String,
    val toolCalls: List<ToolCall>,
    val finishReason: String?,
)

/**
 * Minimal OpenAI-compatible streaming client.
 * Works with OpenAI, OpenRouter, Groq, local vLLM, Ollama's OpenAI endpoint, etc.
 */
class AgentClient(private val settings: SettingsStore) {

    private val json = Json { ignoreUnknownKeys = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    suspend fun stream(
        wire: List<WireMessage>,
        tools: List<JsonObject>,
        onDelta: (String) -> Unit,
    ): StreamResult {
        val config = settings.value()
        if (!config.isConfigured) {
            throw IOException("Add an API key in Settings first.")
        }

        val payload = buildJsonObject {
            put("model", config.model)
            put("stream", true)
            put("temperature", 0.4)
            putJsonArray("messages") { wire.forEach { add(it.toJson()) } }
            if (tools.isNotEmpty()) {
                putJsonArray("tools") { tools.forEach { add(it) } }
                put("tool_choice", "auto")
            }
        }

        val base = config.baseUrl.trimEnd('/')
        val request = Request.Builder()
            .url("$base/chat/completions")
            .addHeader("Authorization", "Bearer ${config.apiKey}")
            .addHeader("Accept", "text/event-stream")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()

        val text = StringBuilder()
        val calls = sortedMapOf<Int, PendingCall>()
        var finishReason: String? = null

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val body = response.body?.string().orEmpty().take(500)
                throw IOException("Agent error ${response.code}: $body")
            }
            val source = response.body?.source() ?: throw IOException("Empty response")

            while (true) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                if (data.isEmpty()) continue
                if (data == "[DONE]") break

                val chunk = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: continue
                val choice = chunk.arr("choices")?.firstOrNull()?.asObjectOrNull() ?: continue
                finishReason = choice.str("finish_reason") ?: finishReason
                val delta = choice.obj("delta") ?: continue

                delta.str("content")?.takeIf { it.isNotEmpty() }?.let {
                    text.append(it)
                    onDelta(it)
                }

                delta.arr("tool_calls")?.forEach { element ->
                    val call = element as? JsonObject ?: return@forEach
                    val index = (call["index"] as? JsonPrimitive)?.intOrNull ?: 0
                    val pending = calls.getOrPut(index) { PendingCall() }
                    call.str("id")?.takeIf { it.isNotBlank() }?.let { pending.id = it }
                    val function = call.obj("function") ?: return@forEach
                    function.str("name")?.takeIf { it.isNotBlank() }?.let { pending.name = it }
                    function.str("arguments")?.let { pending.arguments.append(it) }
                }
            }
        }

        val toolCalls = calls.values.filter { it.name.isNotBlank() }.mapIndexed { index, pending ->
            val args = runCatching {
                json.parseToJsonElement(pending.arguments.toString()).jsonObject
            }.getOrDefault(JsonObject(emptyMap()))
            ToolCall(
                id = pending.id.ifBlank { "call_${index}" },
                name = pending.name,
                arguments = args,
            )
        }

        return StreamResult(text.toString(), toolCalls, finishReason)
    }

    fun serializeCalls(calls: List<ToolCall>): JsonArray = buildJsonArray {
        calls.forEach { call ->
            add(
                buildJsonObject {
                    put("id", call.id)
                    put("type", "function")
                    put("function", buildJsonObject {
                        put("name", call.name)
                        put("arguments", call.arguments.toString())
                    })
                },
            )
        }
    }

    private class PendingCall {
        var id: String = ""
        var name: String = ""
        val arguments = StringBuilder()
    }

    private companion object {
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}
