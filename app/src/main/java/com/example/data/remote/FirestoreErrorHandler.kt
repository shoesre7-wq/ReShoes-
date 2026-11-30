package com.example.data.remote

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.storage.StorageException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

typealias FirestoreOperationType = OperationType

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?,
    auth: FirebaseAuth = FirebaseAuth.getInstance()
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it is StorageException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = auth.currentUser

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

fun isSessionExpiredError(exception: Throwable): Boolean {
    val causes = generateSequence(exception) { it.cause }
    val fsErr = causes.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
    if (fsErr?.code == FirebaseFirestoreException.Code.UNAUTHENTICATED) return true
    val storageErr = causes.filterIsInstance<StorageException>().firstOrNull()
    if (storageErr?.errorCode == StorageException.ERROR_NOT_AUTHENTICATED) return true
    return false
}

fun friendlyFirestoreErrorMessage(
    exception: Throwable,
    fallback: String = "Terjadi kesalahan saat menyinkronkan ke database pusat."
): String {
    val causes = generateSequence(exception) { it.cause }
    val fsErr = causes.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
    return when (fsErr?.code) {
        FirebaseFirestoreException.Code.UNAUTHENTICATED ->
            "Sesi login Anda telah berakhir. Silakan masuk ulang dengan akun Google untuk melanjutkan."
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "Akses ditolak server: akun Anda tidak memiliki izin atau sedang dinonaktifkan."
        FirebaseFirestoreException.Code.UNAVAILABLE ->
            "Koneksi ke database pusat terputus. Perubahan belum dikonfirmasi server dan akan disinkronkan saat online."
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
            "Koneksi ke server terlalu lambat (timeout). Periksa jaringan Anda lalu coba lagi."
        FirebaseFirestoreException.Code.ABORTED,
        FirebaseFirestoreException.Code.FAILED_PRECONDITION ->
            "Konflik data: transaksi/status baru saja diubah pengguna lain. Muat ulang lalu coba lagi."
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
            "Kuota harian database tercapai. Silakan coba kembali besok atau tingkatkan paket Firebase."
        else -> fsErr?.localizedMessage ?: exception.localizedMessage ?: fallback
    }
}

fun friendlyStorageErrorMessage(
    exception: Throwable,
    fallback: String = "Upload foto ke server gagal. Transaksi tetap aman — tekan Coba Lagi."
): String {
    val causes = generateSequence(exception) { it.cause }
    val stErr = causes.filterIsInstance<StorageException>().firstOrNull()
    if (stErr != null) {
        return when (stErr.errorCode) {
            StorageException.ERROR_NOT_AUTHENTICATED ->
                "Sesi login berakhir saat upload foto. Masuk ulang lalu tekan Coba Lagi."
            StorageException.ERROR_NOT_AUTHORIZED ->
                "Izin Firebase Storage ditolak. Pastikan akun aktif & Storage Rules sudah dipublikasikan."
            StorageException.ERROR_OBJECT_NOT_FOUND,
            StorageException.ERROR_BUCKET_NOT_FOUND,
            StorageException.ERROR_PROJECT_NOT_FOUND ->
                "Bucket Firebase Storage belum aktif/tidak ditemukan (-13010). Gunakan Google Drive Owner di Pengaturan atau aktifkan Storage di Firebase Console."
            StorageException.ERROR_QUOTA_EXCEEDED ->
                "Kuota penyimpanan Firebase Storage penuh. Periksa paket Firebase Anda."
            StorageException.ERROR_RETRY_LIMIT_EXCEEDED ->
                "Koneksi terputus saat mengunggah foto. Periksa internet lalu tekan Coba Lagi."
            StorageException.ERROR_CANCELED ->
                "Upload foto dibatalkan. Tekan Coba Lagi untuk melanjutkan."
            else -> "Upload foto gagal (${stErr.errorCode}). Transaksi tetap aman — tekan Coba Lagi."
        }
    }
    if (causes.any { it is FirebaseFirestoreException }) {
        return friendlyFirestoreErrorMessage(exception, fallback)
    }
    return exception.localizedMessage?.takeIf { it.isNotBlank() } ?: fallback
}
