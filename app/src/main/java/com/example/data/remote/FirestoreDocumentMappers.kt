package com.example.data.remote

import com.example.data.local.ArchiveBatchEntity
import com.example.data.local.AuditLogEntity
import com.example.data.local.FinancialAdjustmentEntity
import com.example.data.local.FinancialPeriodSnapshotEntity
import com.example.data.local.JsonCodec
import com.example.data.local.OrderEntity
import com.example.data.local.OrderPhotoEntity
import com.example.data.local.OwnerFinancialTargetEntity
import com.example.data.local.OwnerOperatingExpenseEntity
import com.example.data.local.OwnerOtherFinancialEntryEntity
import com.example.data.local.PayrollEntity
import com.example.data.local.PayrollPaymentEntity
import com.example.data.local.PrinterReceiptSettingsEntity
import com.example.data.local.QcInspectionEntity
import com.example.data.local.ServiceTemplateEntity
import com.example.data.local.ShoeEntity
import com.example.data.local.StageProgressHistoryEntity
import com.example.data.local.SystemSettingsEntity
import com.example.data.local.TechnicianEarningEntity
import com.example.data.local.TechnicianEntity
import com.example.data.local.WhatsAppMessageLogEntity
import com.example.data.local.WhatsAppTemplateEntity
import com.example.data.local.WorkAssignmentEntity
import com.example.data.local.WorkPhotoEntity
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior

/**
 * Null-safe, schema-aligned Firestore DocumentSnapshot -> Room Entity mappers.
 * Uses ServerTimestampBehavior.ESTIMATE so optimistic local writes with pending
 * FieldValue.serverTimestamp() never resolve to null or crash the UI.
 */
object FirestoreDocumentMappers {

    private fun DocumentSnapshot.str(key: String, default: String = ""): String =
        (get(key) as? String) ?: default

    private fun DocumentSnapshot.optStr(key: String): String? =
        (get(key) as? String)?.takeIf { it.isNotBlank() }

    private fun DocumentSnapshot.lng(key: String, default: Long = 0L): Long =
        (get(key) as? Number)?.toLong() ?: default

    private fun DocumentSnapshot.optLng(key: String): Long? =
        (get(key) as? Number)?.toLong()

    private fun DocumentSnapshot.intVal(key: String, default: Int = 0): Int =
        (get(key) as? Number)?.toInt() ?: default

    private fun DocumentSnapshot.dbl(key: String, default: Double = 0.0): Double =
        (get(key) as? Number)?.toDouble() ?: default

    private fun DocumentSnapshot.bool(key: String, default: Boolean = false): Boolean =
        (get(key) as? Boolean) ?: default

    private fun DocumentSnapshot.tsMillis(key: String, fallback: Long = System.currentTimeMillis()): Long {
        val raw = get(key, ServerTimestampBehavior.ESTIMATE)
        return when (raw) {
            is Timestamp -> raw.toDate().time
            is Number -> raw.toLong()
            else -> fallback
        }
    }

    private fun DocumentSnapshot.strList(key: String): List<String> {
        val raw = get(key) as? List<*> ?: return emptyList()
        return raw.mapNotNull { it as? String }
    }

    fun toWorkshopMember(doc: DocumentSnapshot): WorkshopMember? {
        if (!doc.exists()) return null
        return WorkshopMember(
            id = doc.id,
            workshopId = doc.str("workshopId", WorkshopCloudConstants.WORKSHOP_ID),
            uid = doc.str("uid", doc.id),
            email = doc.str("email"),
            displayName = doc.str("displayName"),
            role = doc.str("role", "TECHNICIAN"),
            slotCode = doc.str("slotCode", "TEK-01"),
            linkedTechnicianId = doc.optStr("linkedTechnicianId"),
            inviteKey = doc.optStr("inviteKey"),
            active = doc.bool("active", false),
            createdAt = doc.getTimestamp("createdAt", ServerTimestampBehavior.ESTIMATE),
            updatedAt = doc.getTimestamp("updatedAt", ServerTimestampBehavior.ESTIMATE)
        )
    }

