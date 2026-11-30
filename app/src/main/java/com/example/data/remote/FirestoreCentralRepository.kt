package com.example.data.remote

import android.util.Log
import androidx.room.withTransaction
import com.example.data.AppRole
import com.example.data.DefaultMasterData
import com.example.data.DefaultPosTemplates
import com.example.data.PrinterReceiptSettings
import com.example.data.ServiceCode
import com.example.data.local.JsonCodec
import com.example.data.local.ReShoesDatabase
import com.example.util.Formatters
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

private const val SYNC_TAG = "ReShoesCloudSync"

/**
 * Central Firestore Repository managing:
 * 1. Verified Google identity -> Workshop membership bootstrap / invite claim / real-time active watch
 * 2. Role-scoped real-time snapshot listeners mirroring Firestore into local Room cache
 * 3. Owner 6-account centralized RBAC management (1 Owner + 1 Admin + 4 Technicians)
 */
class FirestoreCentralRepository(
    val firestore: FirebaseFirestore,
    val localDb: ReShoesDatabase,
    val auth: FirebaseAuth = Firebase.auth,
    private val manageOrdersListener: Boolean = true
) {
    private enum class SyncGroup {
        CORE,
        WORK_PHOTOS,
        POS_COMMS,
        FINANCE,
        AUDIT_ARCHIVE,
        OWNER_FINANCE
    }

    private val syncJobs = linkedMapOf<String, Job>()
    private val groupKeys = mutableMapOf<SyncGroup, MutableList<String>>()
    private val activeGroups = mutableSetOf<SyncGroup>()
    private var syncedMember: WorkshopMember? = null
    private var syncedMemberUid: String? = null
    private var syncedRoleKey: String? = null
    private var activeScope: CoroutineScope? = null
    private var activeSyncCallback: ((SyncStage, Int, Long?, String?) -> Unit)? = null
    private var currentRoute: String = "dashboard"

    fun newCloudId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"

    fun requireUid(): String =
        auth.currentUser?.uid ?: throw SecurityException("Sesi Google tidak aktif. Silakan masuk kembali.")

    fun buildAuditMap(
        actorUid: String,
        actorName: String,
        actorRole: String,
        action: String,
        entityType: String,
        entityId: String,
        details: String
    ): Map<String, Any> = mapOf(
        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
        "actorUid" to actorUid,
        "actorName" to actorName.trim().ifBlank { "ReShoes User" }.take(80),
        "actorRole" to actorRole.take(30),
        "action" to action.take(60),
        "entityType" to entityType.take(60),
        "entityId" to entityId.take(128),
        "details" to details.trim().ifBlank { action }.take(590),
        "createdAt" to FieldValue.serverTimestamp()
    )

    // =========================================================================
    // 1. MEMBERSHIP RESOLUTION, OWNER BOOTSTRAP & REAL-TIME ACCESS GUARD
    // =========================================================================

    fun resolveAndObserveMembership(user: FirebaseUser): Flow<CloudMembershipState> = flow {
        emit(CloudMembershipState.Loading)
        val uid = user.uid
        val email = user.email?.trim()?.lowercase(Locale.US).orEmpty()
        val displayName = user.displayName?.trim().takeUnless { it.isNullOrBlank() }
            ?: email.substringBefore("@").ifBlank { "Pengguna ReShoes" }

        val memberRef = firestore.collection("workshop_members").document(uid)

        try {
            val existingDoc = memberRef.get().await()
            if (!existingDoc.exists()) {
                val isOwnerEmail = email == WorkshopCloudConstants.OWNER_BOOTSTRAP_EMAIL && user.isEmailVerified
                if (isOwnerEmail) {
                    val ownerPayload = mapOf<String, Any>(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "uid" to uid,
                        "email" to email,
                        "displayName" to displayName.take(80),
                        "role" to AppRole.OWNER.name,
                        "slotCode" to "OWNER",
                        "active" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    memberRef.set(ownerPayload).await()
                    seedCentralWorkshopMasterIfEmpty(uid, displayName)
                } else if (email.isNotBlank() && user.isEmailVerified) {
                    val inviteKey = WorkshopCloudConstants.sanitizeInviteKey(email)
                    val inviteRef = firestore.collection("workshop_invites").document(inviteKey)
                    val inviteDoc = try {
                        inviteRef.get().await()
                    } catch (_: Exception) {
                        null
                    }
                    val invite = inviteDoc?.let { FirestoreDocumentMappers.toWorkshopInvite(it) }
                    if (invite != null && invite.active && invite.email.equals(email, ignoreCase = true)) {
                        val claimedName = invite.displayName.ifBlank { displayName }.take(80)
                        val memberMap = mutableMapOf<String, Any>(
                            "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                            "uid" to uid,
                            "email" to email,
                            "displayName" to claimedName,
                            "role" to invite.role,
                            "slotCode" to invite.slotCode,
                            "inviteKey" to inviteKey,
                            "active" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        if (!invite.linkedTechnicianId.isNullOrBlank()) {
                            memberMap["linkedTechnicianId"] = invite.linkedTechnicianId
                        }
                        val batch = firestore.batch()
                        batch.set(memberRef, memberMap)
                        batch.update(
                            inviteRef,
                            mapOf(
                                "claimedByUid" to uid,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        batch.commit().await()
                    }
                }
            } else if (email == WorkshopCloudConstants.OWNER_BOOTSTRAP_EMAIL && user.isEmailVerified) {
                seedCentralWorkshopMasterIfEmpty(uid, displayName)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.GET, "workshop_members/$uid", auth)
            emit(CloudMembershipState.Error(friendlyFirestoreErrorMessage(e)))
            return@flow
        }

        // Real-time watch on caller's membership doc (immediate revocation if Owner sets active=false)
        memberRef.snapshots(MetadataChanges.INCLUDE)
            .map { snapshot ->
                val member = FirestoreDocumentMappers.toWorkshopMember(snapshot)
                when {
                    member == null -> CloudMembershipState.Uninvited(uid, email, displayName)
                    !member.active -> CloudMembershipState.Deactivated(member)
                    else -> CloudMembershipState.Active(member)
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(error, FirestoreOperationType.GET, "workshop_members/$uid", auth)
                    emit(CloudMembershipState.Error(friendlyFirestoreErrorMessage(error)))
                }
            }
            .collect { state -> emit(state) }
    }

    private suspend fun seedCentralWorkshopMasterIfEmpty(ownerUid: String, ownerName: String) {
        try {
            val settingsRef = firestore.collection("system_settings").document("settings_default")
            val settingsSnap = settingsRef.get().await()
            val batch = firestore.batch()
            var hasWrites = false

            if (!settingsSnap.exists()) {
                batch.set(
                    settingsRef,
                    mapOf(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "shopName" to "ReShoes Shoecare",
                        "maxActiveTasksPerTech" to 3L,
                        "orderSequence" to 0L,
                        "biMonthlyCycleMonths" to 2L,
                        "nextArchiveSchedule" to Formatters.nextArchiveScheduleLabel(),
                        "updatedByUid" to ownerUid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                hasWrites = true

                // Seed 5 service templates
                DefaultMasterData.defaultServiceTemplates().forEach { (code, pair) ->
                    val (desc, stages) = pair
                    val tplId = "tpl_${code.name.lowercase(Locale.US)}"
                    batch.set(
                        firestore.collection("service_templates").document(tplId),
                        mapOf(
                            "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                            "code" to code.name,
                            "name" to code.displayName,
                            "description" to desc,
                            "version" to 1L,
                            "active" to true,
                            "stagesJson" to JsonCodec.encodeStages(stages),
                            "updatedByUid" to ownerUid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                // Seed 4 default technician profiles matching 4 Technician slots
                val defaultTechs = listOf(
                    Triple("tech_01", "Teknisi 01 (Andi)", listOf(ServiceCode.REGLUE.name, ServiceCode.DEEP_CLEAN.name, ServiceCode.SWAP_SOLE.name)),
                    Triple("tech_02", "Teknisi 02 (Budi)", listOf(ServiceCode.DEEP_CLEAN.name, ServiceCode.UNYELLOWING.name, ServiceCode.REGLUE.name)),
                    Triple("tech_03", "Teknisi 03 (Citra)", listOf(ServiceCode.REPAINT.name, ServiceCode.DEEP_CLEAN.name, ServiceCode.UNYELLOWING.name)),
                    Triple("tech_04", "Teknisi 04 (Dimas)", ServiceCode.entries.map { it.name })
                )
                defaultTechs.forEach { (techId, techName, skills) ->
                    batch.set(
                        firestore.collection("technicians").document(techId),
                        mapOf(
                            "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                            "name" to techName,
                            "roleTitle" to AppRole.TECHNICIAN.name,
                            "skills" to skills,
                            "active" to true,
                            "maxActiveTasks" to 3L,
                            "updatedByUid" to ownerUid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            val printerRef = firestore.collection("printer_receipt_settings").document("default_printer_receipt")
            if (!printerRef.get().await().exists()) {
                val d = PrinterReceiptSettings()
                batch.set(
                    printerRef,
                    mapOf(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "connectionType" to d.connectionType,
                        "bluetoothDeviceName" to d.bluetoothDeviceName,
                        "bluetoothDeviceAddress" to d.bluetoothDeviceAddress,
                        "paperWidthMm" to d.paperWidthMm,
                        "fontSize" to d.fontSize,
                        "marginMm" to d.marginMm,
                        "lineSpacingPx" to d.lineSpacingPx,
                        "copies" to d.copies,
                        "businessName" to d.businessName,
                        "tagline" to d.tagline,
                        "addressContact" to d.addressContact,
                        "receiptTitle" to d.receiptTitle,
                        "policyNotes" to d.policyNotes,
                        "closingMessage" to d.closingMessage,
                        "showLogo" to d.showLogo,
                        "showCustomerPhone" to d.showCustomerPhone,
                        "showCashierName" to d.showCashierName,
                        "showDeadlineEstimate" to d.showDeadlineEstimate,
                        "updatedByUid" to ownerUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                hasWrites = true
            }

            val waExisting = firestore.collection("whatsapp_templates")
                .whereEqualTo("workshopId", WorkshopCloudConstants.WORKSHOP_ID)
                .limit(1)
                .get()
                .await()
            if (waExisting.isEmpty) {
                DefaultPosTemplates.defaultWhatsAppTemplates(System.currentTimeMillis()).forEach { tpl ->
                    batch.set(
                        firestore.collection("whatsapp_templates").document(tpl.templateKey),
                        mapOf(
                            "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                            "templateKey" to tpl.templateKey,
                            "title" to tpl.title,
                            "body" to tpl.body,
                            "active" to tpl.active,
                            "requireAdminApproval" to tpl.requireAdminApproval,
                            "updatedByUid" to ownerUid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                hasWrites = true
            }

            val targetRef = firestore.collection("owner_financial_targets").document("target_default")
            if (!targetRef.get().await().exists()) {
                batch.set(
                    targetRef,
                    mapOf(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "periodLabel" to "DEFAULT",
                        "targetMonthlyRevenueRp" to 25_000_000L,
                        "targetContributionMarginPct" to 55.0,
                        "targetOperatingProfitMarginPct" to 30.0,
                        "maxOpexRatioPct" to 25.0,
                        "updatedByUid" to ownerUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                hasWrites = true
            }

            if (hasWrites) {
                val auditId = newCloudId("log")
                batch.set(
                    firestore.collection("audit_logs").document(auditId),
                    buildAuditMap(
                        actorUid = ownerUid,
                        actorName = ownerName,
                        actorRole = AppRole.OWNER.name,
                        action = "CENTRAL_DB_BOOTSTRAPPED",
                        entityType = "system_settings",
                        entityId = "settings_default",
                        details = "Database pusat ReShoes diinisialisasi oleh Owner ($ownerName)"
                    )
                )
                batch.commit().await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(SYNC_TAG, "Central master seed check note: ${e.message}")
        }
    }

    // =========================================================================
    // 2. ROLE-SCOPED & ROUTE-SCOPED INCREMENTAL REAL-TIME FIRESTORE -> ROOM SYNC
    // =========================================================================

    fun startRealtimeSync(
        member: WorkshopMember,
        scope: CoroutineScope,
        initialRoute: String = currentRoute,
        onSyncUpdate: (SyncStage, Int, Long?, String?) -> Unit
    ) {
        val roleKey = "${member.uid}|${member.role}|${member.linkedTechnicianId.orEmpty()}|${member.active}"
        currentRoute = initialRoute
        if (syncedMemberUid == member.uid && syncedRoleKey == roleKey && syncJobs.isNotEmpty()) {
            updateActiveRoute(initialRoute)
            return
        }
        stopRealtimeSync()
        syncedMember = member
        syncedMemberUid = member.uid
        syncedRoleKey = roleKey
        activeScope = scope
        activeSyncCallback = onSyncUpdate

        val role = member.appRole
        val dao = localDb.dao()
        val ownerDao = localDb.ownerFinancialDao()

        // Clear role-sensitive local caches before syncing so shared devices never leak restricted records
        scope.launch(Dispatchers.IO) {
            if (role != AppRole.OWNER) {
                ownerDao.clearOperatingExpensesCache()
                ownerDao.clearFinancialSnapshotsCache()
                ownerDao.clearOtherFinancialEntriesCache()
            }
            if (role == AppRole.TECHNICIAN) {
                dao.clearEarningsCache()
                dao.clearPayrollsCache()
                dao.clearPayrollPaymentsCache()
                dao.clearFinancialAdjustmentsCache()
                dao.clearAuditLogsCache()
                dao.clearArchiveBatchesCache()
            }
        }

        reconcileListenersForRoute(initialRoute)
        onSyncUpdate(SyncStage.SYNCING, syncJobs.size, null, null)
    }

    /**
     * Dynamically attaches only the listener groups required by the active screen & role,
     * detaching idle secondary listeners while keeping CORE real-time sync always live.
     */
    fun updateActiveRoute(route: String) {
        currentRoute = route
        if (syncedMember == null || activeScope == null) return
        reconcileListenersForRoute(route)
    }

    private fun requiredGroupsFor(role: AppRole, route: String): Set<SyncGroup> {
        val groups = mutableSetOf(SyncGroup.CORE)
        when (route) {
            "dashboard" -> {
                groups.add(SyncGroup.FINANCE)
                groups.add(SyncGroup.WORK_PHOTOS)
                groups.add(SyncGroup.POS_COMMS)
                if (role == AppRole.OWNER) groups.add(SyncGroup.OWNER_FINANCE)
                if (role == AppRole.OWNER || role == AppRole.ADMIN) groups.add(SyncGroup.AUDIT_ARCHIVE)
            }
            "orders", "waiting", "waiting_list", "pos_printer_whatsapp" -> {
                groups.add(SyncGroup.POS_COMMS)
            }
            "tasks" -> {
                groups.add(SyncGroup.WORK_PHOTOS)
                groups.add(SyncGroup.POS_COMMS)
            }
            "qc" -> {
                groups.add(SyncGroup.WORK_PHOTOS)
                groups.add(SyncGroup.POS_COMMS)
                groups.add(SyncGroup.FINANCE)
            }
            "finance", "payroll_summary" -> {
                groups.add(SyncGroup.FINANCE)
                groups.add(SyncGroup.WORK_PHOTOS)
            }
            "owner_financial_center" -> {
                groups.add(SyncGroup.FINANCE)
                if (role == AppRole.OWNER) groups.add(SyncGroup.OWNER_FINANCE)
            }
            "archive", "reports" -> {
                groups.add(SyncGroup.FINANCE)
                groups.add(SyncGroup.WORK_PHOTOS)
                if (role == AppRole.OWNER || role == AppRole.ADMIN) groups.add(SyncGroup.AUDIT_ARCHIVE)
                if (role == AppRole.OWNER) groups.add(SyncGroup.OWNER_FINANCE)
            }
            "audit_profile" -> {
                if (role == AppRole.OWNER || role == AppRole.ADMIN) groups.add(SyncGroup.AUDIT_ARCHIVE)
            }
            else -> {
                groups.add(SyncGroup.WORK_PHOTOS)
                groups.add(SyncGroup.POS_COMMS)
                groups.add(SyncGroup.FINANCE)
            }
        }
        return groups
    }

    private fun reconcileListenersForRoute(route: String) {
        val member = syncedMember ?: return
        val scope = activeScope ?: return
        val onSyncUpdate = activeSyncCallback ?: return
        val desired = requiredGroupsFor(member.appRole, route)

        // Keep already-attached role-permitted listener groups warm during the active session
        // to eliminate redundant full-collection Firestore re-reads and tab-switch latency spikes.
        // All listeners are cleanly torn down on role change, deactivation, or sign-out via stopRealtimeSync().
        val newlyAttached = desired.filter { it !in activeGroups }
        newlyAttached.forEach { group ->
            attachGroup(group, member, scope, onSyncUpdate)
            activeGroups.add(group)
        }
        // Note: Do NOT emit SyncStage.SYNCED prematurely here; attachIncremental() emits accurate
        // SYNCED / OFFLINE_CACHE / PENDING_WRITES status once real Firestore snapshots arrive.
    }

    private fun workshopQuery(collection: String): Query =
        firestore.collection(collection).whereEqualTo("workshopId", WorkshopCloudConstants.WORKSHOP_ID)

    private fun <T> attachIncremental(
        group: SyncGroup,
        listenerKey: String,
        collectionPath: String,
        query: Query,
        activeUid: String,
        scope: CoroutineScope,
        onSyncUpdate: (SyncStage, Int, Long?, String?) -> Unit,
        mapper: (DocumentSnapshot) -> T,
        upsertChanged: suspend (List<T>) -> Unit,
        deleteRemovedIds: suspend (List<String>) -> Unit = {}
    ) {
        if (syncJobs.containsKey(listenerKey)) return // Strictly prevent duplicate listeners
        val job = scope.launch {
            query.snapshots(MetadataChanges.INCLUDE)
                .catch { error ->
                    if (error is CancellationException) throw error
                    if (auth.currentUser?.uid == activeUid) {
                        handleFirestoreError(error, FirestoreOperationType.LIST, collectionPath, auth)
                        val stage = if (isSessionExpiredError(error)) SyncStage.SESSION_EXPIRED else SyncStage.ERROR
                        onSyncUpdate(
                            stage,
                            syncJobs.size,
                            null,
                            friendlyFirestoreErrorMessage(error)
                        )
                    }
                }
                .collect { snapshot ->
                    try {
                        val changes = snapshot.documentChanges
                        if (changes.isNotEmpty()) {
                            val upserts = mutableListOf<T>()
                            val removedIds = mutableListOf<String>()
                            for (change in changes) {
                                when (change.type) {
                                    DocumentChange.Type.ADDED,
                                    DocumentChange.Type.MODIFIED -> upserts.add(mapper(change.document))
                                    DocumentChange.Type.REMOVED -> removedIds.add(change.document.id)
                                }
                            }
                            withContext(Dispatchers.IO) {
                                if (upserts.isNotEmpty()) upsertChanged(upserts)
                                if (removedIds.isNotEmpty()) deleteRemovedIds(removedIds)
                            }
                        }
                        val stage = when {
                            snapshot.metadata.hasPendingWrites() -> SyncStage.PENDING_WRITES
                            snapshot.metadata.isFromCache -> SyncStage.OFFLINE_CACHE
                            else -> SyncStage.SYNCED
                        }
                        onSyncUpdate(stage, syncJobs.size, System.currentTimeMillis(), null)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(SYNC_TAG, "Room incremental mirror failure for $collectionPath: ${e.message}", e)
                    }
                }
        }
        syncJobs[listenerKey] = job
        groupKeys.getOrPut(group) { mutableListOf() }.add(listenerKey)
    }

    private fun attachGroup(
        group: SyncGroup,
        member: WorkshopMember,
        scope: CoroutineScope,
        onSyncUpdate: (SyncStage, Int, Long?, String?) -> Unit
    ) {
        val activeUid = member.uid
        val role = member.appRole
        val linkedTechId = member.linkedTechnicianId
        val dao = localDb.dao()
        val posDao = localDb.posOperationsDao()
        val ownerDao = localDb.ownerFinancialDao()
        val invDao = localDb.inventoryAndCatalogDao()

        when (group) {
            SyncGroup.CORE -> {
                attachIncremental(
                    group, "core:system_settings", "system_settings", workshopQuery("system_settings"),
                    activeUid, scope, onSyncUpdate,
                    mapper = { FirestoreDocumentMappers.toSystemSettings(it) },
                    upsertChanged = { items -> items.lastOrNull()?.let { dao.upsertSettings(it) } }
                )
                attachIncremental(
                    group, "core:technicians", "technicians", workshopQuery("technicians"),
                    activeUid, scope, onSyncUpdate,
                    mapper = { FirestoreDocumentMappers.toTechnician(it) },
                    upsertChanged = { dao.upsertTechnicians(it) },
                    deleteRemovedIds = { dao.deleteTechniciansByIds(it) }
                )
                attachIncremental(
                    group, "core:service_templates", "service_templates", workshopQuery("service_templates"),
                    activeUid, scope, onSyncUpdate,
                    mapper = { FirestoreDocumentMappers.toServiceTemplate(it) },
                    upsertChanged = { dao.upsertServiceTemplates(it) },
                    deleteRemovedIds = { dao.deleteServiceTemplatesByIds(it) }
                )
                if (manageOrdersListener) {
                    attachIncremental(
                        group, "core:orders", "orders", workshopQuery("orders"),
                        activeUid, scope, onSyncUpdate,
                        mapper = { FirestoreDocumentMappers.toOrder(it) },
                        upsertChanged = { dao.upsertOrders(it) },
                        deleteRemovedIds = { dao.deleteOrdersByIds(it) }
                    )
                }
                attachIncremental(
                    group, "core:shoes", "shoes", workshopQuery("shoes"),
                    activeUid, scope, onSyncUpdate,
                    mapper = { FirestoreDocumentMappers.toShoe(it) },
                    upsertChanged = { dao.upsertShoes(it) },
                    deleteRemovedIds = { dao.deleteShoesByIds(it) }
                )
                attachIncremental(
                    group, "core:work_assignments", "work_assignments", workshopQuery("work_assignments"),
                    activeUid, scope, onSyncUpdate,
                    mapper = { FirestoreDocumentMappers.toWorkAssignment(it) },
                    upsertChanged = { dao.upsertAssignments(it) },
                    deleteRemovedIds = { dao.deleteAssignmentsByIds(it) }
                )
                attachIncremental(
                    group, "core:order_photos", "order_photos", workshopQuery("order_photos"),
                    activeUid, scope, onSyncUpdate,
                    mapper = { FirestoreDocumentMappers.toOrderPhoto(it) },
                    upsertChanged = { posDao.insertOrderPhotos(it) },
                    deleteRemovedIds = { posDao.deleteOrderPhotosByIds(it) }
                )
                attachIncremental(
                    group, "core:qc_inspections", "qc_inspections", workshopQuery("qc_inspections"),
                    activeUid, scope, onSyncUpdate,
                    mapper = { FirestoreDocumentMappers.toQcInspection(it) },
                    upsertChanged = { dao.upsertQcInspections(it) },
                    deleteRemovedIds = { dao.deleteQcInspectionsByIds(it) }
                )
                attachIncremental(
                    group, "core:service_catalog_items", "service_catalog_items", workshopQuery("service_catalog_items"),
                    activeUid, scope, onSyncUpdate,
                    mapper = { FirestoreDocumentMappers.toServiceCatalogItem(it) },
                    upsertChanged = { invDao.upsertCatalogItems(it) },
                    deleteRemovedIds = { invDao.deleteCatalogItemsByIds(it) }
                )
                attachIncremental(
                    group, "core:inventory_items", "inventory_items", workshopQuery("inventory_items"),
                    activeUid, scope, onSyncUpdate,
                    mapper = { FirestoreDocumentMappers.toInventoryItem(it) },
                    upsertChanged = { invDao.upsertInventoryItems(it) },
                    deleteRemovedIds = { invDao.deleteInventoryItemsByIds(it) }
                )
                attachIncremental(
                    group, "core:inventory_movements", "inventory_movements", workshopQuery("inventory_movements"),
                    activeUid, scope, onSyncUpdate,
                    mapper = { FirestoreDocumentMappers.toInventoryMovement(it) },
                    upsertChanged = { invDao.upsertInventoryMovements(it) },
                    deleteRemovedIds = { invDao.deleteInventoryMovementsByIds(it) }
                )
            }

            SyncGroup.WORK_PHOTOS -> {
                attachIncremental(
                    group, "photos:work_photos", "work_photos", workshopQuery("work_photos"),
                    activeUid, scope, onSyncUpdate,
                    mapper = { FirestoreDocumentMappers.toWorkPhoto(it) },
                    upsertChanged = { dao.upsertWorkPhotos(it) },
                    deleteRemovedIds = { dao.deleteWorkPhotosByIds(it) }
                )
            }

            SyncGroup.POS_COMMS -> {
                attachIncremental(
                    group, "pos:printer_receipt_settings", "printer_receipt_settings",
                    workshopQuery("printer_receipt_settings"), activeUid, scope, onSyncUpdate,
                    mapper = { FirestoreDocumentMappers.toPrinterReceiptSettings(it) },
                    upsertChanged = { items -> items.lastOrNull()?.let { posDao.upsertPrinterReceiptSettings(it) } }
                )
                attachIncremental(
                    group, "pos:whatsapp_templates", "whatsapp_templates",
                    workshopQuery("whatsapp_templates"), activeUid, scope, onSyncUpdate,
                    mapper = { FirestoreDocumentMappers.toWhatsAppTemplate(it) },
                    upsertChanged = { posDao.upsertWhatsAppTemplates(it) },
                    deleteRemovedIds = { posDao.deleteWhatsAppTemplatesByKeys(it) }
                )
                attachIncremental(
                    group, "pos:whatsapp_message_logs", "whatsapp_message_logs",
                    workshopQuery("whatsapp_message_logs"), activeUid, scope, onSyncUpdate,
                    mapper = { FirestoreDocumentMappers.toWhatsAppMessageLog(it) },
                    upsertChanged = { posDao.upsertWhatsAppMessageLogs(it) },
                    deleteRemovedIds = { posDao.deleteWhatsAppMessageLogsByIds(it) }
                )
                attachIncremental(
                    group, "pos:stage_progress_history", "stage_progress_history",
                    workshopQuery("stage_progress_history"), activeUid, scope, onSyncUpdate,
                    mapper = { FirestoreDocumentMappers.toStageProgressHistory(it) },
                    upsertChanged = { posDao.upsertStageProgressHistoryList(it) },
                    deleteRemovedIds = { posDao.deleteStageProgressHistoryByIds(it) }
                )
            }

            SyncGroup.FINANCE -> {
                if (role == AppRole.OWNER || role == AppRole.ADMIN) {
                    attachIncremental(
                        group, "fin:technician_earnings", "technician_earnings",
                        workshopQuery("technician_earnings"), activeUid, scope, onSyncUpdate,
                        mapper = { FirestoreDocumentMappers.toTechnicianEarning(it) },
                        upsertChanged = { dao.upsertEarnings(it) },
                        deleteRemovedIds = { dao.deleteEarningsByIds(it) }
                    )
                    attachIncremental(
                        group, "fin:payrolls", "payrolls",
                        workshopQuery("payrolls"), activeUid, scope, onSyncUpdate,
                        mapper = { FirestoreDocumentMappers.toPayroll(it) },
                        upsertChanged = { dao.upsertPayrolls(it) },
                        deleteRemovedIds = { dao.deletePayrollsByIds(it) }
                    )
                    attachIncremental(
                        group, "fin:payroll_payments", "payroll_payments",
                        workshopQuery("payroll_payments"), activeUid, scope, onSyncUpdate,
                        mapper = { FirestoreDocumentMappers.toPayrollPayment(it) },
                        upsertChanged = { dao.upsertPayrollPayments(it) },
                        deleteRemovedIds = { dao.deletePayrollPaymentsByIds(it) }
                    )
                    attachIncremental(
                        group, "fin:financial_adjustments", "financial_adjustments",
                        workshopQuery("financial_adjustments"), activeUid, scope, onSyncUpdate,
                        mapper = { FirestoreDocumentMappers.toFinancialAdjustment(it) },
                        upsertChanged = { dao.upsertFinancialAdjustments(it) },
                        deleteRemovedIds = { dao.deleteFinancialAdjustmentsByIds(it) }
                    )
                } else if (role == AppRole.TECHNICIAN && !linkedTechId.isNullOrBlank()) {
                    attachIncremental(
                        group, "fin:technician_earnings", "technician_earnings",
                        workshopQuery("technician_earnings").whereEqualTo("technicianId", linkedTechId),
                        activeUid, scope, onSyncUpdate,
                        mapper = { FirestoreDocumentMappers.toTechnicianEarning(it) },
                        upsertChanged = { dao.upsertEarnings(it) },
                        deleteRemovedIds = { dao.deleteEarningsByIds(it) }
                    )
                    attachIncremental(
                        group, "fin:payrolls", "payrolls",
                        workshopQuery("payrolls").whereEqualTo("technicianId", linkedTechId),
                        activeUid, scope, onSyncUpdate,
                        mapper = { FirestoreDocumentMappers.toPayroll(it) },
                        upsertChanged = { dao.upsertPayrolls(it) },
                        deleteRemovedIds = { dao.deletePayrollsByIds(it) }
                    )
                    attachIncremental(
                        group, "fin:payroll_payments", "payroll_payments",
                        workshopQuery("payroll_payments").whereEqualTo("technicianId", linkedTechId),
                        activeUid, scope, onSyncUpdate,
                        mapper = { FirestoreDocumentMappers.toPayrollPayment(it) },
                        upsertChanged = { dao.upsertPayrollPayments(it) },
                        deleteRemovedIds = { dao.deletePayrollPaymentsByIds(it) }
                    )
                    attachIncremental(
                        group, "fin:financial_adjustments", "financial_adjustments",
                        workshopQuery("financial_adjustments").whereEqualTo("technicianId", linkedTechId),
                        activeUid, scope, onSyncUpdate,
                        mapper = { FirestoreDocumentMappers.toFinancialAdjustment(it) },
                        upsertChanged = { dao.upsertFinancialAdjustments(it) },
                        deleteRemovedIds = { dao.deleteFinancialAdjustmentsByIds(it) }
                    )
                }
            }

            SyncGroup.AUDIT_ARCHIVE -> {
                if (role == AppRole.OWNER || role == AppRole.ADMIN) {
                    attachIncremental(
                        group, "audit:archive_batches", "archive_batches",
                        workshopQuery("archive_batches"), activeUid, scope, onSyncUpdate,
                        mapper = { FirestoreDocumentMappers.toArchiveBatch(it) },
                        upsertChanged = { dao.upsertArchiveBatches(it) },
                        deleteRemovedIds = { dao.deleteArchiveBatchesByIds(it) }
                    )
                    attachIncremental(
                        group, "audit:audit_logs", "audit_logs",
                        workshopQuery("audit_logs"), activeUid, scope, onSyncUpdate,
                        mapper = { FirestoreDocumentMappers.toAuditLog(it) },
                        upsertChanged = { dao.upsertAuditLogs(it) },
                        deleteRemovedIds = { dao.deleteAuditLogsByIds(it) }
                    )
                }
            }

            SyncGroup.OWNER_FINANCE -> {
                if (role == AppRole.OWNER) {
                    attachIncremental(
                        group, "owner:owner_operating_expenses", "owner_operating_expenses",
                        workshopQuery("owner_operating_expenses"), activeUid, scope, onSyncUpdate,
                        mapper = { FirestoreDocumentMappers.toOwnerOperatingExpense(it) },
                        upsertChanged = { ownerDao.upsertOperatingExpenses(it) },
                        deleteRemovedIds = { ownerDao.deleteOperatingExpensesByIds(it) }
                    )
                    attachIncremental(
                        group, "owner:owner_financial_targets", "owner_financial_targets",
                        workshopQuery("owner_financial_targets"), activeUid, scope, onSyncUpdate,
                        mapper = { FirestoreDocumentMappers.toOwnerFinancialTarget(it) },
                        upsertChanged = { items -> items.lastOrNull()?.let { ownerDao.upsertFinancialTarget(it) } }
                    )
                    attachIncremental(
                        group, "owner:financial_period_snapshots", "financial_period_snapshots",
                        workshopQuery("financial_period_snapshots"), activeUid, scope, onSyncUpdate,
                        mapper = { FirestoreDocumentMappers.toFinancialPeriodSnapshot(it) },
                        upsertChanged = { ownerDao.upsertFinancialSnapshots(it) },
                        deleteRemovedIds = { ownerDao.deleteFinancialSnapshotsByIds(it) }
                    )
                    attachIncremental(
                        group, "owner:owner_other_financial_entries", "owner_other_financial_entries",
                        workshopQuery("owner_other_financial_entries"), activeUid, scope, onSyncUpdate,
                        mapper = { FirestoreDocumentMappers.toOwnerOtherFinancialEntry(it) },
                        upsertChanged = { ownerDao.upsertOtherFinancialEntries(it) },
                        deleteRemovedIds = { ownerDao.deleteOtherFinancialEntriesByIds(it) }
                    )
                }
            }
        }
    }

    fun stopRealtimeSync() {
        syncJobs.values.forEach { it.cancel() }
        syncJobs.clear()
        groupKeys.clear()
        activeGroups.clear()
        syncedMember = null
        syncedMemberUid = null
        syncedRoleKey = null
        activeScope = null
        activeSyncCallback = null
    }

    // =========================================================================
    // 3. OWNER 6-ACCOUNT CENTRALIZED MANAGEMENT (1 OWNER + 1 ADMIN + 4 TECHS)
    // =========================================================================

    fun observeWorkshopMembers(ownerUid: String): Flow<List<WorkshopMember>> =
        firestore.collection("workshop_members")
            .whereEqualTo("workshopId", WorkshopCloudConstants.WORKSHOP_ID)
            .snapshots(MetadataChanges.INCLUDE)
            .map { snap ->
                snap.documents
                    .mapNotNull { FirestoreDocumentMappers.toWorkshopMember(it) }
                    .sortedWith(compareBy<WorkshopMember> {
                        when (it.appRole) {
                            AppRole.OWNER -> 0
                            AppRole.ADMIN -> 1
                            else -> 2
                        }
                    }.thenBy { it.slotCode })
            }
            .catch { error ->
                if (error is CancellationException) throw error
                if (auth.currentUser?.uid == ownerUid) {
                    handleFirestoreError(error, FirestoreOperationType.LIST, "workshop_members", auth)
                }
                emit(emptyList())
            }

    fun observeWorkshopInvites(ownerUid: String): Flow<List<WorkshopInvite>> =
        firestore.collection("workshop_invites")
            .whereEqualTo("workshopId", WorkshopCloudConstants.WORKSHOP_ID)
            .snapshots(MetadataChanges.INCLUDE)
            .map { snap ->
                snap.documents
                    .mapNotNull { FirestoreDocumentMappers.toWorkshopInvite(it) }
                    .sortedBy { it.slotCode }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                if (auth.currentUser?.uid == ownerUid) {
                    handleFirestoreError(error, FirestoreOperationType.LIST, "workshop_invites", auth)
                }
                emit(emptyList())
            }

    suspend fun inviteWorkshopAccount(
        actor: WorkshopMember,
        email: String,
        displayName: String,
        role: AppRole,
        slotCode: String,
        linkedTechnicianId: String?,
        currentMembers: List<WorkshopMember>,
        currentInvites: List<WorkshopInvite>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val uid = requireUid()
            require(actor.appRole == AppRole.OWNER) { "Hanya Owner yang dapat mengelola undangan akun." }
            require(role == AppRole.ADMIN || role == AppRole.TECHNICIAN) {
                "Role undangan hanya boleh Admin atau Teknisi."
            }
            val normalizedEmail = email.trim().lowercase(Locale.US)
            require(normalizedEmail.contains("@") && normalizedEmail.contains(".") && normalizedEmail.length >= 5) {
                "Masukkan alamat email Google yang valid."
            }
            require(normalizedEmail != WorkshopCloudConstants.OWNER_BOOTSTRAP_EMAIL) {
                "Email Owner utama sudah terdaftar otomatis."
            }
            val cleanName = displayName.trim()
            require(cleanName.isNotBlank()) { "Nama tampilan akun wajib diisi." }
            if (role == AppRole.TECHNICIAN) {
                require(!linkedTechnicianId.isNullOrBlank()) { "Pilih profil teknisi yang terhubung untuk akun Teknisi." }
            }

            // Enforce exact 6-account ceiling (1 Owner + 1 Admin + 4 Technicians)
            val activeMembers = currentMembers.filter { it.active }
            val pendingUnclaimedInvites = currentInvites.filter {
                it.active && it.claimedByUid.isNullOrBlank() && !it.email.equals(normalizedEmail, ignoreCase = true)
            }
            val totalReserved = activeMembers.size + pendingUnclaimedInvites.size
            require(totalReserved < WorkshopCloudConstants.MAX_ACTIVE_ACCOUNTS) {
                "Batas maksimal ${WorkshopCloudConstants.MAX_ACTIVE_ACCOUNTS} akun aktif ReShoes (1 Owner, 1 Admin, 4 Teknisi) telah tercapai."
            }

            if (role == AppRole.ADMIN) {
                val adminCount = activeMembers.count { it.appRole == AppRole.ADMIN } +
                    pendingUnclaimedInvites.count { it.appRole == AppRole.ADMIN }
                require(adminCount < WorkshopCloudConstants.MAX_ADMIN_ACCOUNTS) {
                    "Slot Admin sudah terisi penuh (maksimal 1 akun Admin aktif)."
                }
            } else {
                val techCount = activeMembers.count { it.appRole == AppRole.TECHNICIAN } +
                    pendingUnclaimedInvites.count { it.appRole == AppRole.TECHNICIAN }
                require(techCount < WorkshopCloudConstants.MAX_TECHNICIAN_ACCOUNTS) {
                    "Slot Teknisi sudah terisi penuh (maksimal 4 akun Teknisi aktif)."
                }
            }

            val inviteKey = WorkshopCloudConstants.sanitizeInviteKey(normalizedEmail)
            val inviteRef = firestore.collection("workshop_invites").document(inviteKey)
            val payload = mutableMapOf<String, Any>(
                "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                "email" to normalizedEmail,
                "displayName" to cleanName.take(80),
                "role" to role.name,
                "slotCode" to slotCode.trim().ifBlank { if (role == AppRole.ADMIN) "ADMIN" else "TEK-01" }.take(24),
                "active" to true,
                "createdByUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (role == AppRole.TECHNICIAN && !linkedTechnicianId.isNullOrBlank()) {
                payload["linkedTechnicianId"] = linkedTechnicianId
            }

            val batch = firestore.batch()
            batch.set(inviteRef, payload)
            batch.set(
                firestore.collection("audit_logs").document(newCloudId("log")),
                buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "ACCOUNT_INVITED",
                    entityType = "workshop_invites",
                    entityId = inviteKey,
                    details = "Owner mengundang $normalizedEmail ($cleanName) sebagai ${role.labelId} [$slotCode]"
                )
            )
            batch.commit().await()
            Unit
        }.onFailure { err ->
            if (err is CancellationException) throw err
            handleFirestoreError(err, FirestoreOperationType.WRITE, "workshop_invites", auth)
        }
    }

    suspend fun toggleMemberActive(
        actor: WorkshopMember,
        target: WorkshopMember,
        newActive: Boolean,
        currentMembers: List<WorkshopMember>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val uid = requireUid()
            require(actor.appRole == AppRole.OWNER) { "Hanya Owner yang dapat mengaktifkan/menonaktifkan akun." }
            require(target.appRole != AppRole.OWNER) { "Akun Owner utama tidak dapat dinonaktifkan." }

            if (newActive && !target.active) {
                val activeMembers = currentMembers.filter { it.active }
                require(activeMembers.size < WorkshopCloudConstants.MAX_ACTIVE_ACCOUNTS) {
                    "Maksimal 6 akun aktif. Nonaktifkan akun lain terlebih dahulu."
                }
                if (target.appRole == AppRole.ADMIN) {
                    require(activeMembers.count { it.appRole == AppRole.ADMIN } < WorkshopCloudConstants.MAX_ADMIN_ACCOUNTS) {
                        "Maksimal 1 akun Admin aktif."
                    }
                } else {
                    require(activeMembers.count { it.appRole == AppRole.TECHNICIAN } < WorkshopCloudConstants.MAX_TECHNICIAN_ACCOUNTS) {
                        "Maksimal 4 akun Teknisi aktif."
                    }
                }
            }

            val memberRef = firestore.collection("workshop_members").document(target.uid)
            val batch = firestore.batch()
            batch.update(
                memberRef,
                mapOf(
                    "active" to newActive,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                firestore.collection("audit_logs").document(newCloudId("log")),
                buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = if (newActive) "ACCOUNT_ACTIVATED" else "ACCOUNT_DEACTIVATED",
                    entityType = "workshop_members",
                    entityId = target.uid,
                    details = "Owner ${if (newActive) "mengaktifkan" else "menonaktifkan"} akun ${target.displayName} (${target.email})"
                )
            )
            batch.commit().await()
            Unit
        }.onFailure { err ->
            if (err is CancellationException) throw err
            handleFirestoreError(err, FirestoreOperationType.UPDATE, "workshop_members/${target.uid}", auth)
        }
    }

    suspend fun deleteWorkshopInvite(actor: WorkshopMember, invite: WorkshopInvite): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val uid = requireUid()
                require(actor.appRole == AppRole.OWNER) { "Hanya Owner yang dapat menghapus undangan." }
                val batch = firestore.batch()
                batch.delete(firestore.collection("workshop_invites").document(invite.id))
                batch.set(
                    firestore.collection("audit_logs").document(newCloudId("log")),
                    buildAuditMap(
                        actorUid = uid,
                        actorName = actor.displayName,
                        actorRole = actor.role,
                        action = "INVITE_REMOVED",
                        entityType = "workshop_invites",
                        entityId = invite.id,
                        details = "Owner mencabut undangan untuk ${invite.email} (${invite.slotCode})"
                    )
                )
                batch.commit().await()
                Unit
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, FirestoreOperationType.DELETE, "workshop_invites/${invite.id}", auth)
            }
        }

    suspend fun deleteWorkshopMember(actor: WorkshopMember, target: WorkshopMember): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val uid = requireUid()
                require(actor.appRole == AppRole.OWNER) { "Hanya Owner yang dapat menghapus akun anggota." }
                require(target.appRole != AppRole.OWNER) { "Akun Owner utama tidak dapat dihapus." }
                val batch = firestore.batch()
                batch.delete(firestore.collection("workshop_members").document(target.uid))
                if (!target.inviteKey.isNullOrBlank()) {
                    batch.delete(firestore.collection("workshop_invites").document(target.inviteKey))
                }
                batch.set(
                    firestore.collection("audit_logs").document(newCloudId("log")),
                    buildAuditMap(
                        actorUid = uid,
                        actorName = actor.displayName,
                        actorRole = actor.role,
                        action = "ACCOUNT_REMOVED",
                        entityType = "workshop_members",
                        entityId = target.uid,
                        details = "Owner menghapus akun ${target.displayName} (${target.email}) dari akses workshop"
                    )
                )
                batch.commit().await()
                Unit
            }.onFailure { err ->
                if (err is CancellationException) throw err
                handleFirestoreError(err, FirestoreOperationType.DELETE, "workshop_members/${target.uid}", auth)
            }
        }
}
