package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.ArchiveBatch
import com.example.data.AuditLog
import com.example.data.FinancialAdjustment
import com.example.data.Order
import com.example.data.Payroll
import com.example.data.PayrollPayment
import com.example.data.PinAccount
import com.example.data.QcInspection
import com.example.data.ServiceStageConfig
import com.example.data.ServiceTemplate
import com.example.data.Shoe
import com.example.data.SystemSettings
import com.example.data.Technician
import com.example.data.TechnicianEarning
import com.example.data.WorkAssignment
import com.example.data.WorkPhoto
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "pin_accounts")
data class PinAccountEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val accountCode: String,
    val role: String,
    val linkedTechnicianId: String?,
    val pinHash: String,
    val pinSalt: String,
    val active: Boolean,
    val isDefaultPin: Boolean,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): PinAccount = PinAccount(
        id = id,
        displayName = displayName,
        accountCode = accountCode,
        role = role,
        linkedTechnicianId = linkedTechnicianId,
        active = active,
        isDefaultPin = isDefaultPin,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

@Entity(tableName = "technicians")
data class TechnicianEntity(
    @PrimaryKey val id: String,
    val linkedAccountId: String?,
    val name: String,
    val phone: String?,
    val roleTitle: String,
    val skillsJson: String,
    val active: Boolean,
    val maxActiveTasks: Long,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): Technician = Technician(
        id = id,
        linkedAccountId = linkedAccountId,
        name = name,
        phone = phone,
        roleTitle = roleTitle,
        skills = JsonCodec.decodeStringList(skillsJson),
        active = active,
        maxActiveTasks = maxActiveTasks,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

@Entity(tableName = "service_templates")
data class ServiceTemplateEntity(
    @PrimaryKey val id: String,
    val code: String,
    val name: String,
    val description: String?,
    val version: Long,
    val active: Boolean,
    val stagesJson: String,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): ServiceTemplate = ServiceTemplate(
        id = id,
        code = code,
        name = name,
        description = description,
        version = version,
        active = active,
        stageConfigs = JsonCodec.decodeStages(stagesJson),
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

@Entity(tableName = "orders")
data class OrderEntity(
    @PrimaryKey val id: String,
    val orderNumber: String,
    val customerName: String,
    val customerPhone: String?,
    val notes: String?,
    val status: String,
    val totalShoes: Long,
    val archived: Boolean,
    val archiveBatchId: String?,
    val deadlineMillis: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val posSubtotalRp: Long = 0L,
    val expressFeeRp: Long = 0L,
    val deliveryFeeRp: Long = 0L,
    val discountRp: Long = 0L,
    val totalBillRp: Long = 0L,
    val downPaymentRp: Long = 0L,
    val amountPaidRp: Long = 0L,
    val paymentStatus: String = "UNPAID",
    val paymentMethod: String? = null,
    val orderSource: String = "POS_COUNTER",
    val recognizedAtMillis: Long? = null,
    val globalQueueNumber: Long? = null,
    val queueReceivedAtMillis: Long? = null
) {
    fun toDomain(): Order = Order(
        id = id,
        orderNumber = orderNumber,
        customerName = customerName,
        customerPhone = customerPhone,
        notes = notes,
        status = status,
        totalShoes = totalShoes,
        archived = archived,
        archiveBatchId = archiveBatchId,
        deadlineMillis = deadlineMillis,
        createdAt = createdAt,
        updatedAt = updatedAt,
        posSubtotalRp = posSubtotalRp,
        expressFeeRp = expressFeeRp,
        deliveryFeeRp = deliveryFeeRp,
        discountRp = discountRp,
        totalBillRp = totalBillRp,
        downPaymentRp = downPaymentRp,
        amountPaidRp = amountPaidRp,
        paymentStatus = paymentStatus,
        paymentMethod = paymentMethod,
        orderSource = orderSource,
        recognizedAtMillis = recognizedAtMillis,
        globalQueueNumber = globalQueueNumber,
        queueReceivedAtMillis = queueReceivedAtMillis
    )
}

@Entity(tableName = "shoes")
data class ShoeEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val orderNumber: String,
    val shoeCode: String,
    val customerName: String,
    val brand: String,
    val model: String?,
    val color: String?,
    val material: String?,
    val serviceCode: String,
    val serviceName: String,
    val templateId: String,
    val templateVersion: Long,
    val initialConditionNotes: String?,
    val qrPayload: String,
    val status: String,
    val currentStageIndex: Long,
    val totalStages: Long,
    val archived: Boolean,
    val archiveBatchId: String?,
    val deadlineMillis: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val serviceCatalogCode: String = "",
    val financialCategory: String = "DEEP_CLEANING",
    val posPriceRp: Long = 0L,
    val directMaterialCostRp: Long = 0L,
    val recognizedRevenueAtMillis: Long? = null
) {
    fun toDomain(): Shoe = Shoe(
        id = id,
        orderId = orderId,
        orderNumber = orderNumber,
        shoeCode = shoeCode,
        customerName = customerName,
        brand = brand,
        model = model,
        color = color,
        material = material,
        serviceCode = serviceCode,
        serviceName = serviceName,
        templateId = templateId,
        templateVersion = templateVersion,
        initialConditionNotes = initialConditionNotes,
        qrPayload = qrPayload,
        status = status,
        currentStageIndex = currentStageIndex,
        totalStages = totalStages,
        archived = archived,
        archiveBatchId = archiveBatchId,
        deadlineMillis = deadlineMillis,
        createdAt = createdAt,
        updatedAt = updatedAt,
        serviceCatalogCode = serviceCatalogCode,
        financialCategory = financialCategory,
        posPriceRp = posPriceRp,
        directMaterialCostRp = directMaterialCostRp,
        recognizedRevenueAtMillis = recognizedRevenueAtMillis
    )
}

@Entity(tableName = "work_assignments")
data class WorkAssignmentEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val orderNumber: String,
    val shoeId: String,
    val shoeCode: String,
    val shoeSummary: String?,
    val serviceCode: String,
    val serviceName: String,
    val stageCode: String,
    val stageName: String,
    val stageOrder: Long,
    val requiredSkill: String,
    val estimatedMinutes: Long,
    val wageSnapshotRp: Long,
    val requireQc: Boolean,
    val requirePhotoBefore: Boolean,
    val requirePhotoProcess: Boolean,
    val requirePhotoAfter: Boolean,
    val status: String,
    val technicianId: String?,
    val technicianName: String?,
    val assignedToAccountId: String?,
    val workNotes: String?,
    val qcRejectionReason: String?,
    val reworkCount: Long,
    val photoCount: Long,
    val archived: Boolean,
    val archiveBatchId: String?,
    val deadlineMillis: Long,
    val startedAtMillis: Long?,
    val completedAtMillis: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val stageQueueNumber: Long? = null,
    val queueEligibleAtMillis: Long? = null,
    val queueBlocksFollowing: Boolean = false,
    val claimedAtMillis: Long? = null,
    val workResult: String? = null
) {
    fun toDomain(): WorkAssignment = WorkAssignment(
        id = id,
        orderId = orderId,
        orderNumber = orderNumber,
        shoeId = shoeId,
        shoeCode = shoeCode,
        shoeSummary = shoeSummary,
        serviceCode = serviceCode,
        serviceName = serviceName,
        stageCode = stageCode,
        stageName = stageName,
        stageOrder = stageOrder,
        requiredSkill = requiredSkill,
        estimatedMinutes = estimatedMinutes,
        wageSnapshotRp = wageSnapshotRp,
        requireQc = requireQc,
        requirePhotoBefore = requirePhotoBefore,
        requirePhotoProcess = requirePhotoProcess,
        requirePhotoAfter = requirePhotoAfter,
        status = status,
        technicianId = technicianId,
        technicianName = technicianName,
        assignedToAccountId = assignedToAccountId,
        workNotes = workNotes,
        qcRejectionReason = qcRejectionReason,
        reworkCount = reworkCount,
        photoCount = photoCount,
        archived = archived,
        archiveBatchId = archiveBatchId,
        deadlineMillis = deadlineMillis,
        startedAtMillis = startedAtMillis,
        completedAtMillis = completedAtMillis,
        createdAt = createdAt,
        updatedAt = updatedAt,
        stageQueueNumber = stageQueueNumber,
        queueEligibleAtMillis = queueEligibleAtMillis,
        queueBlocksFollowing = queueBlocksFollowing,
        claimedAtMillis = claimedAtMillis,
        workResult = workResult
    )
}

@Entity(tableName = "work_photos")
data class WorkPhotoEntity(
    @PrimaryKey val id: String,
    val assignmentId: String,
    val transactionId: String? = null,
    val shoeId: String?,
    val shoeCode: String?,
    val photoType: String,
    val imageBase64: String,
    val caption: String?,
    val uploadedById: String,
    val uploadedByName: String,
    val createdAt: Long,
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
    val uploadStatus: String = "UPLOADED",
    val uploadError: String? = null,
    val retryCount: Int = 0
) {
    fun toDomain(): WorkPhoto = WorkPhoto(
        id = id,
        assignmentId = assignmentId,
        transactionId = transactionId,
        shoeId = shoeId,
        shoeCode = shoeCode,
        photoType = photoType,
        imageBase64 = imageBase64,
        caption = caption,
        uploadedById = uploadedById,
        uploadedByName = uploadedByName,
        createdAt = createdAt,
        storageProvider = storageProvider,
        driveFileId = driveFileId,
        driveThumbFileId = driveThumbFileId,
        driveFolderId = driveFolderId,
        driveFileName = driveFileName,
        driveCategory = driveCategory,
        storagePath = storagePath,
        downloadUrl = downloadUrl,
        thumbnailPath = thumbnailPath,
        thumbnailUrl = thumbnailUrl,
        localFilePath = localFilePath,
        mimeType = mimeType,
        fileSizeBytes = fileSizeBytes,
        uploadStatus = uploadStatus,
        uploadError = uploadError,
        retryCount = retryCount
    )
}

@Entity(tableName = "qc_inspections")
data class QcInspectionEntity(
    @PrimaryKey val id: String,
    val assignmentId: String,
    val shoeId: String,
    val shoeCode: String,
    val serviceName: String,
    val stageName: String,
    val technicianId: String,
    val technicianName: String,
    val inspectorId: String,
    val inspectorName: String,
    val result: String,
    val notes: String?,
    val rejectionReason: String?,
    val evidencePhotoId: String?,
    val createdAt: Long
) {
    fun toDomain(): QcInspection = QcInspection(
        id = id,
        assignmentId = assignmentId,
        shoeId = shoeId,
        shoeCode = shoeCode,
        serviceName = serviceName,
        stageName = stageName,
        technicianId = technicianId,
        technicianName = technicianName,
        inspectorId = inspectorId,
        inspectorName = inspectorName,
        result = result,
        notes = notes,
        rejectionReason = rejectionReason,
        evidencePhotoId = evidencePhotoId,
        createdAt = createdAt
    )
}

@Entity(tableName = "technician_earnings")
data class TechnicianEarningEntity(
    @PrimaryKey val id: String,
    val technicianId: String,
    val technicianName: String,
    val assignmentId: String,
    val shoeId: String,
    val shoeCode: String,
    val serviceName: String,
    val stageName: String,
    val amountRp: Long,
    val periodMonth: String,
    val payrollId: String?,
    val paidStatus: String,
    val earnedAtMillis: Long,
    val createdAt: Long
) {
    fun toDomain(): TechnicianEarning = TechnicianEarning(
        id = id,
        technicianId = technicianId,
        technicianName = technicianName,
        assignmentId = assignmentId,
        shoeId = shoeId,
        shoeCode = shoeCode,
        serviceName = serviceName,
        stageName = stageName,
        amountRp = amountRp,
        periodMonth = periodMonth,
        payrollId = payrollId,
        paidStatus = paidStatus,
        earnedAtMillis = earnedAtMillis,
        createdAt = createdAt
    )
}

@Entity(tableName = "payrolls")
data class PayrollEntity(
    @PrimaryKey val id: String,
    val technicianId: String,
    val technicianName: String,
    val periodMonth: String,
    val stageCount: Long,
    val grossEarningsRp: Long,
    val adjustmentTotalRp: Long,
    val totalPaidRp: Long,
    val outstandingRp: Long,
    val status: String,
    val approvedById: String?,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): Payroll = Payroll(
        id = id,
        technicianId = technicianId,
        technicianName = technicianName,
        periodMonth = periodMonth,
        stageCount = stageCount,
        grossEarningsRp = grossEarningsRp,
        adjustmentTotalRp = adjustmentTotalRp,
        totalPaidRp = totalPaidRp,
        outstandingRp = outstandingRp,
        status = status,
        approvedById = approvedById,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

@Entity(tableName = "payroll_payments")
data class PayrollPaymentEntity(
    @PrimaryKey val id: String,
    val payrollId: String,
    val technicianId: String,
    val technicianName: String,
    val periodMonth: String,
    val amountRp: Long,
    val method: String,
    val referenceNote: String?,
    val receiptPhotoId: String?,
    val recordedById: String,
    val recordedByName: String,
    val createdAt: Long
) {
    fun toDomain(): PayrollPayment = PayrollPayment(
        id = id,
        payrollId = payrollId,
        technicianId = technicianId,
        technicianName = technicianName,
        periodMonth = periodMonth,
        amountRp = amountRp,
        method = method,
        referenceNote = referenceNote,
        receiptPhotoId = receiptPhotoId,
        recordedById = recordedById,
        recordedByName = recordedByName,
        createdAt = createdAt
    )
}

@Entity(tableName = "financial_adjustments")
data class FinancialAdjustmentEntity(
    @PrimaryKey val id: String,
    val payrollId: String,
    val technicianId: String,
    val technicianName: String,
    val periodMonth: String,
    val amountRp: Long,
    val reason: String,
    val createdById: String,
    val createdByName: String,
    val createdAt: Long
) {
    fun toDomain(): FinancialAdjustment = FinancialAdjustment(
        id = id,
        payrollId = payrollId,
        technicianId = technicianId,
        technicianName = technicianName,
        periodMonth = periodMonth,
        amountRp = amountRp,
        reason = reason,
        createdById = createdById,
        createdByName = createdByName,
        createdAt = createdAt
    )
}

@Entity(tableName = "archive_batches")
data class ArchiveBatchEntity(
    @PrimaryKey val id: String,
    val periodLabel: String,
    val startMonth: String,
    val endMonth: String,
    val orderCount: Long,
    val shoeCount: Long,
    val assignmentCount: Long,
    val photoCount: Long,
    val totalEarningsRp: Long,
    val totalPaidRp: Long,
    val payrollClear: Boolean,
    val qcClear: Boolean,
    val integrityHash: String,
    val status: String,
    val approvedById: String?,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): ArchiveBatch = ArchiveBatch(
        id = id,
        periodLabel = periodLabel,
        startMonth = startMonth,
        endMonth = endMonth,
        orderCount = orderCount,
        shoeCount = shoeCount,
        assignmentCount = assignmentCount,
        photoCount = photoCount,
        totalEarningsRp = totalEarningsRp,
        totalPaidRp = totalPaidRp,
        payrollClear = payrollClear,
        qcClear = qcClear,
        integrityHash = integrityHash,
        status = status,
        approvedById = approvedById,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey val id: String,
    val actorId: String,
    val actorName: String,
    val actorRole: String,
    val action: String,
    val entityType: String,
    val entityId: String,
    val details: String,
    val createdAt: Long
) {
    fun toDomain(): AuditLog = AuditLog(
        id = id,
        actorId = actorId,
        actorName = actorName,
        actorRole = actorRole,
        action = action,
        entityType = entityType,
        entityId = entityId,
        details = details,
        createdAt = createdAt
    )
}

@Entity(tableName = "system_settings")
data class SystemSettingsEntity(
    @PrimaryKey val id: String,
    val shopName: String,
    val maxActiveTasksPerTech: Long,
    val orderSequence: Long,
    val biMonthlyCycleMonths: Long,
    val lastArchivePeriod: String?,
    val nextArchiveSchedule: String?,
    val imageStorageProvider: String = "GOOGLE_DRIVE",
    val driveWebAppUrl: String? = null,
    val driveRootFolderId: String? = null,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): SystemSettings = SystemSettings(
        id = id,
        shopName = shopName,
        maxActiveTasksPerTech = maxActiveTasksPerTech,
        orderSequence = orderSequence,
        biMonthlyCycleMonths = biMonthlyCycleMonths,
        lastArchivePeriod = lastArchivePeriod,
        nextArchiveSchedule = nextArchiveSchedule,
        imageStorageProvider = imageStorageProvider,
        driveWebAppUrl = driveWebAppUrl,
        driveRootFolderId = driveRootFolderId,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

object JsonCodec {
    fun encodeStringList(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }

    fun decodeStringList(raw: String): List<String> = try {
        val arr = JSONArray(raw)
        List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
    } catch (_: Exception) {
        emptyList()
    }

    fun encodeStages(stages: List<ServiceStageConfig>): String {
        val arr = JSONArray()
        stages.forEach { st ->
            arr.put(
                JSONObject().apply {
                    put("stageCode", st.stageCode)
                    put("name", st.name)
                    put("description", st.description)
                    put("orderIndex", st.orderIndex)
                    put("tariffRp", st.tariffRp)
                    put("estimatedMinutes", st.estimatedMinutes)
                    put("requiredSkill", st.requiredSkill)
                    put("requirePhotoBefore", st.requirePhotoBefore)
                    put("requirePhotoProcess", st.requirePhotoProcess)
                    put("requirePhotoAfter", st.requirePhotoAfter)
                    put("requireQc", st.requireQc)
                    put("active", st.active)
                }
            )
        }
        return arr.toString()
    }

    fun decodeStages(raw: String): List<ServiceStageConfig> = try {
        val arr = JSONArray(raw)
        List(arr.length()) { idx ->
            val obj = arr.getJSONObject(idx)
            ServiceStageConfig(
                stageCode = obj.optString("stageCode"),
                name = obj.optString("name"),
                description = obj.optString("description"),
                orderIndex = obj.optLong("orderIndex", idx.toLong()),
                tariffRp = obj.optLong("tariffRp", 0L),
                estimatedMinutes = obj.optLong("estimatedMinutes", 30L),
                requiredSkill = obj.optString("requiredSkill"),
                requirePhotoBefore = obj.optBoolean("requirePhotoBefore", true),
                requirePhotoProcess = obj.optBoolean("requirePhotoProcess", false),
                requirePhotoAfter = obj.optBoolean("requirePhotoAfter", true),
                requireQc = obj.optBoolean("requireQc", true),
                active = obj.optBoolean("active", true)
            )
        }
    } catch (_: Exception) {
        emptyList()
    }
}
