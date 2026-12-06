package com.gamchat.app.tools

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class ToolSpec(
    val name: String,
    val description: String,
    val parameters: JsonObject,
    val requiresApproval: Boolean = false,
    val summary: (JsonObject) -> String = { "Run $name" },
)

fun ToolSpec.toOpenAiTool(): JsonObject = buildJsonObject {
    put("type", "function")
    put(
        "function",
        buildJsonObject {
            put("name", name)
            put("description", description)
            put("parameters", parameters)
        },
    )
}

fun schemaObject(properties: JsonObject, required: List<String> = emptyList()): JsonObject =
    buildJsonObject {
        put("type", "object")
        put("properties", properties)
        put(
            "required",
            kotlinx.serialization.json.buildJsonArray { required.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } },
        )
        put("additionalProperties", false)
    }

fun stringProp(description: String): JsonObject = buildJsonObject {
    put("type", "string")
    put("description", description)
}

fun intProp(description: String): JsonObject = buildJsonObject {
    put("type", "integer")
    put("description", description)
}
