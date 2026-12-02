package com.example.data

enum class AppRole(val labelId: String) {
    OWNER("Owner"),
    ADMIN("Admin"),
    QC_INSPECTOR("QC Inspector"),
    TECHNICIAN("Teknisi");

    companion object {
        fun safeFrom(raw: String?): AppRole =
            entries.firstOrNull { it.name == raw } ?: TECHNICIAN
    }
}

enum class ServiceCode(val displayName: String) {
    REGLUE("Reglue"),
    DEEP_CLEAN("Deep Clean"),
    REPAINT("Repaint"),
    UNYELLOWING("Unyellowing"),
    SWAP_SOLE("Swap Sole");

    companion object {
        fun safeFrom(raw: String?): ServiceCode =
            entries.firstOrNull { it.name == raw } ?: REGLUE
    }
}

enum class OrderStatus(val labelId: String) {
    OPEN("Baru Masuk"),
    IN_PROGRESS("Diproses"),
    COMPLETED("Selesai"),
    ARCHIVED("Diarsipkan");

    companion object {
        fun safeFrom(raw: String?): OrderStatus =
            entries.firstOrNull { it.name == raw } ?: OPEN
    }
}

enum class ShoeStatus(val labelId: String) {
    WAITING("Waiting List"),
    IN_PROGRESS("Dikerjakan"),
    PENDING_QC("Menunggu QC"),
    REWORK("Rework"),
    COMPLETED("Selesai"),
    ARCHIVED("Diarsipkan");

    companion object {
        fun safeFrom(raw: String?): ShoeStatus =
            entries.firstOrNull { it.name == raw } ?: WAITING
    }
}

enum class AssignmentStatus(val labelId: String) {
    LOCKED("Terkunci"),
    WAITING("Waiting"),
    CLAIMED("Diambil"),
    IN_PROGRESS("Dikerjakan"),
    PENDING_QC("Menunggu QC"),
    APPROVED("QC Disetujui"),
    REWORK("Rework"),
    ARCHIVED("Diarsipkan");

    companion object {
        fun safeFrom(raw: String?): AssignmentStatus =
            entries.firstOrNull { it.name == raw } ?: WAITING
    }
}

enum class PhotoType(val labelId: String) {
    BEFORE("Foto Before"),
    PROCESS("Foto Proses"),
    AFTER("Foto After"),
    QC_EVIDENCE("Bukti QC"),
    SHOE_INITIAL("Kondisi Awal"),
    PAYROLL_RECEIPT("Bukti Pembayaran");

    companion object {
        fun safeFrom(raw: String?): PhotoType =
            entries.firstOrNull { it.name == raw } ?: PROCESS
    }
}

enum class PayrollStatus(val labelId: String) {
    DRAFT("Draft"),
    REVIEWED("Ditinjau"),
    APPROVED("Disetujui"),
    PARTIALLY_PAID("Dibayar Sebagian"),
    PAID("Lunas");

    companion object {
        fun safeFrom(raw: String?): PayrollStatus =
            entries.firstOrNull { it.name == raw } ?: DRAFT
    }
}

enum class PaidStatus(val labelId: String) {
    UNPAID("Belum Dibayar"),
    PARTIALLY_PAID("Sebagian"),
    PAID("Sudah Dibayar");

    companion object {
        fun safeFrom(raw: String?): PaidStatus =
            entries.firstOrNull { it.name == raw } ?: UNPAID
    }
}

enum class ArchiveStatus(val labelId: String) {
    GENERATED("Arsip Dibuat"),
    VERIFIED("Terverifikasi"),
    APPROVED("Disetujui Owner"),
    RESET_EXECUTED("Reset Selesai");

    companion object {
        fun safeFrom(raw: String?): ArchiveStatus =
            entries.firstOrNull { it.name == raw } ?: GENERATED
    }
}

enum class ReportType(val titleId: String, val subtitleId: String) {
    PRODUCTION("Laporan Produksi", "Ringkasan sepatu masuk, selesai, antrean & tahapan"),
    TECHNICIAN_PRODUCTIVITY("Produktivitas Teknisi", "Total tahap, rata-rata waktu, QC pass & rework"),
    TECHNICIAN_EARNINGS("Pendapatan Teknisi", "Rincian upah per tahap, pembayaran & outstanding"),
    MONTHLY_PAYROLL("Laporan Payroll Bulanan", "Gross earnings, adjustment, dibayar & status payroll"),
    QC_REPORT("Laporan Quality Control", "Statistik inspeksi, approve, reject & catatan QC"),
    ORDER_HISTORY("Riwayat Order & Sepatu", "Histori pengerjaan lengkap per kode sepatu"),
    ARCHIVE_REPORT("Laporan Arsip Dua Bulanan", "Ringkasan periode arsip, order & status reset")
}

