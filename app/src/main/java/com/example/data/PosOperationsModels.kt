package com.example.data

enum class ImageStorageProvider(val labelId: String) {
    GOOGLE_DRIVE("Google Drive Owner"),
    FIREBASE_STORAGE("Firebase Storage (Legacy)");

    companion object {
        fun safeFrom(raw: String?): ImageStorageProvider =
            entries.firstOrNull { it.name == raw } ?: GOOGLE_DRIVE
    }
}

enum class DriveRootSection(val folderName: String) {
    TRANSAKSI("01_TRANSAKSI"),
    DOKUMENTASI_OPERASIONAL("02_DOKUMENTASI_OPERASIONAL"),
    BUKTI_TRANSAKSI("03_BUKTI_TRANSAKSI"),
    BACKUP("04_BACKUP")
}

enum class DrivePhotoCategory(val folderName: String, val labelId: String) {
    FOTO_AWAL("01_FOTO_AWAL", "Foto Awal"),
    FOTO_KERUSAKAN("02_FOTO_KERUSAKAN", "Foto Kerusakan"),
    FOTO_PROSES("03_FOTO_PROSES", "Foto Proses"),
    FOTO_HASIL("04_FOTO_HASIL", "Foto Hasil"),
    BUKTI_TRANSAKSI("03_BUKTI_TRANSAKSI", "Bukti Transaksi");

    companion object {
        fun fromOrderDocType(docType: OrderPhotoDocType, caption: String? = null): DrivePhotoCategory {
            if (docType == OrderPhotoDocType.DAMAGE_DETAIL) return FOTO_KERUSAKAN
            val cap = caption?.lowercase().orEmpty()
            if (docType == OrderPhotoDocType.INITIAL_CONDITION &&
                (cap.contains("rusak") || cap.contains("sobek") || cap.contains("lepas") || cap.contains("kerusakan"))
            ) {
                return FOTO_KERUSAKAN
            }
            return when (docType) {
                OrderPhotoDocType.INITIAL_CONDITION -> FOTO_AWAL
                OrderPhotoDocType.DAMAGE_DETAIL -> FOTO_KERUSAKAN
                OrderPhotoDocType.PROCESS -> FOTO_PROSES
                OrderPhotoDocType.FINAL_RESULT -> FOTO_HASIL
            }
        }

        fun fromWorkPhotoType(photoType: PhotoType): DrivePhotoCategory = when (photoType) {
            PhotoType.BEFORE, PhotoType.SHOE_INITIAL -> FOTO_AWAL
            PhotoType.PROCESS -> FOTO_PROSES
            PhotoType.AFTER, PhotoType.QC_EVIDENCE -> FOTO_HASIL
            PhotoType.PAYROLL_RECEIPT -> BUKTI_TRANSAKSI
        }

        fun safeFromFolder(raw: String?): DrivePhotoCategory =
            entries.firstOrNull { it.folderName == raw || it.name == raw } ?: FOTO_AWAL
    }
}

enum class OrderPhotoDocType(val labelId: String) {
    INITIAL_CONDITION("Kondisi Awal"),
    DAMAGE_DETAIL("Foto Kerusakan"),
    PROCESS("Proses"),
    FINAL_RESULT("Hasil Akhir");

    companion object {
        fun safeFrom(raw: String?): OrderPhotoDocType =
            entries.firstOrNull { it.name == raw } ?: INITIAL_CONDITION
    }
}

enum class PhotoUploadStatus(val labelId: String) {
    PENDING("Menunggu Upload"),
    UPLOADING("Sedang Upload"),
    UPLOADED("Upload Berhasil"),
    FAILED("Upload Gagal"),
    WAITING_SYNC("Menunggu Sinkronisasi");

    companion object {
        fun safeFrom(raw: String?): PhotoUploadStatus =
            entries.firstOrNull { it.name == raw } ?: UPLOADED
    }
}

