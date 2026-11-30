package com.example.data.supabase

import io.github.jan.supabase.SupabaseClient as JanSupabaseClient

/**
 * Backward-compatible facade delegating to [SupabaseClient] singleton so all callers share
 * one initialized `supabase-kt` client (Postgrest, Auth, Realtime) and connection pool.
 */
object SupabaseSdkClientProvider {

    fun getOrNull(config: SupabaseConfig = SupabaseConfig.fromBuildConfig()): JanSupabaseClient? =
        SupabaseClient.getOrNull(config)

    fun reset() {
        SupabaseClient.reset()
    }
}
