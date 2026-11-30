package com.example

import com.example.data.AppRole
import com.example.data.Order
import com.example.data.OrderStatus
import com.example.data.WorkAssignment
import com.example.data.remote.OrderCacheSource
import com.example.data.remote.OrderStatusSnapshotItem
import com.example.data.remote.OrderStatusSyncEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM Verification Suite for OrderStatusSyncRepository's 6-role RBAC transition policy,
 * role-scoped filtering (1 Owner, 1 Admin, 4 Technicians), and real-time status diff engine.
 */
class OrderStatusSyncRepositoryTest {

    @Test
    fun transitionPolicy_matchesFirestoreRulesAcrossAllSixRoles() {
        // OWNER: full transition control including ARCHIVED
        assertTrue(OrderStatusSyncEngine.validateTransition(AppRole.OWNER, OrderStatus.OPEN, OrderStatus.IN_PROGRESS, false).allowed)
        assertTrue(OrderStatusSyncEngine.validateTransition(AppRole.OWNER, OrderStatus.IN_PROGRESS, OrderStatus.COMPLETED, false).allowed)
        assertTrue(OrderStatusSyncEngine.validateTransition(AppRole.OWNER, OrderStatus.COMPLETED, OrderStatus.ARCHIVED, false).allowed)
        assertFalse(OrderStatusSyncEngine.validateTransition(AppRole.OWNER, OrderStatus.OPEN, OrderStatus.OPEN, false).allowed)

        // ADMIN: operational transitions allowed, archive blocked
        assertTrue(OrderStatusSyncEngine.validateTransition(AppRole.ADMIN, OrderStatus.OPEN, OrderStatus.IN_PROGRESS, false).allowed)
        assertTrue(OrderStatusSyncEngine.validateTransition(AppRole.ADMIN, OrderStatus.IN_PROGRESS, OrderStatus.COMPLETED, false).allowed)
        assertFalse(OrderStatusSyncEngine.validateTransition(AppRole.ADMIN, OrderStatus.COMPLETED, OrderStatus.ARCHIVED, false).allowed)
        assertFalse(OrderStatusSyncEngine.validateTransition(AppRole.ADMIN, OrderStatus.ARCHIVED, OrderStatus.OPEN, true).allowed)

        // TECHNICIANS (all 4 slots): strictly OPEN -> IN_PROGRESS on non-archived orders
        assertTrue(OrderStatusSyncEngine.validateTransition(AppRole.TECHNICIAN, OrderStatus.OPEN, OrderStatus.IN_PROGRESS, false).allowed)
        assertFalse(OrderStatusSyncEngine.validateTransition(AppRole.TECHNICIAN, OrderStatus.IN_PROGRESS, OrderStatus.COMPLETED, false).allowed)
        assertFalse(OrderStatusSyncEngine.validateTransition(AppRole.TECHNICIAN, OrderStatus.OPEN, OrderStatus.ARCHIVED, false).allowed)
        assertFalse(OrderStatusSyncEngine.validateTransition(AppRole.TECHNICIAN, OrderStatus.OPEN, OrderStatus.IN_PROGRESS, true).allowed)
    }

    @Test
    fun roleScopedFiltering_servesOwnerAdminAndFourTechniciansAccurately() {
        val orders = listOf(
            sampleOrder("ord_1", "ORD-0001", OrderStatus.OPEN, archived = false),
            sampleOrder("ord_2", "ORD-0002", OrderStatus.IN_PROGRESS, archived = false),
            sampleOrder("ord_3", "ORD-0003", OrderStatus.IN_PROGRESS, archived = false),
            sampleOrder("ord_4", "ORD-0004", OrderStatus.ARCHIVED, archived = true)
        )
        val assignments = listOf(
            sampleAssignment("asg_1", "ord_1", technicianId = null, status = "WAITING"),
            sampleAssignment("asg_2", "ord_2", technicianId = "tech_1", status = "IN_PROGRESS"),
            sampleAssignment("asg_3", "ord_3", technicianId = "tech_2", status = "IN_PROGRESS")
        )

        // Owner & Admin see all 3 active orders (excluding archived)
        assertEquals(3, OrderStatusSyncEngine.filterOrdersForRole(AppRole.OWNER, null, orders, assignments).size)
        assertEquals(3, OrderStatusSyncEngine.filterOrdersForRole(AppRole.ADMIN, null, orders, assignments).size)

        // Technician 1 sees ord_1 (OPEN / WAITING queue) + ord_2 (assigned to tech_1), NOT ord_3 (tech_2's private active task)
        val tech1Ids = OrderStatusSyncEngine.filterOrdersForRole(AppRole.TECHNICIAN, "tech_1", orders, assignments).map { it.id }
        assertEquals(listOf("ord_1", "ord_2"), tech1Ids)

        // Technician 2 sees ord_1 (queue) + ord_3 (assigned to tech_2)
        val tech2Ids = OrderStatusSyncEngine.filterOrdersForRole(AppRole.TECHNICIAN, "tech_2", orders, assignments).map { it.id }
        assertEquals(listOf("ord_1", "ord_3"), tech2Ids)

        // Technician 3 & 4 (no active assignments yet) still see ord_1 in the claimable queue
        val tech3Ids = OrderStatusSyncEngine.filterOrdersForRole(AppRole.TECHNICIAN, "tech_3", orders, assignments).map { it.id }
        val tech4Ids = OrderStatusSyncEngine.filterOrdersForRole(AppRole.TECHNICIAN, "tech_4", orders, assignments).map { it.id }
        assertEquals(listOf("ord_1"), tech3Ids)
        assertEquals(listOf("ord_1"), tech4Ids)
    }

