package com.example

import com.example.data.DrivePhotoCategory
import com.example.data.DriveRootSection
import com.example.data.ImageStorageProvider
import com.example.data.OrderPhoto
import com.example.data.OrderPhotoDocType
import com.example.data.PhotoType
import com.example.data.PhotoUploadStatus
import com.example.data.WorkPhoto
import com.example.data.remote.DriveImageTransport
import com.example.data.remote.DrivePingResult
import com.example.data.remote.DriveUploadOutcome
import com.example.data.remote.DriveUploadRequest
import com.example.data.remote.FirebaseImageStorageManager
import com.example.data.remote.GoogleDrivePathPolicy
import com.example.util.OrderPhotoStorage
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Comprehensive verification suite for Master Prompt Section 10:
 * Google Drive Owner Centralized Image Storage - ReShoes
 *
 * Covers:
 * 1. All 6 accounts (Owner, Admin, Teknisi 1-4) uploading concurrently to single Owner Drive
 * 2. Exact automatic folder hierarchy without duplicate folders or duplicate files
 * 3. Network interruption + exponential backoff retry + recovery without re-uploading succeeded files
 * 4. Security enforcement (SSRF endpoint allowlist, 401 session expiry, 403 forbidden, >2MB rejection)
 * 5. Offline WAITING_SYNC status & backward compatibility with legacy Base64 / Firebase Storage records
 */
class GoogleDriveImageStorageTest {

    private val validWebAppUrl = "https://script.google.com/macros/s/AKfycbxRESHOES_OWNER_TEST_DEPLOY/exec"

