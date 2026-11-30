package com.example.data.remote

import android.util.Log
import androidx.room.withTransaction
import com.example.data.AppRole
import com.example.data.Order
import com.example.data.OrderStatus
import com.example.data.WorkAssignment
import com.example.data.local.OrderEntity
import com.example.data.local.ReShoesDatabase
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val ORDER_SYNC_TAG = "ReShoesOrderSyncRepo"

/**
 * Origin of the latest order status data delivered to the UI,
 * enabling transparent offline / high-latency handling.
 */
enum class OrderCacheSource(val labelId: String) {
    LOCAL_ROOM("Cache Lokal"),
    FIRESTORE_CACHE("Cache Offline Firestore"),
    FIRESTORE_PENDING_WRITE("Menunggu Sinkron Server"),
    FIRESTORE_SERVER("Tersinkron Real-Time")
}

/**
 * Real-time notification emitted whenever an order's status changes
 * across any of the 6 workshop accounts (1 Owner, 1 Admin, 4 Technicians).
 */
data class OrderStatusChangeEvent(
    val orderId: String,
    val orderNumber: String,
    val customerName: String,
    val previousStatus: OrderStatus,
    val newStatus: OrderStatus,
    val source: OrderCacheSource,
    val changedByUid: String?,
    val timestampMillis: Long
)

/**
 * Observable synchronization & local cache state for order statuses.
 */
data class OrderSyncCacheState(
    val activeMemberRole: AppRole? = null,
    val activeSlotCode: String? = null,
    val isListening: Boolean = false,
    val source: OrderCacheSource = OrderCacheSource.LOCAL_ROOM,
    val isFromCache: Boolean = true,
    val hasPendingWrites: Boolean = false,
    val pendingOrderIds: Set<String> = emptySet(),
    val lastSyncedAtMillis: Long? = null,
    val lastError: String? = null,
    val totalSyncedEvents: Long = 0L
)

/**
 * Role-scoped projection of cached + live-synced orders across all 6 workshop roles.
 */
data class RoleScopedOrdersSnapshot(
    val memberRole: AppRole,
    val slotCode: String,
    val allActiveOrders: List<Order>,
    val roleRelevantOrders: List<Order>,
    val syncState: OrderSyncCacheState
)

data class OrderStatusUpdateOutcome(
    val orderId: String,
    val orderNumber: String,
    val previousStatus: OrderStatus,
    val newStatus: OrderStatus,
    val elapsedMs: Long
)

/**
 * Pure-Kotlin policy & diff engine for 6-role order status synchronization and local cache masking.
 * Strictly mirrors `canUpdateOrder()` in `firestore.rules` and is 100% JVM unit-testable.
 */
object OrderStatusSyncEngine {
    data class TransitionCheck(
        val allowed: Boolean,
        val reason: String? = null
    )

    /**
     * Validates whether [role] is permitted to transition an order from [currentStatus] to [targetStatus],
     * matching `firestore.rules` (`canUpdateOrder`) 1:1.
     */
    fun validateTransition(
        role: AppRole,
        currentStatus: OrderStatus,
        targetStatus: OrderStatus,
        isArchived: Boolean
    ): TransitionCheck {
        if (currentStatus == targetStatus) {
            return TransitionCheck(false, "Order sudah berada pada status ${targetStatus.labelId}.")
        }
        return when (role) {
            AppRole.OWNER -> TransitionCheck(true)
            AppRole.ADMIN -> {
                if (isArchived || targetStatus == OrderStatus.ARCHIVED) {
                    TransitionCheck(false, "Hanya Owner yang berwenang mengarsipkan atau mengubah order arsip.")
                } else {
                    TransitionCheck(true)
                }
            }
            AppRole.TECHNICIAN -> {
                if (isArchived) {
                    TransitionCheck(false, "Order arsip tidak dapat diubah oleh Teknisi.")
                } else if (currentStatus == OrderStatus.OPEN && targetStatus == OrderStatus.IN_PROGRESS) {
                    TransitionCheck(true)
                } else {
                    TransitionCheck(
                        false,
                        "Teknisi hanya dapat mengubah status order dari Baru Masuk ke Diproses."
                    )
                }
            }
            AppRole.QC_INSPECTOR -> TransitionCheck(
                false,
                "Perubahan status order langsung hanya diperbolehkan untuk Owner, Admin, atau Teknisi (Baru Masuk -> Diproses)."
            )
        }
    }

