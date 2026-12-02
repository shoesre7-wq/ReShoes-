package com.example.data.supabase

import com.example.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.tasks.await
import io.github.jan.supabase.SupabaseClient as JanSupabaseClient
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
 * - Uses Firebase ID tokens for Supabase third-party auth; Supabase Auth sessions are not used.
 * - Installs [Postgrest] and [Realtime] for database access and synchronization.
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
     * Instance singleton [JanSupabaseClient] dengan modul [Postgrest] dan [Realtime].
     *
     * Melempar [IllegalStateException] yang informatif apabila dipanggil sebelum
     * `SUPABASE_URL` dan `SUPABASE_ANON_KEY` diisi secara valid di Secrets.
     * Untuk akses aman tanpa exception (mis. saat startup), gunakan [getOrNull].
     */
    val client: JanSupabaseClient
        get() = getOrNull() ?: error(
            "SupabaseClient belum siap: ${config.validation.reason}"
        )

    /** Modul PostgREST untuk operasi CRUD database PostgreSQL. */
    val postgrest: Postgrest
        get() = client.postgrest

    /** Modul Realtime untuk sinkronisasi perubahan tabel secara langsung antarperangkat. */
    val realtime: Realtime
        get() = client.realtime

    /** Akses aman modul [Postgrest] tanpa exception jika Secrets belum dikonfigurasi. */
    val postgrestOrNull: Postgrest?
        get() = getOrNull()?.postgrest

    /** Akses aman modul [Realtime] tanpa exception jika Secrets belum dikonfigurasi. */
    val realtimeOrNull: Realtime?
        get() = getOrNull()?.realtime

    /**
     * Returns the current Firebase ID token used by Supabase's Firebase third-party auth.
     * This never falls back to a Supabase user token or the anon key as a user identity.
     */
    suspend fun currentFirebaseIdToken(): String? {
        val user = FirebaseAuth.getInstance().currentUser ?: return null
        return user.getIdToken(false).await().token
    }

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
                accessToken = { currentFirebaseIdToken() }
                install(Postgrest)
                install(Realtime)
            }
        } catch (_: IllegalStateException) {
            // Fallback aman jika default Android SettingsInitializer belum aktif (mis. JVM unit test)
            createSupabaseClient(
                supabaseUrl = url,
                supabaseKey = key
            ) {
                accessToken = { currentFirebaseIdToken() }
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
