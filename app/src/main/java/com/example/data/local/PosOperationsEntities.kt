package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.example.data.OrderPhoto
import com.example.data.PrinterReceiptSettings
import com.example.data.StageProgressHistory
import com.example.data.WhatsAppMessageLog
import com.example.data.WhatsAppTemplate
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "order_photos",
    indices = [
        Index(value = ["orderId"]),
        Index(value = ["shoeId"])
    ]
)
data class OrderPhotoEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val shoeId: String?,
    val filePath: String,
    val thumbnailBase64: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val docType: String,
    val isPrimary: Boolean,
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
    val uploadStatus: String = "UPLOADED",
    val uploadError: String? = null,
    val retryCount: Int = 0
) {
    fun toDomain(): OrderPhoto = OrderPhoto(
        id = id,
        orderId = orderId,
        shoeId = shoeId,
        filePath = filePath,
        thumbnailBase64 = thumbnailBase64,
        mimeType = mimeType,
        fileSizeBytes = fileSizeBytes,
        docType = docType,
        isPrimary = isPrimary,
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
        uploadStatus = uploadStatus,
        uploadError = uploadError,
        retryCount = retryCount
    )
}

@Entity(tableName = "printer_receipt_settings")
data class PrinterReceiptSettingsEntity(
    @PrimaryKey val id: String,
    val connectionType: String,
    val bluetoothDeviceName: String,
    val bluetoothDeviceAddress: String,
    val paperWidthMm: Int,
    val fontSize: String,
    val marginMm: Int,
    val lineSpacingPx: Int,
    val copies: Int,
    val businessName: String,
    val tagline: String,
    val addressContact: String,
    val receiptTitle: String,
    val policyNotes: String,
    val closingMessage: String,
    val showLogo: Boolean,
    val showCustomerPhone: Boolean,
    val showCashierName: Boolean,
    val showDeadlineEstimate: Boolean,
    val updatedById: String,
    val updatedAt: Long
) {
    fun toDomain(): PrinterReceiptSettings = PrinterReceiptSettings(
        id = id,
        connectionType = connectionType,
        bluetoothDeviceName = bluetoothDeviceName,
        bluetoothDeviceAddress = bluetoothDeviceAddress,
        paperWidthMm = paperWidthMm,
        fontSize = fontSize,
        marginMm = marginMm,
        lineSpacingPx = lineSpacingPx,
        copies = copies,
        businessName = businessName,
        tagline = tagline,
        addressContact = addressContact,
        receiptTitle = receiptTitle,
        policyNotes = policyNotes,
        closingMessage = closingMessage,
        showLogo = showLogo,
        showCustomerPhone = showCustomerPhone,
        showCashierName = showCashierName,
        showDeadlineEstimate = showDeadlineEstimate,
        updatedById = updatedById,
        updatedAt = updatedAt
    )
}

@Entity(tableName = "whatsapp_templates")
data class WhatsAppTemplateEntity(
    @PrimaryKey val templateKey: String,
    val title: String,
    val body: String,
    val active: Boolean,
    val requireAdminApproval: Boolean,
    val updatedById: String,
    val updatedAt: Long
) {
    fun toDomain(): WhatsAppTemplate = WhatsAppTemplate(
        templateKey = templateKey,
        title = title,
        body = body,
        active = active,
        requireAdminApproval = requireAdminApproval,
        updatedById = updatedById,
        updatedAt = updatedAt
    )
}

@Entity(
    tableName = "whatsapp_message_logs",
    indices = [
        Index(value = ["orderId"]),
        Index(value = ["eventKey"])
    ]
)
data class WhatsAppMessageLogEntity(
    @PrimaryKey val id: String,
    val eventKey: String,
    val orderId: String,
    val orderNumber: String,
    val shoeId: String?,
    val stageCode: String?,
    val templateKey: String,
    val recipientPhone: String,
    val messageBody: String,
    val attachmentPath: String?,
    val status: String,
    val isResend: Boolean,
    val errorMessage: String?,
    val sentById: String,
    val sentByName: String,
    val createdAt: Long
) {
    fun toDomain(): WhatsAppMessageLog = WhatsAppMessageLog(
        id = id,
        eventKey = eventKey,
        orderId = orderId,
        orderNumber = orderNumber,
        shoeId = shoeId,
        stageCode = stageCode,
        templateKey = templateKey,
        recipientPhone = recipientPhone,
        messageBody = messageBody,
        attachmentPath = attachmentPath,
        status = status,
        isResend = isResend,
        errorMessage = errorMessage,
        sentById = sentById,
        sentByName = sentByName,
        createdAt = createdAt
    )
}

