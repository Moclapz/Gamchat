package com.gamchat.app.tools

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred

data class ApprovalRequest(
    val id: String,
    val tool: String,
    val summary: String,
    val args: JsonObject,
)

/**
 * Pauses a tool call until the user taps approve or deny in the UI.
 * One request at a time; additional calls wait.
 */
class ApprovalManager {

    private val mutex = Mutex()
    private var deferred: CompletableDeferred<Boolean>? = null

    private val _pending = MutableStateFlow<ApprovalRequest?>(null)
    val pending: StateFlow<ApprovalRequest?> = _pending.asStateFlow()

    suspend fun request(tool: String, summary: String, args: JsonObject): Boolean = mutex.withLock {
        val gate = CompletableDeferred<Boolean>()
        deferred = gate
        _pending.value = ApprovalRequest(
            id = UUID.randomUUID().toString(),
            tool = tool,
            summary = summary,
            args = args,
        )
        try {
            gate.await()
        } finally {
            _pending.value = null
            deferred = null
        }
    }

    fun resolve(approved: Boolean) {
        deferred?.complete(approved)
    }
}
