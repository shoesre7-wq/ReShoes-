package com.example.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import android.util.LruCache
import com.example.data.DrivePhotoCategory
import com.example.data.DriveRootSection
import com.example.util.OrderPhotoStorage
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

private const val DRIVE_TAG = "ReShoesDriveBackend"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

/**
 * Validated request payload sent over HTTPS POST to Owner's Google Apps Script Web App.
 * Never carries Owner credentials — authenticates caller via Firebase Auth ID Token.
 */
data class DriveUploadRequest(
    val idToken: String,
    val photoId: String,
    val entityType: String, // "order_photo" or "work_photo"
    val transactionId: String,
    val rootSection: DriveRootSection,
    val category: DrivePhotoCategory,
    val fileName: String,
    val mimeType: String,
    val fullBytes: ByteArray,
    val thumbBytes: ByteArray?,
    val caption: String? = null
)

sealed class DriveUploadOutcome {
    data class Success(
        val driveFileId: String,
        val driveThumbFileId: String,
        val driveFolderId: String,
        val driveRootFolderId: String?,
        val driveFileName: String,
        val driveCategory: String,
        val storagePath: String,
        val deduplicated: Boolean
    ) : DriveUploadOutcome()

    data class Failure(
        val code: String,
        val message: String,
        val retryable: Boolean,
        val sessionExpired: Boolean = false
    ) : DriveUploadOutcome()
}

data class DrivePingResult(
    val ok: Boolean,
    val role: String? = null,
    val rootFolderId: String? = null,
    val message: String = ""
)

/**
 * Transport abstraction enabling clean JVM/Robolectric unit testing of retry, backoff,
 * concurrency, deduplication, and RBAC failure modes without hitting external Google servers.
 */
interface DriveImageTransport {
    suspend fun uploadPhoto(webAppUrl: String, request: DriveUploadRequest): DriveUploadOutcome
    suspend fun fetchPrivateImageBytes(webAppUrl: String, idToken: String, fileId: String): ByteArray?
    suspend fun ping(webAppUrl: String, idToken: String): DrivePingResult
}

/**
 * Validates and constructs Owner Google Drive logical paths & enforces Apps Script endpoint allowlist.
 */
object GoogleDrivePathPolicy {
    const val ROOT_FOLDER = "RESHOES_DATABASE_OWNER"
    private val APPS_SCRIPT_URL_REGEX =
        Regex("^https://script\\.google\\.com/macros/s/[a-zA-Z0-9_\\-]+/exec$")

    /**
     * Strict allowlist preventing arbitrary host redirection / SSRF.
     */
    fun isValidAppsScriptWebAppUrl(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        return trimmed.isNotBlank() && trimmed.length <= 400 && APPS_SCRIPT_URL_REGEX.matches(trimmed)
    }

    fun buildLogicalDrivePath(
        rootSection: DriveRootSection,
        transactionId: String,
        category: DrivePhotoCategory,
        fileName: String
    ): String {
        val safeTx = transactionId.replace(Regex("[^a-zA-Z0-9_-]"), "").take(64).ifBlank { "tx" }
        val safeFile = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(120).ifBlank { "photo.jpg" }
        return if (rootSection == DriveRootSection.BUKTI_TRANSAKSI) {
            "$ROOT_FOLDER/${rootSection.folderName}/$safeTx/$safeFile"
        } else {
            "$ROOT_FOLDER/${rootSection.folderName}/$safeTx/${category.folderName}/$safeFile"
        }
    }

    fun deterministicFileName(photoId: String, mimeType: String): String {
        val safeId = photoId.replace(Regex("[^a-zA-Z0-9_-]"), "").take(64).ifBlank { "photo" }
        return "$safeId.${OrderPhotoStorage.extensionForMime(mimeType)}"
    }

    fun driveUriForFileId(fileId: String): String = "gdrive://$fileId"

