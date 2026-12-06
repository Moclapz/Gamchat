package com.gamchat.app.tools

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.gamchat.app.util.str
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Device capabilities exposed to the agent as tools.
 * Every method returns a JSON string. Permissions are checked at call time so a
 * denied permission becomes a recoverable tool error, not a crash.
 */
class DeviceTools(private val context: Context) {

    fun timeNow(): String = buildJsonObject {
        put("ok", true)
        put("iso", Instant.now().toString())
        put("zone", ZoneId.systemDefault().id)
        put("local", Instant.now().atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")))
    }.toString()

    fun battery(): String {
        val manager = context.getSystemService(BatteryManager::class.java)
        val level = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        return buildJsonObject {
            put("ok", true)
            put("percent", level)
        }.toString()
    }

    fun searchContacts(args: JsonObject): String {
        requirePerm(Manifest.permission.READ_CONTACTS, "Contacts")?.let { return it }
        val query = args.str("query").orEmpty().ifBlank { return errorJson("missing_args", "query is required") }
        val results = buildJsonArray {
            runCatching {
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ),
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                    arrayOf("%$query%"),
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
                )?.use { cursor ->
                    val nameIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numberIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    var count = 0
                    while (cursor.moveToNext() && count < 5) {
                        add(
                            buildJsonObject {
                                put("name", cursor.getString(nameIndex) ?: "")
                                put("number", cursor.getString(numberIndex) ?: "")
                            },
                        )
                        count++
                    }
                }
            }
        }
        return buildJsonObject {
            put("ok", true)
            put("contacts", results)
        }.toString()
    }

    fun sendSms(args: JsonObject): String {
        val to = args.str("to").orEmpty().trim()
        val body = args.str("body").orEmpty()
        if (to.isBlank() || body.isBlank()) return errorJson("missing_args", "to and body are required")

        val canSend = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS,
        ) == PackageManager.PERMISSION_GRANTED
        val manager = if (canSend) context.getSystemService(SmsManager::class.java) else null

        if (!canSend || manager == null) {
            // No SMS permission (common on Play-distributed builds) or no telephony:
            // open the user's messaging app with the message ready to send.
            return runCatching {
                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$to"))
                    .putExtra("sms_body", body)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                buildJsonObject {
                    put("ok", true)
                    put("method", "composer")
                    put("sent", false)
                    put("message", "Opened the messaging app. The user must tap send.")
                }.toString()
            }.getOrElse { errorJson("sms_failed", it.message ?: "Could not open the messaging app") }
        }

        return runCatching {
            manager.sendTextMessage(to, null, body, null, null)
            buildJsonObject {
                put("ok", true)
                put("method", "sms_manager")
                put("sent", true)
            }.toString()
        }.getOrElse { errorJson("sms_failed", it.message ?: "Could not send SMS") }
    }

    fun call(args: JsonObject): String {
        val number = args.str("number").orEmpty().trim()
        if (number.isBlank()) return errorJson("missing_args", "number is required")

        val canCall = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE,
        ) == PackageManager.PERMISSION_GRANTED
        return runCatching {
            val intent = Intent(
                if (canCall) Intent.ACTION_CALL else Intent.ACTION_DIAL,
                Uri.parse("tel:$number"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            buildJsonObject {
                put("ok", true)
                put("dialed", canCall)
                put("number", number)
            }.toString()
        }.getOrElse { errorJson("call_failed", it.message ?: "Could not start the call") }
    }

    fun createCalendarEvent(args: JsonObject): String {
        val title = args.str("title").orEmpty().ifBlank { return errorJson("missing_args", "title is required") }
        val startMs = parseStart(args.str("start_iso")) ?: return errorJson("missing_args", "start_iso must be ISO-8601")
        val duration = (args.str("duration_minutes")?.toLongOrNull() ?: 60L).coerceIn(5L, 24 * 60L)
        val endMs = startMs + duration * 60_000L
        return runCatching {
            val intent = Intent(Intent.ACTION_INSERT)
                .setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
                .putExtra(CalendarContract.Events.TITLE, title)
                .putExtra(CalendarContract.Events.DESCRIPTION, args.str("description").orEmpty())
                .putExtra(CalendarContract.Events.EVENT_LOCATION, args.str("location").orEmpty())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            buildJsonObject {
                put("ok", true)
                put("opened", "calendar")
                put("start_ms", startMs)
                put("end_ms", endMs)
            }.toString()
        }.getOrElse { errorJson("calendar_failed", it.message ?: "Could not open the calendar") }
    }

    fun listCalendarEvents(args: JsonObject): String {
        requirePerm(Manifest.permission.READ_CALENDAR, "Calendar")?.let { return it }
        val days = (args.str("days")?.toIntOrNull() ?: 7).coerceIn(1, 31)
        val now = System.currentTimeMillis()
        val until = now + days * 24L * 60L * 60L * 1000L
        val events = buildJsonArray {
            runCatching {
                context.contentResolver.query(
                    CalendarContract.Events.CONTENT_URI,
                    arrayOf(CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND, CalendarContract.Events.EVENT_LOCATION),
                    "${CalendarContract.Events.DTSTART} BETWEEN ? AND ?",
                    arrayOf(now.toString(), until.toString()),
                    "${CalendarContract.Events.DTSTART} ASC",
                )?.use { cursor ->
                    val titleIndex = cursor.getColumnIndexOrThrow(CalendarContract.Events.TITLE)
                    val startIndex = cursor.getColumnIndexOrThrow(CalendarContract.Events.DTSTART)
                    val endIndex = cursor.getColumnIndexOrThrow(CalendarContract.Events.DTEND)
                    val placeIndex = cursor.getColumnIndexOrThrow(CalendarContract.Events.EVENT_LOCATION)
                    var count = 0
                    while (cursor.moveToNext() && count < 10) {
                        add(
                            buildJsonObject {
                                put("title", cursor.getString(titleIndex) ?: "")
                                put("start_ms", cursor.getLong(startIndex))
                                put("end_ms", cursor.getLong(endIndex))
                                put("location", cursor.getString(placeIndex) ?: "")
                            },
                        )
                        count++
                    }
                }
            }
        }
        return buildJsonObject {
            put("ok", true)
            put("events", events)
        }.toString()
    }

    fun location(): String {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return errorJson("permission_denied", "Grant location permission in Settings")
        val manager = context.getSystemService(LocationManager::class.java)
            ?: return errorJson("unavailable", "Location is not available")
        val candidates = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        val best = candidates.mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }
        if (best == null) return errorJson("no_fix", "No recent location fix. Open Maps once, then retry.")
        return buildJsonObject {
            put("ok", true)
            put("lat", best.latitude)
            put("lon", best.longitude)
            put("accuracy_m", best.accuracy.toDouble())
            put("provider", best.provider ?: "")
            put("age_s", (System.currentTimeMillis() - best.time) / 1000)
        }.toString()
    }

    fun setAlarm(args: JsonObject): String {
        val hour = args.str("hour")?.toIntOrNull() ?: return errorJson("missing_args", "hour is required")
        val minute = args.str("minute")?.toIntOrNull() ?: 0
        return runCatching {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
                .putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
                .putExtra(AlarmClock.EXTRA_MESSAGE, args.str("label").orEmpty())
                .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            buildJsonObject { put("ok", true); put("alarm", "$hour:$minute") }.toString()
        }.getOrElse { errorJson("alarm_failed", it.message ?: "No alarm app available") }
    }

    fun openApp(args: JsonObject): String {
        val pkg = args.str("package").orEmpty().ifBlank { return errorJson("missing_args", "package is required") }
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: return errorJson("not_found", "No launchable app for $pkg")
        return runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            buildJsonObject { put("ok", true); put("opened", pkg) }.toString()
        }.getOrElse { errorJson("open_failed", it.message ?: "Could not open $pkg") }
    }

    fun shareText(args: JsonObject): String {
        val text = args.str("text").orEmpty().ifBlank { return errorJson("missing_args", "text is required") }
        return runCatching {
            val send = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, text)
            val chooser = Intent.createChooser(send, "Share via").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            buildJsonObject { put("ok", true) }.toString()
        }.getOrElse { errorJson("share_failed", it.message ?: "No share target") }
    }

    private fun parseStart(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        return runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()
            ?: runCatching {
                java.time.LocalDateTime.parse(value)
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
    }

    private fun requirePerm(permission: String, label: String): String? {
        return if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
            null
        } else {
            errorJson("permission_denied", "Grant $label permission in Settings")
        }
    }

    private fun errorJson(code: String, message: String): String = buildJsonObject {
        put("ok", false)
        put("error", code)
        put("message", message)
    }.toString()
}
