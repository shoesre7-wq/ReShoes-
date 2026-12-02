package com.example

import com.example.data.localfirst.LocalFirstSyncSummary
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
    fun evaluateLiveSystemHealth_isLiveOnlyWhenAllSystemsActive() {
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
            totalFailedPhotos = 0,
            localFirstSyncSummary = LocalFirstSyncSummary()
        )

        assertTrue(healthySnapshot.allSystemsLive)
        assertEquals(7, healthySnapshot.activeCount)
        assertEquals(7, healthySnapshot.totalCount)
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
            totalFailedPhotos = 0,
            localFirstSyncSummary = LocalFirstSyncSummary()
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
            totalFailedPhotos = 0,
            localFirstSyncSummary = LocalFirstSyncSummary()
        )
        assertFalse(supabaseError.allSystemsLive)
        assertEquals(6, supabaseError.activeCount)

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
            totalFailedPhotos = 1,
            localFirstSyncSummary = LocalFirstSyncSummary()
        )
        assertFalse(failedPhoto.allSystemsLive)
        assertEquals(6, failedPhoto.activeCount)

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
            totalFailedPhotos = 0,
            localFirstSyncSummary = LocalFirstSyncSummary()
        )
        assertFalse(expired.allSystemsLive)
        assertEquals(6, expired.activeCount)
    }

    @Test
    fun evaluateLiveSystemHealth_marksLocalOutboxFailuresForAttention() {
        val snapshot = evaluateLiveSystemHealth(
            cloudSyncState = CloudSyncState(isOnline = true, stage = SyncStage.SYNCED),
            orderSyncState = OrderSyncCacheState(isListening = true, lastError = null),
            hasActiveMember = true,
            sessionExpired = false,
            supabaseStatus = SupabaseGatewayStatus(
                backendMode = CloudBackendMode.SUPABASE_DUAL_SYNC,
                isConfigured = true,
                realtimeState = SupabaseRealtimeConnectionState.CONNECTED
            ),
            hasServiceTemplates = true,
            hasCatalogItems = true,
            hasInventoryItems = true,
            totalFailedPhotos = 0,
            localFirstSyncSummary = LocalFirstSyncSummary(failedCount = 2, conflictCount = 1)
        )

        assertFalse(snapshot.allSystemsLive)
        assertEquals(6, snapshot.activeCount)
        assertEquals(
            "2 gagal • 1 konflik perlu ditinjau",
            snapshot.modules.single { it.id == "local_first" }.detail
        )
    }

    @Test
    fun evaluateLiveSystemHealth_doesNotClaimLiveWhileLocalChangesArePending() {
        val snapshot = evaluateLiveSystemHealth(
            cloudSyncState = CloudSyncState(isOnline = true, stage = SyncStage.SYNCED),
            orderSyncState = OrderSyncCacheState(isListening = true, lastError = null),
            hasActiveMember = true,
            sessionExpired = false,
            supabaseStatus = SupabaseGatewayStatus(
                backendMode = CloudBackendMode.SUPABASE_DUAL_SYNC,
                isConfigured = true,
                realtimeState = SupabaseRealtimeConnectionState.CONNECTED
            ),
            hasServiceTemplates = true,
            hasCatalogItems = true,
            hasInventoryItems = true,
            totalFailedPhotos = 0,
            localFirstSyncSummary = LocalFirstSyncSummary(pendingCount = 1)
        )

        assertFalse(snapshot.allSystemsLive)
        assertEquals(6, snapshot.activeCount)
        assertEquals("1 menunggu sinkronisasi", snapshot.modules.single { it.id == "local_first" }.detail)
    }
}