    fun toWorkshopInvite(doc: DocumentSnapshot): WorkshopInvite? {
        if (!doc.exists()) return null
        return WorkshopInvite(
            id = doc.id,
            workshopId = doc.str("workshopId", WorkshopCloudConstants.WORKSHOP_ID),
            email = doc.str("email"),
            displayName = doc.str("displayName"),
            role = doc.str("role", "TECHNICIAN"),
            slotCode = doc.str("slotCode", "TEK-01"),
            linkedTechnicianId = doc.optStr("linkedTechnicianId"),
            active = doc.bool("active", true),
            claimedByUid = doc.optStr("claimedByUid"),
            createdByUid = doc.str("createdByUid"),
            createdAt = doc.getTimestamp("createdAt", ServerTimestampBehavior.ESTIMATE),
            updatedAt = doc.getTimestamp("updatedAt", ServerTimestampBehavior.ESTIMATE)
        )
    }

    fun toSystemSettings(doc: DocumentSnapshot): SystemSettingsEntity = SystemSettingsEntity(
        id = doc.id,
        shopName = doc.str("shopName", "ReShoes Shoecare"),
        maxActiveTasksPerTech = doc.lng("maxActiveTasksPerTech", 3L),
        orderSequence = doc.lng("orderSequence", 0L),
        biMonthlyCycleMonths = doc.lng("biMonthlyCycleMonths", 2L),
        lastArchivePeriod = doc.optStr("lastArchivePeriod"),
        nextArchiveSchedule = doc.optStr("nextArchiveSchedule"),
        imageStorageProvider = doc.str("imageStorageProvider", "GOOGLE_DRIVE"),
        driveWebAppUrl = doc.optStr("driveWebAppUrl"),
        driveRootFolderId = doc.optStr("driveRootFolderId"),
        createdAt = doc.tsMillis("createdAt"),
        updatedAt = doc.tsMillis("updatedAt")
    )

    fun toTechnician(doc: DocumentSnapshot): TechnicianEntity = TechnicianEntity(
        id = doc.id,
        linkedAccountId = doc.optStr("linkedAccountId"),
        name = doc.str("name", "Teknisi"),
        phone = doc.optStr("phone"),
        roleTitle = doc.str("roleTitle", "TECHNICIAN"),
        skillsJson = JsonCodec.encodeStringList(doc.strList("skills")),
        active = doc.bool("active", true),
        maxActiveTasks = doc.lng("maxActiveTasks", 3L),
        createdAt = doc.tsMillis("createdAt"),
        updatedAt = doc.tsMillis("updatedAt")
    )

    fun toServiceTemplate(doc: DocumentSnapshot): ServiceTemplateEntity = ServiceTemplateEntity(
        id = doc.id,
        code = doc.str("code", "DEEP_CLEAN"),
        name = doc.str("name", "Deep Cleaning"),
        description = doc.optStr("description"),
        version = doc.lng("version", 1L),
        active = doc.bool("active", true),
        stagesJson = doc.str("stagesJson", "[]"),
        createdAt = doc.tsMillis("createdAt"),
        updatedAt = doc.tsMillis("updatedAt")
    )