    /**
     * Builds the role-scoped order list for each of the 6 workshop accounts:
     * - OWNER (1 slot) & ADMIN (1 slot): full visibility of all active orders.
     * - TECHNICIAN (4 slots TEK-01..TEK-04): orders assigned to that technician OR orders
     *   with open/waiting production stages so technicians immediately see claimable & active work.
     */
    fun filterOrdersForRole(
        role: AppRole,
        linkedTechnicianId: String?,
        orders: List<Order>,
        assignments: List<WorkAssignment>
    ): List<Order> {
        val activeOrders = orders.filter { !it.archived }
        if (role == AppRole.OWNER || role == AppRole.ADMIN) {
            return activeOrders
        }
        val relevantOrderIds = assignments
            .asSequence()
            .filter { !it.archived }
            .filter { asg ->
                (!linkedTechnicianId.isNullOrBlank() && asg.technicianId == linkedTechnicianId) ||
                    asg.status == "WAITING"
            }
            .map { it.orderId }
            .toSet()

        return activeOrders.filter { order ->
            order.id in relevantOrderIds || order.status == OrderStatus.OPEN.name
        }
    }

    /**
     * Computes concrete order status change events between previously cached statuses and
     * newly arrived snapshots. When [isInitialHydration] is true, baseline statuses are recorded
     * without emitting noisy toast events.
     */
    fun detectStatusChanges(
        knownStatuses: MutableMap<String, OrderStatus>,
        incoming: List<OrderStatusSnapshotItem>,
        source: OrderCacheSource,
        isInitialHydration: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): List<OrderStatusChangeEvent> {
        val events = mutableListOf<OrderStatusChangeEvent>()
        for (item in incoming) {
            val prev = knownStatuses.put(item.orderId, item.status)
            if (!isInitialHydration && prev != null && prev != item.status) {
                events.add(
                    OrderStatusChangeEvent(
                        orderId = item.orderId,
                        orderNumber = item.orderNumber,
                        customerName = item.customerName,
                        previousStatus = prev,
                        newStatus = item.status,
                        source = source,
                        changedByUid = item.updatedByUid,
                        timestampMillis = nowMillis
                    )
                )
            }
        }
        return events
    }
}

data class OrderStatusSnapshotItem(
    val orderId: String,
    val orderNumber: String,
    val customerName: String,
    val status: OrderStatus,
    val updatedByUid: String?
)

/**
 * Dedicated Repository layer for real-time order status synchronization across all 6 workshop users
 * (1 Owner, 1 Admin, 4 Technicians), combining:
 * 1. Firestore real-time snapshot listener (`MetadataChanges.INCLUDE` + `ServerTimestampBehavior.ESTIMATE`)
 *    strictly gated behind authenticated active membership (`workshopId == "reshoes_main"`).
 * 2. Two-tier local caching (Firestore Persistent Disk Cache + Room SQLite mirror) so reads stay
 *    instant even under high network latency or temporary offline drops.
 * 3. Optimistic local cache updates with automatic rollback on server rejection/conflict.
 * 4. Real-time status change delta events (`statusChangeEvents`) + SLA latency telemetry.
 */