    fun extractDriveFileId(uriOrId: String?): String? {
        if (uriOrId.isNullOrBlank()) return null
        val trimmed = uriOrId.trim()
        return if (trimmed.startsWith("gdrive://")) {
            trimmed.removePrefix("gdrive://").takeIf { it.isNotBlank() }
        } else {
            null
        }
    }
}

/**
 * Production OkHttp client communicating securely with Owner's Google Apps Script Web App.
 * Uses Android Base64.NO_WRAP and follows Apps Script 302 redirect automatically via OkHttp.
 */
class OkHttpDriveImageClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) : DriveImageTransport {

    override suspend fun uploadPhoto(
        webAppUrl: String,
        request: DriveUploadRequest
    ): DriveUploadOutcome = withContext(Dispatchers.IO) {
        if (!GoogleDrivePathPolicy.isValidAppsScriptWebAppUrl(webAppUrl)) {
            return@withContext DriveUploadOutcome.Failure(
                code = "INVALID_ENDPOINT",
                message = "URL Web App Google Drive Owner belum dikonfigurasi atau tidak valid. Atur di menu Pengaturan Owner.",
                retryable = false
            )
        }
        if (request.idToken.isBlank()) {
            return@withContext DriveUploadOutcome.Failure(
                code = "UNAUTHENTICATED",
                message = "Sesi login Google berakhir. Masuk ulang lalu tekan Coba Lagi.",
                retryable = false,
                sessionExpired = true
            )
        }
        if (request.fullBytes.size.toLong() > OrderPhotoStorage.MAX_COMPRESSED_PHOTO_BYTES) {
            return@withContext DriveUploadOutcome.Failure(
                code = "PAYLOAD_TOO_LARGE",
                message = "Ukuran foto melebihi batas 2 MB setelah kompresi.",
                retryable = false
            )
        }

        val payload = JSONObject().apply {
            put("action", "upload")
            put("idToken", request.idToken)
            put("photoId", request.photoId)
            put("entityType", request.entityType)
            put("transactionId", request.transactionId)
            put("rootSection", request.rootSection.folderName)
            put("categoryFolder", request.category.folderName)
            put("fileName", request.fileName)
            put("mimeType", request.mimeType)
            put("fileBase64", Base64.encodeToString(request.fullBytes, Base64.NO_WRAP))
            if (request.thumbBytes != null && request.thumbBytes.isNotEmpty()) {
                put("thumbBase64", Base64.encodeToString(request.thumbBytes, Base64.NO_WRAP))
            }
            if (!request.caption.isNullOrBlank()) {
                put("caption", request.caption.take(200))
            }
        }

        try {
            val httpReq = Request.Builder()
                .url(webAppUrl.trim())
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(httpReq).execute().use { resp ->
                val rawBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val retryable = resp.code in listOf(408, 429, 500, 502, 503, 504)
                    return@withContext DriveUploadOutcome.Failure(
                        code = "HTTP_${resp.code}",
                        message = "Server Google Drive merespons HTTP ${resp.code}. Transaksi tetap aman — tekan Coba Lagi.",
                        retryable = retryable
                    )
                }

                val json = try {
                    JSONObject(rawBody)
                } catch (e: Exception) {
                    Log.e(DRIVE_TAG, "Non-JSON response from Apps Script (possibly HTML login page)", e)
                    return@withContext DriveUploadOutcome.Failure(
                        code = "INVALID_SERVER_RESPONSE",
                        message = "Respon Apps Script tidak valid. Pastikan Web App di-deploy dengan akses 'Anyone' & Execute as 'Me (Owner)'.",
                        retryable = false
                    )
                }

                if (!json.optBoolean("ok", false)) {
                    val errCode = json.optString("code", "DRIVE_ERROR")
                    val errMsg = json.optString("error", "Upload ke Google Drive gagal.")
                    val isAuthExpired = errCode == "UNAUTHENTICATED"
                    val isRetryable = errCode in setOf("INTERNAL_ERROR", "RATE_LIMITED", "LOCK_TIMEOUT", "LOCK_BUSY")
                    return@withContext DriveUploadOutcome.Failure(
                        code = errCode,
                        message = errMsg,
                        retryable = isRetryable,
                        sessionExpired = isAuthExpired
                    )
                }

                val fileId = json.optString("driveFileId", "").trim()
                if (fileId.length < 5) {
                    return@withContext DriveUploadOutcome.Failure(
                        code = "MISSING_FILE_ID",
                        message = "Server Drive tidak mengembalikan File ID yang valid.",
                        retryable = true
                    )
                }

                val thumbId = json.optString("driveThumbFileId", fileId).trim().ifBlank { fileId }
                val folderId = json.optString("driveFolderId", "").trim()
                val rootFolderId = json.optString("driveRootFolderId", "").trim().ifBlank { null }
                val fileName = json.optString("driveFileName", request.fileName).trim()
                val driveCat = json.optString("driveCategory", request.category.folderName).trim()
                val logicalPath = json.optString(
                    "storagePath",
                    GoogleDrivePathPolicy.buildLogicalDrivePath(
                        request.rootSection,
                        request.transactionId,
                        request.category,
                        fileName
                    )
                )

                DriveUploadOutcome.Success(
                    driveFileId = fileId,
                    driveThumbFileId = thumbId,
                    driveFolderId = folderId,
                    driveRootFolderId = rootFolderId,
                    driveFileName = fileName,
                    driveCategory = driveCat,
                    storagePath = logicalPath,
                    deduplicated = json.optBoolean("deduplicated", false)
                )
            }
        } catch (e: IOException) {
            Log.w(DRIVE_TAG, "Transient network error uploading to Google Drive", e)
            DriveUploadOutcome.Failure(
                code = "NETWORK_ERROR",
                message = "Gangguan jaringan saat mengunggah ke Google Drive. Akan dicoba kembali.",
                retryable = true
            )
        } catch (e: Exception) {
            Log.e(DRIVE_TAG, "Unexpected error uploading to Google Drive", e)
            DriveUploadOutcome.Failure(
                code = "UNEXPECTED_ERROR",
                message = e.localizedMessage?.take(200) ?: "Terjadi kesalahan saat upload ke Google Drive.",
                retryable = false
            )
        }
    }

    override suspend fun fetchPrivateImageBytes(
        webAppUrl: String,
        idToken: String,
        fileId: String
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (!GoogleDrivePathPolicy.isValidAppsScriptWebAppUrl(webAppUrl) || idToken.isBlank() || fileId.isBlank()) {
            return@withContext null
        }
        val payload = JSONObject().apply {
            put("action", "fetch")
            put("idToken", idToken)
            put("fileId", fileId)
        }
        try {
            val req = Request.Builder()
                .url(webAppUrl.trim())
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val raw = resp.body?.string().orEmpty()
                val json = JSONObject(raw)
                if (!json.optBoolean("ok", false)) return@withContext null
                val b64 = json.optString("fileBase64", "")
                if (b64.isBlank()) return@withContext null
                Base64.decode(b64, Base64.DEFAULT)
            }
        } catch (e: Exception) {
            Log.w(DRIVE_TAG, "Failed fetching private Drive image $fileId", e)
            null
        }
    }

    override suspend fun ping(webAppUrl: String, idToken: String): DrivePingResult = withContext(Dispatchers.IO) {
        if (!GoogleDrivePathPolicy.isValidAppsScriptWebAppUrl(webAppUrl)) {
            return@withContext DrivePingResult(
                ok = false,
                message = "URL Web App harus berformat https://script.google.com/macros/s/.../exec"
            )
        }
        if (idToken.isBlank()) {
            return@withContext DrivePingResult(ok = false, message = "Sesi Google tidak aktif.")
        }
        val payload = JSONObject().apply {
            put("action", "ping")
            put("idToken", idToken)
        }
        try {
            val req = Request.Builder()
                .url(webAppUrl.trim())
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext DrivePingResult(
                        ok = false,
                        message = "HTTP ${resp.code}: Gagal menghubungi Apps Script."
                    )
                }
                val json = try {
                    JSONObject(raw)
                } catch (_: Exception) {
                    return@withContext DrivePingResult(
                        ok = false,
                        message = "Respon bukan JSON. Pastikan akses Web App disetel ke 'Anyone' & Execute as 'Me (Owner)'."
                    )
                }
                if (!json.optBoolean("ok", false)) {
                    return@withContext DrivePingResult(
                        ok = false,
                        message = json.optString("error", "Verifikasi koneksi Drive gagal.")
                    )
                }
                DrivePingResult(
                    ok = true,
                    role = json.optString("role"),
                    rootFolderId = json.optString("rootFolderId").ifBlank { null },
                    message = "Terhubung ke RESHOES_DATABASE_OWNER (Role: ${json.optString("role")})"
                )
            }
        } catch (e: Exception) {
            DrivePingResult(
                ok = false,
                message = "Koneksi gagal: ${e.localizedMessage ?: "Periksa internet Anda."}"
            )
        }
    }
}

