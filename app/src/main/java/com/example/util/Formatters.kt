package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Formatters {
    private val rupiahLocale = Locale("id", "ID")
    private val numberFormat = NumberFormat.getNumberInstance(rupiahLocale)

    fun formatRupiah(amountRp: Long): String {
        val sign = if (amountRp < 0) "-" else ""
        val absVal = kotlin.math.abs(amountRp)
        return "${sign}Rp${numberFormat.format(absVal)}"
    }

    fun formatDate(millis: Long): String {
        if (millis <= 0L) return "-"
        val sdf = SimpleDateFormat("dd MMM yyyy", rupiahLocale)
        return sdf.format(Date(millis))
    }

    fun formatDateTime(millis: Long): String {
        if (millis <= 0L) return "Baru saja"
        val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", rupiahLocale)
        return sdf.format(Date(millis))
    }

    fun formatDateTimeMillis(millis: Long): String {
        if (millis <= 0L) return "-"
        val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", rupiahLocale)
        return sdf.format(Date(millis))
    }

    fun currentPeriodMonth(): String {
        val sdf = SimpleDateFormat("yyyy-MM", Locale.US)
        return sdf.format(Date())
    }

    fun currentBiMonthlyWindow(): Triple<String, String, String> {
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1 // 1..12
        val pairStart = if (month % 2 == 1) month else month - 1
        val pairEnd = pairStart + 1
        val monthNames = arrayOf(
            "Jan", "Feb", "Mar", "Apr", "Mei", "Jun",
            "Jul", "Agu", "Sep", "Okt", "Nov", "Des"
        )
        val label = "${monthNames[pairStart - 1]}–${monthNames[pairEnd - 1]} $year"
        val start = String.format(Locale.US, "%04d-%02d", year, pairStart)
        val end = String.format(Locale.US, "%04d-%02d", year, pairEnd)
        return Triple(label, start, end)
    }

    fun nextArchiveScheduleLabel(): String {
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val pairEnd = if (month % 2 == 1) month + 1 else month
        val monthNames = arrayOf(
            "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
        )
        return "Akhir ${monthNames[pairEnd - 1]} $year"
    }

    fun recentPeriodMonths(count: Int = 6): List<String> {
        val sdf = SimpleDateFormat("yyyy-MM", Locale.US)
        val result = mutableListOf<String>()
        val cal = Calendar.getInstance()
        repeat(count) {
            result.add(sdf.format(cal.time))
            cal.add(Calendar.MONTH, -1)
        }
        return result
    }

    fun toPeriodMonth(millis: Long): String {
        if (millis <= 0L) return currentPeriodMonth()
        val sdf = SimpleDateFormat("yyyy-MM", Locale.US)
        return sdf.format(Date(millis))
    }

    fun formatPeriodMonthLabel(periodMonth: String): String {
        val parts = periodMonth.split("-")
        if (parts.size != 2) return periodMonth
        val year = parts[0].toIntOrNull() ?: return periodMonth
        val month = parts[1].toIntOrNull() ?: return periodMonth
        if (month !in 1..12) return periodMonth
        val monthNames = arrayOf(
            "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
        )
        return "${monthNames[month - 1]} $year"
    }

    fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    fun compressUriToBase64(context: Context, uri: Uri, maxDim: Int = 480, maxChars: Int = 180_000): String? {
        return try {
            val stream = context.contentResolver.openInputStream(uri) ?: return null
            val original = stream.use { BitmapFactory.decodeStream(it) } ?: return null
            val ratio = minOf(
                1f,
                maxDim.toFloat() / maxOf(original.width, original.height).coerceAtLeast(1)
            )
            val targetW = (original.width * ratio).toInt().coerceAtLeast(1)
            val targetH = (original.height * ratio).toInt().coerceAtLeast(1)
            val scaled = if (ratio < 1f) {
                Bitmap.createScaledBitmap(original, targetW, targetH, true)
            } else {
                original
            }
            var quality = 65
            var encoded: String
            do {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                quality -= 10
            } while (encoded.length > maxChars && quality >= 20)
            if (scaled != original) scaled.recycle()
            original.recycle()
            if (encoded.length <= 215_000) encoded else null
        } catch (_: Exception) {
            null
        }
    }

    fun decodeBase64ToBitmap(base64: String): Bitmap? {
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    /** Generates a deterministic 21x21 QR-like visual matrix with finder patterns for Shoe Code labels */
    fun buildQrMatrix(payload: String, size: Int = 21): Array<BooleanArray> {
        val grid = Array(size) { BooleanArray(size) }

        fun drawFinder(rowOffset: Int, colOffset: Int) {
            for (r in 0 until 7) {
                for (c in 0 until 7) {
                    val isBorder = r == 0 || r == 6 || c == 0 || c == 6
                    val isCore = r in 2..4 && c in 2..4
                    grid[rowOffset + r][colOffset + c] = isBorder || isCore
                }
            }
        }

        drawFinder(0, 0)
        drawFinder(0, size - 7)
        drawFinder(size - 7, 0)

        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray())
        var bitIdx = 0
        for (r in 0 until size) {
            for (c in 0 until size) {
                val inTopLeft = r < 8 && c < 8
                val inTopRight = r < 8 && c >= size - 8
                val inBottomLeft = r >= size - 8 && c < 8
                if (inTopLeft || inTopRight || inBottomLeft) continue
                val byteVal = digest[(bitIdx / 8) % digest.size].toInt()
                val bit = (byteVal shr (bitIdx % 8)) and 1
                grid[r][c] = bit == 1
                bitIdx++
            }
        }
        return grid
    }
}