@Entity(
    tableName = "stage_progress_history",
    indices = [
        Index(value = ["orderId"]),
        Index(value = ["shoeId"]),
        Index(value = ["assignmentId"])
    ]
)
data class StageProgressHistoryEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val orderNumber: String,
    val shoeId: String,
    val shoeCode: String,
    val assignmentId: String,
    val stageCode: String,
    val stageName: String,
    val previousStatus: String,
    val newStatus: String,
    val actorId: String,
    val actorName: String,
    val notes: String?,
    val whatsappEventKey: String?,
    val createdAt: Long
) {
    fun toDomain(): StageProgressHistory = StageProgressHistory(
        id = id,
        orderId = orderId,
        orderNumber = orderNumber,
        shoeId = shoeId,
        shoeCode = shoeCode,
        assignmentId = assignmentId,
        stageCode = stageCode,
        stageName = stageName,
        previousStatus = previousStatus,
        newStatus = newStatus,
        actorId = actorId,
        actorName = actorName,
        notes = notes,
        whatsappEventKey = whatsappEventKey,
        createdAt = createdAt
    )
}

@Dao
interface PosOperationsDao {
    // --- Order Photos ---
    @Query("SELECT * FROM order_photos ORDER BY isPrimary DESC, createdAt ASC")
    fun observeOrderPhotos(): Flow<List<OrderPhotoEntity>>

    @Query("SELECT * FROM order_photos WHERE orderId = :orderId ORDER BY isPrimary DESC, createdAt ASC")
    suspend fun getPhotosForOrder(orderId: String): List<OrderPhotoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrderPhotos(items: List<OrderPhotoEntity>)

    // --- Printer & Receipt Settings ---
    @Query("SELECT * FROM printer_receipt_settings WHERE id = 'default_printer_receipt' LIMIT 1")
    fun observePrinterReceiptSettings(): Flow<PrinterReceiptSettingsEntity?>

    @Query("SELECT * FROM printer_receipt_settings WHERE id = 'default_printer_receipt' LIMIT 1")
    suspend fun getPrinterReceiptSettingsOnce(): PrinterReceiptSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPrinterReceiptSettings(settings: PrinterReceiptSettingsEntity)

    // --- WhatsApp Templates ---
    @Query("SELECT * FROM whatsapp_templates ORDER BY templateKey ASC")
    fun observeWhatsAppTemplates(): Flow<List<WhatsAppTemplateEntity>>

    @Query("SELECT COUNT(*) FROM whatsapp_templates")
    suspend fun countWhatsAppTemplates(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWhatsAppTemplates(items: List<WhatsAppTemplateEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWhatsAppTemplate(item: WhatsAppTemplateEntity)

    // --- WhatsApp Message Logs ---
    @Query("SELECT * FROM whatsapp_message_logs ORDER BY createdAt DESC")
    fun observeWhatsAppMessageLogs(): Flow<List<WhatsAppMessageLogEntity>>

    @Query("SELECT COUNT(*) FROM whatsapp_message_logs WHERE eventKey = :eventKey AND status != 'FAILED'")
    suspend fun countSuccessfulOrOpenedByEventKey(eventKey: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWhatsAppMessageLog(item: WhatsAppMessageLogEntity)

    // --- Stage Progress History ---
    @Query("SELECT * FROM stage_progress_history ORDER BY createdAt DESC")
    fun observeStageProgressHistory(): Flow<List<StageProgressHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertStageProgressHistory(item: StageProgressHistoryEntity)

    // --- Cloud Mirror Sync Helpers ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWhatsAppMessageLogs(items: List<WhatsAppMessageLogEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStageProgressHistoryList(items: List<StageProgressHistoryEntity>)

    @Query("SELECT * FROM order_photos WHERE id = :id LIMIT 1")
    suspend fun getOrderPhotoById(id: String): OrderPhotoEntity?

    @Query(
        "UPDATE order_photos SET storageProvider = :storageProvider, driveFileId = :driveFileId, " +
            "driveThumbFileId = :driveThumbFileId, driveFolderId = :driveFolderId, " +
            "driveFileName = :driveFileName, driveCategory = :driveCategory, " +
            "storagePath = :storagePath, downloadUrl = :downloadUrl, " +
            "thumbnailPath = :thumbnailPath, thumbnailUrl = :thumbnailUrl, " +
            "uploadStatus = :uploadStatus, uploadError = :uploadError, retryCount = :retryCount WHERE id = :id"
    )
    suspend fun updateOrderPhotoUploadState(
        id: String,
        storageProvider: String?,
        driveFileId: String?,
        driveThumbFileId: String?,
        driveFolderId: String?,
        driveFileName: String?,
        driveCategory: String?,
        storagePath: String?,
        downloadUrl: String?,
        thumbnailPath: String?,
        thumbnailUrl: String?,
        uploadStatus: String,
        uploadError: String?,
        retryCount: Int
    )

    @Query("DELETE FROM order_photos WHERE id IN (:ids)")
    suspend fun deleteOrderPhotosByIds(ids: List<String>)

    @Query("DELETE FROM whatsapp_templates WHERE templateKey IN (:keys)")
    suspend fun deleteWhatsAppTemplatesByKeys(keys: List<String>)

    @Query("DELETE FROM whatsapp_message_logs WHERE id IN (:ids)")
    suspend fun deleteWhatsAppMessageLogsByIds(ids: List<String>)

    @Query("DELETE FROM stage_progress_history WHERE id IN (:ids)")
    suspend fun deleteStageProgressHistoryByIds(ids: List<String>)
}