/**
 * Authenticated, private lazy-loader with memory LRU + disk cache for Google Drive photos.
 * Thumbnails and full-resolution images are fetched ONLY on demand via Firebase ID Token.
 */
object GoogleDriveImageLoader {
    private val configuredWebAppUrl = AtomicReference<String?>(null)
    private val transportRef = AtomicReference<DriveImageTransport>(OkHttpDriveImageClient())

    // In-memory LRU cache (~16 MB max) to prevent repeated decoding on scroll
    private val memoryCache = object : LruCache<String, Bitmap>(16 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun configure(webAppUrl: String?, customTransport: DriveImageTransport? = null) {
        configuredWebAppUrl.set(webAppUrl?.trim()?.takeIf { it.isNotBlank() })
        if (customTransport != null) {
            transportRef.set(customTransport)
        }
    }

    fun currentWebAppUrl(): String? = configuredWebAppUrl.get()

    suspend fun loadPrivateDriveBitmap(
        context: Context,
        fileId: String,
        variant: String = "thumb"
    ): Bitmap? = withContext(Dispatchers.IO) {
        val cleanId = fileId.trim()
        if (cleanId.isBlank()) return@withContext null

        val cacheKey = "${variant}_$cleanId"
        memoryCache.get(cacheKey)?.let { return@withContext it }

        val cacheDir = File(context.cacheDir, "drive_img_cache").apply { if (!exists()) mkdirs() }
        val safeCacheName = cacheKey.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(80) + ".img"
        val cacheFile = File(cacheDir, safeCacheName)

        if (cacheFile.exists() && cacheFile.length() > 0L) {
            val decoded = BitmapFactory.decodeFile(cacheFile.absolutePath)
            if (decoded != null) {
                memoryCache.put(cacheKey, decoded)
                return@withContext decoded
            }
        }

        val endpoint = configuredWebAppUrl.get()
        if (!GoogleDrivePathPolicy.isValidAppsScriptWebAppUrl(endpoint)) return@withContext null

        val user = Firebase.auth.currentUser ?: return@withContext null
        val idToken = runCatching { user.getIdToken(false).await().token }.getOrNull()
        if (idToken.isNullOrBlank()) return@withContext null

        var bytes = transportRef.get().fetchPrivateImageBytes(endpoint!!, idToken, cleanId)
        if (bytes == null || bytes.isEmpty()) {
            val refreshedToken = runCatching { user.getIdToken(true).await().token }.getOrNull()
            if (!refreshedToken.isNullOrBlank() && refreshedToken != idToken) {
                bytes = transportRef.get().fetchPrivateImageBytes(endpoint, refreshedToken, cleanId)
            }
        }
        if (bytes == null || bytes.isEmpty()) return@withContext null

        runCatching { cacheFile.writeBytes(bytes) }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
        memoryCache.put(cacheKey, decoded)
        decoded
    }

    fun clearMemoryCache() {
        memoryCache.evictAll()
    }
}