    fun toOrder(doc: DocumentSnapshot): OrderEntity = OrderEntity(
        id = doc.id,
        orderNumber = doc.str("orderNumber"),
        customerName = doc.str("customerName"),
        customerPhone = doc.optStr("customerPhone"),
        notes = doc.optStr("notes"),
        status = doc.str("status", "OPEN"),
        totalShoes = doc.lng("totalShoes", 1L),
        archived = doc.bool("archived", false),
        archiveBatchId = doc.optStr("archiveBatchId"),
        deadlineMillis = doc.lng("deadlineMillis", System.currentTimeMillis()),
        createdAt = doc.tsMillis("createdAt"),
        updatedAt = doc.tsMillis("updatedAt"),
        posSubtotalRp = doc.lng("posSubtotalRp", 0L),
        expressFeeRp = doc.lng("expressFeeRp", 0L),
        deliveryFeeRp = doc.lng("deliveryFeeRp", 0L),
        discountRp = doc.lng("discountRp", 0L),
        totalBillRp = doc.lng("totalBillRp", 0L),
        downPaymentRp = doc.lng("downPaymentRp", 0L),
        amountPaidRp = doc.lng("amountPaidRp", 0L),
        paymentStatus = doc.str("paymentStatus", "UNPAID"),
        paymentMethod = doc.optStr("paymentMethod"),
        orderSource = doc.str("orderSource", "POS_COUNTER"),
        recognizedAtMillis = doc.optLng("recognizedAtMillis")
    )

    fun toShoe(doc: DocumentSnapshot): ShoeEntity = ShoeEntity(
        id = doc.id,
        orderId = doc.str("orderId"),
        orderNumber = doc.str("orderNumber"),
        shoeCode = doc.str("shoeCode"),
        customerName = doc.str("customerName"),
        brand = doc.str("brand"),
        model = doc.optStr("model"),
        color = doc.optStr("color"),
        material = doc.optStr("material"),
        serviceCode = doc.str("serviceCode", "DEEP_CLEAN"),
        serviceName = doc.str("serviceName"),
        templateId = doc.str("templateId"),
        templateVersion = doc.lng("templateVersion", 1L),
        initialConditionNotes = doc.optStr("initialConditionNotes"),
        qrPayload = doc.str("qrPayload"),
        status = doc.str("status", "WAITING"),
        currentStageIndex = doc.lng("currentStageIndex", 0L),
        totalStages = doc.lng("totalStages", 1L),
        archived = doc.bool("archived", false),
        archiveBatchId = doc.optStr("archiveBatchId"),
        deadlineMillis = doc.lng("deadlineMillis", System.currentTimeMillis()),
        createdAt = doc.tsMillis("createdAt"),
        updatedAt = doc.tsMillis("updatedAt"),
        serviceCatalogCode = doc.str("serviceCatalogCode", ""),
        financialCategory = doc.str("financialCategory", "DEEP_CLEANING"),
        posPriceRp = doc.lng("posPriceRp", 0L),
        directMaterialCostRp = doc.lng("directMaterialCostRp", 0L),
        recognizedRevenueAtMillis = doc.optLng("recognizedRevenueAtMillis")
    )

    fun toWorkAssignment(doc: DocumentSnapshot): WorkAssignmentEntity = WorkAssignmentEntity(
        id = doc.id,
        orderId = doc.str("orderId"),
        orderNumber = doc.str("orderNumber"),
        shoeId = doc.str("shoeId"),
        shoeCode = doc.str("shoeCode"),
        shoeSummary = doc.optStr("shoeSummary"),
        serviceCode = doc.str("serviceCode", "DEEP_CLEAN"),
        serviceName = doc.str("serviceName"),
        stageCode = doc.str("stageCode"),
        stageName = doc.str("stageName"),
        stageOrder = doc.lng("stageOrder", 0L),
        requiredSkill = doc.str("requiredSkill"),
        estimatedMinutes = doc.lng("estimatedMinutes", 30L),
        wageSnapshotRp = doc.lng("wageSnapshotRp", 0L),
        requireQc = doc.bool("requireQc", true),
        requirePhotoBefore = doc.bool("requirePhotoBefore", true),
        requirePhotoProcess = doc.bool("requirePhotoProcess", false),
        requirePhotoAfter = doc.bool("requirePhotoAfter", true),
        status = doc.str("status", "WAITING"),
        technicianId = doc.optStr("technicianId"),
        technicianName = doc.optStr("technicianName"),
        assignedToAccountId = doc.optStr("assignedToUid"),
        workNotes = doc.optStr("workNotes"),
        qcRejectionReason = doc.optStr("qcRejectionReason"),
        reworkCount = doc.lng("reworkCount", 0L),
        photoCount = doc.lng("photoCount", 0L),
        archived = doc.bool("archived", false),
        archiveBatchId = doc.optStr("archiveBatchId"),
        deadlineMillis = doc.lng("deadlineMillis", System.currentTimeMillis()),
        startedAtMillis = doc.optLng("startedAtMillis"),
        completedAtMillis = doc.optLng("completedAtMillis"),
        createdAt = doc.tsMillis("createdAt"),
        updatedAt = doc.tsMillis("updatedAt")
    )

