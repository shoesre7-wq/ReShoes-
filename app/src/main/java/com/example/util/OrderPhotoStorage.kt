package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.example.data.PendingOrderPhoto
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Validated and compressed in-memory technician/QC/payroll photo waiting for async Firebase Storage upload.
 */
data class PreparedWorkPhoto(
    val localId: String,
    val imageBytes: ByteArray,
    val thumbnailBytes: ByteArray,
    val mimeType: String,
    val fileSizeBytes: Long,
    val caption: String? = null
)

/**
 * Secure image validation, compression, transaction quota enforcement, and private staging storage
 * for ReShoes photos (Order photos & Work/QC/Payroll photos).
 *
 * Standards enforced:
 * - Max 2 MB per photo AFTER compression.
 * - Max 1280 px on longest side (preserving shoe texture/visual detail).
 * - JPEG, WebP, or PNG formats validated via binary magic bytes.
 * - Max 10 photos per transaction & max 15 MB total upload per transaction.
 * - Deterministic Firebase Storage paths so retries never create duplicate objects.
 */
object OrderPhotoStorage {

    const val MAX_COMPRESSED_PHOTO_BYTES: Long = 2L * 1024L * 1024L // 2 MB post-compression hard cap
    const val DEFAULT_MAX_PHOTO_BYTES: Long = MAX_COMPRESSED_PHOTO_BYTES
    const val MAX_RAW_INPUT_BYTES: Long = 15L * 1024L * 1024L // Accept up to 15 MB raw camera file before compressing
    const val MAX_LONGEST_SIDE_PX: Int = 1280
    const val THUMBNAIL_MAX_PX: Int = 320
    const val MAX_PHOTOS_PER_TRANSACTION: Int = 10
    const val MAX_TOTAL_UPLOAD_BYTES_PER_TRANSACTION: Long = 15L * 1024L * 1024L // 15 MB per transaction

    val SUPPORTED_MIME_TYPES: Set<String> = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")

    sealed class ValidationResult {
        data class Valid(val photo: PendingOrderPhoto) : ValidationResult()
        data class Invalid(val message: String) : ValidationResult()
    }

    sealed class WorkPhotoValidationResult {
        data class Valid(val photo: PreparedWorkPhoto) : WorkPhotoValidationResult()
        data class Invalid(val message: String) : WorkPhotoValidationResult()
    }

