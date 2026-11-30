package com.example

import com.example.data.remote.CloudSyncState
import com.example.data.remote.OrderSyncCacheState
import com.example.data.remote.SyncStage
import com.example.data.supabase.CloudBackendMode
import com.example.data.supabase.SupabaseClient
import com.example.data.supabase.SupabaseConfig
import com.example.data.supabase.SupabaseGatewayStatus
import com.example.data.supabase.SupabaseRealtimeConnectionState
import com.example.ui.components.evaluateLiveSystemHealth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.realtime.realtime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LiveSystemHealthAndSupabaseClientTest {

    @Before
    fun resetSingleton() {
        SupabaseClient.reset()
    }

    @Test
    fun supabaseClient_initializesPostgrestAuthAndRealtimeModules_whenConfigValid() {
        val validConfig = SupabaseConfig(
            baseUrl = "https://exampleproject.supabase.co",
            anonKey = "sb_publishable_test_key_1234567890"
        )

        val sdkClient = SupabaseClient.getOrNull(validConfig)
        assertNotNull("Expected initialized SupabaseClient for valid config", sdkClient)
        assertSame("Expected singleton instance reuse for same config", sdkClient, SupabaseClient.getOrNull(validConfig))

        // Verify Auth, Postgrest, and Realtime plugins are installed and accessible
        assertNotNull(sdkClient!!.auth)
        assertNotNull(sdkClient.postgrest)
        assertNotNull(sdkClient.realtime)

        // Verify different config creates a fresh instance rather than returning stale client
        val otherConfig = SupabaseConfig(
            baseUrl = "https://otherproject.supabase.co",
            anonKey = "sb_publishable_other_key_9876543210"
        )
        val otherClient = SupabaseClient.getOrNull(otherConfig)
        assertNotNull(otherClient)
        assertFalse(sdkClient === otherClient)
    }

    @Test
    fun supabaseClient_returnsNullSafely_whenPlaceholderOrSecretKeyProvided() {
        val placeholderConfig = SupabaseConfig(
            baseUrl = "https://YOUR_PROJECT_REF.supabase.co",
            anonKey = "YOUR_SUPABASE_ANON_KEY"
        )
        assertNull(SupabaseClient.getOrNull(placeholderConfig))

        val secretKeyConfig = SupabaseConfig(
            baseUrl = "https://exampleproject.supabase.co",
            anonKey = "sb_secret_forbidden_key"
        )
        assertNull(SupabaseClient.getOrNull(secretKeyConfig))

        if (!SupabaseClient.isConfigured) {
            assertNull(SupabaseClient.authOrNull)
            assertNull(SupabaseClient.postgrestOrNull)
            assertNull(SupabaseClient.realtimeOrNull)
        }
    }

    @Test
    fun evaluateLiveSystemHealth_isLiveOnlyWhenAllSixSystemsActive() {
        val healthySnapshot = evaluateLiveSystemHealth(
            cloudSyncState = CloudSyncState(isOnline = true, stage = SyncStage.SYNCED),
            orderSyncState = OrderSyncCacheState(isListening = true, lastError = null),
            hasActiveMember = true,
            sessionExpired = false,
            supabaseStatus = SupabaseGatewayStatus(
                backendMode = CloudBackendMode.SUPABASE_DUAL_SYNC,
                isConfigured = true,
                realtimeState = SupabaseRealtimeConnectionState.CONNECTED,
                failedQueueCount = 0,
                conflictQueueCount = 0,
                lastError = null
            ),
            hasServiceTemplates = true,
            hasCatalogItems = true,
            hasInventoryItems = true,
            totalFailedPhotos = 0
        )

        assertTrue(healthySnapshot.allSystemsLive)
        assertEquals(6, healthySnapshot.activeCount)
        assertEquals(6, healthySnapshot.totalCount)
    }

    @Test
    fun evaluateLiveSystemHealth_turnsOffLiveWhenAnySingleSystemDegrades() {
        val baseSupabase = SupabaseGatewayStatus(
            backendMode = CloudBackendMode.SUPABASE_DUAL_SYNC,
            isConfigured = true,
            realtimeState = SupabaseRealtimeConnectionState.CONNECTED
        )

        // 1. Offline
        val offline = evaluateLiveSystemHealth(
            cloudSyncState = CloudSyncState(isOnline = false, stage = SyncStage.PENDING_WRITES),
            orderSyncState = OrderSyncCacheState(isListening = true, lastError = null),
            hasActiveMember = true,
            sessionExpired = false,
            supabaseStatus = baseSupabase,
            hasServiceTemplates = true,
            hasCatalogItems = true,
            hasInventoryItems = true,
            totalFailedPhotos = 0
        )
        assertFalse(offline.allSystemsLive)

        // 2. Supabase error
        val supabaseError = evaluateLiveSystemHealth(
            cloudSyncState = CloudSyncState(isOnline = true, stage = SyncStage.SYNCED),
            orderSyncState = OrderSyncCacheState(isListening = true, lastError = null),
            hasActiveMember = true,
            sessionExpired = false,
            supabaseStatus = baseSupabase.copy(lastError = "Timeout"),
            hasServiceTemplates = true,
            hasCatalogItems = true,
            hasInventoryItems = true,
            totalFailedPhotos = 0
        )
        assertFalse(supabaseError.allSystemsLive)
        assertEquals(5, supabaseError.activeCount)

        // 3. Failed photo upload
        val failedPhoto = evaluateLiveSystemHealth(
            cloudSyncState = CloudSyncState(isOnline = true, stage = SyncStage.SYNCED),
            orderSyncState = OrderSyncCacheState(isListening = true, lastError = null),
            hasActiveMember = true,
            sessionExpired = false,
            supabaseStatus = baseSupabase,
            hasServiceTemplates = true,
            hasCatalogItems = true,
            hasInventoryItems = true,
            totalFailedPhotos = 1
        )
        assertFalse(failedPhoto.allSystemsLive)
        assertEquals(5, failedPhoto.activeCount)

        // 4. Session expired
        val expired = evaluateLiveSystemHealth(
            cloudSyncState = CloudSyncState(isOnline = true, stage = SyncStage.SYNCED),
            orderSyncState = OrderSyncCacheState(isListening = true, lastError = null),
            hasActiveMember = true,
            sessionExpired = true,
            supabaseStatus = baseSupabase,
            hasServiceTemplates = true,
            hasCatalogItems = true,
            hasInventoryItems = true,
            totalFailedPhotos = 0
        )
        assertFalse(expired.allSystemsLive)
        assertEquals(5, expired.activeCount)
    }
}