    fun toWorkPhoto(doc: DocumentSnapshot): WorkPhotoEntity = WorkPhotoEntity(
        id = doc.id,
        assignmentId = doc.str("assignmentId"),
        transactionId = doc.optStr("transactionId"),
        shoeId = doc.optStr("shoeId"),
        shoeCode = doc.optStr("shoeCode"),
        photoType = doc.str("photoType", "BEFORE"),
        imageBase64 = doc.str("imageBase64"),
        caption = doc.optStr("caption"),
        uploadedById = doc.str("uploadedByUid"),
        uploadedByName = doc.str("uploadedByName"),
        createdAt = doc.tsMillis("createdAt"),
        storageProvider = doc.optStr("storageProvider"),
        driveFileId = doc.optStr("driveFileId"),
        driveThumbFileId = doc.optStr("driveThumbFileId"),
        driveFolderId = doc.optStr("driveFolderId"),
        driveFileName = doc.optStr("driveFileName"),
        driveCategory = doc.optStr("driveCategory"),
        storagePath = doc.optStr("storagePath"),
        downloadUrl = doc.optStr("downloadUrl"),
        thumbnailPath = doc.optStr("thumbnailPath"),
        thumbnailUrl = doc.optStr("thumbnailUrl"),
        localFilePath = doc.optStr("localFilePath"),
        mimeType = doc.str("mimeType", "image/jpeg"),
        fileSizeBytes = doc.lng("fileSizeBytes", 0L),
        uploadStatus = doc.str("uploadStatus", "UPLOADED"),
        uploadError = doc.optStr("uploadError"),
        retryCount = doc.intVal("retryCount", 0)
    )

    fun toOrderPhoto(doc: DocumentSnapshot): OrderPhotoEntity = OrderPhotoEntity(
        id = doc.id,
        orderId = doc.str("orderId"),
        shoeId = doc.optStr("shoeId"),
        filePath = doc.str("filePath"),
        thumbnailBase64 = doc.str("thumbnailBase64"),
        mimeType = doc.str("mimeType", "image/jpeg"),
        fileSizeBytes = doc.lng("fileSizeBytes", 0L),
        docType = doc.str("docType", "INITIAL_CONDITION"),
        isPrimary = doc.bool("isPrimary", false),
        caption = doc.optStr("caption"),
        uploadedById = doc.str("uploadedByUid"),
        uploadedByName = doc.str("uploadedByName"),
        createdAt = doc.tsMillis("createdAt"),
        storageProvider = doc.optStr("storageProvider"),
        driveFileId = doc.optStr("driveFileId"),
        driveThumbFileId = doc.optStr("driveThumbFileId"),
        driveFolderId = doc.optStr("driveFolderId"),
        driveFileName = doc.optStr("driveFileName"),
        driveCategory = doc.optStr("driveCategory"),
        storagePath = doc.optStr("storagePath"),
        downloadUrl = doc.optStr("downloadUrl"),
        thumbnailPath = doc.optStr("thumbnailPath"),
        thumbnailUrl = doc.optStr("thumbnailUrl"),
        uploadStatus = doc.str("uploadStatus", "UPLOADED"),
        uploadError = doc.optStr("uploadError"),
        retryCount = doc.intVal("retryCount", 0)
    )