    @Test
    fun detectStatusChanges_skipsInitialHydrationAndEmitsLiveCrossDeviceDiffs() {
        val known = mutableMapOf<String, OrderStatus>()

        // Wave 1: Initial hydration from local/Firestore cache -> NO noisy events
        val initialEvents = OrderStatusSyncEngine.detectStatusChanges(
            knownStatuses = known,
            incoming = listOf(
                OrderStatusSnapshotItem("ord_1", "ORD-0001", "Budi", OrderStatus.OPEN, "uid_admin"),
                OrderStatusSnapshotItem("ord_2", "ORD-0002", "Sari", OrderStatus.IN_PROGRESS, "uid_tech1")
            ),
            source = OrderCacheSource.FIRESTORE_CACHE,
            isInitialHydration = true,
            nowMillis = 1_000L
        )
        assertTrue(initialEvents.isEmpty())
        assertEquals(OrderStatus.OPEN, known["ord_1"])

        // Wave 2: Real-time server snapshot arrives with ord_1 transitioned OPEN -> IN_PROGRESS, ord_2 unchanged
        val liveEvents = OrderStatusSyncEngine.detectStatusChanges(
            knownStatuses = known,
            incoming = listOf(
                OrderStatusSnapshotItem("ord_1", "ORD-0001", "Budi", OrderStatus.IN_PROGRESS, "uid_tech1"),
                OrderStatusSnapshotItem("ord_2", "ORD-0002", "Sari", OrderStatus.IN_PROGRESS, "uid_tech1")
            ),
            source = OrderCacheSource.FIRESTORE_SERVER,
            isInitialHydration = false,
            nowMillis = 2_000L
        )
        assertEquals(1, liveEvents.size)
        val ev = liveEvents.first()
        assertEquals("ord_1", ev.orderId)
        assertEquals(OrderStatus.OPEN, ev.previousStatus)
        assertEquals(OrderStatus.IN_PROGRESS, ev.newStatus)
        assertEquals(OrderCacheSource.FIRESTORE_SERVER, ev.source)
        assertEquals("uid_tech1", ev.changedByUid)

        // Wave 3: Pending local write transitions ord_1 -> COMPLETED
        val pendingEvents = OrderStatusSyncEngine.detectStatusChanges(
            knownStatuses = known,
            incoming = listOf(
                OrderStatusSnapshotItem("ord_1", "ORD-0001", "Budi", OrderStatus.COMPLETED, "uid_owner")
            ),
            source = OrderCacheSource.FIRESTORE_PENDING_WRITE,
            isInitialHydration = false,
            nowMillis = 3_000L
        )
        assertEquals(1, pendingEvents.size)
        assertEquals(OrderStatus.COMPLETED, pendingEvents.first().newStatus)
        assertEquals(OrderCacheSource.FIRESTORE_PENDING_WRITE, pendingEvents.first().source)
    }

    private fun sampleOrder(id: String, number: String, status: OrderStatus, archived: Boolean) = Order(
        id = id,
        orderNumber = number,
        customerName = "Pelanggan $number",
        status = status.name,
        totalShoes = 1L,
        archived = archived,
        deadlineMillis = 1_900_000_000_000L
    )

    private fun sampleAssignment(id: String, orderId: String, technicianId: String?, status: String) = WorkAssignment(
        id = id,
        orderId = orderId,
        orderNumber = "ORD-$orderId",
        shoeId = "sh_$id",
        shoeCode = "RS-$id",
        serviceCode = "DEEP_CLEAN",
        serviceName = "Deep Clean",
        stageCode = "CLEAN",
        stageName = "Cleaning",
        stageOrder = 1L,
        requiredSkill = "CLEANING",
        estimatedMinutes = 30L,
        wageSnapshotRp = 15_000L,
        status = status,
        technicianId = technicianId,
        deadlineMillis = 1_900_000_000_000L
    )
}
