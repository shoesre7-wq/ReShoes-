package com.example.data.supabase

import com.example.data.local.OfflineSyncStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

data class SupabaseHttpResponse(
    val statusCode: Int,
    val body: String,
    val headers: Map<String, String> = emptyMap()
) {
    val isSuccessful: Boolean get() = statusCode in 200..299
    val isConflict: Boolean get() = statusCode == 409 || statusCode == 412
    val isUnauthorizedOrForbidden: Boolean get() = statusCode == 401 || statusCode == 403
    val isRetryableServerFailure: Boolean get() = statusCode == 408 || statusCode == 429 || statusCode in 500..599
}

sealed class SupabaseApiResult<out T> {
    data class Success<T>(val data: T, val httpStatus: Int, val durationMs: Long) : SupabaseApiResult<T>()
    data class Conflict(val message: String, val httpStatus: Int, val durationMs: Long) : SupabaseApiResult<Nothing>()
    data class PermissionDenied(val message: String, val httpStatus: Int, val durationMs: Long) : SupabaseApiResult<Nothing>()
    data class Failure(
        val message: String,
        val httpStatus: Int,
        val retryable: Boolean,
        val durationMs: Long
    ) : SupabaseApiResult<Nothing>()
}

/**
 * Injectable HTTP transport abstraction so all CRUD, retry, timeout, conflict, and RLS paths
 * are deterministically verifiable in JVM unit tests without requiring external credentials.
 */
interface SupabaseHttpTransport {
    suspend fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        jsonBody: String? = null
    ): SupabaseHttpResponse
}

class OkHttpSupabaseTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
) : SupabaseHttpTransport {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        jsonBody: String?
    ): SupabaseHttpResponse = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        val upperMethod = method.uppercase()
        val body = if (upperMethod in listOf("POST", "PATCH", "PUT")) {
            (jsonBody ?: "{}").toRequestBody(jsonMediaType)
        } else {
            null
        }
        builder.method(upperMethod, body)
        client.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            val responseHeaders = mutableMapOf<String, String>()
            response.headers.names().forEach { name ->
                responseHeaders[name.lowercase()] = response.header(name).orEmpty()
            }
            SupabaseHttpResponse(
                statusCode = response.code,
                body = responseText,
                headers = responseHeaders
            )
        }
    }
}

/**
 * Production PostgREST client for Supabase PostgreSQL.
 * Enforces:
 * - Parameterized query encoding via [okhttp3.HttpUrl.Builder] (prevents URL/filter injection).
 * - Strict table-name allowlist validation.
 * - Bounded retry (max 2 retries with backoff) for transient network/5xx errors ONLY.
 * - Zero retry on 401/403 RLS denials or 409 conflicts.
 * - Structured telemetry logging on every call.
 */
