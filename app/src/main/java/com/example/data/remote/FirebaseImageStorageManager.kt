package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.data.DrivePhotoCategory
import com.example.data.DriveRootSection
import com.example.data.ImageStorageProvider
import com.example.data.OrderPhoto
import com.example.data.OrderPhotoDocType
import com.example.data.PhotoType
import com.example.data.PhotoUploadStatus
import com.example.data.WorkPhoto
import com.example.data.local.ReShoesDatabase
import com.example.util.OrderPhotoStorage
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.tasks.await
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

data class OrderPhotoUploadTask(
    val photoId: String,
    val orderId: String,
    val localFilePath: String,
    val localThumbPath: String?,
    val storagePath: String,
    val thumbnailPath: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val driveCategory: DrivePhotoCategory = DrivePhotoCategory.FOTO_AWAL,
    val rootSection: DriveRootSection = DriveRootSection.TRANSAKSI,
    val caption: String? = null,
    val retryCount: Int = 0
)

data class WorkPhotoUploadTask(
    val photoId: String,
    val assignmentId: String,
    val transactionId: String = assignmentId,
    val localFilePath: String,
    val localThumbPath: String?,
    val storagePath: String,
    val thumbnailPath: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val driveCategory: DrivePhotoCategory = DrivePhotoCategory.FOTO_PROSES,
    val rootSection: DriveRootSection = DriveRootSection.TRANSAKSI,
    val caption: String? = null,
    val retryCount: Int = 0
)

data class ImageUploadQueueState(
    val inFlightIds: Set<String> = emptySet(),
    val failedOrderPhotoIds: Set<String> = emptySet(),
    val failedWorkPhotoIds: Set<String> = emptySet(),
    val waitingSyncIds: Set<String> = emptySet(),
    val lastError: String? = null,
    val lastCompletedAtMillis: Long? = null
) {
    val activeUploadCount: Int get() = inFlightIds.size
    val failedCount: Int get() = failedOrderPhotoIds.size + failedWorkPhotoIds.size
    val waitingSyncCount: Int get() = waitingSyncIds.size
    val hasActiveUploads: Boolean get() = inFlightIds.isNotEmpty()
    val hasFailures: Boolean get() = failedCount > 0
}

/**
 * Unified asynchronous image uploader supporting:
 * 1. Primary: Owner's Centralized Google Drive (via authenticated Google Apps Script Web App).
 * 2. Legacy compatibility: Firebase Storage (preserved intact until Owner fully transitions).
 *
 * Guarantees:
 * - Transactions are already committed in Firestore before uploads begin; upload failure NEVER deletes transactions.
 * - Local compressed files remain in private `filesDir` until server upload confirmation succeeds.
 * - Exponential backoff retry for transient network failures.
 * - Offline mode marks photos `WAITING_SYNC` ("Menunggu Sinkronisasi") and auto-resumes on reconnect.
 * - Deterministic filenames + Drive deduplication tag + idempotency guard prevent duplicate files.
 * - Cross-device retry safety: retrying from a non-originating device never corrupts Firestore upload state.
 */