    fun toQcInspection(doc: DocumentSnapshot): QcInspectionEntity = QcInspectionEntity(
        id = doc.id,
        assignmentId = doc.str("assignmentId"),
        shoeId = doc.str("shoeId"),
        shoeCode = doc.str("shoeCode"),
        serviceName = doc.str("serviceName"),
        stageName = doc.str("stageName"),
        technicianId = doc.str("technicianId"),
        technicianName = doc.str("technicianName"),
        inspectorId = doc.str("inspectorId"),
        inspectorName = doc.str("inspectorName"),
        result = doc.str("result", "APPROVED"),
        notes = doc.optStr("notes"),
        rejectionReason = doc.optStr("rejectionReason"),
        evidencePhotoId = doc.optStr("evidencePhotoId"),
        createdAt = doc.tsMillis("createdAt")
    )

    fun toTechnicianEarning(doc: DocumentSnapshot): TechnicianEarningEntity = TechnicianEarningEntity(
        id = doc.id,
        technicianId = doc.str("technicianId"),
        technicianName = doc.str("technicianName"),
        assignmentId = doc.str("assignmentId"),
        shoeId = doc.str("shoeId"),
        shoeCode = doc.str("shoeCode"),
        serviceName = doc.str("serviceName"),
        stageName = doc.str("stageName"),
        amountRp = doc.lng("amountRp", 0L),
        periodMonth = doc.str("periodMonth"),
        payrollId = doc.optStr("payrollId"),
        paidStatus = doc.str("paidStatus", "UNPAID"),
        earnedAtMillis = doc.lng("earnedAtMillis", System.currentTimeMillis()),
        createdAt = doc.tsMillis("createdAt")
    )

    fun toPayroll(doc: DocumentSnapshot): PayrollEntity = PayrollEntity(
        id = doc.id,
        technicianId = doc.str("technicianId"),
        technicianName = doc.str("technicianName"),
        periodMonth = doc.str("periodMonth"),
        stageCount = doc.lng("stageCount", 0L),
        grossEarningsRp = doc.lng("grossEarningsRp", 0L),
        adjustmentTotalRp = doc.lng("adjustmentTotalRp", 0L),
        totalPaidRp = doc.lng("totalPaidRp", 0L),
        outstandingRp = doc.lng("outstandingRp", 0L),
        status = doc.str("status", "DRAFT"),
        approvedById = doc.optStr("approvedByUid"),
        createdAt = doc.tsMillis("createdAt"),
        updatedAt = doc.tsMillis("updatedAt")
    )

    fun toPayrollPayment(doc: DocumentSnapshot): PayrollPaymentEntity = PayrollPaymentEntity(
        id = doc.id,
        payrollId = doc.str("payrollId"),
        technicianId = doc.str("technicianId"),
        technicianName = doc.str("technicianName"),
        periodMonth = doc.str("periodMonth"),
        amountRp = doc.lng("amountRp", 0L),
        method = doc.str("method"),
        referenceNote = doc.optStr("referenceNote"),
        receiptPhotoId = doc.optStr("receiptPhotoId"),
        recordedById = doc.str("recordedByUid"),
        recordedByName = doc.str("recordedByName"),
        createdAt = doc.tsMillis("createdAt")
    )

    fun toFinancialAdjustment(doc: DocumentSnapshot): FinancialAdjustmentEntity = FinancialAdjustmentEntity(
        id = doc.id,
        payrollId = doc.str("payrollId"),
        technicianId = doc.str("technicianId"),
        technicianName = doc.str("technicianName"),
        periodMonth = doc.str("periodMonth"),
        amountRp = doc.lng("amountRp", 0L),
        reason = doc.str("reason"),
        createdById = doc.str("createdByUid"),
        createdByName = doc.str("createdByName"),
        createdAt = doc.tsMillis("createdAt")
    )

