package com.example.data.supabase

import com.example.data.local.OfflineSyncStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

enum class SupabaseRealtimeConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING
}

data class SupabaseRealtimeEvent(
    val table: String,
    val eventType: String, // INSERT, UPDATE, DELETE
    val newRecord: Map<String, Any?>?,
    val oldRecord: Map<String, Any?>?,
    val commitTimestamp: String?,
    val receivedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Efficient, leak-safe Supabase Realtime WebSocket client implementing the Phoenix Channels
 * protocol (`postgres_changes` for public schema tables).
 *
 * Safeguards (Phase 6):
 * - Single shared socket multiplexed across subscribed tables (never duplicates channels).
 * - Automatic 25s Phoenix heartbeat to keep mobile NAT connections healthy.
 * - Bounded exponential backoff reconnect (1s -> 2s -> 4s -> 8s -> 16s -> max 30s).
 * - Invokes [onReconnected] after recovery so Repository performs authoritative REST refresh.
 * - Clean [disconnect] cancels heartbeat/reconnect coroutines and closes socket cleanly.
 */
class SupabaseRealtimeClient(
    private val config: SupabaseConfig,
    private val accessTokenProvider: suspend () -> String? = { null },
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
) {
    private val _connectionState = MutableStateFlow(SupabaseRealtimeConnectionState.DISCONNECTED)
    val connectionState: StateFlow<SupabaseRealtimeConnectionState> = _connectionState.asStateFlow()

    private val _events = MutableSharedFlow<SupabaseRealtimeEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<SupabaseRealtimeEvent> = _events.asSharedFlow()

    private val subscribedTables = ConcurrentHashMap.newKeySet<String>()
    private val refCounter = AtomicInteger(1)
    private val manuallyClosed = AtomicBoolean(false)
    private val reconnectAttempts = AtomicInteger(0)

    @Volatile
    private var activeWebSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var activeScope: CoroutineScope? = null
    private var onReconnectedCallback: (suspend () -> Unit)? = null
    private var activeRoleLabel: String = "UNKNOWN"

    companion object {
        val CORE_SYNC_TABLES: Set<String> = linkedSetOf(
            "orders",
            "shoes",
            "work_assignments",
            "qc_inspections",
            "stage_progress_history",
            "inventory_items",
            "inventory_movements",
            "service_catalog_items",
            "service_templates",
            "order_payments",
            "technician_earnings",
            "payrolls",
            "customers",
            "application_settings"
        )
    }

    fun connectAndSubscribe(
        scope: CoroutineScope,
        tables: Set<String> = CORE_SYNC_TABLES,
        userRole: String = "UNKNOWN",
        onReconnected: suspend () -> Unit = {}
    ) {
        if (!config.isConfigured) {
            _connectionState.value = SupabaseRealtimeConnectionState.DISCONNECTED
            return
        }
        manuallyClosed.set(false)
        activeScope = scope
        activeRoleLabel = userRole
        onReconnectedCallback = onReconnected
        subscribedTables.addAll(tables)

        if (_connectionState.value == SupabaseRealtimeConnectionState.CONNECTED && activeWebSocket != null) {
            scope.launch { joinAllSubscribedTables() }
            return
        }
        openSocket(isReconnect = false)
    }

    fun disconnect() {
        manuallyClosed.set(true)
        reconnectJob?.cancel()
        reconnectJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        subscribedTables.clear()
        runCatching { activeWebSocket?.close(1000, "Session ended") }
        activeWebSocket = null
        _connectionState.value = SupabaseRealtimeConnectionState.DISCONNECTED
    }

    private fun openSocket(isReconnect: Boolean) {
        val scope = activeScope ?: return
        if (!config.isConfigured || manuallyClosed.get()) return

        val startedAt = System.currentTimeMillis()
        _connectionState.value = if (isReconnect) {
            SupabaseRealtimeConnectionState.RECONNECTING
        } else {
            SupabaseRealtimeConnectionState.CONNECTING
        }

        val request = Request.Builder()
            .url(config.realtimeWebSocketUrl)
            .build()

        activeWebSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val openedAt = System.currentTimeMillis()
                reconnectAttempts.set(0)
                _connectionState.value = SupabaseRealtimeConnectionState.CONNECTED
                SupabaseTelemetry.record(
                    requestTimestampMillis = startedAt,
                    responseTimestampMillis = openedAt,
                    httpStatus = response.code,
                    errorMessage = null,
                    moduleName = "REALTIME",
                    operationType = if (isReconnect) "RECONNECT" else "CONNECT",
                    userRole = activeRoleLabel,
                    syncStatus = OfflineSyncStatus.SYNCED,
                    slaTargetMs = if (isReconnect) SupabaseSlaTargets.RECONNECT_CRITICAL_MS else SupabaseSlaTargets.REALTIME_DASHBOARD_MS
                )
                startHeartbeat(scope, webSocket)
                scope.launch {
                    joinAllSubscribedTables()
                    if (isReconnect) {
                        onReconnectedCallback?.invoke()
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                parseRealtimePayload(text)?.let { event ->
                    _events.tryEmit(event)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val failedAt = System.currentTimeMillis()
                SupabaseTelemetry.record(
                    requestTimestampMillis = startedAt,
                    responseTimestampMillis = failedAt,
                    httpStatus = response?.code ?: 0,
                    errorMessage = t.message ?: "Realtime WebSocket disconnected",
                    moduleName = "REALTIME",
                    operationType = "WS_FAILURE",
                    userRole = activeRoleLabel,
                    syncStatus = OfflineSyncStatus.FAILED,
                    slaTargetMs = SupabaseSlaTargets.REALTIME_DASHBOARD_MS
                )
                heartbeatJob?.cancel()
                activeWebSocket = null
                if (!manuallyClosed.get()) {
                    scheduleReconnect(scope)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                heartbeatJob?.cancel()
                activeWebSocket = null
                if (!manuallyClosed.get()) {
                    scheduleReconnect(scope)
                } else {
                    _connectionState.value = SupabaseRealtimeConnectionState.DISCONNECTED
                }
            }
        })
    }

    private fun startHeartbeat(scope: CoroutineScope, socket: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && !manuallyClosed.get()) {
                delay(25_000L)
                val hb = linkedMapOf<String, Any?>(
                    "topic" to "phoenix",
                    "event" to "heartbeat",
                    "payload" to emptyMap<String, Any?>(),
                    "ref" to refCounter.getAndIncrement().toString()
                )
                socket.send(SupabaseJson.encode(hb))
            }
        }
    }

    private suspend fun joinAllSubscribedTables() {
        val socket = activeWebSocket ?: return
        val userJwt = accessTokenProvider()?.takeIf { it.isNotBlank() }
        val jwtToken = userJwt ?: config.anonKey.takeIf { it.count { ch -> ch == '.' } == 2 }
        val changes = subscribedTables.map { table ->
            linkedMapOf<String, Any?>(
                "event" to "*",
                "schema" to "public",
                "table" to table
            )
        }
        if (changes.isEmpty()) return

        val joinPayload = linkedMapOf<String, Any?>(
            "config" to linkedMapOf<String, Any?>(
                "broadcast" to linkedMapOf("self" to false),
                "presence" to linkedMapOf("key" to ""),
                "postgres_changes" to changes
            )
        )
        if (!jwtToken.isNullOrBlank()) {
            joinPayload["access_token"] = jwtToken
        }

        val joinMsg = linkedMapOf<String, Any?>(
            "topic" to "realtime:reshoes_central_sync",
            "event" to "phx_join",
            "payload" to joinPayload,
            "ref" to refCounter.getAndIncrement().toString()
        )

        socket.send(SupabaseJson.encode(joinMsg))
    }

    private fun scheduleReconnect(scope: CoroutineScope) {
        if (manuallyClosed.get()) return
        reconnectJob?.cancel()
        _connectionState.value = SupabaseRealtimeConnectionState.RECONNECTING
        val attempt = reconnectAttempts.incrementAndGet()
        val delayMs = (1_000L * (1L shl (attempt - 1).coerceAtMost(5))).coerceAtMost(30_000L)
        reconnectJob = scope.launch {
            delay(delayMs)
            if (!manuallyClosed.get()) {
                openSocket(isReconnect = true)
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    internal fun parseRealtimePayload(rawJson: String): SupabaseRealtimeEvent? {
        val root = SupabaseJson.parseObject(rawJson) ?: return null
        val event = root["event"] as? String ?: return null
        if (event != "postgres_changes") return null
        val payload = root["payload"] as? Map<String, Any?> ?: return null
        val data = payload["data"] as? Map<String, Any?> ?: return null
        val table = (data["table"] as? String).orEmpty()
        val eventType = (data["type"] as? String).orEmpty()
            .ifBlank { (data["eventType"] as? String).orEmpty() }
        if (table.isBlank() || eventType.isBlank()) return null
        return SupabaseRealtimeEvent(
            table = table,
            eventType = eventType.uppercase(),
            newRecord = data["record"] as? Map<String, Any?>,
            oldRecord = data["old_record"] as? Map<String, Any?>,
            commitTimestamp = (data["commit_timestamp"] as? String)?.takeIf { it.isNotBlank() }
        )
    }
}
