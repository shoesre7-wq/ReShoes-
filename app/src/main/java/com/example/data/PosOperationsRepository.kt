package com.example.data

import android.content.Context
import androidx.room.withTransaction
import com.example.data.local.OrderPhotoEntity
import com.example.data.local.PrinterReceiptSettingsEntity
import com.example.data.local.WhatsAppMessageLogEntity
import com.example.data.local.WhatsAppTemplateEntity
import com.example.util.OrderPhotoStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Additive repository managing POS shoe photos, customizable thermal printer/receipt settings,
 * customizable WhatsApp templates, idempotent WhatsApp message logs, and stage progress history.
 * Enforces existing ReShoes PIN role RBAC without introducing a second auth system.
 */
class PosOperationsRepository(
    private val repo: ReShoesRepository
) {
    private val db = repo.db
    private val posDao = db.posOperationsDao()

    private fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"

    suspend fun ensureDefaultsSeeded(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val now = System.currentTimeMillis()
            if (posDao.getPrinterReceiptSettingsOnce() == null) {
                val defaults = PrinterReceiptSettings(updatedById = "system_seed", updatedAt = now)
                posDao.upsertPrinterReceiptSettings(defaults.toEntity())
            }
            if (posDao.countWhatsAppTemplates() == 0) {
                val defaults = DefaultPosTemplates.defaultWhatsAppTemplates(now)
                posDao.upsertWhatsAppTemplates(defaults.map { it.toEntity() })
            }
        }
    }

    fun observeOrderPhotos(): Flow<List<OrderPhoto>> =
        posDao.observeOrderPhotos().map { list -> list.map { it.toDomain() } }

    fun observePrinterReceiptSettings(): Flow<PrinterReceiptSettings?> =
        posDao.observePrinterReceiptSettings().map { it?.toDomain() }

    fun observeWhatsAppTemplates(): Flow<List<WhatsAppTemplate>> =
        posDao.observeWhatsAppTemplates().map { list -> list.map { it.toDomain() } }

    fun observeWhatsAppMessageLogs(): Flow<List<WhatsAppMessageLog>> =
        posDao.observeWhatsAppMessageLogs().map { list -> list.map { it.toDomain() } }

    fun observeStageProgressHistory(): Flow<List<StageProgressHistory>> =
        posDao.observeStageProgressHistory().map { list -> list.map { it.toDomain() } }

    suspend fun savePrinterReceiptSettings(
        actor: PinAccount,
        settings: PrinterReceiptSettings
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat mengubah pengaturan printer dan template kwitansi."
            }
            require(settings.businessName.isNotBlank()) { "Nama usaha pada kwitansi tidak boleh kosong." }
            require(settings.paperWidthMm in listOf(58, 80)) { "Lebar kertas harus 58 mm atau 80 mm." }
            require(settings.copies in 1..5) { "Jumlah salinan harus antara 1 hingga 5." }

            val now = System.currentTimeMillis()
            val updated = settings.copy(
                id = "default_printer_receipt",
                updatedById = actor.id,
                updatedAt = now
            )
            db.withTransaction {
                posDao.upsertPrinterReceiptSettings(updated.toEntity())
                repo.recordAudit(
                    actor = actor,
                    action = "PRINTER_RECEIPT_SETTINGS_UPDATED",
                    entityType = "printer_receipt_settings",
                    entityId = updated.id,
                    details = "Pengaturan printer (${updated.connectionEnum.labelId}, ${updated.paperWidthMm}mm) & template kwitansi diperbarui"
                )
            }
        }
    }

    suspend fun saveWhatsAppTemplate(
        actor: PinAccount,
        template: WhatsAppTemplate
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat mengubah template pesan WhatsApp."
            }
            require(template.title.isNotBlank()) { "Judul template tidak boleh kosong." }
            require(template.body.isNotBlank()) { "Isi pesan template tidak boleh kosong." }

            val now = System.currentTimeMillis()
            val updated = template.copy(updatedById = actor.id, updatedAt = now)
            db.withTransaction {
                posDao.upsertWhatsAppTemplate(updated.toEntity())
                repo.recordAudit(
                    actor = actor,
                    action = "WHATSAPP_TEMPLATE_UPDATED",
                    entityType = "whatsapp_templates",
                    entityId = updated.templateKey,
                    details = "Template WhatsApp '${updated.title}' diperbarui (Aktif=${updated.active}, Persetujuan Admin=${updated.requireAdminApproval})"
                )
            }
        }
    }

    suspend fun addPhotosToExistingOrder(
        context: Context,
        actor: PinAccount,
        orderId: String,
        orderNumber: String,
        shoeId: String?,
        pendingPhotos: List<PendingOrderPhoto>
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            require(pendingPhotos.isNotEmpty()) { "Pilih minimal 1 foto untuk ditambahkan." }
            val now = System.currentTimeMillis()
            val existing = posDao.getPhotosForOrder(orderId)
            val alreadyHasPrimary = existing.any { it.isPrimary }
            val writtenFiles = mutableListOf<File>()
            try {
                val entities = pendingPhotos.mapIndexed { idx, pending ->
                    val photoId = newId("oph")
                    val path = OrderPhotoStorage.persistToPrivateStorage(context, orderId, photoId, pending.jpegBytes)
                    writtenFiles.add(File(path))
                    OrderPhotoEntity(
                        id = photoId,
                        orderId = orderId,
                        shoeId = shoeId,
                        filePath = path,
                        thumbnailBase64 = pending.thumbnailBase64,
                        mimeType = pending.mimeType,
                        fileSizeBytes = pending.fileSizeBytes,
                        docType = OrderPhotoDocType.INITIAL_CONDITION.name,
                        isPrimary = !alreadyHasPrimary && (pending.isPrimary || idx == 0),
                        caption = pending.caption.ifBlank { "Dokumentasi Order $orderNumber" },
                        uploadedById = actor.id,
                        uploadedByName = actor.displayName,
                        createdAt = now + idx
                    )
                }
                db.withTransaction {
                    posDao.insertOrderPhotos(entities)
                    repo.recordAudit(
                        actor = actor,
                        action = "ORDER_PHOTO_ADDED",
                        entityType = "order_photos",
                        entityId = orderId,
                        details = "${entities.size} foto ditambahkan ke order $orderNumber (foto lama tetap tersimpan)"
                    )
                }
                entities.size
            } catch (e: Exception) {
                writtenFiles.forEach { runCatching { it.delete() } }
                throw e
            }
        }
    }

    suspend fun hasSuccessfulEventLog(eventKey: String): Boolean = withContext(Dispatchers.IO) {
        posDao.countSuccessfulOrOpenedByEventKey(eventKey) > 0
    }

    suspend fun recordWhatsAppLog(
        actor: PinAccount,
        eventKey: String,
        orderId: String,
        orderNumber: String,
        shoeId: String?,
        stageCode: String?,
        templateKey: String,
        recipientPhone: String,
        messageBody: String,
        attachmentPath: String?,
        status: WhatsAppDeliveryStatus,
        isResend: Boolean,
        errorMessage: String?
    ): Result<WhatsAppMessageLog> = withContext(Dispatchers.IO) {
        runCatching {
            val now = System.currentTimeMillis()
            val logEntity = WhatsAppMessageLogEntity(
                id = newId("walog"),
                eventKey = eventKey,
                orderId = orderId,
                orderNumber = orderNumber,
                shoeId = shoeId,
                stageCode = stageCode,
                templateKey = templateKey,
                recipientPhone = recipientPhone,
                messageBody = messageBody,
                attachmentPath = attachmentPath,
                status = status.name,
                isResend = isResend,
                errorMessage = errorMessage,
                sentById = actor.id,
                sentByName = actor.displayName,
                createdAt = now
            )
            db.withTransaction {
                posDao.insertWhatsAppMessageLog(logEntity)
                repo.recordAudit(
                    actor = actor,
                    action = if (isResend) "WHATSAPP_RESENT" else "WHATSAPP_LOGGED",
                    entityType = "whatsapp_message_logs",
                    entityId = logEntity.id,
                    details = "Notifikasi WA [$templateKey] untuk $orderNumber ke $recipientPhone • Status: ${status.labelId}${if (isResend) " (Kirim Ulang)" else ""}"
                )
            }
            logEntity.toDomain()
        }
    }

    private fun PrinterReceiptSettings.toEntity() = PrinterReceiptSettingsEntity(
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

    private fun WhatsAppTemplate.toEntity() = WhatsAppTemplateEntity(
        templateKey = templateKey,
        title = title,
        body = body,
        active = active,
        requireAdminApproval = requireAdminApproval,
        updatedById = updatedById,
        updatedAt = updatedAt
    )
}