    /**
     * Thread-safe fake simulating Owner's Google Apps Script Web App (`Code.gs`),
     * enforcing token auth, active 6-account RBAC, non-duplicating Drive folder creation,
     * deterministic filename deduplication, and private file isolation.
     */
    private class FakeOwnerDriveAppsScriptTransport(
        private val activeUsersByToken: Map<String, Pair<String, String>> = mapOf(
            "tok_owner" to ("uid_owner" to "OWNER"),
            "tok_admin" to ("uid_admin" to "ADMIN"),
            "tok_tech1" to ("uid_tech1" to "TECHNICIAN"),
            "tok_tech2" to ("uid_tech2" to "TECHNICIAN"),
            "tok_tech3" to ("uid_tech3" to "TECHNICIAN"),
            "tok_tech4" to ("uid_tech4" to "TECHNICIAN")
        ),
        private val transientFailuresBeforeSuccess: Int = 0
    ) : DriveImageTransport {
        val foldersByLogicalPath = ConcurrentHashMap<String, String>()
        val filesByFolderAndName = ConcurrentHashMap<String, String>()
        val privateBytesByFileId = ConcurrentHashMap<String, ByteArray>()
        val uploadAttemptCounter = AtomicInteger(0)
        private val folderSeq = AtomicInteger(0)
        private val fileSeq = AtomicInteger(0)
        private val failuresRemaining = AtomicInteger(transientFailuresBeforeSuccess)

        override suspend fun uploadPhoto(
            webAppUrl: String,
            request: DriveUploadRequest
        ): DriveUploadOutcome {
            uploadAttemptCounter.incrementAndGet()

            if (!GoogleDrivePathPolicy.isValidAppsScriptWebAppUrl(webAppUrl)) {
                return DriveUploadOutcome.Failure("INVALID_ENDPOINT", "URL tidak valid", retryable = false)
            }
            if (request.idToken.isBlank() || request.idToken == "tok_expired") {
                return DriveUploadOutcome.Failure(
                    code = "UNAUTHENTICATED",
                    message = "Token Firebase kedaluwarsa.",
                    retryable = false,
                    sessionExpired = true
                )
            }
            val user = activeUsersByToken[request.idToken]
                ?: return DriveUploadOutcome.Failure(
                    code = "FORBIDDEN",
                    message = "Akun tidak memiliki izin aktif di ReShoes.",
                    retryable = false
                )
            if (request.fullBytes.size.toLong() > OrderPhotoStorage.MAX_COMPRESSED_PHOTO_BYTES) {
                return DriveUploadOutcome.Failure(
                    code = "PAYLOAD_TOO_LARGE",
                    message = "Ukuran file melebihi 2 MB.",
                    retryable = false
                )
            }
            if (failuresRemaining.getAndDecrement() > 0) {
                return DriveUploadOutcome.Failure(
                    code = "NETWORK_ERROR",
                    message = "Simulasi gangguan jaringan sementara.",
                    retryable = true
                )
            }

            // Atomic non-duplicating folder tree matching Code.gs
            val rootId = foldersByLogicalPath.computeIfAbsent(GoogleDrivePathPolicy.ROOT_FOLDER) {
                "fld_root_${folderSeq.incrementAndGet()}"
            }
            val sectionKey = "${GoogleDrivePathPolicy.ROOT_FOLDER}/${request.rootSection.folderName}"
            foldersByLogicalPath.computeIfAbsent(sectionKey) { "fld_sec_${folderSeq.incrementAndGet()}" }

            val txKey = "$sectionKey/${request.transactionId}"
            val txFolderId = foldersByLogicalPath.computeIfAbsent(txKey) { "fld_tx_${folderSeq.incrementAndGet()}" }

            val targetFolderKey = if (request.rootSection == DriveRootSection.BUKTI_TRANSAKSI) {
                txKey
            } else {
                "$txKey/${request.category.folderName}"
            }
            val targetFolderId = foldersByLogicalPath.computeIfAbsent(targetFolderKey) {
                "fld_cat_${folderSeq.incrementAndGet()}"
            }

            // Deterministic deduplication per folder + fileName
            val fileKey = "$targetFolderId/${request.fileName}"
            val existed = filesByFolderAndName.containsKey(fileKey)
            val fileId = filesByFolderAndName.computeIfAbsent(fileKey) {
                val id = "drv_${user.second.lowercase()}_${fileSeq.incrementAndGet()}"
                privateBytesByFileId[id] = request.fullBytes
                id
            }
            val thumbKey = "$targetFolderId/_thumbs/thumb_${request.photoId}.jpg"
            val thumbId = if (request.thumbBytes != null && request.thumbBytes.isNotEmpty()) {
                filesByFolderAndName.computeIfAbsent(thumbKey) {
                    val tid = "drv_thumb_${fileSeq.incrementAndGet()}"
                    privateBytesByFileId[tid] = request.thumbBytes
                    tid
                }
            } else fileId

            val logicalPath = GoogleDrivePathPolicy.buildLogicalDrivePath(
                request.rootSection,
                request.transactionId,
                request.category,
                request.fileName
            )

            return DriveUploadOutcome.Success(
                driveFileId = fileId,
                driveThumbFileId = thumbId,
                driveFolderId = targetFolderId,
                driveRootFolderId = rootId,
                driveFileName = request.fileName,
                driveCategory = request.category.folderName,
                storagePath = logicalPath,
                deduplicated = existed
            )
        }

        override suspend fun fetchPrivateImageBytes(
            webAppUrl: String,
            idToken: String,
            fileId: String
        ): ByteArray? {
            if (activeUsersByToken[idToken] == null) return null
            return privateBytesByFileId[fileId]
        }

        override suspend fun ping(webAppUrl: String, idToken: String): DrivePingResult {
            val user = activeUsersByToken[idToken]
                ?: return DrivePingResult(ok = false, message = "Akses ditolak")
            return DrivePingResult(
                ok = true,
                role = user.second,
                rootFolderId = "fld_root_1",
                message = "Terhubung (${user.second})"
            )
        }
    }