    /**
     * Pure JVM-testable binary format detector (inspects file signature magic bytes).
     */
    fun detectImageMimeFromBytes(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        // JPEG: FF D8 FF
        if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) {
            return "image/jpeg"
        }
        // PNG: 89 50 4E 47
        if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        ) {
            return "image/png"
        }
        // WebP: "RIFF" .... "WEBP"
        if (bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        ) {
            return "image/webp"
        }
        return null
    }

    fun extensionForMime(mimeType: String): String = when (mimeType.lowercase()) {
        "image/webp" -> "webp"
        "image/png" -> "png"
        else -> "jpg"
    }

    fun orderPhotoStoragePath(
        workshopId: String,
        orderId: String,
        photoId: String,
        mimeType: String = "image/jpeg"
    ): String {
        val safeOrder = sanitizeSegment(orderId)
        val safePhoto = sanitizeSegment(photoId)
        return "workshops/$workshopId/orders/$safeOrder/$safePhoto.${extensionForMime(mimeType)}"
    }

    fun orderPhotoThumbnailPath(
        workshopId: String,
        orderId: String,
        photoId: String
    ): String {
        val safeOrder = sanitizeSegment(orderId)
        val safePhoto = sanitizeSegment(photoId)
        return "workshops/$workshopId/orders/$safeOrder/thumbs/${safePhoto}_thumb.jpg"
    }

    fun workPhotoStoragePath(
        workshopId: String,
        assignmentId: String,
        photoId: String,
        mimeType: String = "image/jpeg"
    ): String {
        val safeAssignment = sanitizeSegment(assignmentId)
        val safePhoto = sanitizeSegment(photoId)
        return "workshops/$workshopId/work_photos/$safeAssignment/$safePhoto.${extensionForMime(mimeType)}"
    }

    fun workPhotoThumbnailPath(
        workshopId: String,
        assignmentId: String,
        photoId: String
    ): String {
        val safeAssignment = sanitizeSegment(assignmentId)
        val safePhoto = sanitizeSegment(photoId)
        return "workshops/$workshopId/work_photos/$safeAssignment/thumbs/${safePhoto}_thumb.jpg"
    }

    private fun sanitizeSegment(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_-]"), "").take(48).ifBlank { "item" }

    /**
     * Pure JVM-testable validator for per-photo 2 MB limit, max 10 photos/transaction, and max 15 MB/transaction.
     */
    fun validateTransactionPhotoLimits(
        existingCount: Int,
        existingTotalBytes: Long,
        newPhotoSizes: List<Long>
    ): String? {
        if (newPhotoSizes.isEmpty()) return null
        val totalCount = existingCount + newPhotoSizes.size
        if (totalCount > MAX_PHOTOS_PER_TRANSACTION) {
            return "Maksimal $MAX_PHOTOS_PER_TRANSACTION foto per transaksi (saat ini akan menjadi $totalCount foto)."
        }
        val oversized = newPhotoSizes.firstOrNull { it > MAX_COMPRESSED_PHOTO_BYTES }
        if (oversized != null) {
            val mb = String.format("%.2f", oversized.toDouble() / (1024.0 * 1024.0))
            return "Ukuran foto ($mb MB) melebihi batas maksimal 2 MB setelah kompresi."
        }
        val totalBytes = existingTotalBytes.coerceAtLeast(0L) + newPhotoSizes.sumOf { it.coerceAtLeast(0L) }
        if (totalBytes > MAX_TOTAL_UPLOAD_BYTES_PER_TRANSACTION) {
            val mb = String.format("%.2f", totalBytes.toDouble() / (1024.0 * 1024.0))
            return "Total ukuran foto transaksi ($mb MB) melebihi batas maksimal 15 MB per transaksi."
        }
        return null
    }

    fun validateRawPhotoBytes(
        bytes: ByteArray,
        declaredMime: String?,
        maxBytes: Long = DEFAULT_MAX_PHOTO_BYTES
    ): String? {
        if (bytes.isEmpty()) return "File foto kosong atau gagal dibaca."
        if (bytes.size.toLong() > maxBytes) {
            val mb = (maxBytes / (1024L * 1024L)).coerceAtLeast(1L)
            return "Ukuran file foto melebihi batas maksimal $mb MB."
        }
        val detectedMime = detectImageMimeFromBytes(bytes)
            ?: return "Format file tidak didukung. Gunakan foto JPG, JPEG, WebP, atau PNG."
        if (!declaredMime.isNullOrBlank()) {
            val normalized = declaredMime.lowercase()
            if (normalized !in SUPPORTED_MIME_TYPES && !normalized.startsWith("image/")) {
                return "Tipe file ($declaredMime) tidak didukung. Gunakan JPG, WebP, atau PNG."
            }
        }
        return null
    }

    fun validateAndPrepareFromUri(
        context: Context,
        uri: Uri,
        isPrimary: Boolean = false,
        caption: String = "Kondisi Awal Sepatu",
        maxBytes: Long = MAX_RAW_INPUT_BYTES
    ): ValidationResult {
        return try {
            val processed = readAndCompressUri(context, uri, maxBytes)
                ?: return ValidationResult.Invalid("Gagal membaca atau memproses file gambar.")
            if (processed.error != null) return ValidationResult.Invalid(processed.error)

            ValidationResult.Valid(
                PendingOrderPhoto(
                    localId = "tmp_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                    jpegBytes = processed.fullBytes,
                    thumbnailBase64 = "", // No longer stored in Firestore; use thumbnailBytes / Firebase Storage
                    mimeType = processed.mimeType,
                    fileSizeBytes = processed.fullBytes.size.toLong(),
                    isPrimary = isPrimary,
                    caption = caption,
                    thumbnailBytes = processed.thumbBytes
                )
            )
        } catch (e: Exception) {
            ValidationResult.Invalid("Gagal memproses foto: ${e.localizedMessage ?: "Kesalahan tidak diketahui"}")
        }
    }

    fun validateAndPrepareWorkPhotoFromUri(
        context: Context,
        uri: Uri,
        caption: String? = null,
        maxBytes: Long = MAX_RAW_INPUT_BYTES
    ): WorkPhotoValidationResult {
        return try {
            val processed = readAndCompressUri(context, uri, maxBytes)
                ?: return WorkPhotoValidationResult.Invalid("Gagal membaca atau memproses file gambar.")
            if (processed.error != null) return WorkPhotoValidationResult.Invalid(processed.error)

            WorkPhotoValidationResult.Valid(
                PreparedWorkPhoto(
                    localId = "wp_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                    imageBytes = processed.fullBytes,
                    thumbnailBytes = processed.thumbBytes,
                    mimeType = processed.mimeType,
                    fileSizeBytes = processed.fullBytes.size.toLong(),
                    caption = caption
                )
            )
        } catch (e: Exception) {
            WorkPhotoValidationResult.Invalid("Gagal memproses foto: ${e.localizedMessage ?: "Kesalahan tidak diketahui"}")
        }
    }

    private data class CompressedImageOutput(
        val fullBytes: ByteArray = ByteArray(0),
        val thumbBytes: ByteArray = ByteArray(0),
        val mimeType: String = "image/jpeg",
        val error: String? = null
    )

    private fun readAndCompressUri(
        context: Context,
        uri: Uri,
        maxRawBytes: Long
    ): CompressedImageOutput? {
        val declaredMime = context.contentResolver.getType(uri)
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { stream ->
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(16_384)
            var total = 0L
            while (true) {
                val read = stream.read(chunk)
                if (read == -1) break
                total += read
                if (total > maxRawBytes) {
                    val mb = (maxRawBytes / (1024L * 1024L)).coerceAtLeast(1L)
                    return CompressedImageOutput(error = "Ukuran file foto melebihi batas maksimal $mb MB.")
                }
                buffer.write(chunk, 0, read)
            }
            buffer.toByteArray()
        } ?: return CompressedImageOutput(error = "Tidak dapat membaca file foto dari perangkat.")

        val err = validateRawPhotoBytes(rawBytes, declaredMime, maxRawBytes)
        if (err != null) return CompressedImageOutput(error = err)
        val detectedMime = detectImageMimeFromBytes(rawBytes) ?: "image/jpeg"

        val decoded = decodeSampledBitmap(rawBytes, MAX_LONGEST_SIDE_PX)
            ?: return CompressedImageOutput(error = "File gambar rusak atau tidak dapat diproses.")
        val oriented = applyExifOrientation(decoded, rawBytes)
        if (oriented !== decoded) decoded.recycle()

        try {
            val (fullBytes, finalMime) = compressToTargetMaxBytes(
                source = oriented,
                preferredMime = detectedMime,
                maxDim = MAX_LONGEST_SIDE_PX,
                maxBytes = MAX_COMPRESSED_PHOTO_BYTES
            )
            if (fullBytes.size.toLong() > MAX_COMPRESSED_PHOTO_BYTES) {
                return CompressedImageOutput(
                    error = "Foto tetap melebihi 2 MB setelah kompresi otomatis. Pilih foto dengan resolusi lebih kecil."
                )
            }
            val thumbBytes = compressBitmapSinglePass(
                source = oriented,
                maxDim = THUMBNAIL_MAX_PX,
                format = Bitmap.CompressFormat.JPEG,
                quality = 74
            )
            return CompressedImageOutput(
                fullBytes = fullBytes,
                thumbBytes = thumbBytes,
                mimeType = finalMime
            )
        } finally {
            oriented.recycle()
        }
    }

    private fun decodeSampledBitmap(rawBytes: ByteArray, targetLongestSide: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
        val rawLongest = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        var sampleSize = 1
        while (rawLongest > 0 && rawLongest / (sampleSize * 2) >= targetLongestSide) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
    }

    private fun applyExifOrientation(bitmap: Bitmap, rawBytes: ByteArray): Bitmap {
        return try {
            val exif = ExifInterface(ByteArrayInputStream(rawBytes))
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                else -> return bitmap
            }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (_: Exception) {
            bitmap
        }
    }

    /**
     * Auto-compresses to <= 2 MB while preserving crisp shoe details:
     * - Preserves PNG if already <= 2 MB (useful for transparent graphics/receipts); otherwise falls back to JPEG.
     * - Preserves WebP when input is WebP, otherwise uses high-detail JPEG (starting at Q=86).
     */
    @Suppress("DEPRECATION")
    private fun compressToTargetMaxBytes(
        source: Bitmap,
        preferredMime: String,
        maxDim: Int,
        maxBytes: Long
    ): Pair<ByteArray, String> {
        if (preferredMime == "image/png") {
            val pngBytes = compressBitmapSinglePass(source, maxDim, Bitmap.CompressFormat.PNG, 100)
            if (pngBytes.size.toLong() <= maxBytes) {
                return pngBytes to "image/png"
            }
        }
        val useWebp = preferredMime == "image/webp"
        val format = if (useWebp) Bitmap.CompressFormat.WEBP else Bitmap.CompressFormat.JPEG
        val finalMime = if (useWebp) "image/webp" else "image/jpeg"

        val qualities = listOf(86, 80, 74, 68, 60, 52)
        var bestBytes = ByteArray(0)
        for (q in qualities) {
            bestBytes = compressBitmapSinglePass(source, maxDim, format, q)
            if (bestBytes.size.toLong() <= maxBytes) {
                return bestBytes to finalMime
            }
        }
        // Fallback gentle resize if photo is unusually dense
        for (dim in listOf(1024, 860)) {
            bestBytes = compressBitmapSinglePass(source, dim, format, 72)
            if (bestBytes.size.toLong() <= maxBytes) {
                return bestBytes to finalMime
            }
        }
        return bestBytes to finalMime
    }

    /**
     * Writes validated order photo bytes into private internal staging storage with a safe deterministic filename.
     */
    fun persistToPrivateStorage(
        context: Context,
        orderId: String,
        photoId: String,
        jpegBytes: ByteArray,
        mimeType: String = "image/jpeg"
    ): String {
        val dir = File(context.filesDir, "order_photos").apply {
            if (!exists() && !mkdirs()) {
                throw IllegalStateException("Gagal membuat direktori penyimpanan foto privat.")
            }
        }
        val safeOrderPrefix = sanitizeSegment(orderId).take(24)
        val safePhotoPrefix = sanitizeSegment(photoId).take(24)
        val ext = extensionForMime(mimeType)
        val file = File(dir, "${safeOrderPrefix}_${safePhotoPrefix}.$ext")
        FileOutputStream(file).use { out ->
            out.write(jpegBytes)
            out.flush()
        }
        if (!file.exists() || file.length() <= 0L) {
            throw IllegalStateException("File foto gagal tersimpan ke penyimpanan perangkat.")
        }
        return file.absolutePath
    }

    fun persistWorkPhotoToPrivateStorage(
        context: Context,
        assignmentId: String,
        photoId: String,
        imageBytes: ByteArray,
        mimeType: String = "image/jpeg"
    ): String {
        val dir = File(context.filesDir, "work_photos").apply {
            if (!exists() && !mkdirs()) {
                throw IllegalStateException("Gagal membuat direktori foto pekerjaan privat.")
            }
        }
        val safeAssignPrefix = sanitizeSegment(assignmentId).take(24)
        val safePhotoPrefix = sanitizeSegment(photoId).take(24)
        val ext = extensionForMime(mimeType)
        val file = File(dir, "${safeAssignPrefix}_${safePhotoPrefix}.$ext")
        FileOutputStream(file).use { out ->
            out.write(imageBytes)
            out.flush()
        }
        return file.absolutePath
    }

    fun persistThumbnailToPrivateStorage(
        context: Context,
        photoId: String,
        thumbBytes: ByteArray
    ): String? {
        if (thumbBytes.isEmpty()) return null
        val dir = File(context.filesDir, "photo_thumbs").apply {
            if (!exists()) mkdirs()
        }
        val safePhotoPrefix = sanitizeSegment(photoId).take(32)
        val file = File(dir, "${safePhotoPrefix}_thumb.jpg")
        FileOutputStream(file).use { out ->
            out.write(thumbBytes)
            out.flush()
        }
        return file.absolutePath
    }

    fun generateThumbnailBytesFromLocalFile(filePath: String): ByteArray? {
        return try {
            val f = File(filePath)
            if (!f.exists() || f.length() <= 0L) return null
            val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: return null
            try {
                compressBitmapSinglePass(bmp, THUMBNAIL_MAX_PX, Bitmap.CompressFormat.JPEG, 74)
            } finally {
                bmp.recycle()
            }
        } catch (_: Exception) {
            null
        }
    }

    fun decodeFullPhotoBitmap(filePath: String, fallbackThumbnailBase64: String): Bitmap? {
        return try {
            val f = File(filePath)
            if (f.exists() && f.length() > 0L) {
                BitmapFactory.decodeFile(f.absolutePath)
            } else if (fallbackThumbnailBase64.isNotBlank()) {
                Formatters.decodeBase64ToBitmap(fallbackThumbnailBase64)
            } else {
                null
            }
        } catch (_: Exception) {
            if (fallbackThumbnailBase64.isNotBlank()) Formatters.decodeBase64ToBitmap(fallbackThumbnailBase64) else null
        }
    }

    private fun compressBitmapSinglePass(
        source: Bitmap,
        maxDim: Int,
        format: Bitmap.CompressFormat,
        quality: Int
    ): ByteArray {
        val largest = maxOf(source.width, source.height).coerceAtLeast(1)
        val ratio = minOf(1f, maxDim.toFloat() / largest.toFloat())
        val target = if (ratio < 1f) {
            Bitmap.createScaledBitmap(
                source,
                (source.width * ratio).toInt().coerceAtLeast(1),
                (source.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else {
            source
        }
        val out = ByteArrayOutputStream()
        target.compress(format, quality, out)
        if (target !== source) target.recycle()
        return out.toByteArray()
    }
}