class FirebaseImageStorageManager(
    private val context: Context,
    private val db: FirebaseFirestore,
    private val roomDb: ReShoesDatabase,
    private val scope: CoroutineScope,
    private val auth: FirebaseAuth = Firebase.auth,
    private val driveTransport: DriveImageTransport = OkHttpDriveImageClient(),
    private val backoffDelaysMs: List<Long> = DEFAULT_BACKOFF_DELAYS_MS,
    private val onUploadFailure: (String) -> Unit = {},
    private val onSessionExpired: () -> Unit = {}
) {
    private val storage: FirebaseStorage by lazy { FirebaseStorage.getInstance() }
    private val mutex = Mutex()
    private val uploadSemaphore = Semaphore(permits = MAX_CONCURRENT_UPLOADS)
    private val activeIds = mutableSetOf<String>()

    private val providerRef = AtomicReference(ImageStorageProvider.GOOGLE_DRIVE)
    private val driveWebAppUrlRef = AtomicReference<String?>(null)
    private val isOnlineRef = AtomicBoolean(true)
    private val actorNameRef = AtomicReference("Pengguna ReShoes")
    private val actorRoleRef = AtomicReference("TECHNICIAN")

    private val _queueState = MutableStateFlow(ImageUploadQueueState())
    val queueState: StateFlow<ImageUploadQueueState> = _queueState.asStateFlow()

    fun updateStorageConfiguration(
        provider: ImageStorageProvider,
        driveWebAppUrl: String?
    ) {
        providerRef.set(provider)
        val cleanUrl = driveWebAppUrl?.trim()?.takeIf { it.isNotBlank() }
        driveWebAppUrlRef.set(cleanUrl)
        GoogleDriveImageLoader.configure(cleanUrl, driveTransport)
    }

    fun updateConnectivity(isOnline: Boolean) {
        isOnlineRef.set(isOnline)
    }

    fun updateActiveActor(displayName: String, role: String) {
        if (displayName.isNotBlank()) actorNameRef.set(displayName.take(80))
        if (role.isNotBlank()) actorRoleRef.set(role.take(30))
    }

    fun enqueueOrderPhotos(tasks: List<OrderPhotoUploadTask>) {
        tasks.forEach { task ->
            scope.launch(Dispatchers.IO) {
                uploadSemaphore.withPermit {
                    val startNs = System.nanoTime()
                    uploadOrderPhotoInternal(task)
                    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                    val failed = task.photoId in _queueState.value.failedOrderPhotoIds
                    ConnectivityLatencyTracker.record(
                        operation = ConnectivityOperation.PHOTO_UPLOAD,
                        elapsedMs = elapsedMs,
                        success = !failed,
                        detail = "order_photo:${task.photoId}"
                    )
                }
            }
        }
    }

    fun enqueueWorkPhoto(task: WorkPhotoUploadTask) {
        scope.launch(Dispatchers.IO) {
            uploadSemaphore.withPermit {
                val startNs = System.nanoTime()
                uploadWorkPhotoInternal(task)
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                val failed = task.photoId in _queueState.value.failedWorkPhotoIds
                ConnectivityLatencyTracker.record(
                    operation = ConnectivityOperation.PHOTO_UPLOAD,
                    elapsedMs = elapsedMs,
                    success = !failed,
                    detail = "work_photo:${task.photoId}"
                )
            }
        }
    }

    fun retryOrderPhoto(photo: OrderPhoto) {
        if (isAlreadyUploadedOrderPhoto(photo)) {
            return // Never re-upload already succeeded photos
        }
        val localFile = File(photo.filePath)
        if (!localFile.exists() || localFile.length() <= 0L) {
            onUploadFailure("Foto '${photo.caption ?: photo.id}' dibuat di perangkat lain. Jalankan Coba Lagi dari perangkat asal.")
            return
        }
        val storagePath = photo.storagePath?.takeIf { it.isNotBlank() }
            ?: OrderPhotoStorage.orderPhotoStoragePath(WorkshopCloudConstants.WORKSHOP_ID, photo.orderId, photo.id, photo.mimeType)
        val thumbnailPath = photo.thumbnailPath?.takeIf { it.isNotBlank() }
            ?: OrderPhotoStorage.orderPhotoThumbnailPath(WorkshopCloudConstants.WORKSHOP_ID, photo.orderId, photo.id)
        val thumbCandidate = File(File(context.filesDir, "photo_thumbs"), "${photo.id.take(32)}_thumb.jpg")
        val driveCat = photo.driveCategory?.let { DrivePhotoCategory.safeFromFolder(it) }
            ?: DrivePhotoCategory.fromOrderDocType(OrderPhotoDocType.safeFrom(photo.docType), photo.caption)
        val task = OrderPhotoUploadTask(
            photoId = photo.id,
            orderId = photo.orderId,
            localFilePath = photo.filePath,
            localThumbPath = thumbCandidate.absolutePath.takeIf { thumbCandidate.exists() },
            storagePath = storagePath,
            thumbnailPath = thumbnailPath,
            mimeType = photo.mimeType,
            fileSizeBytes = photo.fileSizeBytes,
            driveCategory = driveCat,
            rootSection = DriveRootSection.TRANSAKSI,
            caption = photo.caption,
            retryCount = photo.retryCount + 1
        )
        enqueueOrderPhotos(listOf(task))
    }

    fun retryWorkPhoto(photo: WorkPhoto) {
        if (isAlreadyUploadedWorkPhoto(photo)) {
            return // Never re-upload already succeeded photos
        }
        val localPath = photo.localFilePath.orEmpty()
        val localFile = File(localPath)
        if (localPath.isBlank() || !localFile.exists() || localFile.length() <= 0L) {
            onUploadFailure("Foto pekerjaan '${photo.photoType}' dibuat di perangkat lain. Jalankan Coba Lagi dari perangkat asal.")
            return
        }
        val storagePath = photo.storagePath?.takeIf { it.isNotBlank() }
            ?: OrderPhotoStorage.workPhotoStoragePath(WorkshopCloudConstants.WORKSHOP_ID, photo.assignmentId, photo.id, photo.mimeType)
        val thumbnailPath = photo.thumbnailPath?.takeIf { it.isNotBlank() }
            ?: OrderPhotoStorage.workPhotoThumbnailPath(WorkshopCloudConstants.WORKSHOP_ID, photo.assignmentId, photo.id)
        val thumbCandidate = File(File(context.filesDir, "photo_thumbs"), "${photo.id.take(32)}_thumb.jpg")
        val photoTypeEnum = PhotoType.safeFrom(photo.photoType)
        val driveCat = photo.driveCategory?.let { DrivePhotoCategory.safeFromFolder(it) }
            ?: DrivePhotoCategory.fromWorkPhotoType(photoTypeEnum)
        val rootSec = if (photoTypeEnum == PhotoType.PAYROLL_RECEIPT) {
            DriveRootSection.BUKTI_TRANSAKSI
        } else {
            DriveRootSection.TRANSAKSI
        }
        val txId = photo.transactionId?.takeIf { it.isNotBlank() } ?: photo.assignmentId
        val task = WorkPhotoUploadTask(
            photoId = photo.id,
            assignmentId = photo.assignmentId,
            transactionId = txId,
            localFilePath = localPath,
            localThumbPath = thumbCandidate.absolutePath.takeIf { thumbCandidate.exists() },
            storagePath = storagePath,
            thumbnailPath = thumbnailPath,
            mimeType = photo.mimeType,
            fileSizeBytes = photo.fileSizeBytes,
            driveCategory = driveCat,
            rootSection = rootSec,
            caption = photo.caption,
            retryCount = photo.retryCount + 1
        )
        enqueueWorkPhoto(task)
    }

    fun retryAllFailed(orderPhotos: List<OrderPhoto>, workPhotos: List<WorkPhoto>) {
        var skippedRemoteCount = 0
        var queuedCount = 0

        orderPhotos
            .filter { it.isFailedUpload || it.isWaitingSync }
            .forEach { photo ->
                val f = File(photo.filePath)
                if (photo.filePath.isNotBlank() && f.exists() && f.length() > 0L) {
                    queuedCount++
                    retryOrderPhoto(photo)
                } else {
                    skippedRemoteCount++
                }
            }
        workPhotos
            .filter { it.isFailedUpload || it.isWaitingSync }
            .forEach { photo ->
                val p = photo.localFilePath.orEmpty()
                val f = File(p)
                if (p.isNotBlank() && f.exists() && f.length() > 0L) {
                    queuedCount++
                    retryWorkPhoto(photo)
                } else {
                    skippedRemoteCount++
                }
            }

        if (queuedCount == 0 && skippedRemoteCount > 0) {
            onUploadFailure("$skippedRemoteCount foto gagal berasal dari perangkat lain. Jalankan Coba Lagi dari perangkat asal yang memotret.")
        }
    }

    /**
     * Automatically resumes only `WAITING_SYNC` photos staged on THIS device when internet reconnects.
     */
    fun resumeWaitingSyncOnReconnect(orderPhotos: List<OrderPhoto>, workPhotos: List<WorkPhoto>) {
        if (!isOnlineRef.get()) return
        orderPhotos
            .filter { it.isWaitingSync && it.filePath.isNotBlank() && File(it.filePath).exists() }
            .forEach { retryOrderPhoto(it) }
        workPhotos
            .filter { it.isWaitingSync && !it.localFilePath.isNullOrBlank() && File(it.localFilePath).exists() }
            .forEach { retryWorkPhoto(it) }
    }

    private suspend fun tryAcquireSlot(photoId: String): Boolean = mutex.withLock {
        if (photoId in activeIds) return false
        activeIds.add(photoId)
        _queueState.update { state ->
            state.copy(
                inFlightIds = activeIds.toSet(),
                failedOrderPhotoIds = state.failedOrderPhotoIds - photoId,
                failedWorkPhotoIds = state.failedWorkPhotoIds - photoId,
                waitingSyncIds = state.waitingSyncIds - photoId
            )
        }
        true
    }

    private suspend fun releaseSlot(photoId: String) = mutex.withLock {
        activeIds.remove(photoId)
        _queueState.update { state -> state.copy(inFlightIds = activeIds.toSet()) }
    }

    private suspend fun uploadOrderPhotoInternal(task: OrderPhotoUploadTask) {
        val cached = roomDb.posOperationsDao().getOrderPhotoById(task.photoId)
        if (cached != null && cached.uploadStatus == PhotoUploadStatus.UPLOADED.name &&
            (!cached.driveFileId.isNullOrBlank() || !cached.downloadUrl.isNullOrBlank())
        ) {
            return
        }
        if (!tryAcquireSlot(task.photoId)) return

        val activeProvider = providerRef.get()
        try {
            val fullFile = File(task.localFilePath)
            if (!fullFile.exists() || fullFile.length() <= 0L) {
                onUploadFailure("File foto lokal tidak ditemukan di perangkat ini. Jalankan Coba Lagi dari perangkat asal.")
                return
            }

            if (!isOnlineRef.get()) {
                persistOrderPhotoStatus(
                    task = task,
                    provider = activeProvider.name,
                    status = PhotoUploadStatus.WAITING_SYNC,
                    error = "Menunggu koneksi internet untuk sinkronisasi foto.",
                    cached = cached
                )
                _queueState.update { it.copy(waitingSyncIds = it.waitingSyncIds + task.photoId) }
                return
            }

            // Mark UPLOADING locally
            roomDb.posOperationsDao().updateOrderPhotoUploadState(
                id = task.photoId,
                storageProvider = activeProvider.name,
                driveFileId = cached?.driveFileId,
                driveThumbFileId = cached?.driveThumbFileId,
                driveFolderId = cached?.driveFolderId,
                driveFileName = cached?.driveFileName,
                driveCategory = task.driveCategory.folderName,
                storagePath = task.storagePath,
                downloadUrl = cached?.downloadUrl,
                thumbnailPath = task.thumbnailPath,
                thumbnailUrl = cached?.thumbnailUrl,
                uploadStatus = PhotoUploadStatus.UPLOADING.name,
                uploadError = null,
                retryCount = task.retryCount
            )

            val fullBytes = fullFile.readBytes()
            if (fullBytes.size.toLong() > OrderPhotoStorage.MAX_COMPRESSED_PHOTO_BYTES) {
                throw IllegalStateException("Ukuran foto melebihi batas 2 MB.")
            }

            val thumbBytes = task.localThumbPath?.let { p ->
                val f = File(p)
                if (f.exists() && f.length() > 0L) f.readBytes() else null
            } ?: OrderPhotoStorage.generateThumbnailBytesFromLocalFile(task.localFilePath)

            if (activeProvider == ImageStorageProvider.GOOGLE_DRIVE) {
                uploadOrderPhotoToGoogleDrive(task, fullBytes, thumbBytes, cached)
            } else {
                uploadOrderPhotoToLegacyFirebaseStorage(task, fullBytes, thumbBytes)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Order photo upload failed for ${task.photoId}", e)
            val errMsg = friendlyStorageErrorMessage(e)
            if (isSessionExpiredError(e)) onSessionExpired()

            val nextStatus = if (!isOnlineRef.get()) PhotoUploadStatus.WAITING_SYNC else PhotoUploadStatus.FAILED
            persistOrderPhotoStatus(
                task = task,
                provider = activeProvider.name,
                status = nextStatus,
                error = errMsg,
                cached = cached
            )
            recordPhotoAuditLog(
                action = "PHOTO_UPLOAD_FAILED",
                entityType = "order_photos",
                entityId = task.photoId,
                details = "Gagal upload foto order ${task.orderId} (${task.driveCategory.folderName}): ${errMsg.take(240)}"
            )
            _queueState.update { state ->
                state.copy(
                    failedOrderPhotoIds = if (nextStatus == PhotoUploadStatus.FAILED) state.failedOrderPhotoIds + task.photoId else state.failedOrderPhotoIds,
                    waitingSyncIds = if (nextStatus == PhotoUploadStatus.WAITING_SYNC) state.waitingSyncIds + task.photoId else state.waitingSyncIds,
                    lastError = errMsg
                )
            }
            onUploadFailure(errMsg)
        } finally {
            releaseSlot(task.photoId)
        }
    }

    private suspend fun uploadOrderPhotoToGoogleDrive(
        task: OrderPhotoUploadTask,
        fullBytes: ByteArray,
        thumbBytes: ByteArray?,
        cached: com.example.data.local.OrderPhotoEntity?
    ) {
        val webAppUrl = driveWebAppUrlRef.get().orEmpty()
        val idToken = requireFreshFirebaseIdToken()
        val fileName = GoogleDrivePathPolicy.deterministicFileName(task.photoId, task.mimeType)

        val request = DriveUploadRequest(
            idToken = idToken,
            photoId = task.photoId,
            entityType = "order_photo",
            transactionId = task.orderId,
            rootSection = task.rootSection,
            category = task.driveCategory,
            fileName = fileName,
            mimeType = task.mimeType,
            fullBytes = fullBytes,
            thumbBytes = thumbBytes,
            caption = task.caption
        )

        var outcome = executeWithBackoff(
            transport = driveTransport,
            webAppUrl = webAppUrl,
            request = request,
            delaysMs = backoffDelaysMs
        )
        var refreshedTokenValid = false
        if (outcome is DriveUploadOutcome.Failure && outcome.sessionExpired) {
            val refreshed = runCatching { requireFreshFirebaseIdToken(forceRefresh = true) }.getOrNull()
            if (!refreshed.isNullOrBlank()) {
                refreshedTokenValid = true
                outcome = executeWithBackoff(
                    transport = driveTransport,
                    webAppUrl = webAppUrl,
                    request = request.copy(idToken = refreshed),
                    delaysMs = backoffDelaysMs
                )
            }
        }

        when (outcome) {
            is DriveUploadOutcome.Success -> {
                val gdriveFullUri = GoogleDrivePathPolicy.driveUriForFileId(outcome.driveFileId)
                val gdriveThumbUri = GoogleDrivePathPolicy.driveUriForFileId(outcome.driveThumbFileId)

                db.collection("order_photos").document(task.photoId)
                    .update(
                        mapOf(
                            "storageProvider" to ImageStorageProvider.GOOGLE_DRIVE.name,
                            "driveFileId" to outcome.driveFileId,
                            "driveThumbFileId" to outcome.driveThumbFileId,
                            "driveFolderId" to outcome.driveFolderId,
                            "driveFileName" to outcome.driveFileName,
                            "driveCategory" to outcome.driveCategory,
                            "storagePath" to outcome.storagePath,
                            "downloadUrl" to gdriveFullUri,
                            "thumbnailPath" to outcome.storagePath,
                            "thumbnailUrl" to gdriveThumbUri,
                            "uploadStatus" to PhotoUploadStatus.UPLOADED.name,
                            "uploadError" to null,
                            "retryCount" to task.retryCount,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()

                roomDb.posOperationsDao().updateOrderPhotoUploadState(
                    id = task.photoId,
                    storageProvider = ImageStorageProvider.GOOGLE_DRIVE.name,
                    driveFileId = outcome.driveFileId,
                    driveThumbFileId = outcome.driveThumbFileId,
                    driveFolderId = outcome.driveFolderId,
                    driveFileName = outcome.driveFileName,
                    driveCategory = outcome.driveCategory,
                    storagePath = outcome.storagePath,
                    downloadUrl = gdriveFullUri,
                    thumbnailPath = outcome.storagePath,
                    thumbnailUrl = gdriveThumbUri,
                    uploadStatus = PhotoUploadStatus.UPLOADED.name,
                    uploadError = null,
                    retryCount = task.retryCount
                )

                recordPhotoAuditLog(
                    action = "PHOTO_UPLOADED",
                    entityType = "order_photos",
                    entityId = task.photoId,
                    details = "Foto order ${task.orderId} tersimpan ke Google Drive Owner (${outcome.driveCategory}, FileID: ${outcome.driveFileId})"
                )

                _queueState.update { state ->
                    state.copy(
                        failedOrderPhotoIds = state.failedOrderPhotoIds - task.photoId,
                        waitingSyncIds = state.waitingSyncIds - task.photoId,
                        lastCompletedAtMillis = System.currentTimeMillis()
                    )
                }
            }
            is DriveUploadOutcome.Failure -> {
                val effectiveMsg = if (outcome.sessionExpired && refreshedTokenValid) {
                    "Token Google aktif, namun ditolak Apps Script. Perbarui Code.gs terbaru lalu Deploy versi baru di Apps Script Owner."
                } else {
                    if (outcome.sessionExpired && !refreshedTokenValid) onSessionExpired()
                    outcome.message
                }
                val nextStatus = if (!isOnlineRef.get() || outcome.code == "NETWORK_ERROR") {
                    if (!isOnlineRef.get()) PhotoUploadStatus.WAITING_SYNC else PhotoUploadStatus.FAILED
                } else {
                    PhotoUploadStatus.FAILED
                }
                persistOrderPhotoStatus(
                    task = task,
                    provider = ImageStorageProvider.GOOGLE_DRIVE.name,
                    status = nextStatus,
                    error = effectiveMsg,
                    cached = cached
                )
                recordPhotoAuditLog(
                    action = "PHOTO_UPLOAD_FAILED",
                    entityType = "order_photos",
                    entityId = task.photoId,
                    details = "Upload Drive gagal [${outcome.code}] order ${task.orderId}: ${effectiveMsg.take(240)}"
                )
                _queueState.update { state ->
                    state.copy(
                        failedOrderPhotoIds = if (nextStatus == PhotoUploadStatus.FAILED) state.failedOrderPhotoIds + task.photoId else state.failedOrderPhotoIds,
                        waitingSyncIds = if (nextStatus == PhotoUploadStatus.WAITING_SYNC) state.waitingSyncIds + task.photoId else state.waitingSyncIds,
                        lastError = effectiveMsg
                    )
                }
                onUploadFailure(effectiveMsg)
            }
        }
    }

    private suspend fun uploadOrderPhotoToLegacyFirebaseStorage(
        task: OrderPhotoUploadTask,
        fullBytes: ByteArray,
        thumbBytes: ByteArray?
    ) {
        val fullRef = storage.reference.child(task.storagePath)
        val fullMeta = StorageMetadata.Builder()
            .setContentType(task.mimeType)
            .setCustomMetadata("photoId", task.photoId)
            .setCustomMetadata("orderId", task.orderId)
            .build()
        fullRef.putBytes(fullBytes, fullMeta).await()
        val downloadUrl = fullRef.downloadUrl.await().toString()

        val thumbnailUrl = if (thumbBytes != null && thumbBytes.isNotEmpty()) {
            val thumbRef = storage.reference.child(task.thumbnailPath)
            val thumbMeta = StorageMetadata.Builder()
                .setContentType("image/jpeg")
                .setCustomMetadata("photoId", task.photoId)
                .build()
            thumbRef.putBytes(thumbBytes, thumbMeta).await()
            thumbRef.downloadUrl.await().toString()
        } else {
            downloadUrl
        }

        db.collection("order_photos").document(task.photoId)
            .update(
                mapOf(
                    "storageProvider" to ImageStorageProvider.FIREBASE_STORAGE.name,
                    "storagePath" to task.storagePath,
                    "downloadUrl" to downloadUrl,
                    "thumbnailPath" to task.thumbnailPath,
                    "thumbnailUrl" to thumbnailUrl,
                    "uploadStatus" to PhotoUploadStatus.UPLOADED.name,
                    "uploadError" to null,
                    "retryCount" to task.retryCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

        roomDb.posOperationsDao().updateOrderPhotoUploadState(
            id = task.photoId,
            storageProvider = ImageStorageProvider.FIREBASE_STORAGE.name,
            driveFileId = null,
            driveThumbFileId = null,
            driveFolderId = null,
            driveFileName = null,
            driveCategory = task.driveCategory.folderName,
            storagePath = task.storagePath,
            downloadUrl = downloadUrl,
            thumbnailPath = task.thumbnailPath,
            thumbnailUrl = thumbnailUrl,
            uploadStatus = PhotoUploadStatus.UPLOADED.name,
            uploadError = null,
            retryCount = task.retryCount
        )

        _queueState.update { state ->
            state.copy(
                failedOrderPhotoIds = state.failedOrderPhotoIds - task.photoId,
                waitingSyncIds = state.waitingSyncIds - task.photoId,
                lastCompletedAtMillis = System.currentTimeMillis()
            )
        }
    }

    private suspend fun persistOrderPhotoStatus(
        task: OrderPhotoUploadTask,
        provider: String,
        status: PhotoUploadStatus,
        error: String?,
        cached: com.example.data.local.OrderPhotoEntity?
    ) {
        runCatching {
            roomDb.posOperationsDao().updateOrderPhotoUploadState(
                id = task.photoId,
                storageProvider = provider,
                driveFileId = cached?.driveFileId,
                driveThumbFileId = cached?.driveThumbFileId,
                driveFolderId = cached?.driveFolderId,
                driveFileName = cached?.driveFileName,
                driveCategory = task.driveCategory.folderName,
                storagePath = task.storagePath,
                downloadUrl = cached?.downloadUrl,
                thumbnailPath = task.thumbnailPath,
                thumbnailUrl = cached?.thumbnailUrl,
                uploadStatus = status.name,
                uploadError = error?.take(380),
                retryCount = task.retryCount
            )
        }
        runCatching {
            db.collection("order_photos").document(task.photoId)
                .update(
                    mapOf(
                        "storageProvider" to provider,
                        "driveCategory" to task.driveCategory.folderName,
                        "storagePath" to task.storagePath,
                        "thumbnailPath" to task.thumbnailPath,
                        "uploadStatus" to status.name,
                        "uploadError" to error?.take(380),
                        "retryCount" to task.retryCount,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
        }
    }

    private suspend fun uploadWorkPhotoInternal(task: WorkPhotoUploadTask) {
        val cached = roomDb.dao().getWorkPhotoById(task.photoId)
        if (cached != null && cached.uploadStatus == PhotoUploadStatus.UPLOADED.name &&
            (!cached.driveFileId.isNullOrBlank() || !cached.downloadUrl.isNullOrBlank())
        ) {
            return
        }
        if (!tryAcquireSlot(task.photoId)) return

        val activeProvider = providerRef.get()
        try {
            val fullFile = File(task.localFilePath)
            if (!fullFile.exists() || fullFile.length() <= 0L) {
                onUploadFailure("File foto pekerjaan lokal tidak ditemukan di perangkat ini. Jalankan Coba Lagi dari perangkat asal.")
                return
            }

            if (!isOnlineRef.get()) {
                persistWorkPhotoStatus(
                    task = task,
                    provider = activeProvider.name,
                    status = PhotoUploadStatus.WAITING_SYNC,
                    error = "Menunggu koneksi internet untuk sinkronisasi foto.",
                    cached = cached
                )
                _queueState.update { it.copy(waitingSyncIds = it.waitingSyncIds + task.photoId) }
                return
            }

            roomDb.dao().updateWorkPhotoUploadState(
                id = task.photoId,
                storageProvider = activeProvider.name,
                driveFileId = cached?.driveFileId,
                driveThumbFileId = cached?.driveThumbFileId,
                driveFolderId = cached?.driveFolderId,
                driveFileName = cached?.driveFileName,
                driveCategory = task.driveCategory.folderName,
                storagePath = task.storagePath,
                downloadUrl = cached?.downloadUrl,
                thumbnailPath = task.thumbnailPath,
                thumbnailUrl = cached?.thumbnailUrl,
                uploadStatus = PhotoUploadStatus.UPLOADING.name,
                uploadError = null,
                retryCount = task.retryCount
            )

            val fullBytes = fullFile.readBytes()
            if (fullBytes.size.toLong() > OrderPhotoStorage.MAX_COMPRESSED_PHOTO_BYTES) {
                throw IllegalStateException("Ukuran foto melebihi batas 2 MB.")
            }

            val thumbBytes = task.localThumbPath?.let { p ->
                val f = File(p)
                if (f.exists() && f.length() > 0L) f.readBytes() else null
            } ?: OrderPhotoStorage.generateThumbnailBytesFromLocalFile(task.localFilePath)

            if (activeProvider == ImageStorageProvider.GOOGLE_DRIVE) {
                uploadWorkPhotoToGoogleDrive(task, fullBytes, thumbBytes, cached)
            } else {
                uploadWorkPhotoToLegacyFirebaseStorage(task, fullBytes, thumbBytes)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Work photo upload failed for ${task.photoId}", e)
            val errMsg = friendlyStorageErrorMessage(e)
            if (isSessionExpiredError(e)) onSessionExpired()

            val nextStatus = if (!isOnlineRef.get()) PhotoUploadStatus.WAITING_SYNC else PhotoUploadStatus.FAILED
            persistWorkPhotoStatus(
                task = task,
                provider = activeProvider.name,
                status = nextStatus,
                error = errMsg,
                cached = cached
            )
            recordPhotoAuditLog(
                action = "PHOTO_UPLOAD_FAILED",
                entityType = "work_photos",
                entityId = task.photoId,
                details = "Gagal upload foto kerja ${task.transactionId} (${task.driveCategory.folderName}): ${errMsg.take(240)}"
            )
            _queueState.update { state ->
                state.copy(
                    failedWorkPhotoIds = if (nextStatus == PhotoUploadStatus.FAILED) state.failedWorkPhotoIds + task.photoId else state.failedWorkPhotoIds,
                    waitingSyncIds = if (nextStatus == PhotoUploadStatus.WAITING_SYNC) state.waitingSyncIds + task.photoId else state.waitingSyncIds,
                    lastError = errMsg
                )
            }
            onUploadFailure(errMsg)
        } finally {
            releaseSlot(task.photoId)
        }
    }

    private suspend fun uploadWorkPhotoToGoogleDrive(
        task: WorkPhotoUploadTask,
        fullBytes: ByteArray,
        thumbBytes: ByteArray?,
        cached: com.example.data.local.WorkPhotoEntity?
    ) {
        val webAppUrl = driveWebAppUrlRef.get().orEmpty()
        val idToken = requireFreshFirebaseIdToken()
        val fileName = GoogleDrivePathPolicy.deterministicFileName(task.photoId, task.mimeType)

        val request = DriveUploadRequest(
            idToken = idToken,
            photoId = task.photoId,
            entityType = "work_photo",
            transactionId = task.transactionId,
            rootSection = task.rootSection,
            category = task.driveCategory,
            fileName = fileName,
            mimeType = task.mimeType,
            fullBytes = fullBytes,
            thumbBytes = thumbBytes,
            caption = task.caption
        )

        var outcome = executeWithBackoff(
            transport = driveTransport,
            webAppUrl = webAppUrl,
            request = request,
            delaysMs = backoffDelaysMs
        )
        var refreshedTokenValid = false
        if (outcome is DriveUploadOutcome.Failure && outcome.sessionExpired) {
            val refreshed = runCatching { requireFreshFirebaseIdToken(forceRefresh = true) }.getOrNull()
            if (!refreshed.isNullOrBlank()) {
                refreshedTokenValid = true
                outcome = executeWithBackoff(
                    transport = driveTransport,
                    webAppUrl = webAppUrl,
                    request = request.copy(idToken = refreshed),
                    delaysMs = backoffDelaysMs
                )
            }
        }

        when (outcome) {
            is DriveUploadOutcome.Success -> {
                val gdriveFullUri = GoogleDrivePathPolicy.driveUriForFileId(outcome.driveFileId)
                val gdriveThumbUri = GoogleDrivePathPolicy.driveUriForFileId(outcome.driveThumbFileId)

                db.collection("work_photos").document(task.photoId)
                    .update(
                        mapOf(
                            "storageProvider" to ImageStorageProvider.GOOGLE_DRIVE.name,
                            "driveFileId" to outcome.driveFileId,
                            "driveThumbFileId" to outcome.driveThumbFileId,
                            "driveFolderId" to outcome.driveFolderId,
                            "driveFileName" to outcome.driveFileName,
                            "driveCategory" to outcome.driveCategory,
                            "storagePath" to outcome.storagePath,
                            "downloadUrl" to gdriveFullUri,
                            "thumbnailPath" to outcome.storagePath,
                            "thumbnailUrl" to gdriveThumbUri,
                            "uploadStatus" to PhotoUploadStatus.UPLOADED.name,
                            "uploadError" to null,
                            "retryCount" to task.retryCount,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()

                roomDb.dao().updateWorkPhotoUploadState(
                    id = task.photoId,
                    storageProvider = ImageStorageProvider.GOOGLE_DRIVE.name,
                    driveFileId = outcome.driveFileId,
                    driveThumbFileId = outcome.driveThumbFileId,
                    driveFolderId = outcome.driveFolderId,
                    driveFileName = outcome.driveFileName,
                    driveCategory = outcome.driveCategory,
                    storagePath = outcome.storagePath,
                    downloadUrl = gdriveFullUri,
                    thumbnailPath = outcome.storagePath,
                    thumbnailUrl = gdriveThumbUri,
                    uploadStatus = PhotoUploadStatus.UPLOADED.name,
                    uploadError = null,
                    retryCount = task.retryCount
                )

                recordPhotoAuditLog(
                    action = "PHOTO_UPLOADED",
                    entityType = "work_photos",
                    entityId = task.photoId,
                    details = "Foto pengerjaan ${task.transactionId} tersimpan ke Google Drive Owner (${outcome.driveCategory}, FileID: ${outcome.driveFileId})"
                )

                _queueState.update { state ->
                    state.copy(
                        failedWorkPhotoIds = state.failedWorkPhotoIds - task.photoId,
                        waitingSyncIds = state.waitingSyncIds - task.photoId,
                        lastCompletedAtMillis = System.currentTimeMillis()
                    )
                }
            }
            is DriveUploadOutcome.Failure -> {
                val effectiveMsg = if (outcome.sessionExpired && refreshedTokenValid) {
                    "Token Google aktif, namun ditolak Apps Script. Perbarui Code.gs terbaru lalu Deploy versi baru di Apps Script Owner."
                } else {
                    if (outcome.sessionExpired && !refreshedTokenValid) onSessionExpired()
                    outcome.message
                }
                val nextStatus = if (!isOnlineRef.get()) PhotoUploadStatus.WAITING_SYNC else PhotoUploadStatus.FAILED
                persistWorkPhotoStatus(
                    task = task,
                    provider = ImageStorageProvider.GOOGLE_DRIVE.name,
                    status = nextStatus,
                    error = effectiveMsg,
                    cached = cached
                )
                recordPhotoAuditLog(
                    action = "PHOTO_UPLOAD_FAILED",
                    entityType = "work_photos",
                    entityId = task.photoId,
                    details = "Upload Drive gagal [${outcome.code}] kerja ${task.transactionId}: ${effectiveMsg.take(240)}"
                )
                _queueState.update { state ->
                    state.copy(
                        failedWorkPhotoIds = if (nextStatus == PhotoUploadStatus.FAILED) state.failedWorkPhotoIds + task.photoId else state.failedWorkPhotoIds,
                        waitingSyncIds = if (nextStatus == PhotoUploadStatus.WAITING_SYNC) state.waitingSyncIds + task.photoId else state.waitingSyncIds,
                        lastError = effectiveMsg
                    )
                }
                onUploadFailure(effectiveMsg)
            }
        }
    }

    private suspend fun uploadWorkPhotoToLegacyFirebaseStorage(
        task: WorkPhotoUploadTask,
        fullBytes: ByteArray,
        thumbBytes: ByteArray?
    ) {
        val fullRef = storage.reference.child(task.storagePath)
        val fullMeta = StorageMetadata.Builder()
            .setContentType(task.mimeType)
            .setCustomMetadata("photoId", task.photoId)
            .setCustomMetadata("assignmentId", task.assignmentId)
            .build()
        fullRef.putBytes(fullBytes, fullMeta).await()
        val downloadUrl = fullRef.downloadUrl.await().toString()

        val thumbnailUrl = if (thumbBytes != null && thumbBytes.isNotEmpty()) {
            val thumbRef = storage.reference.child(task.thumbnailPath)
            val thumbMeta = StorageMetadata.Builder()
                .setContentType("image/jpeg")
                .setCustomMetadata("photoId", task.photoId)
                .build()
            thumbRef.putBytes(thumbBytes, thumbMeta).await()
            thumbRef.downloadUrl.await().toString()
        } else {
            downloadUrl
        }

        db.collection("work_photos").document(task.photoId)
            .update(
                mapOf(
                    "storageProvider" to ImageStorageProvider.FIREBASE_STORAGE.name,
                    "storagePath" to task.storagePath,
                    "downloadUrl" to downloadUrl,
                    "thumbnailPath" to task.thumbnailPath,
                    "thumbnailUrl" to thumbnailUrl,
                    "uploadStatus" to PhotoUploadStatus.UPLOADED.name,
                    "uploadError" to null,
                    "retryCount" to task.retryCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

        roomDb.dao().updateWorkPhotoUploadState(
            id = task.photoId,
            storageProvider = ImageStorageProvider.FIREBASE_STORAGE.name,
            driveFileId = null,
            driveThumbFileId = null,
            driveFolderId = null,
            driveFileName = null,
            driveCategory = task.driveCategory.folderName,
            storagePath = task.storagePath,
            downloadUrl = downloadUrl,
            thumbnailPath = task.thumbnailPath,
            thumbnailUrl = thumbnailUrl,
            uploadStatus = PhotoUploadStatus.UPLOADED.name,
            uploadError = null,
            retryCount = task.retryCount
        )

        _queueState.update { state ->
            state.copy(
                failedWorkPhotoIds = state.failedWorkPhotoIds - task.photoId,
                waitingSyncIds = state.waitingSyncIds - task.photoId,
                lastCompletedAtMillis = System.currentTimeMillis()
            )
        }
    }

    private suspend fun persistWorkPhotoStatus(
        task: WorkPhotoUploadTask,
        provider: String,
        status: PhotoUploadStatus,
        error: String?,
        cached: com.example.data.local.WorkPhotoEntity?
    ) {
        runCatching {
            roomDb.dao().updateWorkPhotoUploadState(
                id = task.photoId,
                storageProvider = provider,
                driveFileId = cached?.driveFileId,
                driveThumbFileId = cached?.driveThumbFileId,
                driveFolderId = cached?.driveFolderId,
                driveFileName = cached?.driveFileName,
                driveCategory = task.driveCategory.folderName,
                storagePath = task.storagePath,
                downloadUrl = cached?.downloadUrl,
                thumbnailPath = task.thumbnailPath,
                thumbnailUrl = cached?.thumbnailUrl,
                uploadStatus = status.name,
                uploadError = error?.take(380),
                retryCount = task.retryCount
            )
        }
        runCatching {
            db.collection("work_photos").document(task.photoId)
                .update(
                    mapOf(
                        "storageProvider" to provider,
                        "driveCategory" to task.driveCategory.folderName,
                        "storagePath" to task.storagePath,
                        "thumbnailPath" to task.thumbnailPath,
                        "uploadStatus" to status.name,
                        "uploadError" to error?.take(380),
                        "retryCount" to task.retryCount,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
        }
    }

    private suspend fun requireFreshFirebaseIdToken(forceRefresh: Boolean = false): String {
        val user = auth.currentUser
            ?: throw SecurityException("Sesi login Google berakhir. Masuk ulang lalu tekan Coba Lagi.")
        val token = user.getIdToken(forceRefresh).await().token
        if (token.isNullOrBlank()) {
            throw SecurityException("Token autentikasi Firebase kosong. Silakan login ulang.")
        }
        return token
    }

    suspend fun testDriveConnection(webAppUrl: String): DrivePingResult {
        val startNs = System.nanoTime()
        val token = runCatching { requireFreshFirebaseIdToken(forceRefresh = true) }.getOrElse {
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            ConnectivityLatencyTracker.record(ConnectivityOperation.DRIVE_PING, elapsedMs, false, "token_error")
            return DrivePingResult(ok = false, message = it.localizedMessage ?: "Sesi Google tidak aktif.")
        }
        val result = driveTransport.ping(webAppUrl, token)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        ConnectivityLatencyTracker.record(ConnectivityOperation.DRIVE_PING, elapsedMs, result.ok, "ping")
        if (!result.ok && result.message.contains("Sesi Firebase", ignoreCase = true)) {
            return result.copy(
                message = "Token Google aktif, namun ditolak Apps Script. Salin Code.gs terbaru ke Apps Script Owner lalu Deploy > Manage deployments > New version."
            )
        }
        return result
    }

    private suspend fun recordPhotoAuditLog(
        action: String,
        entityType: String,
        entityId: String,
        details: String
    ) {
        val uid = auth.currentUser?.uid ?: return
        val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        runCatching {
            db.collection("audit_logs").document(logId).set(
                mapOf(
                    "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                    "actorUid" to uid,
                    "actorName" to actorNameRef.get().ifBlank { "ReShoes User" }.take(80),
                    "actorRole" to actorRoleRef.get().ifBlank { "TECHNICIAN" }.take(30),
                    "action" to action.take(60),
                    "entityType" to entityType.take(60),
                    "entityId" to entityId.take(128),
                    "details" to details.trim().ifBlank { action }.take(590),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    companion object {
        private const val TAG = "ReShoesImageUpload"
        const val MAX_CONCURRENT_UPLOADS = 2
        val DEFAULT_BACKOFF_DELAYS_MS: List<Long> = listOf(1_500L, 4_000L, 8_000L)

        fun isAlreadyUploadedOrderPhoto(photo: OrderPhoto): Boolean =
            photo.uploadStatusEnum == PhotoUploadStatus.UPLOADED &&
                (!photo.driveFileId.isNullOrBlank() || !photo.downloadUrl.isNullOrBlank())

        fun isAlreadyUploadedWorkPhoto(photo: WorkPhoto): Boolean =
            photo.uploadStatusEnum == PhotoUploadStatus.UPLOADED &&
                (!photo.driveFileId.isNullOrBlank() || !photo.downloadUrl.isNullOrBlank())

        /**
         * Pure JVM-testable exponential backoff runner for Google Drive uploads.
         * Retries ONLY transient network/5xx errors; stops immediately on 401/403/400/413.
         */
        suspend fun executeWithBackoff(
            transport: DriveImageTransport,
            webAppUrl: String,
            request: DriveUploadRequest,
            delaysMs: List<Long> = DEFAULT_BACKOFF_DELAYS_MS,
            sleeper: suspend (Long) -> Unit = { delay(it) }
        ): DriveUploadOutcome {
            var attempt = 0
            while (true) {
                val result = transport.uploadPhoto(webAppUrl, request)
                if (result is DriveUploadOutcome.Success) return result
                val failure = result as DriveUploadOutcome.Failure
                if (!failure.retryable || attempt >= delaysMs.size) {
                    return failure
                }
                sleeper(delaysMs[attempt])
                attempt++
            }
        }

        /**
         * Pure JVM-testable helper: returns only FAILED or WAITING_SYNC photo IDs eligible for retry,
         * strictly excluding UPLOADED or currently in-flight IDs to prevent duplicate uploads.
         */
        fun filterRetryablePhotoIds(
            photoStatusPairs: List<Pair<String, String>>,
            inFlightIds: Set<String>
        ): List<String> = photoStatusPairs
            .filter { (id, status) ->
                (status == PhotoUploadStatus.FAILED.name || status == PhotoUploadStatus.WAITING_SYNC.name) &&
                    id !in inFlightIds
            }
            .map { it.first }
            .distinct()
    }
}