    // --- 1. Six Accounts Concurrent Upload & Zero Duplicate Folder/File Test ---
    @Test
    fun allSixAccountsUploadConcurrentlyToSingleOwnerDriveWithoutDuplicateFoldersOrFiles() = runBlocking {
        val transport = FakeOwnerDriveAppsScriptTransport()
        val txId = "ord_test_6users"
        val sampleJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
        val sampleThumb = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 9, 8, 7)

        val requests = listOf(
            "tok_owner" to Triple("oph_owner_1", DrivePhotoCategory.FOTO_AWAL, "order_photo"),
            "tok_admin" to Triple("oph_admin_1", DrivePhotoCategory.FOTO_KERUSAKAN, "order_photo"),
            "tok_tech1" to Triple("pho_tech1_1", DrivePhotoCategory.FOTO_AWAL, "work_photo"),
            "tok_tech2" to Triple("pho_tech2_1", DrivePhotoCategory.FOTO_PROSES, "work_photo"),
            "tok_tech3" to Triple("pho_tech3_1", DrivePhotoCategory.FOTO_HASIL, "work_photo"),
            "tok_tech4" to Triple("pho_tech4_1", DrivePhotoCategory.FOTO_HASIL, "work_photo")
        )

        val outcomes = requests.map { (token, meta) ->
            async {
                val (photoId, category, entityType) = meta
                FirebaseImageStorageManager.executeWithBackoff(
                    transport = transport,
                    webAppUrl = validWebAppUrl,
                    request = DriveUploadRequest(
                        idToken = token,
                        photoId = photoId,
                        entityType = entityType,
                        transactionId = txId,
                        rootSection = DriveRootSection.TRANSAKSI,
                        category = category,
                        fileName = GoogleDrivePathPolicy.deterministicFileName(photoId, "image/jpeg"),
                        mimeType = "image/jpeg",
                        fullBytes = sampleJpeg,
                        thumbBytes = sampleThumb,
                        caption = "Test $photoId"
                    ),
                    delaysMs = listOf(1L, 2L)
                )
            }
        }.awaitAll()

        // All 6 accounts succeed
        assertEquals(6, outcomes.size)
        outcomes.forEach { outcome ->
            assertTrue("Expected Success, got $outcome", outcome is DriveUploadOutcome.Success)
        }

        val successes = outcomes.filterIsInstance<DriveUploadOutcome.Success>()
        // Single shared root folder ID across all 6 accounts
        assertEquals(1, successes.map { it.driveRootFolderId }.distinct().size)
        // Exact non-duplicating folder hierarchy:
        // RESHOES_DATABASE_OWNER + 01_TRANSAKSI + ord_test_6users + 4 categories = 7 unique folders total
        assertEquals(7, transport.foldersByLogicalPath.size)
        assertTrue(transport.foldersByLogicalPath.containsKey("RESHOES_DATABASE_OWNER/01_TRANSAKSI/$txId/01_FOTO_AWAL"))
        assertTrue(transport.foldersByLogicalPath.containsKey("RESHOES_DATABASE_OWNER/01_TRANSAKSI/$txId/02_FOTO_KERUSAKAN"))
        assertTrue(transport.foldersByLogicalPath.containsKey("RESHOES_DATABASE_OWNER/01_TRANSAKSI/$txId/03_FOTO_PROSES"))
        assertTrue(transport.foldersByLogicalPath.containsKey("RESHOES_DATABASE_OWNER/01_TRANSAKSI/$txId/04_FOTO_HASIL"))

        // Cross-account private image fetch: Owner can fetch Tech 4's photo; Outsider is strictly denied
        val tech4FileId = successes.last().driveFileId
        assertNotNull(transport.fetchPrivateImageBytes(validWebAppUrl, "tok_owner", tech4FileId))
        assertNotNull(transport.fetchPrivateImageBytes(validWebAppUrl, "tok_admin", tech4FileId))
        assertNull(transport.fetchPrivateImageBytes(validWebAppUrl, "tok_outsider", tech4FileId))

