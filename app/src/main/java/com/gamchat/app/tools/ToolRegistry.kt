package com.gamchat.app.tools

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class ToolRegistry(
    private val device: DeviceTools,
    private val approvals: ApprovalManager,
) {

    private class Entry(val spec: ToolSpec, val handler: suspend (JsonObject) -> String)

    private val entries: Map<String, Entry> = buildMap {
        fun register(spec: ToolSpec, handler: suspend (JsonObject) -> String) {
            put(spec.name, Entry(spec, handler))
        }

        register(
            ToolSpec(
                name = "time_now",
                description = "Current local date and time in The Gambia.",
                parameters = schemaObject(buildJsonObject { }),
                summary = { "Read the current time" },
            ),
        ) { device.timeNow() }

        register(
            ToolSpec(
                name = "device_battery",
                description = "Battery percentage of this phone.",
                parameters = schemaObject(buildJsonObject { }),
                summary = { "Read battery level" },
            ),
        ) { device.battery() }

        register(
            ToolSpec(
                name = "contacts_search",
                description = "Search the user's contacts by name. Returns at most five name/number pairs.",
                parameters = schemaObject(
                    buildJsonObject { put("query", stringProp("Name or part of a name")) },
                    required = listOf("query"),
                ),
                summary = { args -> "Search contacts for \"${args["query"]?.toString()?.trim('"').orEmpty()}\"" },
            ),
        ) { args -> device.searchContacts(args) }

        register(
            ToolSpec(
                name = "sms_send",
                description = "Send an SMS or open the messaging app with the message pre-filled. Requires explicit user approval in the app.",
                parameters = schemaObject(
                    buildJsonObject {
                        put("to", stringProp("Phone number in international format, e.g. +2207xxxxxxx"))
                        put("body", stringProp("Message text"))
                    },
                    required = listOf("to", "body"),
                ),
                requiresApproval = true,
                summary = { args -> "Send an SMS to ${args["to"]?.toString()?.trim('"').orEmpty()}" },
            ),
        ) { args -> device.sendSms(args) }

        register(
            ToolSpec(
                name = "phone_call",
                description = "Open the dialer with a number, or place the call when phone permission is granted. Requires explicit user approval.",
                parameters = schemaObject(
                    buildJsonObject { put("number", stringProp("Phone number in international format")) },
                    required = listOf("number"),
                ),
                requiresApproval = true,
                summary = { args -> "Call ${args["number"]?.toString()?.trim('"').orEmpty()}" },
            ),
        ) { args -> device.call(args) }

        register(
            ToolSpec(
                name = "calendar_create_event",
                description = "Open the calendar with a prefilled event for the user to save. Requires approval.",
                parameters = schemaObject(
                    buildJsonObject {
                        put("title", stringProp("Event title"))
                        put("start_iso", stringProp("Start time, ISO-8601, e.g. 2026-12-07T18:00:00"))
                        put("duration_minutes", stringProp("Duration in minutes, default 60"))
                        put("location", stringProp("Optional location"))
                        put("description", stringProp("Optional notes"))
                    },
                    required = listOf("title", "start_iso"),
                ),
                requiresApproval = true,
                summary = { args -> "Create calendar event \"${args["title"]?.toString()?.trim('"').orEmpty()}\"" },
            ),
        ) { args -> device.createCalendarEvent(args) }

        register(
            ToolSpec(
                name = "calendar_list_events",
                description = "List upcoming calendar events for the next days.",
                parameters = schemaObject(
                    buildJsonObject { put("days", stringProp("How many days ahead, default 7")) },
                ),
                summary = { "Read upcoming calendar events" },
            ),
        ) { args -> device.listCalendarEvents(args) }

        register(
            ToolSpec(
                name = "location_get",
                description = "Last known device location (latitude, longitude, accuracy).",
                parameters = schemaObject(buildJsonObject { }),
                summary = { "Read current location" },
            ),
        ) { device.location() }

        register(
            ToolSpec(
                name = "alarm_set",
                description = "Set an alarm on the device.",
                parameters = schemaObject(
                    buildJsonObject {
                        put("hour", stringProp("Hour 0-23"))
                        put("minute", stringProp("Minute 0-59"))
                        put("label", stringProp("Optional alarm label"))
                    },
                    required = listOf("hour"),
                ),
                summary = { args -> "Set an alarm for ${args["hour"]?.toString()?.trim('"').orEmpty()}:${args["minute"]?.toString()?.trim('"').orEmpty().ifEmpty { "00" }}" },
            ),
        ) { args -> device.setAlarm(args) }

        register(
            ToolSpec(
                name = "app_open",
                description = "Open another app by Android package name.",
                parameters = schemaObject(
                    buildJsonObject { put("package", stringProp("Android package name, e.g. com.whatsapp")) },
                    required = listOf("package"),
                ),
                summary = { args -> "Open app ${args["package"]?.toString()?.trim('"').orEmpty()}" },
            ),
        ) { args -> device.openApp(args) }

        register(
            ToolSpec(
                name = "share_text",
                description = "Open the Android share sheet with text.",
                parameters = schemaObject(
                    buildJsonObject { put("text", stringProp("Text to share")) },
                    required = listOf("text"),
                ),
                summary = { "Share text using another app" },
            ),
        ) { args -> device.shareText(args) }
    }

    fun specs(): List<JsonObject> = entries.values.map { it.spec.toOpenAiTool() }

    suspend fun execute(name: String, args: JsonObject): String {
        val entry = entries[name] ?: return buildJsonObject {
            put("ok", false)
            put("error", "unknown_tool")
            put("message", "Unknown tool $name")
        }.toString()

        if (entry.spec.requiresApproval) {
            val approved = approvals.request(entry.spec.name, entry.spec.summary(args), args)
            if (!approved) {
                return buildJsonObject {
                    put("ok", false)
                    put("error", "denied_by_user")
                    put("message", "The user denied this action.")
                }.toString()
            }
        }

        return runCatching { entry.handler(args) }.getOrElse { throwable ->
            buildJsonObject {
                put("ok", false)
                put("error", "tool_failed")
                put("message", throwable.message ?: throwable.javaClass.simpleName)
            }.toString()
        }
    }
}