data class PinAccount(
    val id: String = "",
    val displayName: String = "",
    val accountCode: String = "",
    val role: String = AppRole.TECHNICIAN.name,
    val linkedTechnicianId: String? = null,
    val active: Boolean = true,
    val isDefaultPin: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val appRole: AppRole get() = AppRole.safeFrom(role)
}

data class Technician(
    val id: String = "",
    val linkedAccountId: String? = null,
    val name: String = "",
    val phone: String? = null,
    val roleTitle: String = AppRole.TECHNICIAN.name,
    val skills: List<String> = emptyList(),
    val active: Boolean = true,
    val maxActiveTasks: Long = 3L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class ServiceStageConfig(
    val stageCode: String = "",
    val name: String = "",
    val description: String = "",
    val orderIndex: Long = 0L,
    val tariffRp: Long = 0L,
    val estimatedMinutes: Long = 30L,
    val requiredSkill: String = ServiceCode.REGLUE.name,
    val requirePhotoBefore: Boolean = true,
    val requirePhotoProcess: Boolean = false,
    val requirePhotoAfter: Boolean = true,
    val requireQc: Boolean = true,
    val active: Boolean = true
)

data class ServiceTemplate(
    val id: String = "",
    val code: String = ServiceCode.REGLUE.name,
    val name: String = "",
    val description: String? = null,
    val version: Long = 1L,
    val active: Boolean = true,
    val stageConfigs: List<ServiceStageConfig> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun parsedStages(): List<ServiceStageConfig> = stageConfigs.sortedBy { it.orderIndex }
}

data class Order(
    val id: String = "",
    val orderNumber: String = "",
    val customerName: String = "",
    val customerPhone: String? = null,
    val notes: String? = null,
    val status: String = OrderStatus.OPEN.name,
    val totalShoes: Long = 1L,
    val archived: Boolean = false,
    val archiveBatchId: String? = null,
    val deadlineMillis: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    // Additive POS & Financial Integration fields (safe defaults for legacy records)
    val posSubtotalRp: Long = 0L,
    val expressFeeRp: Long = 0L,
    val deliveryFeeRp: Long = 0L,
    val discountRp: Long = 0L,
    val totalBillRp: Long = 0L,
    val downPaymentRp: Long = 0L,
    val amountPaidRp: Long = 0L,
    val paymentStatus: String = OrderPaymentStatus.UNPAID.name,
    val paymentMethod: String? = null,
    val orderSource: String = OrderSource.POS_COUNTER.name,
    val recognizedAtMillis: Long? = null,
    val globalQueueNumber: Long? = null,
    val queueReceivedAtMillis: Long? = null
) {
    val outstandingBillRp: Long get() = (totalBillRp - amountPaidRp).coerceAtLeast(0L)
}

data class Shoe(
    val id: String = "",
    val orderId: String = "",
    val orderNumber: String = "",
    val shoeCode: String = "",
    val customerName: String = "",
    val brand: String = "",
    val model: String? = null,
    val color: String? = null,
    val material: String? = null,
    val serviceCode: String = ServiceCode.REGLUE.name,
    val serviceName: String = "",
    val templateId: String = "",
    val templateVersion: Long = 1L,
    val initialConditionNotes: String? = null,
    val qrPayload: String = "",
    val status: String = ShoeStatus.WAITING.name,
    val currentStageIndex: Long = 0L,
    val totalStages: Long = 1L,
    val archived: Boolean = false,
    val archiveBatchId: String? = null,
    val deadlineMillis: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    // Additive POS & Financial Integration fields
    val serviceCatalogCode: String = "",
    val financialCategory: String = FinancialCategory.DEEP_CLEANING.name,
    val posPriceRp: Long = 0L,
    val directMaterialCostRp: Long = 0L,
    val recognizedRevenueAtMillis: Long? = null
)

data class WorkAssignment(
    val id: String = "",
    val orderId: String = "",
    val orderNumber: String = "",
    val shoeId: String = "",
    val shoeCode: String = "",
    val shoeSummary: String? = null,
    val serviceCode: String = ServiceCode.REGLUE.name,
    val serviceName: String = "",
    val stageCode: String = "",
    val stageName: String = "",
    val stageOrder: Long = 0L,
    val requiredSkill: String = ServiceCode.REGLUE.name,
    val estimatedMinutes: Long = 30L,
    val wageSnapshotRp: Long = 0L,
    val requireQc: Boolean = true,
    val requirePhotoBefore: Boolean = true,
    val requirePhotoProcess: Boolean = false,
    val requirePhotoAfter: Boolean = true,
    val status: String = AssignmentStatus.WAITING.name,
    val technicianId: String? = null,
    val technicianName: String? = null,
    val assignedToAccountId: String? = null,
    val workNotes: String? = null,
    val qcRejectionReason: String? = null,
    val reworkCount: Long = 0L,
    val photoCount: Long = 0L,
    val archived: Boolean = false,
    val archiveBatchId: String? = null,
    val deadlineMillis: Long = 0L,
    val startedAtMillis: Long? = null,
    val completedAtMillis: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val stageQueueNumber: Long? = null,
    val queueEligibleAtMillis: Long? = null,
    val queueBlocksFollowing: Boolean = false,
    val claimedAtMillis: Long? = null,
    val workResult: String? = null
)

data class WorkPhoto(
    val id: String = "",
    val assignmentId: String = "",
    val transactionId: String? = null,
    val shoeId: String? = null,
    val shoeCode: String? = null,
    val photoType: String = PhotoType.BEFORE.name,
    val imageBase64: String = "",
    val caption: String? = null,
    val uploadedById: String = "",
    val uploadedByName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    // Additive Google Drive & Firebase Storage async upload metadata (defaults preserve legacy records)
    val storageProvider: String? = null,
    val driveFileId: String? = null,
    val driveThumbFileId: String? = null,
    val driveFolderId: String? = null,
    val driveFileName: String? = null,
    val driveCategory: String? = null,
    val storagePath: String? = null,
    val downloadUrl: String? = null,
    val thumbnailPath: String? = null,
    val thumbnailUrl: String? = null,
    val localFilePath: String? = null,
    val mimeType: String = "image/jpeg",
    val fileSizeBytes: Long = 0L,
    val uploadStatus: String = PhotoUploadStatus.UPLOADED.name,
    val uploadError: String? = null,
    val retryCount: Int = 0
) {
    val uploadStatusEnum: PhotoUploadStatus get() = PhotoUploadStatus.safeFrom(uploadStatus)
    val isFailedUpload: Boolean get() = uploadStatusEnum == PhotoUploadStatus.FAILED
    val isWaitingSync: Boolean get() = uploadStatusEnum == PhotoUploadStatus.WAITING_SYNC
    val isUploading: Boolean get() = uploadStatusEnum == PhotoUploadStatus.PENDING || uploadStatusEnum == PhotoUploadStatus.UPLOADING
    val isGoogleDriveBacked: Boolean get() = storageProvider == ImageStorageProvider.GOOGLE_DRIVE.name || !driveFileId.isNullOrBlank()
}

data class QcInspection(
    val id: String = "",
    val assignmentId: String = "",
    val shoeId: String = "",
    val shoeCode: String = "",
    val serviceName: String = "",
    val stageName: String = "",
    val technicianId: String = "",
    val technicianName: String = "",
    val inspectorId: String = "",
    val inspectorName: String = "",
    val result: String = "APPROVED",
    val notes: String? = null,
    val rejectionReason: String? = null,
    val evidencePhotoId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

data class TechnicianEarning(
    val id: String = "",
    val technicianId: String = "",
    val technicianName: String = "",
    val assignmentId: String = "",
    val shoeId: String = "",
    val shoeCode: String = "",
    val serviceName: String = "",
    val stageName: String = "",
    val amountRp: Long = 0L,
    val periodMonth: String = "",
    val payrollId: String? = null,
    val paidStatus: String = PaidStatus.UNPAID.name,
    val earnedAtMillis: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

data class Payroll(
    val id: String = "",
    val technicianId: String = "",
    val technicianName: String = "",
    val periodMonth: String = "",
    val stageCount: Long = 0L,
    val grossEarningsRp: Long = 0L,
    val adjustmentTotalRp: Long = 0L,
    val totalPaidRp: Long = 0L,
    val outstandingRp: Long = 0L,
    val status: String = PayrollStatus.DRAFT.name,
    val approvedById: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class PayrollPayment(
    val id: String = "",
    val payrollId: String = "",
    val technicianId: String = "",
    val technicianName: String = "",
    val periodMonth: String = "",
    val amountRp: Long = 0L,
    val method: String = "Transfer Bank",
    val referenceNote: String? = null,
    val receiptPhotoId: String? = null,
    val recordedById: String = "",
    val recordedByName: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class FinancialAdjustment(
    val id: String = "",
    val payrollId: String = "",
    val technicianId: String = "",
    val technicianName: String = "",
    val periodMonth: String = "",
    val amountRp: Long = 0L,
    val reason: String = "",
    val createdById: String = "",
    val createdByName: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class ArchiveBatch(
    val id: String = "",
    val periodLabel: String = "",
    val startMonth: String = "",
    val endMonth: String = "",
    val orderCount: Long = 0L,
    val shoeCount: Long = 0L,
    val assignmentCount: Long = 0L,
    val photoCount: Long = 0L,
    val totalEarningsRp: Long = 0L,
    val totalPaidRp: Long = 0L,
    val payrollClear: Boolean = false,
    val qcClear: Boolean = false,
    val integrityHash: String = "",
    val status: String = ArchiveStatus.GENERATED.name,
    val approvedById: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class AuditLog(
    val id: String = "",
    val actorId: String = "",
    val actorName: String = "",
    val actorRole: String = AppRole.OWNER.name,
    val action: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val details: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class SystemSettings(
    val id: String = "settings_default",
    val shopName: String = "ReShoes Shoecare",
    val maxActiveTasksPerTech: Long = 3L,
    val orderSequence: Long = 0L,
    val biMonthlyCycleMonths: Long = 2L,
    val lastArchivePeriod: String? = null,
    val nextArchiveSchedule: String? = null,
    val imageStorageProvider: String = ImageStorageProvider.GOOGLE_DRIVE.name,
    val driveWebAppUrl: String? = null,
    val driveRootFolderId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val storageProviderEnum: ImageStorageProvider get() = ImageStorageProvider.safeFrom(imageStorageProvider)
    val hasConfiguredDriveEndpoint: Boolean get() = !driveWebAppUrl.isNullOrBlank()
}

data class NewShoeInput(
    val brand: String,
    val model: String,
    val color: String,
    val material: String,
    val serviceCode: ServiceCode,
    val initialConditionNotes: String,
    val serviceCatalogCode: String = ReShoesMasterCatalog.defaultForServiceCode(serviceCode).catalogCode,
    val catalogDisplayName: String = ReShoesMasterCatalog.defaultForServiceCode(serviceCode).displayName,
    val financialCategory: FinancialCategory = ReShoesMasterCatalog.defaultForServiceCode(serviceCode).financialCategory,
    val posPriceRp: Long = ReShoesMasterCatalog.defaultForServiceCode(serviceCode).defaultPosPriceRp,
    val directMaterialCostRp: Long = ReShoesMasterCatalog.defaultForServiceCode(serviceCode).defaultDirectMaterialCostRp,
    val linkedInventoryItemId: String? = ReShoesMasterCatalog.defaultForServiceCode(serviceCode).linkedInventoryItemId,
    val inventoryUsageQty: Int = if (linkedInventoryItemId != null) 1 else 0
)

data class PosOrderBillingInput(
    val expressFeeRp: Long = 0L,
    val deliveryFeeRp: Long = 0L,
    val discountRp: Long = 0L,
    val amountPaidRp: Long = 0L,
    val paymentMethod: String = "QRIS",
    val orderSource: OrderSource = OrderSource.POS_COUNTER
)

data class DryRunResetSummary(
    val eligibleOrders: Int,
    val eligibleShoes: Int,
    val eligibleAssignments: Int,
    val blockedPendingQc: Int,
    val blockedRework: Int,
    val blockedUnpaidPayrolls: Int
) {
    val canExecute: Boolean
        get() = eligibleOrders > 0 && blockedPendingQc == 0 && blockedRework == 0 && blockedUnpaidPayrolls == 0
}
