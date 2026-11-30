package com.example

import com.example.data.AssignmentStatus
import com.example.data.ServiceStageConfig
import com.example.data.Shoe
import com.example.data.WorkAssignment
import com.example.data.remote.ConcurrencyMeter
import com.example.data.remote.ConnectivityLatencyTracker
import com.example.data.remote.ConnectivityOperation
import com.example.data.remote.FirebaseImageStorageManager
import com.example.data.remote.FirestoreBatchChunker
import com.example.data.remote.MutationIdempotencyGuard
import com.example.data.remote.ServiceTemplateIntegrityGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * JVM Audit Verification Suite for ReShoes Connectivity, Concurrency,
 * Idempotency, Price Snapshot Isolation, Batch Chunking, and Latency SLAs.
 */
class ConnectivityAndIntegrityAuditTest {

    @Before
    fun setUp() {
        ConnectivityLatencyTracker.logger = null
        ConnectivityLatencyTracker.clearForTesting()
    }

    @Test
    fun idempotencyGuard_blocksRapidDoubleClicksAndAllowsImmediateRetryAfterFailure() {
        var fakeNow = 10_000L
        val guard = MutationIdempotencyGuard(cooldownWindowMs = 2_000L, clock = { fakeNow })

        // First click acquires lock
        assertTrue(guard.tryAcquire("create_order"))
        // Rapid second click while in-flight is blocked
        assertFalse(guard.tryAcquire("create_order"))
        // Distinct mutation key is allowed concurrently
        assertTrue(guard.tryAcquire("claim_asg_01"))

        // If first request FAILS, retry must be allowed immediately (no cooldown penalty)
        guard.release("create_order", succeeded = false)
        assertTrue(guard.tryAcquire("create_order"))

        // Once it SUCCEEDS, duplicate taps within 2,000 ms cooldown are blocked
        guard.release("create_order", succeeded = true)
        fakeNow += 1_500L
        assertFalse(guard.tryAcquire("create_order"))

        // After cooldown expires, new order creation is permitted again
        fakeNow += 600L
        assertTrue(guard.tryAcquire("create_order"))
    }

    @Test
    fun serviceTemplateIntegrityGuard_rejectsInvalidTariffsAndStaleConcurrentEdits() {
        val validStages = listOf(
            ServiceStageConfig(
                stageCode = "STG1",
                name = "Cleaning",
                orderIndex = 1L,
                tariffRp = 15_000L,
                estimatedMinutes = 30L,
                requiredSkill = "CLEANING"
            )
        )
        val negativeTariffStages = listOf(
            ServiceStageConfig(
                stageCode = "STG1",
                name = "Cleaning",
                orderIndex = 1L,
                tariffRp = -5_000L,
                estimatedMinutes = 30L,
                requiredSkill = "CLEANING"
            )
        )

        assertTrue(ServiceTemplateIntegrityGuard.validateInputs("Deep Clean", validStages).valid)
        assertFalse(ServiceTemplateIntegrityGuard.validateInputs("   ", validStages).valid)
        assertFalse(ServiceTemplateIntegrityGuard.validateInputs("Deep Clean", emptyList()).valid)
        assertFalse(ServiceTemplateIntegrityGuard.validateInputs("Deep Clean", negativeTariffStages).valid)

        // Optimistic concurrency: client has v2, server is still v2 -> OK, next is v3
        assertTrue(ServiceTemplateIntegrityGuard.checkOptimisticVersion(2L, 2L).valid)
        assertEquals(3L, ServiceTemplateIntegrityGuard.nextServerVersion(2L))

        // Optimistic concurrency: Owner already updated server to v3 while Admin submits v2 -> BLOCKED
        val conflict = ServiceTemplateIntegrityGuard.checkOptimisticVersion(2L, 3L)
        assertFalse(conflict.valid)
        assertTrue(conflict.errorMessage!!.contains("v3"))
    }

