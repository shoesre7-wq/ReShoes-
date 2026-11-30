package com.example.data.supabase

import com.example.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale

/**
 * Active backend routing mode enabling safe, zero-downtime, rollback-friendly migration
 * from Room + Firestore toward Supabase PostgreSQL.
 */
enum class CloudBackendMode {
    /** Default safe mode when SUPABASE_URL / SUPABASE_ANON_KEY are not yet configured. */
    FIRESTORE_ACTIVE,
    /** Dual-write / mirror validation mode while migrating modules to Supabase. */
    SUPABASE_DUAL_SYNC,
    /** Supabase PostgreSQL as primary source of truth with Room as local cache + offline queue. */
    SUPABASE_PRIMARY
}

data class SupabaseConfigValidation(
    val isValid: Boolean,
    val reason: String
)

/**
 * Safe, centralized configuration holder for Supabase PostgreSQL endpoints.
 * Reads values strictly from [BuildConfig] injected via the Secrets Gradle Plugin (.env / AI Studio Secrets).
 *
 * Security invariants:
 * - Rejects placeholder values (`YOUR_PROJECT_REF`, `YOUR_SUPABASE_ANON_KEY`).
 * - Rejects non-HTTPS schemes and private/loopback SSRF hosts.
 * - Explicitly inspects JWT payload and REJECTS any `service_role` key so privileged keys
 *   can never be shipped or used inside the Android APK.
 */
data class SupabaseConfig(
    val baseUrl: String,
    val anonKey: String
) {
    val validation: SupabaseConfigValidation = validate(baseUrl, anonKey)
    val isConfigured: Boolean get() = validation.isValid

    val normalizedBaseUrl: String
        get() = baseUrl.trim().trimEnd('/')

    val restBaseUrl: String
        get() = "$normalizedBaseUrl/rest/v1"

    val authBaseUrl: String
        get() = "$normalizedBaseUrl/auth/v1"

    val realtimeWebSocketUrl: String
        get() {
            val wsBase = normalizedBaseUrl
                .replaceFirst("https://", "wss://")
                .replaceFirst("http://", "ws://")
            return "$wsBase/realtime/v1/websocket?apikey=$anonKey&vsn=1.0.0"
        }

    companion object {
        private val BLOCKED_HOST_PREFIXES = listOf(
            "localhost",
            "127.",
            "10.",
            "192.168.",
            "169.254.",
            "0.0.0.0",
            "[::1]"
        )

        fun fromBuildConfig(): SupabaseConfig = SupabaseConfig(
            baseUrl = BuildConfig.SUPABASE_URL,
            anonKey = BuildConfig.SUPABASE_ANON_KEY
        )

        fun validate(rawUrl: String?, rawAnonKey: String?): SupabaseConfigValidation {
            val url = rawUrl?.trim().orEmpty()
            val key = rawAnonKey?.trim().orEmpty()

            if (url.isBlank() || url.contains("YOUR_PROJECT_REF", ignoreCase = true)) {
                return SupabaseConfigValidation(
                    isValid = false,
                    reason = "SUPABASE_URL belum dikonfigurasi oleh Owner di AI Studio Secrets."
                )
            }
            if (key.isBlank() || key.contains("YOUR_SUPABASE_ANON_KEY", ignoreCase = true)) {
                return SupabaseConfigValidation(
                    isValid = false,
                    reason = "SUPABASE_ANON_KEY belum dikonfigurasi oleh Owner di AI Studio Secrets."
                )
            }

            val parsed = url.toHttpUrlOrNull()
                ?: return SupabaseConfigValidation(false, "Format SUPABASE_URL tidak valid.")

            if (!parsed.isHttps) {
                return SupabaseConfigValidation(false, "SUPABASE_URL wajib menggunakan HTTPS.")
            }

            val host = parsed.host.lowercase(Locale.US)
            if (BLOCKED_HOST_PREFIXES.any { host == it || host.startsWith(it) } || isPrivate172Range(host)) {
                return SupabaseConfigValidation(false, "Host SUPABASE_URL tidak diizinkan (alamat privat/loopback).")
            }

            if (isServiceRoleJwt(key)) {
                return SupabaseConfigValidation(
                    isValid = false,
                    reason = "DITOLAK KEAMANAN: SUPABASE_SERVICE_ROLE_KEY dilarang keras digunakan di aplikasi Android. Gunakan hanya SUPABASE_ANON_KEY."
                )
            }

            return SupabaseConfigValidation(true, "Konfigurasi Supabase valid.")
        }

        private fun isPrivate172Range(host: String): Boolean {
            if (!host.startsWith("172.")) return false
            val secondOctet = host.removePrefix("172.").substringBefore('.').toIntOrNull() ?: return false
            return secondOctet in 16..31
        }

        /**
         * Rejects privileged Supabase secret keys in both legacy JWT (`"role":"service_role"`)
         * and new opaque (`sb_secret_...`) formats to prevent accidental privilege leakage.
         */
        internal fun isServiceRoleJwt(token: String): Boolean {
            if (token.trim().startsWith("sb_secret_", ignoreCase = true)) return true
            val parts = token.split('.')
            if (parts.size != 3) return false
            return try {
                val decodedBytes = Base64.getUrlDecoder().decode(parts[1])
                val payload = String(decodedBytes, StandardCharsets.UTF_8).lowercase(Locale.US)
                payload.contains("\"service_role\"")
            } catch (_: Exception) {
                false
            }
        }
    }
}