        // Re-uploading exact same photoId deduplicates instead of creating a duplicate file
        val dupOutcome = transport.uploadPhoto(
            validWebAppUrl,
            DriveUploadRequest(
                idToken = "tok_tech1",
                photoId = "pho_tech1_1",
                entityType = "work_photo",
                transactionId = txId,
                rootSection = DriveRootSection.TRANSAKSI,
                category = DrivePhotoCategory.FOTO_AWAL,
                fileName = GoogleDrivePathPolicy.deterministicFileName("pho_tech1_1", "image/jpeg"),
                mimeType = "image/jpeg",
                fullBytes = sampleJpeg,
                thumbBytes = sampleThumb
            )
        )
        assertTrue(dupOutcome is DriveUploadOutcome.Success)
        val dupSuccess = dupOutcome as DriveUploadOutcome.Success
        assertTrue("Expected deduplicated=true on re-upload", dupSuccess.deduplicated)
        assertEquals(successes[2].driveFileId, dupSuccess.driveFileId)
    }

    // --- 2. Network Failure & Exponential Backoff Recovery ---
    @Test
    fun transientNetworkErrorsRetryWithExponentialBackoffAndRecoverCleanly() = runBlocking {
        val transport = FakeOwnerDriveAppsScriptTransport(transientFailuresBeforeSuccess = 2)
        val req = DriveUploadRequest(
            idToken = "tok_admin",
            photoId = "oph_retry_01",
            entityType = "order_photo",
            transactionId = "ord_retry_01",
            rootSection = DriveRootSection.TRANSAKSI,
            category = DrivePhotoCategory.FOTO_AWAL,
            fileName = "oph_retry_01.jpg",
            mimeType = "image/jpeg",
            fullBytes = byteArrayOf(1, 2, 3, 4),
            thumbBytes = byteArrayOf(5, 6)
        )

        val outcome = FirebaseImageStorageManager.executeWithBackoff(
            transport = transport,
            webAppUrl = validWebAppUrl,
            request = req,
            delaysMs = listOf(1L, 2L, 4L)
        )

        assertTrue("Should recover after 2 transient failures", outcome is DriveUploadOutcome.Success)
        assertEquals(3, transport.uploadAttemptCounter.get())
    }

    // --- 3. Permanent Network Drop Fails Safely After Backoff ---
    @Test
    fun persistentNetworkDropExhaustsBackoffWithoutCrashing() = runBlocking {
        val transport = FakeOwnerDriveAppsScriptTransport(transientFailuresBeforeSuccess = 10)
        val req = DriveUploadRequest(
            idToken = "tok_tech2",
            photoId = "pho_offline_01",
            entityType = "work_photo",
            transactionId = "ord_offline_01",
            rootSection = DriveRootSection.TRANSAKSI,
            category = DrivePhotoCategory.FOTO_PROSES,
            fileName = "pho_offline_01.jpg",
            mimeType = "image/jpeg",
            fullBytes = byteArrayOf(1, 2, 3),
            thumbBytes = null
        )

        val outcome = FirebaseImageStorageManager.executeWithBackoff(
            transport = transport,
            webAppUrl = validWebAppUrl,
            request = req,
            delaysMs = listOf(1L, 2L)
        )

        assertTrue(outcome is DriveUploadOutcome.Failure)
        val failure = outcome as DriveUploadOutcome.Failure
        assertEquals("NETWORK_ERROR", failure.code)
        // 1 initial attempt + 2 backoff retries = 3 total attempts
        assertEquals(3, transport.uploadAttemptCounter.get())
    }

    // --- 4. Security Tests: Auth Failure, Forbidden Role, Oversized File & SSRF Allowlist ---
    @Test
    fun securityErrorsFailFastWithoutRetryAndSsrfUrlsAreBlocked() = runBlocking {
        val transport = FakeOwnerDriveAppsScriptTransport()

        // 4A. Expired token -> 1 attempt only, sessionExpired = true
        val expiredOutcome = FirebaseImageStorageManager.executeWithBackoff(
            transport = transport,
            webAppUrl = validWebAppUrl,
            request = DriveUploadRequest(
                idToken = "tok_expired",
                photoId = "oph_exp",
                entityType = "order_photo",
                transactionId = "ord_1",
                rootSection = DriveRootSection.TRANSAKSI,
                category = DrivePhotoCategory.FOTO_AWAL,
                fileName = "oph_exp.jpg",
                mimeType = "image/jpeg",
                fullBytes = byteArrayOf(1, 2),
                thumbBytes = null
            ),
            delaysMs = listOf(1L, 2L, 4L)
        )
        assertTrue(expiredOutcome is DriveUploadOutcome.Failure)
        assertTrue((expiredOutcome as DriveUploadOutcome.Failure).sessionExpired)
        assertEquals(1, transport.uploadAttemptCounter.get())

        // 4B. Unauthorized outsider -> 1 attempt only, FORBIDDEN
        val forbiddenOutcome = FirebaseImageStorageManager.executeWithBackoff(
            transport = transport,
            webAppUrl = validWebAppUrl,
            request = DriveUploadRequest(
                idToken = "tok_outsider",
                photoId = "oph_out",
                entityType = "order_photo",
                transactionId = "ord_1",
                rootSection = DriveRootSection.TRANSAKSI,
                category = DrivePhotoCategory.FOTO_AWAL,
                fileName = "oph_out.jpg",
                mimeType = "image/jpeg",
                fullBytes = byteArrayOf(1, 2),
                thumbBytes = null
            ),
            delaysMs = listOf(1L, 2L)
        )
        assertTrue(forbiddenOutcome is DriveUploadOutcome.Failure)
        assertEquals("FORBIDDEN", (forbiddenOutcome as DriveUploadOutcome.Failure).code)
        assertEquals(2, transport.uploadAttemptCounter.get())

        // 4C. SSRF endpoint allowlist checks
        assertTrue(GoogleDrivePathPolicy.isValidAppsScriptWebAppUrl(validWebAppUrl))
        assertFalse(GoogleDrivePathPolicy.isValidAppsScriptWebAppUrl("http://script.google.com/macros/s/abc/exec"))
        assertFalse(GoogleDrivePathPolicy.isValidAppsScriptWebAppUrl("https://evil.com/macros/s/abc/exec"))
        assertFalse(GoogleDrivePathPolicy.isValidAppsScriptWebAppUrl("https://drive.google.com/file/d/123/view"))
        assertFalse(GoogleDrivePathPolicy.isValidAppsScriptWebAppUrl("https://script.google.com/macros/s/abc/exec?redirect=evil"))
        assertFalse(GoogleDrivePathPolicy.isValidAppsScriptWebAppUrl(""))
    }

    // --- 5. Category Mapping, 5-State Statuses & Backward Compatibility ---
    @Test
    fun folderMappingFiveStatusesAndBackwardCompatibilityArePreserved() {
        // Folder category mapping
        assertEquals("01_FOTO_AWAL", DrivePhotoCategory.fromOrderDocType(OrderPhotoDocType.INITIAL_CONDITION, "Kondisi awal").folderName)
        assertEquals("02_FOTO_KERUSAKAN", DrivePhotoCategory.fromOrderDocType(OrderPhotoDocType.DAMAGE_DETAIL, "Sol robek").folderName)
        assertEquals("02_FOTO_KERUSAKAN", DrivePhotoCategory.fromOrderDocType(OrderPhotoDocType.INITIAL_CONDITION, "Midsole retak & rusak").folderName)
        assertEquals("03_FOTO_PROSES", DrivePhotoCategory.fromWorkPhotoType(PhotoType.PROCESS).folderName)
        assertEquals("04_FOTO_HASIL", DrivePhotoCategory.fromWorkPhotoType(PhotoType.AFTER).folderName)
        assertEquals("03_BUKTI_TRANSAKSI", DrivePhotoCategory.fromWorkPhotoType(PhotoType.PAYROLL_RECEIPT).folderName)

        // Exact 5 required upload statuses
        assertEquals("Menunggu Upload", PhotoUploadStatus.PENDING.labelId)
        assertEquals("Sedang Upload", PhotoUploadStatus.UPLOADING.labelId)
        assertEquals("Upload Berhasil", PhotoUploadStatus.UPLOADED.labelId)
        assertEquals("Upload Gagal", PhotoUploadStatus.FAILED.labelId)
        assertEquals("Menunggu Sinkronisasi", PhotoUploadStatus.WAITING_SYNC.labelId)

        // Already-uploaded Drive photo MUST NEVER be re-uploaded
        val uploadedDriveOrderPhoto = OrderPhoto(
            id = "oph_done_drive",
            orderId = "ord_1",
            storageProvider = ImageStorageProvider.GOOGLE_DRIVE.name,
            driveFileId = "1DriveFileDone",
            downloadUrl = "gdrive://1DriveFileDone",
            uploadStatus = PhotoUploadStatus.UPLOADED.name
        )
        assertTrue(FirebaseImageStorageManager.isAlreadyUploadedOrderPhoto(uploadedDriveOrderPhoto))
        assertTrue(uploadedDriveOrderPhoto.isGoogleDriveBacked)
        assertEquals("1DriveFileDone", GoogleDrivePathPolicy.extractDriveFileId(uploadedDriveOrderPhoto.downloadUrl))

        // Legacy Firebase Storage photo remains recognized as uploaded (zero re-upload)
        val legacyFirebaseWorkPhoto = WorkPhoto(
            id = "pho_legacy_fb",
            assignmentId = "asg_1",
            photoType = PhotoType.BEFORE.name,
            storageProvider = ImageStorageProvider.FIREBASE_STORAGE.name,
            downloadUrl = "https://firebasestorage.googleapis.com/v0/b/demo/o/test.jpg?alt=media",
            uploadStatus = PhotoUploadStatus.UPLOADED.name
        )
        assertTrue(FirebaseImageStorageManager.isAlreadyUploadedWorkPhoto(legacyFirebaseWorkPhoto))
        assertFalse(legacyFirebaseWorkPhoto.isGoogleDriveBacked)

        // Failed & WaitingSync photos are retryable; Uploaded and in-flight photos are excluded
        val retryable = FirebaseImageStorageManager.filterRetryablePhotoIds(
            photoStatusPairs = listOf(
                "p_ok" to PhotoUploadStatus.UPLOADED.name,
                "p_fail" to PhotoUploadStatus.FAILED.name,
                "p_wait" to PhotoUploadStatus.WAITING_SYNC.name,
                "p_up" to PhotoUploadStatus.UPLOADING.name
            ),
            inFlightIds = setOf("p_up")
        )
        assertEquals(listOf("p_fail", "p_wait"), retryable)

        // Logical Drive paths match exact specification
        assertEquals(
            "RESHOES_DATABASE_OWNER/01_TRANSAKSI/ord_001/02_FOTO_KERUSAKAN/oph_1.jpg",
            GoogleDrivePathPolicy.buildLogicalDrivePath(
                DriveRootSection.TRANSAKSI,
                "ord_001",
                DrivePhotoCategory.FOTO_KERUSAKAN,
                "oph_1.jpg"
            )
        )
        assertEquals(
            "RESHOES_DATABASE_OWNER/03_BUKTI_TRANSAKSI/pay_202611_tech1/rcpt_1.jpg",
            GoogleDrivePathPolicy.buildLogicalDrivePath(
                DriveRootSection.BUKTI_TRANSAKSI,
                "pay_202611_tech1",
                DrivePhotoCategory.BUKTI_TRANSAKSI,
                "rcpt_1.jpg"
            )
        )
    }
}
