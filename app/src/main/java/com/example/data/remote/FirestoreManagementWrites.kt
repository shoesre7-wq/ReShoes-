package com.example.data.remote

import android.content.Context
import com.example.data.AppRole
import com.example.data.ArchiveBatch
import com.example.data.ArchiveStatus
import com.example.data.AssignmentStatus
import com.example.data.DrivePhotoCategory
import com.example.data.DriveRootSection
import com.example.data.FinancialAdjustment
import com.example.data.FinancialPeriodSnapshot
import com.example.data.ImageStorageProvider
import com.example.data.OpexCategoryCode
import com.example.data.OpexStatus
import com.example.data.Order
import com.example.data.OrderStatus
import com.example.data.OtherFinancialType
import com.example.data.PaidStatus
import com.example.data.Payroll
import com.example.data.PayrollPayment
import com.example.data.PayrollStatus
import com.example.data.PhotoType
import com.example.data.PhotoUploadStatus
import com.example.data.PinAccount
import com.example.data.ReShoesFinanceRepository
import com.example.data.ServiceStageConfig
import com.example.data.ServiceTemplate
import com.example.data.Shoe
import com.example.data.ShoeStatus
import com.example.data.TechnicianEarning
import com.example.data.WorkAssignment
import com.example.data.WorkPhoto
import com.example.data.local.JsonCodec
import com.example.util.Formatters
import com.example.util.OrderPhotoStorage
import com.example.util.PreparedWorkPhoto
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Cloud-first Firestore write operations for Master Templates, Technicians,
 * System Settings, Payroll, Bi-Monthly Archive/Reset, and Owner Financial Intelligence Center.
 */
