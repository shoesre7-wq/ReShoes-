package com.example

import com.example.data.Order
import com.example.data.OrderPhoto
import com.example.data.WorkPhoto
import com.example.data.local.OfflineSyncStatus
import com.example.data.supabase.LocalDatabaseBackupSnapshot
import com.example.data.supabase.SupabaseApiResult
import com.example.data.supabase.SupabaseBackupAndMigrationEngine
import com.example.data.supabase.SupabaseConfig
import com.example.data.supabase.SupabaseEntitySerializer
import com.example.data.supabase.SupabaseHttpResponse
import com.example.data.supabase.SupabaseHttpTransport
import com.example.data.supabase.SupabaseJson
import com.example.data.supabase.SupabaseRealtimeClient
import com.example.data.supabase.SupabaseRestClient
import com.example.data.supabase.SupabaseSlaTargets
import com.example.data.supabase.SupabaseTelemetry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Base64

class SupabaseMigrationAndSyncTest {

    private fun fakeJwtWithRole(role: String): String {
        val header = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"alg":"HS256","typ":"JWT"}""".toByteArray(StandardCharsets.UTF_8))
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"iss":"supabase","role":"$role"}""".toByteArray(StandardCharsets.UTF_8))
        return "$header.$payload.signature"
    }

    private val validTestConfig = SupabaseConfig(
        baseUrl = "https://reshoesdemo.supabase.co",
        anonKey = fakeJwtWithRole("anon")
    )

    @Before
    fun setUp() {
        SupabaseTelemetry.clearForTesting()
        SupabaseTelemetry.logger = null
    }

    @Test
    fun configValidation_blocksPlaceholdersPrivateHostsAndServiceRoleKey() {
        val placeholder = SupabaseConfig(
            baseUrl = "https://YOUR_PROJECT_REF.supabase.co",
            anonKey = "YOUR_SUPABASE_ANON_KEY"
        )
        assertFalse(placeholder.isConfigured)

        assertFalse(SupabaseConfig("http://reshoesdemo.supabase.co", fakeJwtWithRole("anon")).isConfigured)
        assertFalse(SupabaseConfig("https://127.0.0.1", fakeJwtWithRole("anon")).isConfigured)
        assertFalse(SupabaseConfig("https://169.254.169.254", fakeJwtWithRole("anon")).isConfigured)
        assertFalse(SupabaseConfig("https://10.0.0.5", fakeJwtWithRole("anon")).isConfigured)

        val serviceRoleConfig = SupabaseConfig(
            baseUrl = "https://reshoesdemo.supabase.co",
            anonKey = fakeJwtWithRole("service_role")
        )
        assertFalse(serviceRoleConfig.isConfigured)
        assertTrue(serviceRoleConfig.validation.reason.contains("SERVICE_ROLE", ignoreCase = true))

        val secretKeyConfig = SupabaseConfig(
            baseUrl = "https://reshoesdemo.supabase.co",
            anonKey = "sb_secret_fake_privileged_key_12345"
        )
        assertFalse(secretKeyConfig.isConfigured)

        val publishableConfig = SupabaseConfig(
            baseUrl = "https://reshoesdemo.supabase.co",
            anonKey = "sb_publishable_demo_public_key_12345"
        )
        assertTrue(publishableConfig.isConfigured)

        assertTrue(validTestConfig.isConfigured)
        assertEquals("https://reshoesdemo.supabase.co/rest/v1", validTestConfig.restBaseUrl)
        assertTrue(validTestConfig.realtimeWebSocketUrl.startsWith("wss://reshoesdemo.supabase.co/realtime/v1/websocket"))
    }

    @Test
    fun restClient_pingHealth_distinguishesHealthyAndUnauthorizedResponses() = runBlocking {
        val okClient = SupabaseRestClient(
            config = validTestConfig,
            transport = object : SupabaseHttpTransport {
                override suspend fun execute(
                    method: String,
                    url: String,
                    headers: Map<String, String>,
                    jsonBody: String?
                ): SupabaseHttpResponse {
                    assertEquals("GET", method)
                    assertTrue(url.endsWith("/rest/v1/"))
                    return SupabaseHttpResponse(200, """{"swagger":"2.0"}""")
                }
            },
            retryBaseDelayMs = 1L
        )
        val okRes = okClient.pingHealth(userRole = "OWNER")
        assertTrue(okRes is SupabaseApiResult.Success)

        val deniedClient = SupabaseRestClient(
            config = validTestConfig,
            transport = object : SupabaseHttpTransport {
                override suspend fun execute(
                    method: String,
                    url: String,
                    headers: Map<String, String>,
                    jsonBody: String?
                ): SupabaseHttpResponse = SupabaseHttpResponse(401, """{"message":"Invalid API key"}""")
            },
            retryBaseDelayMs = 1L
        )
        val deniedRes = deniedClient.pingHealth(userRole = "OWNER")
        assertTrue(deniedRes is SupabaseApiResult.PermissionDenied)

        // New-format sb_publishable_ key must be sent in apikey only (NOT Authorization: Bearer)
        val publishableConfig = SupabaseConfig(
            baseUrl = "https://reshoesdemo.supabase.co",
            anonKey = "sb_publishable_demo_public_key_12345"
        )
        val pubClient = SupabaseRestClient(
            config = publishableConfig,
            transport = object : SupabaseHttpTransport {
                override suspend fun execute(
                    method: String,
                    url: String,
                    headers: Map<String, String>,
                    jsonBody: String?
                ): SupabaseHttpResponse {
                    assertEquals("sb_publishable_demo_public_key_12345", headers["apikey"])
                    assertFalse(headers.containsKey("Authorization"))
                    return SupabaseHttpResponse(200, """{"swagger":"2.0"}""")
                }
            },
            retryBaseDelayMs = 1L
        )
        assertTrue(pubClient.pingHealth(userRole = "OWNER") is SupabaseApiResult.Success)
    }

    @Test
    fun restClient_handlesCrudOptimisticConflictRlsDenialAndBoundedRetry() = runBlocking {
        var calls = 0
        val fakeTransport = object : SupabaseHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                headers: Map<String, String>,
                jsonBody: String?
            ): SupabaseHttpResponse {
                calls++
                return when {
                    method == "POST" && url.contains("/orders") && calls == 1 ->
                        throw IOException("Simulated transient network timeout")
                    method == "POST" && url.contains("/orders") ->
                        SupabaseHttpResponse(201, """[{"id":"uuid-1","legacy_id":"ord_1"}]""")
                    method == "PATCH" && url.contains("version=eq.3") ->
                        SupabaseHttpResponse(200, "[]")
                    method == "GET" && url.contains("/owner_operating_expenses") ->
                        SupabaseHttpResponse(403, """{"message":"permission denied by RLS policy"}""")
                    method == "GET" && url.contains("/orders") && headers["Prefer"] == "count=exact" ->
                        SupabaseHttpResponse(206, """[{"id":"uuid-1"}]""", mapOf("content-range" to "0-0/42"))
                    else -> SupabaseHttpResponse(200, "[]")
                }
            }
        }

        val client = SupabaseRestClient(
            config = validTestConfig,
            transport = fakeTransport,
            maxRetries = 2,
            retryBaseDelayMs = 1L
        )

        val upsertRes = client.upsertRows(
            table = "orders",
            rows = listOf(mapOf("legacy_id" to "ord_1")),
            moduleName = "ORDERS",
            userRole = "ADMIN"
        )
        assertTrue(upsertRes is SupabaseApiResult.Success)
        assertEquals(2, calls)
        assertEquals("ord_1", (upsertRes as SupabaseApiResult.Success).data.first()["legacy_id"])

        val conflictRes = client.updateWithOptimisticLock(
            table = "orders",
            matchFilters = mapOf("legacy_id" to "eq.ord_1"),
            patch = mapOf("status" to "COMPLETED"),
            expectedVersion = 3L,
            moduleName = "ORDERS",
            userRole = "ADMIN"
        )
        assertTrue(conflictRes is SupabaseApiResult.Conflict)

        val callsBeforeRls = calls
        val rlsRes = client.selectRows(
            table = "owner_operating_expenses",
            moduleName = "OWNER_FINANCE",
            userRole = "TECHNICIAN"
        )
        assertTrue(rlsRes is SupabaseApiResult.PermissionDenied)
        assertEquals(callsBeforeRls + 1, calls)

        val countRes = client.countRows(table = "orders", userRole = "OWNER")
        assertTrue(countRes is SupabaseApiResult.Success)
        assertEquals(42L, (countRes as SupabaseApiResult.Success).data)
    }

    @Test
    fun restClient_callRpc_sendsFirebaseBearerAndParsesAuthoritativeQueueRecord() = runBlocking {
        var capturedUrl = ""
        var capturedBody = ""
        val client = SupabaseRestClient(
            config = validTestConfig,
            transport = object : SupabaseHttpTransport {
                override suspend fun execute(
                    method: String,
                    url: String,
                    headers: Map<String, String>,
                    jsonBody: String?
                ): SupabaseHttpResponse {
                    assertEquals("POST", method)
                    assertEquals("Bearer firebase-test-token", headers["Authorization"])
                    capturedUrl = url
                    capturedBody = jsonBody.orEmpty()
                    return SupabaseHttpResponse(200, """{"legacy_id":"asg_1","status":"CLAIMED"}""")
                }
            },
            accessTokenProvider = { "firebase-test-token" },
            maxRetries = 0
        )

        val result = client.callRpc(
            functionName = "claim_work_assignment",
            arguments = mapOf(
                "p_assignment_legacy_id" to "asg_1",
                "p_technician_legacy_id" to "tech_1",
                "p_idempotency_key" to "11111111-1111-4111-8111-111111111111"
            )
        )

        assertTrue(result is SupabaseApiResult.Success)
        assertTrue(capturedUrl.endsWith("/rpc/claim_work_assignment"))
        assertTrue(capturedBody.contains("p_assignment_legacy_id"))
        assertTrue(capturedBody.contains("tech_1"))
        val record = (result as SupabaseApiResult.Success).data as Map<*, *>
        assertEquals("asg_1", record["legacy_id"])
        assertEquals("CLAIMED", record["status"])
    }

    @Test
    fun serializer_preservesGoogleDriveImageMetadataAndIdempotencyKeys() {
        val orderPhoto = OrderPhoto(
            id = "oph_99",
            orderId = "ord_55",
            shoeId = "sh_12",
            filePath = "/local/cache/img.jpg",
            thumbnailBase64 = "",
            docType = "INITIAL_CONDITION",
            isPrimary = true,
            storageProvider = "GOOGLE_DRIVE",
            driveFileId = "1AbC_DriveFileId_XYZ",
            driveThumbFileId = "1AbC_ThumbId_XYZ",
            driveFolderId = "1Folder_Owner_XYZ",
            downloadUrl = "https://drive.google.com/uc?id=1AbC_DriveFileId_XYZ",
            uploadStatus = "UPLOADED",
            uploadedById = "uid_admin",
            uploadedByName = "Admin Kasir"
        )
        val photoRow = SupabaseEntitySerializer.orderPhotoMetadataToRow(orderPhoto)
        assertEquals("oph_99", photoRow["legacy_id"])
        assertEquals("GOOGLE_DRIVE", photoRow["storage_provider"])
        assertEquals("1AbC_DriveFileId_XYZ", photoRow["drive_file_id"])
        assertEquals("1AbC_ThumbId_XYZ", photoRow["drive_thumb_file_id"])
        assertEquals("https://drive.google.com/uc?id=1AbC_DriveFileId_XYZ", photoRow["download_url"])

        val workPhoto = WorkPhoto(
            id = "wph_77",
            assignmentId = "asg_88",
            photoType = "AFTER",
            storageProvider = "GOOGLE_DRIVE",
            driveFileId = "1WorkAfterDriveId",
            uploadedById = "uid_tech1",
            uploadedByName = "Teknisi 1"
        )
        val workPhotoRow = SupabaseEntitySerializer.workPhotoMetadataToRow(workPhoto)
        assertEquals("AFTER", workPhotoRow["photo_type"])
        assertEquals("1WorkAfterDriveId", workPhotoRow["drive_file_id"])

        val order = Order(
            id = "ord_55",
            orderNumber = "RS-2026-0055",
            customerName = "Rina \"Express\" Wijaya",
            customerPhone = "08123456789",
            totalBillRp = 185_000L,
            amountPaidRp = 100_000L,
            paymentStatus = "PARTIAL"
        )
        val orderRow = SupabaseEntitySerializer.orderToRow(order, idempotencyKey = "pos_idem_55")
        val roundTripped = SupabaseJson.parseObject(SupabaseJson.encode(orderRow))
        assertNotNull(roundTripped)
        assertEquals("pos_idem_55", roundTripped?.get("idempotency_key"))
        assertEquals(185_000L, roundTripped?.get("total_bill_rp"))
        assertEquals("RS-2026-0055", roundTripped?.get("order_number"))
        assertEquals("Rina \"Express\" Wijaya", roundTripped?.get("customer_name"))
    }

    @Test
    fun realtimeParser_andTelemetrySlaTracking_workDeterministically() {
        val realtimeClient = SupabaseRealtimeClient(validTestConfig)
        val sampleMessage = """
            {
              "topic": "realtime:reshoes_central_sync",
              "event": "postgres_changes",
              "payload": {
                "data": {
                  "table": "service_catalog_items",
                  "type": "UPDATE",
                  "commit_timestamp": "2026-11-30T04:00:00Z",
                  "record": {"catalog_code": "REG_MINOR", "default_pos_price_rp": 45000}
                }
              }
            }
        """.trimIndent()
        val parsed = realtimeClient.parseRealtimePayload(sampleMessage)
        assertNotNull(parsed)
        assertEquals("service_catalog_items", parsed?.table)
        assertEquals("UPDATE", parsed?.eventType)
        assertEquals(45000L, parsed?.newRecord?.get("default_pos_price_rp"))

        val fastLog = SupabaseTelemetry.record(
            requestTimestampMillis = 1_000L,
            responseTimestampMillis = 1_450L,
            httpStatus = 200,
            errorMessage = null,
            moduleName = "POS",
            operationType = "UPSERT",
            userRole = "ADMIN",
            syncStatus = OfflineSyncStatus.SYNCED,
            slaTargetMs = SupabaseSlaTargets.READ_WRITE_UPDATE_MS
        )
        assertFalse(fastLog.slaBreached)
        assertFalse(fastLog.criticalBreached)

        val slowLog = SupabaseTelemetry.record(
            requestTimestampMillis = 1_000L,
            responseTimestampMillis = 12_500L,
            httpStatus = 504,
            errorMessage = "Gateway Timeout",
            moduleName = "ORDERS",
            operationType = "SELECT",
            userRole = "OWNER",
            syncStatus = OfflineSyncStatus.FAILED,
            slaTargetMs = SupabaseSlaTargets.READ_WRITE_UPDATE_MS
        )
        assertTrue(slowLog.slaBreached)
        assertTrue(slowLog.criticalBreached)
        assertEquals(1, SupabaseTelemetry.criticalBreachCount())
    }

    @Test
    fun migrationBatchAndParityValidation_uploadsInFkOrderAndVerifiesCounts() = runBlocking {
        val uploadedOrder = mutableListOf<String>()
        val remoteCounts = mapOf(
            "orders" to 2L,
            "shoes" to 0L,
            "service_catalog_items" to 1L,
            "service_templates" to 0L,
            "inventory_items" to 1L,
            "inventory_movements" to 0L,
            "work_assignments" to 0L,
            "technician_earnings" to 0L,
            "payrolls" to 0L,
            "order_photos" to 0L,
            "work_photos" to 0L
        )
        val fakeTransport = object : SupabaseHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                headers: Map<String, String>,
                jsonBody: String?
            ): SupabaseHttpResponse {
                val table = url.substringAfter("/rest/v1/").substringBefore("?")
                return if (method == "POST") {
                    uploadedOrder.add(table)
                    SupabaseHttpResponse(201, jsonBody ?: "[]")
                } else {
                    val count = remoteCounts[table] ?: 0L
                    SupabaseHttpResponse(206, "[]", mapOf("content-range" to "0-0/$count"))
                }
            }
        }

        val client = SupabaseRestClient(config = validTestConfig, transport = fakeTransport, retryBaseDelayMs = 1L)
        val engine = SupabaseBackupAndMigrationEngine(localDb = null, restClient = client)

        val backupPayload = linkedMapOf<String, Any?>(
            "inventory_items" to listOf(mapOf("legacy_id" to "inv_1", "name" to "Vibram")),
            "service_catalog_items" to listOf(mapOf("catalog_code" to "REG_MINOR", "display_name" to "Reglue Minor")),
            "orders" to listOf(
                mapOf("legacy_id" to "ord_1", "order_number" to "RS-001"),
                mapOf("legacy_id" to "ord_2", "order_number" to "RS-002")
            )
        )
        val backupJson = SupabaseJson.encode(backupPayload)
        val snapshot = LocalDatabaseBackupSnapshot(
            exportedAtMillis = 1_700_000_000_000L,
            workshopId = "reshoes_workshop_main",
            tableRecordCounts = mapOf("inventory_items" to 1, "service_catalog_items" to 1, "orders" to 2),
            totalRecords = 4,
            sha256Checksum = SupabaseEntitySerializer.sha256Hex(backupJson),
            backupJson = backupJson
        )

        val batchReport = engine.migrateSnapshotToSupabase(snapshot, userRole = "OWNER")
        assertTrue(batchReport.allSucceeded)
        assertEquals(4, batchReport.totalUploaded)
        assertEquals(listOf("inventory_items", "service_catalog_items", "orders"), uploadedOrder)

        val parityReport = engine.validateDataParity(
            localCounts = mapOf("inventory_items" to 1, "service_catalog_items" to 1, "orders" to 2),
            userRole = "OWNER"
        )
        assertTrue(parityReport.allMatched)
        assertEquals(0, parityReport.discrepancyCount)
    }
}