    fun toArchiveBatch(doc: DocumentSnapshot): ArchiveBatchEntity = ArchiveBatchEntity(
        id = doc.id,
        periodLabel = doc.str("periodLabel"),
        startMonth = doc.str("startMonth"),
        endMonth = doc.str("endMonth"),
        orderCount = doc.lng("orderCount", 0L),
        shoeCount = doc.lng("shoeCount", 0L),
        assignmentCount = doc.lng("assignmentCount", 0L),
        photoCount = doc.lng("photoCount", 0L),
        totalEarningsRp = doc.lng("totalEarningsRp", 0L),
        totalPaidRp = doc.lng("totalPaidRp", 0L),
        payrollClear = doc.bool("payrollClear", false),
        qcClear = doc.bool("qcClear", false),
        integrityHash = doc.str("integrityHash"),
        status = doc.str("status", "GENERATED"),
        approvedById = doc.optStr("approvedByUid"),
        createdAt = doc.tsMillis("createdAt"),
        updatedAt = doc.tsMillis("updatedAt")
    )

    fun toAuditLog(doc: DocumentSnapshot): AuditLogEntity = AuditLogEntity(
        id = doc.id,
        actorId = doc.str("actorUid"),
        actorName = doc.str("actorName"),
        actorRole = doc.str("actorRole"),
        action = doc.str("action"),
        entityType = doc.str("entityType"),
        entityId = doc.str("entityId"),
        details = doc.str("details"),
        createdAt = doc.tsMillis("createdAt")
    )

    fun toPrinterReceiptSettings(doc: DocumentSnapshot): PrinterReceiptSettingsEntity = PrinterReceiptSettingsEntity(
        id = doc.id,
        connectionType = doc.str("connectionType", "ANDROID_PRINT"),
        bluetoothDeviceName = doc.str("bluetoothDeviceName"),
        bluetoothDeviceAddress = doc.str("bluetoothDeviceAddress"),
        paperWidthMm = doc.intVal("paperWidthMm", 58),
        fontSize = doc.str("fontSize", "NORMAL"),
        marginMm = doc.intVal("marginMm", 2),
        lineSpacingPx = doc.intVal("lineSpacingPx", 4),
        copies = doc.intVal("copies", 1),
        businessName = doc.str("businessName", "ReShoes"),
        tagline = doc.str("tagline", "Refresh Your Shoes"),
        addressContact = doc.str("addressContact"),
        receiptTitle = doc.str("receiptTitle", "KWITANSI ORDER"),
        policyNotes = doc.str("policyNotes"),
        closingMessage = doc.str("closingMessage"),
        showLogo = doc.bool("showLogo", true),
        showCustomerPhone = doc.bool("showCustomerPhone", true),
        showCashierName = doc.bool("showCashierName", true),
        showDeadlineEstimate = doc.bool("showDeadlineEstimate", true),
        updatedById = doc.str("updatedByUid"),
        updatedAt = doc.tsMillis("updatedAt")
    )

    fun toWhatsAppTemplate(doc: DocumentSnapshot): WhatsAppTemplateEntity = WhatsAppTemplateEntity(
        templateKey = doc.str("templateKey", doc.id),
        title = doc.str("title"),
        body = doc.str("body"),
        active = doc.bool("active", true),
        requireAdminApproval = doc.bool("requireAdminApproval", false),
        updatedById = doc.str("updatedByUid"),
        updatedAt = doc.tsMillis("updatedAt")
    )

    fun toWhatsAppMessageLog(doc: DocumentSnapshot): WhatsAppMessageLogEntity = WhatsAppMessageLogEntity(
        id = doc.id,
        eventKey = doc.str("eventKey"),
        orderId = doc.str("orderId"),
        orderNumber = doc.str("orderNumber"),
        shoeId = doc.optStr("shoeId"),
        stageCode = doc.optStr("stageCode"),
        templateKey = doc.str("templateKey"),
        recipientPhone = doc.str("recipientPhone"),
        messageBody = doc.str("messageBody"),
        attachmentPath = doc.optStr("attachmentPath"),
        status = doc.str("status", "NOT_SENT"),
        isResend = doc.bool("isResend", false),
        errorMessage = doc.optStr("errorMessage"),
        sentById = doc.str("sentByUid"),
        sentByName = doc.str("sentByName"),
        createdAt = doc.tsMillis("createdAt")
    )