class FirestoreManagementWrites(
    private val central: FirestoreCentralRepository,
    private val localFinanceHelper: ReShoesFinanceRepository
) {
    private val db = central.firestore
    private val auth = central.auth

    private fun compactMap(vararg pairs: Pair<String, Any?>): Map<String, Any> =
        buildMap {
            for ((k, v) in pairs) {
                if (v != null) put(k, v)
            }
        }

    // --- 1. Master Service Templates (Atomic Optimistic-Lock Transaction + Input Validation) ---
    suspend fun saveServiceTemplateVersion(
        actor: PinAccount,
        template: ServiceTemplate,
        name: String,
        description: String,
        stages: List<ServiceStageConfig>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        ConnectivityLatencyTracker.measureResult(
            operation = ConnectivityOperation.PRICE_TEMPLATE_UPDATE,
            detail = template.id
        ) {
            try {
                val uid = central.requireUid()
                require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                    "Hanya Owner atau Admin yang dapat mengubah Master Layanan."
                }
                val inputCheck = ServiceTemplateIntegrityGuard.validateInputs(name, stages)
                require(inputCheck.valid) { inputCheck.errorMessage ?: "Data layanan tidak valid." }

                val docRef = db.collection("service_templates").document(template.id)
                val cleanName = name.trim().take(80)
                val cleanDesc = description.trim().take(300).ifBlank { null }
                val encodedStages = JsonCodec.encodeStages(stages)

                db.runTransaction { tx ->
                    val snap = tx.get(docRef)
                    val currentServerVersion = if (snap.exists()) snap.getLong("version") ?: 1L else null
                    val conflictCheck = ServiceTemplateIntegrityGuard.checkOptimisticVersion(
                        expectedClientVersion = template.version,
                        currentServerVersion = currentServerVersion
                    )
                    if (!conflictCheck.valid) {
                        throw IllegalStateException(conflictCheck.errorMessage ?: "Konflik versi Master Layanan.")
                    }
                    val nextVersion = ServiceTemplateIntegrityGuard.nextServerVersion(currentServerVersion)

                    if (snap.exists()) {
                        tx.update(
                            docRef,
                            compactMap(
                                "name" to cleanName,
                                "description" to cleanDesc,
                                "version" to nextVersion,
                                "active" to template.active,
                                "stagesJson" to encodedStages,
                                "updatedByUid" to uid,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    } else {
                        tx.set(
                            docRef,
                            compactMap(
                                "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                                "code" to template.code,
                                "name" to cleanName,
                                "description" to cleanDesc,
                                "version" to nextVersion,
                                "active" to template.active,
                                "stagesJson" to encodedStages,
                                "updatedByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    tx.set(
                        db.collection("audit_logs").document(central.newCloudId("log")),
                        central.buildAuditMap(
                            actorUid = uid,
                            actorName = actor.displayName,
                            actorRole = actor.role,
                            action = "SERVICE_TEMPLATE_UPDATED",
                            entityType = "service_templates",
                            entityId = template.id,
                            details = "Template $cleanName diperbarui ke v$nextVersion (${stages.size} tahap)"
                        )
                    )
                }.await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, FirestoreOperationType.WRITE, "service_templates/${template.id}", auth)
                Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
            }
        }
    }

    // --- 2. Technicians Profile CRUD ---
    suspend fun saveTechnician(
        actor: PinAccount,
        existingId: String?,
        name: String,
        phone: String,
        roleTitle: AppRole,
        skills: List<String>,
        maxActiveTasks: Long,
        active: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat mengelola profil teknisi."
            }
            val id = existingId ?: central.newCloudId("tech")
            val docRef = db.collection("technicians").document(id)
            val exists = existingId != null && docRef.get().await().exists()
            val batch = db.batch()
            if (exists) {
                batch.update(
                    docRef,
                    compactMap(
                        "name" to name.trim().take(80),
                        "phone" to phone.trim().take(40).ifBlank { null },
                        "roleTitle" to roleTitle.name,
                        "skills" to skills.take(10),
                        "active" to active,
                        "maxActiveTasks" to maxActiveTasks.coerceIn(1L, 20L),
                        "updatedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    docRef,
                    compactMap(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "name" to name.trim().take(80),
                        "phone" to phone.trim().take(40).ifBlank { null },
                        "roleTitle" to roleTitle.name,
                        "skills" to skills.take(10),
                        "active" to active,
                        "maxActiveTasks" to maxActiveTasks.coerceIn(1L, 20L),
                        "updatedByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = if (exists) "TECHNICIAN_UPDATED" else "TECHNICIAN_CREATED",
                    entityType = "technicians",
                    entityId = id,
                    details = "${if (exists) "Memperbarui" else "Menambah"} profil teknisi ${name.trim()} (${roleTitle.labelId})"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.WRITE, "technicians", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    // --- 3. System Settings (Owner Only) ---
    suspend fun updateSystemSettings(
        actor: PinAccount,
        shopName: String,
        maxActiveTasks: Long,
        cycleMonths: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole == AppRole.OWNER) {
                "Hanya Owner yang dapat mengubah pengaturan sistem workshop."
            }
            val ref = db.collection("system_settings").document("settings_default")
            val exists = ref.get().await().exists()
            val batch = db.batch()
            if (exists) {
                batch.update(
                    ref,
                    mapOf(
                        "shopName" to shopName.trim().take(80),
                        "maxActiveTasksPerTech" to maxActiveTasks.coerceIn(1L, 20L),
                        "biMonthlyCycleMonths" to cycleMonths.coerceIn(1L, 12L),
                        "updatedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    ref,
                    mapOf(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "shopName" to shopName.trim().take(80),
                        "maxActiveTasksPerTech" to maxActiveTasks.coerceIn(1L, 20L),
                        "orderSequence" to 0L,
                        "biMonthlyCycleMonths" to cycleMonths.coerceIn(1L, 12L),
                        "nextArchiveSchedule" to Formatters.nextArchiveScheduleLabel(),
                        "updatedByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "SETTINGS_UPDATED",
                    entityType = "system_settings",
                    entityId = "settings_default",
                    details = "Pengaturan workshop diperbarui ($shopName, maks $maxActiveTasks tugas, siklus $cycleMonths bln)"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.UPDATE, "system_settings/settings_default", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    // --- 3B. Centralized Google Drive Owner Storage Settings (Owner Only) ---
    suspend fun updateDriveStorageSettings(
        actor: PinAccount,
        provider: ImageStorageProvider,
        driveWebAppUrl: String?,
        driveRootFolderId: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole == AppRole.OWNER) {
                "Hanya Owner yang dapat mengubah konfigurasi Google Drive terpusat."
            }
            val cleanUrl = driveWebAppUrl?.trim()?.takeIf { it.isNotBlank() }
            if (cleanUrl != null && !GoogleDrivePathPolicy.isValidAppsScriptWebAppUrl(cleanUrl)) {
                throw IllegalArgumentException(
                    "URL Web App tidak valid. Harus berformat https://script.google.com/macros/s/.../exec"
                )
            }
            val cleanRootId = driveRootFolderId?.trim()?.take(200)?.takeIf { it.isNotBlank() }

            val ref = db.collection("system_settings").document("settings_default")
            val exists = ref.get().await().exists()
            val batch = db.batch()
            if (exists) {
                batch.update(
                    ref,
                    mapOf(
                        "imageStorageProvider" to provider.name,
                        "driveWebAppUrl" to cleanUrl,
                        "driveRootFolderId" to cleanRootId,
                        "updatedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    ref,
                    compactMap(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "shopName" to "ReShoes Shoecare",
                        "maxActiveTasksPerTech" to 3L,
                        "orderSequence" to 0L,
                        "biMonthlyCycleMonths" to 2L,
                        "nextArchiveSchedule" to Formatters.nextArchiveScheduleLabel(),
                        "imageStorageProvider" to provider.name,
                        "driveWebAppUrl" to cleanUrl,
                        "driveRootFolderId" to cleanRootId,
                        "updatedByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "DRIVE_STORAGE_CONFIGURED",
                    entityType = "system_settings",
                    entityId = "settings_default",
                    details = "Konfigurasi penyimpanan foto diperbarui ke ${provider.labelId} (${if (cleanUrl != null) "Web App Aktif" else "Belum diset"})"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.UPDATE, "system_settings/settings_default", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    // --- 4. Monthly Payroll Generation & Workflow ---
    suspend fun generateMonthlyPayroll(
        actor: PinAccount,
        periodMonth: String,
        earnings: List<TechnicianEarning>,
        existingPayrolls: List<Payroll>,
        existingAdjustments: List<FinancialAdjustment>,
        existingPayments: List<PayrollPayment>
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat membuat payroll bulanan."
            }
            val periodEarnings = earnings.filter { it.periodMonth == periodMonth }
            require(periodEarnings.isNotEmpty()) {
                "Belum ada upah teknisi yang disetujui QC pada periode $periodMonth."
            }
            val grouped = periodEarnings.groupBy { it.technicianId }
            val batch = db.batch()

            grouped.forEach { (techId, techEarnings) ->
                val techName = techEarnings.first().technicianName
                val payrollId = "pay_${periodMonth.replace("-", "")}_$techId"
                val existing = existingPayrolls.firstOrNull { it.id == payrollId }
                val gross = techEarnings.sumOf { it.amountRp }
                val adjTotal = existingAdjustments.filter { it.payrollId == payrollId }.sumOf { it.amountRp }
                val paidTotal = existingPayments.filter { it.payrollId == payrollId }.sumOf { it.amountRp }
                val netTotal = (gross + adjTotal).coerceAtLeast(0L)
                val outstanding = (netTotal - paidTotal).coerceAtLeast(0L)
                val computedStatus = when {
                    outstanding == 0L && netTotal > 0L -> PayrollStatus.PAID.name
                    paidTotal > 0L -> PayrollStatus.PARTIALLY_PAID.name
                    existing != null -> existing.status
                    else -> PayrollStatus.DRAFT.name
                }

                val docRef = db.collection("payrolls").document(payrollId)
                if (existing != null) {
                    batch.update(
                        docRef,
                        mapOf(
                            "stageCount" to techEarnings.size.toLong(),
                            "grossEarningsRp" to gross,
                            "adjustmentTotalRp" to adjTotal,
                            "totalPaidRp" to paidTotal,
                            "outstandingRp" to outstanding,
                            "status" to computedStatus,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    batch.set(
                        docRef,
                        compactMap(
                            "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                            "technicianId" to techId,
                            "technicianName" to techName.take(80),
                            "periodMonth" to periodMonth,
                            "stageCount" to techEarnings.size.toLong(),
                            "grossEarningsRp" to gross,
                            "adjustmentTotalRp" to adjTotal,
                            "totalPaidRp" to paidTotal,
                            "outstandingRp" to outstanding,
                            "status" to computedStatus,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "PAYROLL_GENERATED",
                    entityType = "payrolls",
                    entityId = periodMonth,
                    details = "Generate payroll periode $periodMonth untuk ${grouped.size} teknisi"
                )
            )
            batch.commit().await()
            Result.success(grouped.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.WRITE, "payrolls", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    suspend fun advancePayrollStatus(
        actor: PinAccount,
        payroll: Payroll,
        targetStatus: PayrollStatus
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            if (targetStatus == PayrollStatus.APPROVED && actor.appRole != AppRole.OWNER) {
                throw SecurityException("Hanya Owner yang berwenang menyetujui (Approve) payroll.")
            }
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Anda tidak memiliki izin mengubah status payroll."
            }
            val updates = mutableMapOf<String, Any>(
                "status" to targetStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (targetStatus == PayrollStatus.APPROVED) {
                updates["approvedByUid"] = uid
            }
            val batch = db.batch()
            batch.update(db.collection("payrolls").document(payroll.id), updates)
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "PAYROLL_STATUS_${targetStatus.name}",
                    entityType = "payrolls",
                    entityId = payroll.id,
                    details = "Status payroll ${payroll.technicianName} (${payroll.periodMonth}) diubah ke ${targetStatus.labelId}"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.UPDATE, "payrolls/${payroll.id}", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    suspend fun addFinancialAdjustment(
        actor: PinAccount,
        payroll: Payroll,
        amountRp: Long,
        reason: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole == AppRole.OWNER) {
                "Hanya Owner yang berwenang menambahkan bonus/koreksi payroll."
            }
            require(amountRp != 0L) { "Nominal adjustment tidak boleh 0." }
            require(reason.trim().length >= 3) { "Alasan adjustment minimal 3 karakter." }

            val adjId = central.newCloudId("adj")
            val payrollRef = db.collection("payrolls").document(payroll.id)
            db.runTransaction { tx ->
                val snap = tx.get(payrollRef)
                if (!snap.exists()) throw IllegalStateException("Payroll tidak ditemukan di server.")
                val gross = (snap.get("grossEarningsRp") as? Number)?.toLong() ?: 0L
                val oldAdj = (snap.get("adjustmentTotalRp") as? Number)?.toLong() ?: 0L
                val paid = (snap.get("totalPaidRp") as? Number)?.toLong() ?: 0L
                val newAdj = oldAdj + amountRp
                val newNet = (gross + newAdj).coerceAtLeast(0L)
                val newOut = (newNet - paid).coerceAtLeast(0L)

                tx.set(
                    db.collection("financial_adjustments").document(adjId),
                    mapOf(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "payrollId" to payroll.id,
                        "technicianId" to payroll.technicianId,
                        "technicianName" to payroll.technicianName.take(80),
                        "periodMonth" to payroll.periodMonth,
                        "amountRp" to amountRp,
                        "reason" to reason.trim().take(300),
                        "createdByUid" to uid,
                        "createdByName" to actor.displayName.take(80),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.update(
                    payrollRef,
                    mapOf(
                        "adjustmentTotalRp" to newAdj,
                        "outstandingRp" to newOut,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    db.collection("audit_logs").document(central.newCloudId("log")),
                    central.buildAuditMap(
                        actorUid = uid,
                        actorName = actor.displayName,
                        actorRole = actor.role,
                        action = "ADJUSTMENT_CREATED",
                        entityType = "financial_adjustments",
                        entityId = adjId,
                        details = "Adjustment ${Formatters.formatRupiah(amountRp)} untuk ${payroll.technicianName}: ${reason.trim()}"
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.WRITE, "financial_adjustments", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    suspend fun recordPayrollPayment(
        context: Context?,
        actor: PinAccount,
        payroll: Payroll,
        amountRp: Long,
        method: String,
        referenceNote: String,
        receiptPhoto: PreparedWorkPhoto?,
        allEarnings: List<TechnicianEarning>
    ): Result<WorkPhotoUploadTask?> = withContext(Dispatchers.IO) {
        val writtenFiles = mutableListOf<File>()
        try {
            val uid = central.requireUid()
            require(actor.appRole == AppRole.OWNER) {
                "Hanya Owner yang berwenang mencatat pembayaran payroll."
            }
            require(amountRp > 0L) { "Nominal pembayaran harus lebih dari Rp0." }

            val payId = central.newCloudId("pmt")
            var receiptPhotoId: String? = null
            var uploadTask: WorkPhotoUploadTask? = null

            if (receiptPhoto != null) {
                require(context != null) { "Konteks aplikasi tidak tersedia untuk menyimpan bukti transfer." }
                require(receiptPhoto.fileSizeBytes in 1L..OrderPhotoStorage.MAX_COMPRESSED_PHOTO_BYTES) {
                    "Ukuran foto bukti transfer melebihi batas 2 MB."
                }
                val photoId = central.newCloudId("rcpt")
                receiptPhotoId = photoId
                val localPath = OrderPhotoStorage.persistWorkPhotoToPrivateStorage(
                    context = context,
                    assignmentId = payroll.id,
                    photoId = photoId,
                    imageBytes = receiptPhoto.imageBytes,
                    mimeType = receiptPhoto.mimeType
                )
                writtenFiles.add(File(localPath))
                val localThumbPath = OrderPhotoStorage.persistThumbnailToPrivateStorage(
                    context = context,
                    photoId = photoId,
                    thumbBytes = receiptPhoto.thumbnailBytes
                )
                if (localThumbPath != null) writtenFiles.add(File(localThumbPath))

                val storagePath = OrderPhotoStorage.workPhotoStoragePath(
                    WorkshopCloudConstants.WORKSHOP_ID,
                    payroll.id,
                    photoId,
                    receiptPhoto.mimeType
                )
                val thumbnailPath = OrderPhotoStorage.workPhotoThumbnailPath(
                    WorkshopCloudConstants.WORKSHOP_ID,
                    payroll.id,
                    photoId
                )
                val receiptCaption = "Bukti transfer ${payroll.technicianName} (${Formatters.formatRupiah(amountRp)})"
                uploadTask = WorkPhotoUploadTask(
                    photoId = photoId,
                    assignmentId = payroll.id,
                    transactionId = payroll.id,
                    localFilePath = localPath,
                    localThumbPath = localThumbPath,
                    storagePath = storagePath,
                    thumbnailPath = thumbnailPath,
                    mimeType = receiptPhoto.mimeType,
                    fileSizeBytes = receiptPhoto.fileSizeBytes,
                    driveCategory = DrivePhotoCategory.BUKTI_TRANSAKSI,
                    rootSection = DriveRootSection.BUKTI_TRANSAKSI,
                    caption = receiptCaption
                )
            }

            val payrollRef = db.collection("payrolls").document(payroll.id)

            val newOutstanding = db.runTransaction { tx ->
                val snap = tx.get(payrollRef)
                if (!snap.exists()) throw IllegalStateException("Payroll tidak ditemukan.")
                val gross = (snap.get("grossEarningsRp") as? Number)?.toLong() ?: 0L
                val adj = (snap.get("adjustmentTotalRp") as? Number)?.toLong() ?: 0L
                val oldPaid = (snap.get("totalPaidRp") as? Number)?.toLong() ?: 0L
                val curOut = (snap.get("outstandingRp") as? Number)?.toLong() ?: 0L
                require(amountRp <= curOut) {
                    "Nominal pembayaran melebihi sisa outstanding (${Formatters.formatRupiah(curOut)})."
                }

                val taskForDoc = uploadTask
                if (receiptPhotoId != null && taskForDoc != null) {
                    tx.set(
                        db.collection("work_photos").document(receiptPhotoId),
                        compactMap(
                            "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                            "assignmentId" to payroll.id,
                            "transactionId" to payroll.id,
                            "shoeCode" to payroll.periodMonth,
                            "photoType" to PhotoType.PAYROLL_RECEIPT.name,
                            "imageBase64" to "",
                            "driveFileName" to GoogleDrivePathPolicy.deterministicFileName(receiptPhotoId, taskForDoc.mimeType),
                            "driveCategory" to DrivePhotoCategory.BUKTI_TRANSAKSI.folderName,
                            "storagePath" to taskForDoc.storagePath,
                            "thumbnailPath" to taskForDoc.thumbnailPath,
                            "localFilePath" to taskForDoc.localFilePath.take(300),
                            "mimeType" to taskForDoc.mimeType.take(50),
                            "fileSizeBytes" to taskForDoc.fileSizeBytes,
                            "uploadStatus" to PhotoUploadStatus.PENDING.name,
                            "retryCount" to 0L,
                            "caption" to taskForDoc.caption,
                            "uploadedByUid" to uid,
                            "uploadedByName" to actor.displayName.take(80),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.set(
                    db.collection("payroll_payments").document(payId),
                    compactMap(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "payrollId" to payroll.id,
                        "technicianId" to payroll.technicianId,
                        "technicianName" to payroll.technicianName.take(80),
                        "periodMonth" to payroll.periodMonth,
                        "amountRp" to amountRp,
                        "method" to method.trim().take(60),
                        "referenceNote" to referenceNote.trim().take(200).ifBlank { null },
                        "receiptPhotoId" to receiptPhotoId,
                        "recordedByUid" to uid,
                        "recordedByName" to actor.displayName.take(80),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                val newPaid = oldPaid + amountRp
                val netTotal = (gross + adj).coerceAtLeast(0L)
                val out = (netTotal - newPaid).coerceAtLeast(0L)
                val newStatus = if (out == 0L) PayrollStatus.PAID.name else PayrollStatus.PARTIALLY_PAID.name

                tx.update(
                    payrollRef,
                    mapOf(
                        "totalPaidRp" to newPaid,
                        "outstandingRp" to out,
                        "status" to newStatus,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    db.collection("audit_logs").document(central.newCloudId("log")),
                    central.buildAuditMap(
                        actorUid = uid,
                        actorName = actor.displayName,
                        actorRole = actor.role,
                        action = "PAYMENT_RECORDED",
                        entityType = "payroll_payments",
                        entityId = payId,
                        details = "Pembayaran ${Formatters.formatRupiah(amountRp)} ($method) untuk ${payroll.technicianName} (${payroll.periodMonth})"
                    )
                )
                out
            }.await()

            // Sync matching earnings paidStatus in chunked batches (strictly <= 400 ops per Firestore batch)
            val targetPaidStatus = if (newOutstanding == 0L) PaidStatus.PAID.name else PaidStatus.PARTIALLY_PAID.name
            val matching = allEarnings.filter {
                it.technicianId == payroll.technicianId && it.periodMonth == payroll.periodMonth
            }
            FirestoreBatchChunker.chunk(matching).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { e ->
                    batch.update(
                        db.collection("technician_earnings").document(e.id),
                        mapOf("payrollId" to payroll.id, "paidStatus" to targetPaidStatus)
                    )
                }
                batch.commit().await()
            }
            Result.success(uploadTask)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            writtenFiles.forEach { runCatching { it.delete() } }
            handleFirestoreError(e, FirestoreOperationType.WRITE, "payroll_payments", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    // --- 5. Bi-Monthly Archive & Safe Operational Reset ---
    suspend fun generateArchiveBatch(
        actor: PinAccount,
        orders: List<Order>,
        shoes: List<Shoe>,
        assignments: List<WorkAssignment>,
        photos: List<WorkPhoto>,
        earnings: List<TechnicianEarning>,
        payrolls: List<Payroll>
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat membuat arsip dua bulanan."
            }
            val (periodLabel, startMonth, endMonth) = Formatters.currentBiMonthlyWindow()
            val dryRun = localFinanceHelper.evaluateDryRunReset(orders, shoes, assignments, payrolls)
            val totalEarn = earnings.sumOf { it.amountRp }
            val totalPaid = payrolls.sumOf { it.totalPaidRp }
            val hash = Formatters.sha256Short(
                "$periodLabel|${dryRun.eligibleOrders}|${dryRun.eligibleShoes}|${dryRun.eligibleAssignments}|$totalEarn|$totalPaid"
            )
            val batchId = central.newCloudId("arc")

            val batch = db.batch()
            batch.set(
                db.collection("archive_batches").document(batchId),
                mapOf(
                    "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                    "periodLabel" to periodLabel,
                    "startMonth" to startMonth,
                    "endMonth" to endMonth,
                    "orderCount" to dryRun.eligibleOrders.toLong(),
                    "shoeCount" to dryRun.eligibleShoes.toLong(),
                    "assignmentCount" to dryRun.eligibleAssignments.toLong(),
                    "photoCount" to photos.size.toLong(),
                    "totalEarningsRp" to totalEarn,
                    "totalPaidRp" to totalPaid,
                    "payrollClear" to (dryRun.blockedUnpaidPayrolls == 0),
                    "qcClear" to (dryRun.blockedPendingQc == 0 && dryRun.blockedRework == 0),
                    "integrityHash" to hash,
                    "status" to ArchiveStatus.GENERATED.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "ARCHIVE_GENERATED",
                    entityType = "archive_batches",
                    entityId = batchId,
                    details = "Batch arsip $periodLabel dibuat (hash: $hash)"
                )
            )
            batch.commit().await()
            Result.success(batchId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.CREATE, "archive_batches", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    suspend fun verifyArchiveBatch(
        actor: PinAccount,
        batchItem: ArchiveBatch,
        orders: List<Order>,
        shoes: List<Shoe>,
        assignments: List<WorkAssignment>,
        payrolls: List<Payroll>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat memverifikasi arsip."
            }
            val dryRun = localFinanceHelper.evaluateDryRunReset(orders, shoes, assignments, payrolls)
            require(dryRun.blockedPendingQc == 0 && dryRun.blockedRework == 0) {
                "Verifikasi gagal: masih ada ${dryRun.blockedPendingQc} pending QC dan ${dryRun.blockedRework} rework aktif."
            }
            require(dryRun.blockedUnpaidPayrolls == 0) {
                "Verifikasi gagal: masih ada ${dryRun.blockedUnpaidPayrolls} payroll belum lunas."
            }
            val batch = db.batch()
            batch.update(
                db.collection("archive_batches").document(batchItem.id),
                mapOf(
                    "status" to ArchiveStatus.VERIFIED.name,
                    "payrollClear" to true,
                    "qcClear" to true,
                    "integrityHash" to batchItem.integrityHash,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "ARCHIVE_VERIFIED",
                    entityType = "archive_batches",
                    entityId = batchItem.id,
                    details = "Arsip periode ${batchItem.periodLabel} lulus verifikasi integritas"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.UPDATE, "archive_batches/${batchItem.id}", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    suspend fun approveArchiveReset(actor: PinAccount, batchItem: ArchiveBatch): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val uid = central.requireUid()
                require(actor.appRole == AppRole.OWNER) { "Hanya Owner yang dapat menyetujui reset operasional." }
                require(batchItem.status == ArchiveStatus.VERIFIED.name) {
                    "Arsip harus diverifikasi terlebih dahulu sebelum disetujui Owner."
                }
                val batch = db.batch()
                batch.update(
                    db.collection("archive_batches").document(batchItem.id),
                    mapOf(
                        "status" to ArchiveStatus.APPROVED.name,
                        "approvedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    db.collection("audit_logs").document(central.newCloudId("log")),
                    central.buildAuditMap(
                        actorUid = uid,
                        actorName = actor.displayName,
                        actorRole = actor.role,
                        action = "ARCHIVE_RESET_APPROVED",
                        entityType = "archive_batches",
                        entityId = batchItem.id,
                        details = "Owner menyetujui reset operasional untuk periode ${batchItem.periodLabel}"
                    )
                )
                batch.commit().await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, FirestoreOperationType.UPDATE, "archive_batches/${batchItem.id}", auth)
                Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
            }
        }

    suspend fun executeSafeOperationalReset(
        actor: PinAccount,
        batchItem: ArchiveBatch,
        orders: List<Order>,
        shoes: List<Shoe>,
        assignments: List<WorkAssignment>,
        payrolls: List<Payroll>
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole == AppRole.OWNER) { "Hanya Owner yang berwenang mengeksekusi reset operasional." }
            require(batchItem.status == ArchiveStatus.APPROVED.name) { "Reset harus disetujui Owner terlebih dahulu." }
            val dryRun = localFinanceHelper.evaluateDryRunReset(orders, shoes, assignments, payrolls)
            require(dryRun.blockedPendingQc == 0 && dryRun.blockedRework == 0 && dryRun.blockedUnpaidPayrolls == 0) {
                "Reset dibatalkan: masih ada QC/Rework/Payroll yang belum selesai."
            }

            val eligibleOrders = orders.filter { !it.archived && it.status == OrderStatus.COMPLETED.name }
            val eligibleOrderIds = eligibleOrders.map { it.id }.toSet()
            val eligibleShoes = shoes.filter { !it.archived && it.orderId in eligibleOrderIds }
            val eligibleAsg = assignments.filter { !it.archived && it.orderId in eligibleOrderIds }

            // Chunk archival updates (strictly <= 400 ops/batch) so large 2-month cycles never exceed Firestore's 500-write batch cap
            val archiveOps = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()
            eligibleOrders.forEach { o ->
                archiveOps.add(
                    db.collection("orders").document(o.id) to mapOf(
                        "status" to OrderStatus.ARCHIVED.name,
                        "archived" to true,
                        "archiveBatchId" to batchItem.id,
                        "updatedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            eligibleShoes.forEach { s ->
                archiveOps.add(
                    db.collection("shoes").document(s.id) to mapOf(
                        "status" to ShoeStatus.ARCHIVED.name,
                        "archived" to true,
                        "archiveBatchId" to batchItem.id,
                        "updatedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            eligibleAsg.forEach { a ->
                archiveOps.add(
                    db.collection("work_assignments").document(a.id) to mapOf(
                        "status" to AssignmentStatus.ARCHIVED.name,
                        "archived" to true,
                        "archiveBatchId" to batchItem.id,
                        "updatedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            FirestoreBatchChunker.chunk(archiveOps).forEach { chunk ->
                val chunkBatch = db.batch()
                chunk.forEach { (docRef, payload) -> chunkBatch.update(docRef, payload) }
                chunkBatch.commit().await()
            }

            val finalBatch = db.batch()
            finalBatch.update(
                db.collection("archive_batches").document(batchItem.id),
                mapOf(
                    "status" to ArchiveStatus.RESET_EXECUTED.name,
                    "payrollClear" to true,
                    "qcClear" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            finalBatch.update(
                db.collection("system_settings").document("settings_default"),
                mapOf(
                    "lastArchivePeriod" to batchItem.periodLabel,
                    "nextArchiveSchedule" to Formatters.nextArchiveScheduleLabel(),
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            finalBatch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "OPERATIONAL_RESET_EXECUTED",
                    entityType = "archive_batches",
                    entityId = batchItem.id,
                    details = "Reset operasional periode ${batchItem.periodLabel} selesai (${eligibleOrders.size} order diarsipkan)."
                )
            )
            finalBatch.commit().await()
            Result.success(eligibleOrders.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.WRITE, "archive_batches/${batchItem.id}", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    // --- 6. Owner Financial Intelligence Center (Strictly Owner Only) ---
    suspend fun saveOperatingExpense(
        actor: PinAccount,
        existingId: String?,
        expenseDateMillis: Long,
        categoryCode: OpexCategoryCode,
        title: String,
        description: String,
        amountRp: Long,
        paymentMethod: String,
        vendorName: String,
        paymentAccount: String,
        receiptImageBase64: String?,
        status: OpexStatus
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole == AppRole.OWNER) { "Khusus Owner." }
            require(title.isNotBlank()) { "Judul pengeluaran wajib diisi." }
            require(amountRp > 0L) { "Nominal pengeluaran harus lebih dari Rp0." }

            val id = existingId ?: central.newCloudId("opex")
            val docRef = db.collection("owner_operating_expenses").document(id)
            val exists = existingId != null && docRef.get().await().exists()
            val batch = db.batch()
            if (exists) {
                batch.update(
                    docRef,
                    compactMap(
                        "expenseDateMillis" to expenseDateMillis.coerceAtLeast(0L),
                        "categoryCode" to categoryCode.code,
                        "categoryName" to categoryCode.labelId,
                        "title" to title.trim().take(160),
                        "description" to description.trim().take(600).ifBlank { null },
                        "amountRp" to amountRp,
                        "paymentMethod" to paymentMethod.trim().ifBlank { "Transfer Bank" }.take(60),
                        "vendorName" to vendorName.trim().take(120).ifBlank { null },
                        "paymentAccount" to paymentAccount.trim().take(120).ifBlank { null },
                        "receiptImageBase64" to receiptImageBase64?.take(450_000),
                        "status" to status.name,
                        "approvedByUid" to if (status == OpexStatus.APPROVED) uid else null,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    docRef,
                    compactMap(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "expenseDateMillis" to expenseDateMillis.coerceAtLeast(0L),
                        "categoryCode" to categoryCode.code,
                        "categoryName" to categoryCode.labelId,
                        "title" to title.trim().take(160),
                        "description" to description.trim().take(600).ifBlank { null },
                        "amountRp" to amountRp,
                        "paymentMethod" to paymentMethod.trim().ifBlank { "Transfer Bank" }.take(60),
                        "vendorName" to vendorName.trim().take(120).ifBlank { null },
                        "paymentAccount" to paymentAccount.trim().take(120).ifBlank { null },
                        "receiptImageBase64" to receiptImageBase64?.take(450_000),
                        "status" to status.name,
                        "createdByUid" to uid,
                        "createdByName" to actor.displayName.take(80),
                        "approvedByUid" to if (status == OpexStatus.APPROVED) uid else null,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = if (exists) "OPEX_UPDATED" else "OPEX_CREATED",
                    entityType = "owner_operating_expenses",
                    entityId = id,
                    details = "OPEX [${categoryCode.labelId}] ${title.trim()}: ${Formatters.formatRupiah(amountRp)} (${status.labelId})"
                )
            )
            batch.commit().await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.WRITE, "owner_operating_expenses", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    suspend fun updateOperatingExpenseStatus(
        actor: PinAccount,
        expenseId: String,
        targetStatus: OpexStatus
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole == AppRole.OWNER) { "Khusus Owner." }
            val batch = db.batch()
            batch.update(
                db.collection("owner_operating_expenses").document(expenseId),
                compactMap(
                    "status" to targetStatus.name,
                    "approvedByUid" to if (targetStatus == OpexStatus.APPROVED) uid else null,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "OPEX_STATUS_${targetStatus.name}",
                    entityType = "owner_operating_expenses",
                    entityId = expenseId,
                    details = "Status OPEX $expenseId diubah ke ${targetStatus.name}"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.UPDATE, "owner_operating_expenses/$expenseId", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    suspend fun deleteOperatingExpense(actor: PinAccount, expenseId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val uid = central.requireUid()
                require(actor.appRole == AppRole.OWNER) { "Khusus Owner." }
                val batch = db.batch()
                batch.delete(db.collection("owner_operating_expenses").document(expenseId))
                batch.set(
                    db.collection("audit_logs").document(central.newCloudId("log")),
                    central.buildAuditMap(
                        actorUid = uid,
                        actorName = actor.displayName,
                        actorRole = actor.role,
                        action = "OPEX_DELETED",
                        entityType = "owner_operating_expenses",
                        entityId = expenseId,
                        details = "OPEX $expenseId dihapus oleh Owner"
                    )
                )
                batch.commit().await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, FirestoreOperationType.DELETE, "owner_operating_expenses/$expenseId", auth)
                Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
            }
        }

    suspend fun saveFinancialTarget(
        actor: PinAccount,
        targetMonthlyRevenueRp: Long,
        targetContributionMarginPct: Double,
        targetOperatingProfitMarginPct: Double,
        maxOpexRatioPct: Double
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole == AppRole.OWNER) { "Khusus Owner." }
            val batch = db.batch()
            batch.set(
                db.collection("owner_financial_targets").document("target_default"),
                mapOf(
                    "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                    "periodLabel" to "DEFAULT",
                    "targetMonthlyRevenueRp" to targetMonthlyRevenueRp,
                    "targetContributionMarginPct" to targetContributionMarginPct,
                    "targetOperatingProfitMarginPct" to targetOperatingProfitMarginPct,
                    "maxOpexRatioPct" to maxOpexRatioPct,
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "FINANCIAL_TARGET_UPDATED",
                    entityType = "owner_financial_targets",
                    entityId = "target_default",
                    details = "Target Owner diperbarui: Rev ${Formatters.formatRupiah(targetMonthlyRevenueRp)}, CM ${targetContributionMarginPct}%, OPM ${targetOperatingProfitMarginPct}%"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.WRITE, "owner_financial_targets/target_default", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    suspend fun saveOtherFinancialEntry(
        actor: PinAccount,
        entryDateMillis: Long,
        entryType: OtherFinancialType,
        title: String,
        notes: String,
        amountRp: Long
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole == AppRole.OWNER) { "Khusus Owner." }
            require(title.isNotBlank()) { "Judul pos non-operasional wajib diisi." }
            require(amountRp > 0L) { "Nominal harus lebih dari Rp0." }
            val id = central.newCloudId("oth")
            val batch = db.batch()
            batch.set(
                db.collection("owner_other_financial_entries").document(id),
                compactMap(
                    "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                    "entryDateMillis" to entryDateMillis.coerceAtLeast(0L),
                    "entryType" to entryType.name,
                    "title" to title.trim().take(160),
                    "notes" to notes.trim().take(500).ifBlank { null },
                    "amountRp" to amountRp,
                    "createdByUid" to uid,
                    "createdByName" to actor.displayName.take(80),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "OTHER_FINANCIAL_ENTRY_CREATED",
                    entityType = "owner_other_financial_entries",
                    entityId = id,
                    details = "[${entryType.labelId}] ${title.trim()}: ${Formatters.formatRupiah(amountRp)}"
                )
            )
            batch.commit().await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.CREATE, "owner_other_financial_entries", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    suspend fun deleteOtherFinancialEntry(actor: PinAccount, entryId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val uid = central.requireUid()
                require(actor.appRole == AppRole.OWNER) { "Khusus Owner." }
                val batch = db.batch()
                batch.delete(db.collection("owner_other_financial_entries").document(entryId))
                batch.set(
                    db.collection("audit_logs").document(central.newCloudId("log")),
                    central.buildAuditMap(
                        actorUid = uid,
                        actorName = actor.displayName,
                        actorRole = actor.role,
                        action = "OTHER_FINANCIAL_ENTRY_DELETED",
                        entityType = "owner_other_financial_entries",
                        entityId = entryId,
                        details = "Pos non-operasional $entryId dihapus oleh Owner"
                    )
                )
                batch.commit().await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, FirestoreOperationType.DELETE, "owner_other_financial_entries/$entryId", auth)
                Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
            }
        }

    suspend fun lockPeriodSnapshot(
        actor: PinAccount,
        snapshot: FinancialPeriodSnapshot
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole == AppRole.OWNER) { "Khusus Owner." }
            val id = central.newCloudId("snap")
            val now = System.currentTimeMillis()
            val batch = db.batch()
            batch.set(
                db.collection("financial_period_snapshots").document(id),
                mapOf(
                    "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                    "periodLabel" to snapshot.periodLabel.take(60),
                    "periodStartMillis" to snapshot.periodStartMillis.coerceAtLeast(0L),
                    "periodEndMillis" to snapshot.periodEndMillis.coerceAtLeast(snapshot.periodStartMillis.coerceAtLeast(0L)),
                    "recognizedRevenueRp" to snapshot.recognizedRevenueRp,
                    "directMaterialCostRp" to snapshot.directMaterialCostRp,
                    "approvedTechnicianWagesRp" to snapshot.approvedTechnicianWagesRp,
                    "contributionProfitRp" to snapshot.contributionProfitRp,
                    "totalOpexRp" to snapshot.totalOpexRp,
                    "operatingProfitRp" to snapshot.operatingProfitRp,
                    "otherIncomeRp" to snapshot.otherIncomeRp,
                    "otherExpenseRp" to snapshot.otherExpenseRp,
                    "taxExpenseRp" to snapshot.taxExpenseRp,
                    "netProfitRp" to snapshot.netProfitRp,
                    "totalOrdersCount" to snapshot.totalOrdersCount,
                    "totalPairsCount" to snapshot.totalPairsCount,
                    "lockedByUid" to uid,
                    "lockedByName" to actor.displayName.take(80),
                    "lockedAtMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "FINANCIAL_SNAPSHOT_LOCKED",
                    entityType = "financial_period_snapshots",
                    entityId = id,
                    details = "Snapshot Laba Rugi [${snapshot.periodLabel}] dikunci permanen: Net Profit ${Formatters.formatRupiah(snapshot.netProfitRp)}"
                )
            )
            batch.commit().await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.CREATE, "financial_period_snapshots", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }
}