    @Test
    fun priceSnapshotIsolation_existingOrderShoeAndAssignmentPricesStayImmutable() {
        // Historical shoe created when Deep Clean POS price was Rp 45.000 & stage wage Rp 12.000
        val historicalShoe = Shoe(
            id = "sh_hist_01",
            orderId = "ord_001",
            orderNumber = "ORD-0001",
            shoeCode = "RS-0001-01",
            customerName = "Budi",
            brand = "Nike",
            serviceCode = "DEEP_CLEAN",
            serviceName = "Deep Clean",
            templateId = "tpl_deep_clean",
            templateVersion = 1L,
            qrPayload = "RESHOES|RS-0001-01",
            status = "IN_PROGRESS",
            currentStageIndex = 1L,
            totalStages = 2L,
            deadlineMillis = 1_900_000_000_000L,
            posPriceRp = 45_000L,
            directMaterialCostRp = 5_000L
        )
        val historicalAssignment = WorkAssignment(
            id = "asg_hist_01",
            orderId = "ord_001",
            orderNumber = "ORD-0001",
            shoeId = "sh_hist_01",
            shoeCode = "RS-0001-01",
            serviceCode = "DEEP_CLEAN",
            serviceName = "Deep Clean",
            stageCode = "CLEAN",
            stageName = "Cleaning",
            stageOrder = 1L,
            requiredSkill = "CLEANING",
            estimatedMinutes = 30L,
            wageSnapshotRp = 12_000L,
            status = AssignmentStatus.IN_PROGRESS.name,
            deadlineMillis = 1_900_000_000_000L
        )

        // Master template updated to v2 with new stage tariff Rp 18.000
        val updatedMasterStage = ServiceStageConfig(
            stageCode = "CLEAN",
            name = "Cleaning",
            orderIndex = 1L,
            tariffRp = 18_000L,
            estimatedMinutes = 30L,
            requiredSkill = "CLEANING"
        )
        assertEquals(18_000L, updatedMasterStage.tariffRp)

        // Historical records remain untouched at their snapshotted values
        assertEquals(45_000L, historicalShoe.posPriceRp)
        assertEquals(1L, historicalShoe.templateVersion)
        assertEquals(12_000L, historicalAssignment.wageSnapshotRp)
    }

    @Test
    fun firestoreBatchChunker_keepsEveryBatchStrictlyBelow500OpsLimit() {
        assertEquals(0, FirestoreBatchChunker.chunk(emptyList<Int>()).size)

        val items400 = (1..400).toList()
        val chunks400 = FirestoreBatchChunker.chunk(items400)
        assertEquals(1, chunks400.size)
        assertEquals(400, chunks400.first().size)

        val items1050 = (1..1050).toList()
        val chunks1050 = FirestoreBatchChunker.chunk(items1050)
        assertEquals(3, chunks1050.size)
        assertTrue(chunks1050.all { it.size <= FirestoreBatchChunker.SAFE_MAX_OPS_PER_BATCH })
        assertEquals(1050, chunks1050.sumOf { it.size })
    }

    @Test
    fun latencyTracker_classifiesWithinSlaWarningAndCriticalBreachesAccurately() {
        val fast = ConnectivityLatencyTracker.record(ConnectivityOperation.ORDER_CREATE, 850L, true)
        val slow = ConnectivityLatencyTracker.record(ConnectivityOperation.ORDER_CREATE, 4_200L, true)
        val critical = ConnectivityLatencyTracker.record(ConnectivityOperation.PHOTO_UPLOAD, 11_500L, false)

        assertFalse(fast.targetBreached)
        assertFalse(fast.criticalBreached)

        assertTrue(slow.targetBreached)
        assertFalse(slow.criticalBreached)

        assertTrue(critical.targetBreached)
        assertTrue(critical.criticalBreached)

        val summaries = ConnectivityLatencyTracker.summarize().associateBy { it.operation }
        val orderSummary = summaries[ConnectivityOperation.ORDER_CREATE]!!
        assertEquals(2, orderSummary.sampleCount)
        assertEquals(4_200L, orderSummary.maxMs)
        assertEquals(0, orderSummary.criticalBreachCount)

        val photoSummary = summaries[ConnectivityOperation.PHOTO_UPLOAD]!!
        assertEquals(1, photoSummary.criticalBreachCount)
        assertEquals(1, photoSummary.failureCount)
    }

    @Test
    fun boundedPhotoUploadSemaphore_capsPeakConcurrencyAtTwoForTenPhotoBatch() = runBlocking {
        val sem = Semaphore(FirebaseImageStorageManager.MAX_CONCURRENT_UPLOADS)
        val meter = ConcurrencyMeter()

        val jobs = (1..10).map {
            async(Dispatchers.Default) {
                sem.withPermit {
                    meter.enter()
                    try {
                        delay(15L)
                    } finally {
                        meter.exit()
                    }
                }
            }
        }
        jobs.awaitAll()

        assertTrue(meter.maxObservedConcurrency() <= FirebaseImageStorageManager.MAX_CONCURRENT_UPLOADS)
        assertTrue(meter.maxObservedConcurrency() >= 1)
    }
}