    fun toStageProgressHistory(doc: DocumentSnapshot): StageProgressHistoryEntity = StageProgressHistoryEntity(
        id = doc.id,
        orderId = doc.str("orderId"),
        orderNumber = doc.str("orderNumber"),
        shoeId = doc.str("shoeId"),
        shoeCode = doc.str("shoeCode"),
        assignmentId = doc.str("assignmentId"),
        stageCode = doc.str("stageCode"),
        stageName = doc.str("stageName"),
        previousStatus = doc.str("previousStatus"),
        newStatus = doc.str("newStatus"),
        actorId = doc.str("actorUid"),
        actorName = doc.str("actorName"),
        notes = doc.optStr("notes"),
        whatsappEventKey = doc.optStr("whatsappEventKey"),
        createdAt = doc.tsMillis("createdAt")
    )

    fun toOwnerOperatingExpense(doc: DocumentSnapshot): OwnerOperatingExpenseEntity = OwnerOperatingExpenseEntity(
        id = doc.id,
        expenseDateMillis = doc.lng("expenseDateMillis", System.currentTimeMillis()),
        categoryCode = doc.str("categoryCode"),
        categoryName = doc.str("categoryName"),
        title = doc.str("title"),
        description = doc.optStr("description"),
        amountRp = doc.lng("amountRp", 0L),
        paymentMethod = doc.str("paymentMethod", "Transfer Bank"),
        vendorName = doc.optStr("vendorName"),
        paymentAccount = doc.optStr("paymentAccount"),
        receiptImageBase64 = doc.optStr("receiptImageBase64"),
        status = doc.str("status", "APPROVED"),
        createdById = doc.str("createdByUid"),
        createdByName = doc.str("createdByName"),
        approvedById = doc.optStr("approvedByUid"),
        createdAt = doc.tsMillis("createdAt"),
        updatedAt = doc.tsMillis("updatedAt")
    )

    fun toOwnerFinancialTarget(doc: DocumentSnapshot): OwnerFinancialTargetEntity = OwnerFinancialTargetEntity(
        id = doc.id,
        periodLabel = doc.str("periodLabel", "DEFAULT"),
        targetMonthlyRevenueRp = doc.lng("targetMonthlyRevenueRp", 25_000_000L),
        targetContributionMarginPct = doc.dbl("targetContributionMarginPct", 55.0),
        targetOperatingProfitMarginPct = doc.dbl("targetOperatingProfitMarginPct", 30.0),
        maxOpexRatioPct = doc.dbl("maxOpexRatioPct", 25.0),
        updatedById = doc.str("updatedByUid"),
        updatedAt = doc.tsMillis("updatedAt")
    )

    fun toFinancialPeriodSnapshot(doc: DocumentSnapshot): FinancialPeriodSnapshotEntity = FinancialPeriodSnapshotEntity(
        id = doc.id,
        periodLabel = doc.str("periodLabel"),
        periodStartMillis = doc.lng("periodStartMillis", 0L),
        periodEndMillis = doc.lng("periodEndMillis", 0L),
        recognizedRevenueRp = doc.lng("recognizedRevenueRp", 0L),
        directMaterialCostRp = doc.lng("directMaterialCostRp", 0L),
        approvedTechnicianWagesRp = doc.lng("approvedTechnicianWagesRp", 0L),
        contributionProfitRp = doc.lng("contributionProfitRp", 0L),
        totalOpexRp = doc.lng("totalOpexRp", 0L),
        operatingProfitRp = doc.lng("operatingProfitRp", 0L),
        otherIncomeRp = doc.lng("otherIncomeRp", 0L),
        otherExpenseRp = doc.lng("otherExpenseRp", 0L),
        taxExpenseRp = doc.lng("taxExpenseRp", 0L),
        netProfitRp = doc.lng("netProfitRp", 0L),
        totalOrdersCount = doc.intVal("totalOrdersCount", 0),
        totalPairsCount = doc.intVal("totalPairsCount", 0),
        lockedById = doc.str("lockedByUid"),
        lockedByName = doc.str("lockedByName"),
        lockedAtMillis = doc.lng("lockedAtMillis", System.currentTimeMillis())
    )