class SupabaseRestClient(
    val config: SupabaseConfig,
    private val transport: SupabaseHttpTransport = OkHttpSupabaseTransport(),
    private val accessTokenProvider: suspend () -> String? = { null },
    private val maxRetries: Int = 2,
    private val retryBaseDelayMs: Long = 350L
) {
    private val tableNameRegex = Regex("^[a-z][a-z0-9_]{1,62}$")
    private val functionNameRegex = Regex("^[a-z][a-z0-9_]{1,62}$")

    private fun validateTable(table: String) {
        require(tableNameRegex.matches(table)) { "Invalid Supabase table name: $table" }
    }

    private fun buildRpcUrl(functionName: String): String {
        require(functionNameRegex.matches(functionName)) {
            "Invalid Supabase RPC function name: $functionName"
        }
        val parsed = "${config.restBaseUrl}/rpc/$functionName".toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid Supabase RPC URL for $functionName")
        return parsed.toString()
    }

    private suspend fun buildHeaders(extra: Map<String, String> = emptyMap()): Map<String, String> {
        val userJwt = accessTokenProvider()?.takeIf { it.isNotBlank() }
        val bearerToken = userJwt ?: config.anonKey.takeIf { it.count { ch -> ch == '.' } == 2 }
        val headers = linkedMapOf(
            "apikey" to config.anonKey,
            "Accept" to "application/json",
            "Content-Type" to "application/json"
        )
        if (!bearerToken.isNullOrBlank()) {
            headers["Authorization"] = "Bearer $bearerToken"
        }
        headers.putAll(extra)
        return headers
    }

    private fun buildTableUrl(
        table: String,
        queryParams: Map<String, String> = emptyMap()
    ): String {
        validateTable(table)
        val parsed = "${config.restBaseUrl}/$table".toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid Supabase REST URL for table $table")
        val urlBuilder = parsed.newBuilder()
        queryParams.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }
        return urlBuilder.build().toString()
    }

    /**
     * Lightweight live connectivity & API-key verification against PostgREST root (`/rest/v1/`).
     */
    suspend fun pingHealth(
        userRole: String = "UNKNOWN"
    ): SupabaseApiResult<Boolean> {
        return executeWithRetry(
            method = "GET",
            url = "${config.restBaseUrl}/",
            extraHeaders = emptyMap(),
            jsonBody = null,
            moduleName = "HEALTH_CHECK",
            operationType = "PING",
            userRole = userRole,
            slaTargetMs = SupabaseSlaTargets.READ_WRITE_UPDATE_MS
        ) { true }
    }

    suspend fun selectRows(
        table: String,
        filters: Map<String, String> = emptyMap(),
        select: String = "*",
        order: String? = null,
        limit: Int? = null,
        moduleName: String = table,
        userRole: String = "UNKNOWN",
        slaTargetMs: Long = SupabaseSlaTargets.READ_WRITE_UPDATE_MS
    ): SupabaseApiResult<List<Map<String, Any?>>> {
        val params = linkedMapOf("select" to select)
        params.putAll(filters)
        if (!order.isNullOrBlank()) params["order"] = order
        if (limit != null && limit > 0) params["limit"] = limit.toString()

        return executeWithRetry(
            method = "GET",
            url = buildTableUrl(table, params),
            extraHeaders = emptyMap(),
            jsonBody = null,
            moduleName = moduleName,
            operationType = "SELECT",
            userRole = userRole,
            slaTargetMs = slaTargetMs
        ) { raw ->
            SupabaseJson.parseArray(raw)
        }
    }

    suspend fun callRpc(
        functionName: String,
        arguments: Map<String, Any?> = emptyMap(),
        moduleName: String = "PRODUCTION_QUEUE",
        userRole: String = "UNKNOWN"
    ): SupabaseApiResult<Any?> = executeWithRetry(
        method = "POST",
        url = buildRpcUrl(functionName),
        extraHeaders = mapOf("Prefer" to "return=representation"),
        jsonBody = SupabaseJson.encode(arguments),
        moduleName = moduleName,
        operationType = "RPC:$functionName",
        userRole = userRole,
        slaTargetMs = SupabaseSlaTargets.READ_WRITE_UPDATE_MS
    ) { raw ->
        SupabaseJson.parse(raw)
    }

    /**
     * Counts rows in a Supabase table using PostgREST `Prefer: count=exact` and `Range: 0-0`
     * without downloading full table payloads (used in Phase 5C Data Validation).
     */
    suspend fun countRows(
        table: String,
        filters: Map<String, String> = emptyMap(),
        moduleName: String = "VALIDATION",
        userRole: String = "OWNER"
    ): SupabaseApiResult<Long> {
        val params = linkedMapOf("select" to "id")
        params.putAll(filters)
        val startMs = System.currentTimeMillis()
        if (!config.isConfigured) {
            return SupabaseApiResult.Failure(config.validation.reason, 0, false, 0L)
        }
        return try {
            val headers = buildHeaders(
                mapOf(
                    "Prefer" to "count=exact",
                    "Range" to "0-0"
                )
            )
            val resp = transport.execute("GET", buildTableUrl(table, params), headers, null)
            val endMs = System.currentTimeMillis()
            val duration = (endMs - startMs).coerceAtLeast(0L)
            if (resp.isSuccessful || resp.statusCode == 206 || resp.statusCode == 416) {
                val contentRange = resp.headers["content-range"].orEmpty()
                val total = contentRange.substringAfter('/', "").toLongOrNull()
                    ?: if (resp.body.trimStart().startsWith("[")) SupabaseJson.parseArray(resp.body).size.toLong() else 0L
                SupabaseTelemetry.record(
                    startMs, endMs, resp.statusCode, null, moduleName, "COUNT:$table", userRole,
                    OfflineSyncStatus.SYNCED
                )
                SupabaseApiResult.Success(total, resp.statusCode, duration)
            } else {
                val msg = extractPostgrestError(resp.body, resp.statusCode)
                SupabaseTelemetry.record(
                    startMs, endMs, resp.statusCode, msg, moduleName, "COUNT:$table", userRole,
                    OfflineSyncStatus.FAILED
                )
                if (resp.isUnauthorizedOrForbidden) {
                    SupabaseApiResult.PermissionDenied(msg, resp.statusCode, duration)
                } else {
                    SupabaseApiResult.Failure(msg, resp.statusCode, resp.isRetryableServerFailure, duration)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val endMs = System.currentTimeMillis()
            val msg = e.message ?: "Network error"
            SupabaseTelemetry.record(startMs, endMs, 0, msg, moduleName, "COUNT:$table", userRole, OfflineSyncStatus.FAILED)
            SupabaseApiResult.Failure(msg, 0, true, (endMs - startMs).coerceAtLeast(0L))
        }
    }

    /**
     * Idempotent upsert into Supabase using `on_conflict` + `Prefer: resolution=merge-duplicates,return=representation`.
     */
    suspend fun upsertRows(
        table: String,
        rows: List<Map<String, Any?>>,
        onConflictColumns: String = "workshop_id,legacy_id",
        moduleName: String = table,
        userRole: String = "UNKNOWN"
    ): SupabaseApiResult<List<Map<String, Any?>>> {
        val params = mapOf("on_conflict" to onConflictColumns)
        return executeWithRetry(
            method = "POST",
            url = buildTableUrl(table, params),
            extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates,return=representation"),
            jsonBody = SupabaseJson.encode(rows),
            moduleName = moduleName,
            operationType = "UPSERT",
            userRole = userRole,
            slaTargetMs = SupabaseSlaTargets.READ_WRITE_UPDATE_MS
        ) { raw ->
            SupabaseJson.parseArray(raw)
        }
    }

    /**
     * Optimistic-locking PATCH update. When [expectedVersion] is provided, the filter enforces
     * `version=eq.<expectedVersion>`. If PostgREST returns an empty representation array `[]`
     * on a conditional update, this detects a concurrent modification and returns [SupabaseApiResult.Conflict].
     */
    suspend fun updateWithOptimisticLock(
        table: String,
        matchFilters: Map<String, String>,
        patch: Map<String, Any?>,
        expectedVersion: Long? = null,
        moduleName: String = table,
        userRole: String = "UNKNOWN"
    ): SupabaseApiResult<List<Map<String, Any?>>> {
        val params = LinkedHashMap<String, String>(matchFilters)
        if (expectedVersion != null && expectedVersion > 0L) {
            params["version"] = "eq.$expectedVersion"
        }
        val rawResult = executeWithRetry(
            method = "PATCH",
            url = buildTableUrl(table, params),
            extraHeaders = mapOf("Prefer" to "return=representation"),
            jsonBody = SupabaseJson.encode(patch),
            moduleName = moduleName,
            operationType = "PATCH",
            userRole = userRole,
            slaTargetMs = SupabaseSlaTargets.READ_WRITE_UPDATE_MS
        ) { raw ->
            SupabaseJson.parseArray(raw)
        }

        if (rawResult is SupabaseApiResult.Success && expectedVersion != null && rawResult.data.isEmpty()) {
            val now = System.currentTimeMillis()
            SupabaseTelemetry.record(
                now - rawResult.durationMs,
                now,
                409,
                "Optimistic version mismatch (expected v$expectedVersion)",
                moduleName,
                "PATCH",
                userRole,
                OfflineSyncStatus.CONFLICT
            )
            return SupabaseApiResult.Conflict(
                message = "Konflik versi data pada tabel $table (versi v$expectedVersion sudah diperbarui perangkat lain).",
                httpStatus = 409,
                durationMs = rawResult.durationMs
            )
        }
        return rawResult
    }

    suspend fun deleteRows(
        table: String,
        matchFilters: Map<String, String>,
        moduleName: String = table,
        userRole: String = "OWNER"
    ): SupabaseApiResult<List<Map<String, Any?>>> {
        require(matchFilters.isNotEmpty()) { "Refusing unfiltered DELETE on Supabase table $table" }
        return executeWithRetry(
            method = "DELETE",
            url = buildTableUrl(table, matchFilters),
            extraHeaders = mapOf("Prefer" to "return=representation"),
            jsonBody = null,
            moduleName = moduleName,
            operationType = "DELETE",
            userRole = userRole,
            slaTargetMs = SupabaseSlaTargets.READ_WRITE_UPDATE_MS
        ) { raw ->
            SupabaseJson.parseArray(raw)
        }
    }

    private suspend fun <T> executeWithRetry(
        method: String,
        url: String,
        extraHeaders: Map<String, String>,
        jsonBody: String?,
        moduleName: String,
        operationType: String,
        userRole: String,
        slaTargetMs: Long,
        parser: (String) -> T
    ): SupabaseApiResult<T> {
        if (!config.isConfigured) {
            return SupabaseApiResult.Failure(
                message = config.validation.reason,
                httpStatus = 0,
                retryable = false,
                durationMs = 0L
            )
        }

        var attempt = 0
        var lastErrorMsg = "Unknown Supabase error"
        var lastStatus = 0
        val overallStart = System.currentTimeMillis()

        while (attempt <= maxRetries) {
            val reqStart = System.currentTimeMillis()
            try {
                val headers = buildHeaders(extraHeaders)
                val response = transport.execute(method, url, headers, jsonBody)
                val reqEnd = System.currentTimeMillis()
                val duration = (reqEnd - reqStart).coerceAtLeast(0L)
                lastStatus = response.statusCode

                if (response.isSuccessful) {
                    val parsed = parser(response.body)
                    SupabaseTelemetry.record(
                        reqStart, reqEnd, response.statusCode, null,
                        moduleName, operationType, userRole, OfflineSyncStatus.SYNCED, slaTargetMs
                    )
                    return SupabaseApiResult.Success(parsed, response.statusCode, duration)
                }

                lastErrorMsg = extractPostgrestError(response.body, response.statusCode)

                if (response.isConflict) {
                    SupabaseTelemetry.record(
                        reqStart, reqEnd, response.statusCode, lastErrorMsg,
                        moduleName, operationType, userRole, OfflineSyncStatus.CONFLICT, slaTargetMs
                    )
                    return SupabaseApiResult.Conflict(lastErrorMsg, response.statusCode, duration)
                }

                if (response.isUnauthorizedOrForbidden) {
                    SupabaseTelemetry.record(
                        reqStart, reqEnd, response.statusCode, lastErrorMsg,
                        moduleName, operationType, userRole, OfflineSyncStatus.FAILED, slaTargetMs
                    )
                    return SupabaseApiResult.PermissionDenied(lastErrorMsg, response.statusCode, duration)
                }

                if (!response.isRetryableServerFailure || attempt == maxRetries) {
                    SupabaseTelemetry.record(
                        reqStart, reqEnd, response.statusCode, lastErrorMsg,
                        moduleName, operationType, userRole, OfflineSyncStatus.FAILED, slaTargetMs
                    )
                    return SupabaseApiResult.Failure(
                        message = lastErrorMsg,
                        httpStatus = response.statusCode,
                        retryable = response.isRetryableServerFailure,
                        durationMs = (reqEnd - overallStart).coerceAtLeast(0L)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                val reqEnd = System.currentTimeMillis()
                lastStatus = 0
                lastErrorMsg = e.message ?: "Koneksi ke Supabase terputus"
                if (attempt == maxRetries) {
                    SupabaseTelemetry.record(
                        reqStart, reqEnd, 0, lastErrorMsg,
                        moduleName, operationType, userRole, OfflineSyncStatus.PENDING, slaTargetMs
                    )
                    return SupabaseApiResult.Failure(
                        message = lastErrorMsg,
                        httpStatus = 0,
                        retryable = true,
                        durationMs = (reqEnd - overallStart).coerceAtLeast(0L)
                    )
                }
            } catch (e: Exception) {
                val reqEnd = System.currentTimeMillis()
                val msg = e.message ?: "Kesalahan parsing atau request Supabase"
                SupabaseTelemetry.record(
                    reqStart, reqEnd, lastStatus, msg,
                    moduleName, operationType, userRole, OfflineSyncStatus.FAILED, slaTargetMs
                )
                return SupabaseApiResult.Failure(
                    message = msg,
                    httpStatus = lastStatus,
                    retryable = false,
                    durationMs = (reqEnd - overallStart).coerceAtLeast(0L)
                )
            }

            attempt++
            delay(retryBaseDelayMs * (1L shl (attempt - 1)))
        }

        return SupabaseApiResult.Failure(
            message = lastErrorMsg,
            httpStatus = lastStatus,
            retryable = true,
            durationMs = (System.currentTimeMillis() - overallStart).coerceAtLeast(0L)
        )
    }

    private fun extractPostgrestError(body: String, statusCode: Int): String {
        if (body.isBlank()) return "Supabase HTTP $statusCode"
        val json = SupabaseJson.parseObject(body) ?: return "Supabase HTTP $statusCode: ${body.take(120)}"
        val msg = (json["message"] as? String).orEmpty()
            .ifBlank { (json["error_description"] as? String).orEmpty() }
        val details = (json["details"] as? String).orEmpty()
        return when {
            msg.isNotBlank() && details.isNotBlank() -> "$msg ($details)"
            msg.isNotBlank() -> msg
            else -> "Supabase HTTP $statusCode"
        }
    }
}
