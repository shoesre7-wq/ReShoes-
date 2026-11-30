package com.example.data.supabase

import com.example.BuildConfig
import io.github.jan.supabase.SupabaseClient as JanSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.realtime

/**
 * Singleton inisialisasi resmi Supabase Kotlin SDK (`supabase-kt`) untuk aplikasi ReShoes.
 *
 * - Membaca `BuildConfig.SUPABASE_URL` dan `BuildConfig.SUPABASE_ANON_KEY` secara aman
 *   (terinjeksi melalui AI Studio Secrets / Secrets Gradle Plugin, tanpa hardcoded key).
 * - Memvalidasi URL (HTTPS, anti-SSRF) dan menolak kunci `service_role` / `sb_secret_`.
 * - Menginstal modul [Postgrest], [Auth], dan [Realtime] agar siap dipakai di seluruh lapisan aplikasi.
 */
object SupabaseClient {

    @Volatile
    private var cachedClient: JanSupabaseClient? = null

    @Volatile
    private var cachedEndpointKey: Pair<String, String>? = null

    /**
     * Konfigurasi Supabase aktif yang dibaca dari [BuildConfig].
     */
    val config: SupabaseConfig
        get() = SupabaseConfig(
            baseUrl = BuildConfig.SUPABASE_URL,
            anonKey = BuildConfig.SUPABASE_ANON_KEY
        )

    /**
     * `true` jika `SUPABASE_URL` dan `SUPABASE_ANON_KEY` valid dan aman digunakan.
     */
    val isConfigured: Boolean
        get() = config.isConfigured

    /**
     * Instance singleton [JanSupabaseClient] dengan modul [Auth], [Postgrest], dan [Realtime].
     *
     * Melempar [IllegalStateException] yang informatif apabila dipanggil sebelum
     * `SUPABASE_URL` dan `SUPABASE_ANON_KEY` diisi secara valid di Secrets.
     * Untuk akses aman tanpa exception (mis. saat startup), gunakan [getOrNull].
     */
    val client: JanSupabaseClient
        get() = getOrNull() ?: error(
            "SupabaseClient belum siap: ${config.validation.reason}"
        )

    /** Modul Auth untuk autentikasi dan manajemen sesi Supabase. */
    val auth: Auth
        get() = client.auth

    /** Modul PostgREST untuk operasi CRUD database PostgreSQL. */
    val postgrest: Postgrest
        get() = client.postgrest

    /** Modul Realtime untuk sinkronisasi perubahan tabel secara langsung antarperangkat. */
    val realtime: Realtime
        get() = client.realtime

    /** Akses aman modul [Auth] tanpa exception jika Secrets belum dikonfigurasi. */
    val authOrNull: Auth?
        get() = getOrNull()?.auth

    /** Akses aman modul [Postgrest] tanpa exception jika Secrets belum dikonfigurasi. */
    val postgrestOrNull: Postgrest?
        get() = getOrNull()?.postgrest

    /** Akses aman modul [Realtime] tanpa exception jika Secrets belum dikonfigurasi. */
    val realtimeOrNull: Realtime?
        get() = getOrNull()?.realtime

    /**
     * Mengembalikan instance singleton [JanSupabaseClient] apabila [customConfig] valid,
     * atau `null` secara aman ketika konfigurasi belum lengkap agar aplikasi tidak crash.
     */
    fun getOrNull(customConfig: SupabaseConfig = config): JanSupabaseClient? {
        if (!customConfig.isConfigured) return null
        val endpointKey = customConfig.normalizedBaseUrl to customConfig.anonKey.trim()
        cachedClient?.let { existing ->
            if (cachedEndpointKey == endpointKey) return existing
        }
        return synchronized(this) {
            cachedClient?.let { existing ->
                if (cachedEndpointKey == endpointKey) return@synchronized existing
            }
            buildSdkClient(customConfig).also { created ->
                cachedClient = created
                cachedEndpointKey = endpointKey
            }
        }
    }

    private fun buildSdkClient(customConfig: SupabaseConfig): JanSupabaseClient {
        val url = customConfig.normalizedBaseUrl
        val key = customConfig.anonKey.trim()
        return try {
            createSupabaseClient(
                supabaseUrl = url,
                supabaseKey = key
            ) {
                install(Auth)
                install(Postgrest)
                install(Realtime)
            }
        } catch (_: IllegalStateException) {
            // Fallback aman jika default Android SettingsInitializer belum aktif (mis. JVM unit test)
            createSupabaseClient(
                supabaseUrl = url,
                supabaseKey = key
            ) {
                install(Auth) {
                    sessionManager = MemorySessionManager()
                    codeVerifierCache = MemoryCodeVerifierCache()
                }
                install(Postgrest)
                install(Realtime)
            }
        }
    }

    /**
     * Mereset instance yang di-cache (misalnya untuk pengujian atau re-inisialisasi koneksi).
     */
    fun reset() {
        synchronized(this) {
            cachedClient = null
            cachedEndpointKey = null
        }
    }
}