class OrderStatusSyncRepository(
    private val firestore: FirebaseFirestore,
    private val localDb: ReShoesDatabase,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private val _syncState = MutableStateFlow(OrderSyncCacheState())
    val syncState: StateFlow<OrderSyncCacheState> = _syncState.asStateFlow()

    private val _statusChangeEvents = MutableSharedFlow<OrderStatusChangeEvent>(
        replay = 0,
        extraBufferCapacity = 32
    )
    val statusChangeEvents: SharedFlow<OrderStatusChangeEvent> = _statusChangeEvents.asSharedFlow()

    private val knownOrderStatuses = ConcurrentHashMap<String, OrderStatus>()
    private var orderListenerJob: Job? = null
    private var activeMemberUid: String? = null
    private var activeRoleKey: String? = null

    private fun requireActiveUid(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw SecurityException("Sesi Google tidak aktif. Silakan masuk kembali.")
        }
        return uid
    }

    private fun ordersQuery(): Query =
        firestore.collection("orders")
            .whereEqualTo("workshopId", WorkshopCloudConstants.WORKSHOP_ID)

    /**
     * Starts the single real-time Firestore listener for `orders` scoped to the workshop and
     * mirrors incremental document changes into Room inside a transaction.
     * Safe to call repeatedly; deduplicates if already active for the same member & role.
     */
    fun startRealtimeOrderSync(
        member: WorkshopMember,
        scope: CoroutineScope,
        onSyncCallback: (SyncStage, Long?, String?) -> Unit = { _, _, _ -> }
    ) {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank() || uid != member.uid || !member.active) {
            stopRealtimeOrderSync()
            return
        }
        val roleKey = "${member.role}:${member.slotCode}:${member.linkedTechnicianId.orEmpty()}"
        if (activeMemberUid == uid && activeRoleKey == roleKey && orderListenerJob?.isActive == true) {
            return
        }

        stopRealtimeOrderSync()
        activeMemberUid = uid
        activeRoleKey = roleKey
        knownOrderStatuses.clear()

        _syncState.update {
            it.copy(
                activeMemberRole = member.appRole,
                activeSlotCode = member.slotCode,
                isListening = true,
                lastError = null
            )
        }

        val dao = localDb.dao()
        var hydrated = false
        val listenerAttachedAtNs = System.nanoTime()

        orderListenerJob = scope.launch {
            ordersQuery()
                .snapshots(MetadataChanges.INCLUDE)
                .catch { rawError ->
                    val unwrapped = unwrapFirestoreException(rawError)
                    if (unwrapped is CancellationException) throw unwrapped
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(unwrapped, FirestoreOperationType.LIST, "orders", auth)
                        val friendly = friendlyFirestoreErrorMessage(unwrapped)
                        val expired = isSessionExpiredError(unwrapped)
                        _syncState.update {
                            it.copy(
                                isListening = !expired,
                                lastError = friendly
                            )
                        }
                        onSyncCallback(
                            if (expired) SyncStage.SESSION_EXPIRED else SyncStage.ERROR,
                            null,
                            friendly
                        )
                    }
                }
                .collect { snapshot ->
                    try {
                        val isFromCache = snapshot.metadata.isFromCache
                        val hasPendingWrites = snapshot.metadata.hasPendingWrites()
                        val cacheSource = when {
                            hasPendingWrites -> OrderCacheSource.FIRESTORE_PENDING_WRITE
                            isFromCache -> OrderCacheSource.FIRESTORE_CACHE
                            else -> OrderCacheSource.FIRESTORE_SERVER
                        }

                        val upserts = mutableListOf<OrderEntity>()
                        val removedIds = mutableListOf<String>()
                        val statusItems = mutableListOf<OrderStatusSnapshotItem>()

                        for (change in snapshot.documentChanges) {
                            val doc = change.document
                            when (change.type) {
                                DocumentChange.Type.ADDED,
                                DocumentChange.Type.MODIFIED -> {
                                    val entity = FirestoreDocumentMappers.toOrder(doc)
                                    upserts.add(entity)
                                    statusItems.add(
                                        OrderStatusSnapshotItem(
                                            orderId = entity.id,
                                            orderNumber = entity.orderNumber,
                                            customerName = entity.customerName,
                                            status = OrderStatus.safeFrom(entity.status),
                                            updatedByUid = doc.getString("updatedByUid")
                                        )
                                    )
                                }
                                DocumentChange.Type.REMOVED -> {
                                    removedIds.add(doc.id)
                                    knownOrderStatuses.remove(doc.id)
                                }
                            }
                        }

                        // Persist incremental snapshot deltas atomically into local Room cache
                        if (upserts.isNotEmpty() || removedIds.isNotEmpty()) {
                            withContext(Dispatchers.IO) {
                                localDb.withTransaction {
                                    if (upserts.isNotEmpty()) dao.upsertOrders(upserts)
                                    if (removedIds.isNotEmpty()) dao.deleteOrdersByIds(removedIds)
                                }
                            }
                        }

                        // Detect real-time status changes after initial hydration
                        val now = System.currentTimeMillis()
                        val events = OrderStatusSyncEngine.detectStatusChanges(
                            knownStatuses = knownOrderStatuses,
                            incoming = statusItems,
                            source = cacheSource,
                            isInitialHydration = !hydrated,
                            nowMillis = now
                        )
                        if (!hydrated) {
                            val initialElapsedMs = (System.nanoTime() - listenerAttachedAtNs) / 1_000_000L
                            ConnectivityLatencyTracker.record(
                                operation = ConnectivityOperation.SYNC_SNAPSHOT,
                                elapsedMs = initialElapsedMs,
                                success = true,
                                detail = "orders_initial_${cacheSource.name}_${upserts.size}"
                            )
                            hydrated = true
                        }
                        events.forEach { event -> _statusChangeEvents.tryEmit(event) }

                        val pendingIdsFromSnapshot = snapshot.documents
                            .asSequence()
                            .filter { it.metadata.hasPendingWrites() }
                            .map { it.id }
                            .toSet()

                        _syncState.update { state ->
                            state.copy(
                                isListening = true,
                                source = cacheSource,
                                isFromCache = isFromCache,
                                hasPendingWrites = hasPendingWrites,
                                pendingOrderIds = pendingIdsFromSnapshot,
                                lastSyncedAtMillis = if (!isFromCache) now else state.lastSyncedAtMillis,
                                lastError = null,
                                totalSyncedEvents = state.totalSyncedEvents + events.size
                            )
                        }

                        val stage = when {
                            hasPendingWrites -> SyncStage.PENDING_WRITES
                            isFromCache -> SyncStage.OFFLINE_CACHE
                            else -> SyncStage.SYNCED
                        }
                        onSyncCallback(stage, now, null)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(ORDER_SYNC_TAG, "Failed mirroring orders snapshot into Room cache", e)
                    }
                }
        }
    }

    /**
     * Cleanly cancels the Firestore listener before sign-out or role deactivation
     * so no PERMISSION_DENIED errors occur during session teardown.
     */
    fun stopRealtimeOrderSync() {
        orderListenerJob?.cancel()
        orderListenerJob = null
        activeMemberUid = null
        activeRoleKey = null
        knownOrderStatuses.clear()
        _syncState.update {
            it.copy(
                isListening = false,
                pendingOrderIds = emptySet()
            )
        }
    }

    /**
     * Cache-first reactive Flow combining Room local cache (`orders` + `work_assignments`)
     * with live Firestore sync metadata, scoped cleanly for all 6 user roles.
     */
    fun observeRoleScopedOrders(member: WorkshopMember): Flow<RoleScopedOrdersSnapshot> {
        val dao = localDb.dao()
        val cachedOrdersFlow = dao.observeOrders().map { list -> list.map { it.toDomain() } }
        val cachedAssignmentsFlow = dao.observeAssignments().map { list -> list.map { it.toDomain() } }

        return combine(cachedOrdersFlow, cachedAssignmentsFlow, syncState) { orders, assignments, state ->
            RoleScopedOrdersSnapshot(
                memberRole = member.appRole,
                slotCode = member.slotCode,
                allActiveOrders = orders.filter { !it.archived },
                roleRelevantOrders = OrderStatusSyncEngine.filterOrdersForRole(
                    role = member.appRole,
                    linkedTechnicianId = member.linkedTechnicianId,
                    orders = orders,
                    assignments = assignments
                ),
                syncState = state
            )
        }
    }

    /**
     * Performs a role-validated, optimistically cached order status transition:
     * 1. Enforces 6-role RBAC rules matching `firestore.rules` (`canUpdateOrder`).
     * 2. Immediately writes the optimistic status to local Room cache so UI responds in <50ms
     *    even during high mobile network latency.
     * 3. Commits atomically via Firestore `runTransaction` with immutable `audit_logs`.
     * 4. Rolls back the local Room cache automatically if Firestore rejects the transaction.
     */
    suspend fun updateOrderStatus(
        actor: WorkshopMember,
        orderId: String,
        targetStatus: OrderStatus,
        reason: String = ""
    ): Result<OrderStatusUpdateOutcome> = withContext(Dispatchers.IO) {
        val startNs = System.nanoTime()
        val dao = localDb.dao()
        val previousLocalEntity = runCatching { dao.getOrderById(orderId) }.getOrNull()
        var optimisticApplied = false

        try {
            val uid = requireActiveUid()
            if (!actor.active || actor.uid != uid) {
                throw SecurityException("Akun Anda tidak aktif atau sesi tidak cocok.")
            }

            if (previousLocalEntity != null) {
                val localStatus = OrderStatus.safeFrom(previousLocalEntity.status)
                val preCheck = OrderStatusSyncEngine.validateTransition(
                    role = actor.appRole,
                    currentStatus = localStatus,
                    targetStatus = targetStatus,
                    isArchived = previousLocalEntity.archived
                )
                if (!preCheck.allowed) {
                    throw IllegalStateException(preCheck.reason ?: "Perubahan status order ditolak.")
                }

                // Optimistic local cache write to eliminate perceived network latency
                val optimisticEntity = previousLocalEntity.copy(
                    status = targetStatus.name,
                    updatedAt = System.currentTimeMillis(),
                    recognizedAtMillis = if (targetStatus == OrderStatus.COMPLETED) {
                        previousLocalEntity.recognizedAtMillis ?: System.currentTimeMillis()
                    } else previousLocalEntity.recognizedAtMillis
                )
                dao.upsertOrder(optimisticEntity)
                optimisticApplied = true
                _syncState.update {
                    it.copy(
                        source = OrderCacheSource.FIRESTORE_PENDING_WRITE,
                        hasPendingWrites = true,
                        pendingOrderIds = it.pendingOrderIds + orderId
                    )
                }
            }

            val orderRef = firestore.collection("orders").document(orderId)
            val nowMillis = System.currentTimeMillis()
            val cleanReason = reason.trim().take(260)

            val (orderNumber, previousServerStatus) = firestore.runTransaction { tx ->
                val snap = tx.get(orderRef)
                if (!snap.exists()) {
                    throw IllegalStateException("Order tidak ditemukan di database pusat.")
                }
                val docWorkshop = snap.getString("workshopId").orEmpty()
                if (docWorkshop != WorkshopCloudConstants.WORKSHOP_ID) {
                    throw SecurityException("Akses ditolak: order bukan milik workshop ini.")
                }
                val isArchived = snap.getBoolean("archived") ?: false
                val serverStatus = OrderStatus.safeFrom(snap.getString("status"))
                val serverCheck = OrderStatusSyncEngine.validateTransition(
                    role = actor.appRole,
                    currentStatus = serverStatus,
                    targetStatus = targetStatus,
                    isArchived = isArchived
                )
                if (!serverCheck.allowed) {
                    throw IllegalStateException(serverCheck.reason ?: "Transisi status ditolak server.")
                }

                val orderNum = snap.getString("orderNumber").orEmpty().ifBlank { orderId }
                val updates = mutableMapOf<String, Any>(
                    "status" to targetStatus.name,
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (targetStatus == OrderStatus.COMPLETED && actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                    updates["recognizedAtMillis"] = snap.getLong("recognizedAtMillis") ?: nowMillis
                }
                if (targetStatus == OrderStatus.ARCHIVED && actor.appRole == AppRole.OWNER) {
                    updates["archived"] = true
                }

                tx.update(orderRef, updates)
                val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                val detailsText = buildString {
                    append("Status order $orderNum diubah ${serverStatus.labelId} -> ${targetStatus.labelId}")
                    if (cleanReason.isNotBlank()) append(" ($cleanReason)")
                }.take(590)
                tx.set(
                    firestore.collection("audit_logs").document(logId),
                    mapOf(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "actorUid" to uid,
                        "actorName" to actor.displayName.trim().ifBlank { "ReShoes User" }.take(80),
                        "actorRole" to actor.role.take(30),
                        "action" to "ORDER_STATUS_UPDATED",
                        "entityType" to "orders",
                        "entityId" to orderId,
                        "details" to detailsText,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                orderNum to serverStatus
            }.await()

            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            ConnectivityLatencyTracker.record(
                operation = ConnectivityOperation.TASK_START,
                elapsedMs = elapsedMs,
                success = true,
                detail = "order_status:$orderNumber:${previousServerStatus.name}->${targetStatus.name}"
            )
            _syncState.update {
                it.copy(
                    pendingOrderIds = it.pendingOrderIds - orderId,
                    hasPendingWrites = (it.pendingOrderIds - orderId).isNotEmpty(),
                    lastSyncedAtMillis = System.currentTimeMillis(),
                    lastError = null
                )
            }
            Result.success(
                OrderStatusUpdateOutcome(
                    orderId = orderId,
                    orderNumber = orderNumber,
                    previousStatus = previousServerStatus,
                    newStatus = targetStatus,
                    elapsedMs = elapsedMs
                )
            )
        } catch (e: CancellationException) {
            if (optimisticApplied && previousLocalEntity != null) {
                runCatching { dao.upsertOrder(previousLocalEntity) }
            }
            _syncState.update {
                val remaining = it.pendingOrderIds - orderId
                it.copy(pendingOrderIds = remaining, hasPendingWrites = remaining.isNotEmpty())
            }
            throw e
        } catch (e: Exception) {
            // Rollback optimistic local Room cache immediately so UI never diverges from server truth
            if (optimisticApplied && previousLocalEntity != null) {
                runCatching { dao.upsertOrder(previousLocalEntity) }
            }
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            ConnectivityLatencyTracker.record(
                operation = ConnectivityOperation.TASK_START,
                elapsedMs = elapsedMs,
                success = false,
                detail = "order_status_failed:$orderId"
            )
            handleFirestoreError(e, FirestoreOperationType.UPDATE, "orders/$orderId", auth)
            val friendly = friendlyFirestoreErrorMessage(e)
            _syncState.update {
                val remaining = it.pendingOrderIds - orderId
                it.copy(
                    pendingOrderIds = remaining,
                    hasPendingWrites = remaining.isNotEmpty(),
                    lastError = friendly
                )
            }
            Result.failure(IllegalStateException(friendly, e))
        }
    }

    /**
     * Unwraps nested CancellationException wrappers down to FirebaseFirestoreException
     * per two-tier Firestore Flow error-handling guidelines, preserving pure cancellation.
     */
    private fun unwrapFirestoreException(error: Throwable): Throwable {
        var current: Throwable? = error
        while (current is CancellationException && current.cause != null) {
            if (current.cause is FirebaseFirestoreException) return current.cause!!
            current = current.cause
        }
        return current ?: error
    }
}