data class OrderPhoto(
    val id: String = "",
    val orderId: String = "",
    val shoeId: String? = null,
    val filePath: String = "",
    val thumbnailBase64: String = "",
    val mimeType: String = "image/jpeg",
    val fileSizeBytes: Long = 0L,
    val docType: String = OrderPhotoDocType.INITIAL_CONDITION.name,
    val isPrimary: Boolean = false,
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

/**
 * Validated in-memory photo attachment waiting to be persisted and uploaded asynchronously.
 */
data class PendingOrderPhoto(
    val localId: String,
    val jpegBytes: ByteArray,
    val thumbnailBase64: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val isPrimary: Boolean = false,
    val caption: String = "Kondisi Awal Sepatu",
    val targetShoeIndex: Int? = null,
    val thumbnailBytes: ByteArray = ByteArray(0),
    val docType: OrderPhotoDocType = OrderPhotoDocType.INITIAL_CONDITION
)

enum class PrinterConnectionType(val labelId: String, val description: String) {
    ANDROID_PRINT(
        "Android Print (Wi-Fi / LAN / USB / PDF)",
        "Menggunakan layanan cetak sistem Android dengan layout thermal 58mm/80mm"
    ),
    BLUETOOTH_ESCPOS(
        "Bluetooth Thermal ESC/POS",
        "Kirim perintah ESC/POS langsung ke printer thermal Bluetooth yang sudah dipasangkan"
    );

    companion object {
        fun safeFrom(raw: String?): PrinterConnectionType =
            entries.firstOrNull { it.name == raw } ?: ANDROID_PRINT
    }
}

enum class ReceiptFontSize(val labelId: String) {
    SMALL("Kecil (Compact)"),
    NORMAL("Normal (Standar)"),
    LARGE("Besar (Tegas)");

    companion object {
        fun safeFrom(raw: String?): ReceiptFontSize =
            entries.firstOrNull { it.name == raw } ?: NORMAL
    }
}

data class PrinterReceiptSettings(
    val id: String = "default_printer_receipt",
    val connectionType: String = PrinterConnectionType.ANDROID_PRINT.name,
    val bluetoothDeviceName: String = "",
    val bluetoothDeviceAddress: String = "",
    val paperWidthMm: Int = 58,
    val fontSize: String = ReceiptFontSize.NORMAL.name,
    val marginMm: Int = 4,
    val lineSpacingPx: Int = 4,
    val copies: Int = 1,
    // Customizable receipt content
    val businessName: String = "RESHOES",
    val tagline: String = "Refresh Your Shoes",
    val addressContact: String = "Workshop ReShoes • WA Admin ReShoes",
    val receiptTitle: String = "KWITANSI / BUKTI ORDER",
    val policyNotes: String = "Kondisi awal sepatu telah didokumentasikan. Kerusakan bawaan material di luar tanggung jawab pengerjaan.",
    val closingMessage: String = "Terima kasih telah mempercayakan perawatan dan perbaikan sepatu Anda kepada ReShoes. Simpan bukti order ini untuk referensi transaksi.",
    val showLogo: Boolean = true,
    val showCustomerPhone: Boolean = true,
    val showCashierName: Boolean = true,
    val showDeadlineEstimate: Boolean = true,
    val updatedById: String = "",
    val updatedAt: Long = System.currentTimeMillis()
) {
    val connectionEnum: PrinterConnectionType get() = PrinterConnectionType.safeFrom(connectionType)
    val fontSizeEnum: ReceiptFontSize get() = ReceiptFontSize.safeFrom(fontSize)
}

enum class WhatsAppTemplateKey(val labelId: String, val category: String) {
    RECEIPT_POS("Kwitansi / Bukti Order POS", "POS"),
    ORDER_RECEIVED("A. Order Telah Diterima", "TAHAP"),
    IDENTIFY("B. Pemeriksaan Selesai (IDENTIFY)", "TAHAP"),
    PREPARE("C. Persiapan Selesai (PREPARE)", "TAHAP"),
    TREAT("C2. Perawatan Material (TREAT)", "TAHAP"),
    BOND("D. Bonding / Perekatan Selesai (BOND)", "TAHAP"),
    PRESS("E. Pressing Selesai (PRESS)", "TAHAP"),
    CURE("F. Curing / Pengeringan Selesai (CURE)", "TAHAP"),
    INSPECT("G. Pemeriksaan Akhir / QC Selesai (INSPECT)", "TAHAP"),
    READY_FOR_PICKUP("H. Order Siap Diambil / Dikirim", "TAHAP");

    companion object {
        fun safeFrom(raw: String?): WhatsAppTemplateKey =
            entries.firstOrNull { it.name == raw } ?: ORDER_RECEIVED

        /**
         * Maps any existing workshop stageCode/stageName cleanly to a standard notification template
         * without breaking existing ServiceCode workflows.
         */
        fun mapFromStage(stageCode: String, stageName: String, isFinalApproved: Boolean = false): WhatsAppTemplateKey {
            if (isFinalApproved) return READY_FOR_PICKUP
            val key = "${stageCode}_${stageName}".uppercase()
            return when {
                key.contains("IDENTIF") || key.contains("INSPEK_AWAL") || key.contains("PERIKSA_AWAL") -> IDENTIFY
                key.contains("PREP") || key.contains("BONGKAR") || key.contains("CLEAN") || key.contains("CUCI") || key.contains("SIAP") || key.contains("STRIP") || key.contains("MASK") -> PREPARE
                key.contains("TREAT") || key.contains("PRIMER") || key.contains("DEOX") || key.contains("WHITEN") || key.contains("CAT") || key.contains("BASE") -> TREAT
                key.contains("BOND") || key.contains("LEM") || key.contains("GLUE") || key.contains("PASANG") || key.contains("SWAP") -> BOND
                key.contains("PRESS") || key.contains("JEPIT") -> PRESS
                key.contains("CURE") || key.contains("KERING") || key.contains("UV") || key.contains("DRY") -> CURE
                key.contains("QC") || key.contains("FINISH") || key.contains("FINAL") || key.contains("INSPECT") -> INSPECT
                else -> PREPARE
            }
        }
    }
}

data class WhatsAppTemplate(
    val templateKey: String = WhatsAppTemplateKey.RECEIPT_POS.name,
    val title: String = "",
    val body: String = "",
    val active: Boolean = true,
    val requireAdminApproval: Boolean = false,
    val updatedById: String = "",
    val updatedAt: Long = System.currentTimeMillis()
) {
    val keyEnum: WhatsAppTemplateKey get() = WhatsAppTemplateKey.safeFrom(templateKey)
}

enum class WhatsAppDeliveryStatus(val labelId: String) {
    NOT_SENT("Belum Dikirim"),
    PENDING_APPROVAL("Menunggu Persetujuan Admin"),
    OPENED_IN_WHATSAPP("Dibuka di WhatsApp"),
    FAILED("Gagal");

    companion object {
        fun safeFrom(raw: String?): WhatsAppDeliveryStatus =
            entries.firstOrNull { it.name == raw } ?: NOT_SENT
    }
}

data class WhatsAppMessageLog(
    val id: String = "",
    val eventKey: String = "",
    val orderId: String = "",
    val orderNumber: String = "",
    val shoeId: String? = null,
    val stageCode: String? = null,
    val templateKey: String = "",
    val recipientPhone: String = "",
    val messageBody: String = "",
    val attachmentPath: String? = null,
    val status: String = WhatsAppDeliveryStatus.OPENED_IN_WHATSAPP.name,
    val isResend: Boolean = false,
    val errorMessage: String? = null,
    val sentById: String = "",
    val sentByName: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    val deliveryStatus: WhatsAppDeliveryStatus get() = WhatsAppDeliveryStatus.safeFrom(status)
}

data class StageProgressHistory(
    val id: String = "",
    val orderId: String = "",
    val orderNumber: String = "",
    val shoeId: String = "",
    val shoeCode: String = "",
    val assignmentId: String = "",
    val stageCode: String = "",
    val stageName: String = "",
    val previousStatus: String = "",
    val newStatus: String = "",
    val actorId: String = "",
    val actorName: String = "",
    val notes: String? = null,
    val whatsappEventKey: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

object DefaultPosTemplates {
    fun defaultWhatsAppTemplates(now: Long = System.currentTimeMillis()): List<WhatsAppTemplate> = listOf(
        WhatsAppTemplate(
            templateKey = WhatsAppTemplateKey.RECEIPT_POS.name,
            title = "Kwitansi / Bukti Order POS",
            body = """
Halo {{nama_pelanggan}},

Terima kasih telah melakukan order di ReShoes.

Berikut bukti order Anda:

No. Order: {{nomor_order}}
Tanggal: {{tanggal_order}}
Total: {{total_transaksi}}
Status Pembayaran: {{status_pembayaran}}

Detail layanan:
{{daftar_layanan}}

Mohon simpan pesan ini untuk referensi order Anda.

Salam,
ReShoes
Refresh Your Shoes.
            """.trimIndent(),
            active = true,
            requireAdminApproval = false,
            updatedById = "system_seed",
            updatedAt = now
        ),
        WhatsAppTemplate(
            templateKey = WhatsAppTemplateKey.ORDER_RECEIVED.name,
            title = "Order Telah Diterima",
            body = """
Halo {{nama_pelanggan}},

Sepatu Anda telah kami terima di ReShoes.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}
Layanan: {{nama_layanan}}

Sepatu akan melalui proses pemeriksaan dan pengerjaan sesuai kondisi serta kebutuhan materialnya.

Terima kasih telah mempercayakan sepatu Anda kepada ReShoes.
            """.trimIndent(),
            active = true,
            requireAdminApproval = false,
            updatedById = "system_seed",
            updatedAt = now
        ),
        WhatsAppTemplate(
            templateKey = WhatsAppTemplateKey.IDENTIFY.name,
            title = "Pemeriksaan Selesai (IDENTIFY)",
            body = """
Halo {{nama_pelanggan}},

Pemeriksaan awal sepatu Anda telah selesai.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}

Tim ReShoes telah melakukan identifikasi kondisi sepatu dan kebutuhan pengerjaan. Jika ditemukan kebutuhan tambahan atau perubahan pekerjaan, admin akan menghubungi Anda untuk konfirmasi terlebih dahulu.

Terima kasih.
            """.trimIndent(),
            active = true,
            requireAdminApproval = false,
            updatedById = "system_seed",
            updatedAt = now
        ),
        WhatsAppTemplate(
            templateKey = WhatsAppTemplateKey.PREPARE.name,
            title = "Persiapan Selesai (PREPARE)",
            body = """
Halo {{nama_pelanggan}},

Tahap persiapan sepatu Anda ({{nama_tahap}}) telah selesai.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}
Layanan: {{nama_layanan}}

Pengerjaan akan dilanjutkan ke tahap berikutnya sesuai prosedur dan kondisi material sepatu.
            """.trimIndent(),
            active = true,
            requireAdminApproval = false,
            updatedById = "system_seed",
            updatedAt = now
        ),
        WhatsAppTemplate(
            templateKey = WhatsAppTemplateKey.TREAT.name,
            title = "Treatment Material Selesai (TREAT)",
            body = """
Halo {{nama_pelanggan}},

Tahap perawatan material sepatu Anda ({{nama_tahap}}) telah selesai dilakukan.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}
Layanan: {{nama_layanan}}

Pengerjaan akan dilanjutkan ke tahap berikutnya sesuai prosedur standar ReShoes.
            """.trimIndent(),
            active = true,
            requireAdminApproval = false,
            updatedById = "system_seed",
            updatedAt = now
        ),
        WhatsAppTemplate(
            templateKey = WhatsAppTemplateKey.BOND.name,
            title = "Bonding Selesai (BOND)",
            body = """
Halo {{nama_pelanggan}},

Tahap bonding atau penyambungan pada sepatu Anda telah selesai dilakukan.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}

Sepatu selanjutnya akan melalui tahapan lanjutan sesuai kebutuhan pengerjaan, termasuk proses penekanan atau curing apabila diperlukan.

Kami akan memberikan informasi kembali setelah terdapat perkembangan berikutnya.
            """.trimIndent(),
            active = true,
            requireAdminApproval = false,
            updatedById = "system_seed",
            updatedAt = now
        ),
        WhatsAppTemplate(
            templateKey = WhatsAppTemplateKey.PRESS.name,
            title = "Pressing Selesai (PRESS)",
            body = """
Halo {{nama_pelanggan}},

Tahap pressing pada sepatu Anda telah selesai.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}

Pengerjaan akan dilanjutkan sesuai prosedur yang diperlukan sebelum pemeriksaan hasil akhir.
            """.trimIndent(),
            active = true,
            requireAdminApproval = false,
            updatedById = "system_seed",
            updatedAt = now
        ),
        WhatsAppTemplate(
            templateKey = WhatsAppTemplateKey.CURE.name,
            title = "Curing Selesai (CURE)",
            body = """
Halo {{nama_pelanggan}},

Tahap curing sepatu Anda telah selesai sesuai proses pengerjaan.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}

Selanjutnya sepatu akan melalui pemeriksaan hasil akhir/QC sebelum dinyatakan siap.
            """.trimIndent(),
            active = true,
            requireAdminApproval = false,
            updatedById = "system_seed",
            updatedAt = now
        ),
        WhatsAppTemplate(
            templateKey = WhatsAppTemplateKey.INSPECT.name,
            title = "Pemeriksaan Akhir Selesai (INSPECT)",
            body = """
Halo {{nama_pelanggan}},

Pemeriksaan akhir sepatu Anda telah selesai dilakukan.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}

Tim ReShoes sedang memastikan hasil pengerjaan sesuai dengan pekerjaan yang telah disepakati.

Informasi pengambilan atau pengiriman akan disampaikan oleh admin setelah status order diperbarui.
            """.trimIndent(),
            active = true,
            requireAdminApproval = false,
            updatedById = "system_seed",
            updatedAt = now
        ),
        WhatsAppTemplate(
            templateKey = WhatsAppTemplateKey.READY_FOR_PICKUP.name,
            title = "Order Siap Diambil / Dikirim",
            body = """
Halo {{nama_pelanggan}},

Sepatu Anda telah selesai dikerjakan dan siap untuk proses pengambilan/pengiriman.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}
Layanan: {{nama_layanan}}

Silakan hubungi admin ReShoes untuk konfirmasi pengambilan atau pengiriman.

Terima kasih telah mempercayakan sepatu Anda kepada ReShoes.
            """.trimIndent(),
            active = true,
            requireAdminApproval = false,
            updatedById = "system_seed",
            updatedAt = now
        )
    )
}
