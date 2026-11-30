package com.example

import com.example.data.PhotoUploadStatus
import com.example.data.remote.FirebaseImageStorageManager
import com.example.util.OrderPhotoStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests covering ReShoes image compression/quota rules, deterministic Firebase Storage paths,
 * and idempotent retry filtering (never re-uploading succeeded photos).
 */
class ImageOptimizationAndSyncTest {

    @Test
    fun `detectImageMimeFromBytes recognizes JPEG PNG and WebP and rejects invalid bytes`() {
        val jpegHeader = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
            0, 0, 0, 0, 0, 0, 0, 0
        )
        val pngHeader = byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47,
            0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0
        )
        val webpHeader = "RIFF1234WEBP".toByteArray(Charsets.US_ASCII)
        val pdfHeader = "%PDF-1.7 test".toByteArray(Charsets.US_ASCII)

        assertEquals("image/jpeg", OrderPhotoStorage.detectImageMimeFromBytes(jpegHeader))
        assertEquals("image/png", OrderPhotoStorage.detectImageMimeFromBytes(pngHeader))
        assertEquals("image/webp", OrderPhotoStorage.detectImageMimeFromBytes(webpHeader))
        assertNull(OrderPhotoStorage.detectImageMimeFromBytes(pdfHeader))
        assertNull(OrderPhotoStorage.detectImageMimeFromBytes(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `validateTransactionPhotoLimits enforces 2MB per photo, 10 photos max, and 15MB total max`() {
        val oneMb = 1L * 1024L * 1024L
        val twoMb = 2L * 1024L * 1024L

        // Valid: 10 photos x 1.5 MB = 15 MB exact
        val tenAt15Mb = List(10) { 1_572_864L } // 1.5 MiB each -> 15 MiB total
        assertNull(
            OrderPhotoStorage.validateTransactionPhotoLimits(
                existingCount = 0,
                existingTotalBytes = 0L,
                newPhotoSizes = tenAt15Mb
            )
        )

        // Invalid: 11th photo exceeds max 10 photos per transaction
        val countErr = OrderPhotoStorage.validateTransactionPhotoLimits(
            existingCount = 9,
            existingTotalBytes = 5L * oneMb,
            newPhotoSizes = listOf(oneMb, oneMb)
        )
        assertNotNull(countErr)
        assertTrue(countErr!!.contains("10 foto"))

        // Invalid: single photo > 2 MB after compression
        val singleOversizeErr = OrderPhotoStorage.validateTransactionPhotoLimits(
            existingCount = 0,
            existingTotalBytes = 0L,
            newPhotoSizes = listOf(twoMb + 1L)
        )
        assertNotNull(singleOversizeErr)
        assertTrue(singleOversizeErr!!.contains("2 MB"))

        // Invalid: 8 photos x 2 MB = 16 MB > 15 MB transaction cap
        val totalOversizeErr = OrderPhotoStorage.validateTransactionPhotoLimits(
            existingCount = 7,
            existingTotalBytes = 14L * oneMb,
            newPhotoSizes = listOf(twoMb)
        )
        assertNotNull(totalOversizeErr)
        assertTrue(totalOversizeErr!!.contains("15 MB"))
    }

    @Test
    fun `deterministic Storage paths prevent duplicate files across retries`() {
        val path1 = OrderPhotoStorage.orderPhotoStoragePath("reshoes_main", "ord_1001", "oph_abc123", "image/jpeg")
        val path2 = OrderPhotoStorage.orderPhotoStoragePath("reshoes_main", "ord_1001", "oph_abc123", "image/jpeg")
        assertEquals(path1, path2)
        assertEquals("workshops/reshoes_main/orders/ord_1001/oph_abc123.jpg", path1)

        val thumbPath = OrderPhotoStorage.orderPhotoThumbnailPath("reshoes_main", "ord_1001", "oph_abc123")
        assertEquals("workshops/reshoes_main/orders/ord_1001/thumbs/oph_abc123_thumb.jpg", thumbPath)

        val workPath = OrderPhotoStorage.workPhotoStoragePath("reshoes_main", "asg_55", "wp_xyz", "image/webp")
        assertEquals("workshops/reshoes_main/work_photos/asg_55/wp_xyz.webp", workPath)

        val workThumb = OrderPhotoStorage.workPhotoThumbnailPath("reshoes_main", "asg_55", "wp_xyz")
        assertEquals("workshops/reshoes_main/work_photos/asg_55/thumbs/wp_xyz_thumb.jpg", workThumb)
    }

    @Test
    fun `filterRetryablePhotoIds retries ONLY failed photos and skips succeeded or in-flight photos`() {
        val candidates = listOf(
            "photo_ok_1" to PhotoUploadStatus.UPLOADED.name,
            "photo_fail_1" to PhotoUploadStatus.FAILED.name,
            "photo_busy_1" to PhotoUploadStatus.UPLOADING.name,
            "photo_fail_inflight" to PhotoUploadStatus.FAILED.name,
            "photo_fail_2" to PhotoUploadStatus.FAILED.name,
            "photo_fail_1" to PhotoUploadStatus.FAILED.name // duplicate entry
        )
        val retryIds = FirebaseImageStorageManager.filterRetryablePhotoIds(
            photoStatusPairs = candidates,
            inFlightIds = setOf("photo_fail_inflight")
        )
        assertEquals(listOf("photo_fail_1", "photo_fail_2"), retryIds)
    }

    @Test
    fun `extensionForMime maps jpeg webp and png cleanly`() {
        assertEquals("jpg", OrderPhotoStorage.extensionForMime("image/jpeg"))
        assertEquals("webp", OrderPhotoStorage.extensionForMime("image/webp"))
        assertEquals("png", OrderPhotoStorage.extensionForMime("image/png"))
    }
}