    fun toOwnerOtherFinancialEntry(doc: DocumentSnapshot): OwnerOtherFinancialEntryEntity = OwnerOtherFinancialEntryEntity(
        id = doc.id,
        entryDateMillis = doc.lng("entryDateMillis", System.currentTimeMillis()),
        entryType = doc.str("entryType", "OTHER_INCOME"),
        title = doc.str("title"),
        notes = doc.optStr("notes"),
        amountRp = doc.lng("amountRp", 0L),
        createdById = doc.str("createdByUid"),
        createdByName = doc.str("createdByName"),
        createdAt = doc.tsMillis("createdAt")
    )

    fun toServiceCatalogItem(doc: DocumentSnapshot): com.example.data.local.ServiceCatalogItemEntity =
        com.example.data.local.ServiceCatalogItemEntity(
            catalogCode = doc.str("catalogCode", doc.id),
            displayName = doc.str("displayName"),
            groupName = doc.str("groupName", "Deep Clean & Care"),
            financialCategory = doc.str("financialCategory", "DEEP_CLEANING"),
            workshopServiceCode = doc.str("workshopServiceCode", "DEEP_CLEAN"),
            defaultPosPriceRp = doc.lng("defaultPosPriceRp", 0L),
            defaultDirectMaterialCostRp = doc.lng("defaultDirectMaterialCostRp", 0L),
            linkedInventoryItemId = doc.optStr("linkedInventoryItemId"),
            inventoryUsageQty = doc.intVal("inventoryUsageQty", 0),
            isAddon = doc.bool("isAddon", false),
            active = doc.bool("active", true),
            sortOrder = doc.intVal("sortOrder", 99),
            updatedAt = doc.tsMillis("updatedAt")
        )

    fun toInventoryItem(doc: DocumentSnapshot): com.example.data.local.InventoryItemEntity =
        com.example.data.local.InventoryItemEntity(
            id = doc.id,
            skuCode = doc.str("skuCode", doc.id),
            name = doc.str("name"),
            category = doc.str("category", "Custom Sole"),
            unit = doc.str("unit", "pasang"),
            currentStock = doc.lng("currentStock", 0L),
            reorderLevel = doc.lng("reorderLevel", 2L),
            reorderTargetQty = doc.lng("reorderTargetQty", 5L),
            unitCostRp = doc.lng("unitCostRp", 0L),
            supplierName = doc.optStr("supplierName"),
            notes = doc.optStr("notes"),
            active = doc.bool("active", true),
            updatedAt = doc.tsMillis("updatedAt")
        )

    fun toInventoryMovement(doc: DocumentSnapshot): com.example.data.local.InventoryMovementEntity =
        com.example.data.local.InventoryMovementEntity(
            id = doc.id,
            itemId = doc.str("itemId"),
            itemName = doc.str("itemName"),
            movementType = doc.str("movementType", "STOCK_IN"),
            quantityDelta = doc.lng("quantityDelta", 0L),
            stockBefore = doc.lng("stockBefore", 0L),
            stockAfter = doc.lng("stockAfter", 0L),
            unitCostRp = doc.lng("unitCostRp", 0L),
            referenceOrderId = doc.optStr("referenceOrderId"),
            referenceOrderNumber = doc.optStr("referenceOrderNumber"),
            referenceShoeCode = doc.optStr("referenceShoeCode"),
            notes = doc.optStr("notes"),
            actorUid = doc.str("actorUid"),
            actorName = doc.str("actorName"),
            createdAt = doc.tsMillis("createdAt")
        )
}
