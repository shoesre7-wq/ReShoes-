package com.example.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppRole
import com.example.data.ArchiveBatch
import com.example.data.AssignmentStatus
import com.example.data.AuditLog
import com.example.data.DryRunResetSummary
import com.example.data.FinancialAdjustment
import com.example.data.FinancialPeriodFilter
import com.example.data.FinancialPeriodSnapshot
import com.example.data.CatalogInventoryResolver
import com.example.data.ImageStorageProvider
import com.example.data.InventoryItem
import com.example.data.InventoryMovement
import com.example.data.InventoryMovementType
import com.example.data.MasterServiceItem
import com.example.data.NewShoeInput
import com.example.data.OperatingExpense
import com.example.data.OpexCategoryCode
import com.example.data.OpexStatus
import com.example.data.Order
import com.example.data.OrderPhoto
import com.example.data.OrderStatus
import com.example.data.OtherFinancialEntry
import com.example.data.OtherFinancialType
import com.example.data.OwnerExpenseCategory
import com.example.data.OwnerFinancialRepository
import com.example.data.OwnerFinancialTarget
import com.example.data.PaidStatus
import com.example.data.Payroll
import com.example.data.PayrollPayment
import com.example.data.PayrollStatus
import com.example.data.PendingOrderPhoto
import com.example.data.PhotoType
import com.example.data.PinAccount
import com.example.data.PosOperationsRepository
import com.example.data.PosOrderBillingInput
import com.example.data.PrinterReceiptSettings
import com.example.data.QcInspection
import com.example.data.ReShoesFinanceRepository
import com.example.data.ReShoesRepository
import com.example.data.ServiceStageConfig
import com.example.data.ServiceTemplate
import com.example.data.Shoe
import com.example.data.ShoeStatus
import com.example.data.StageProgressHistory
import com.example.data.SystemSettings
import com.example.data.Technician
import com.example.data.TechnicianEarning
import com.example.data.WhatsAppDeliveryStatus
import com.example.data.WhatsAppMessageLog
import com.example.data.WhatsAppTemplate
import com.example.data.WorkAssignment
import com.example.data.WorkPhoto
import com.example.data.remote.BatchResetConfirmation
import com.example.data.remote.CloudMembershipState
import com.example.data.remote.CloudSyncState
import com.example.data.remote.CreatedOrderResult
import com.example.data.remote.DrivePingResult
import com.example.data.remote.FirebaseImageStorageManager
import com.example.data.remote.FirestoreCentralRepository
import com.example.data.remote.FirestoreInventoryAndCatalogWrites
import com.example.data.remote.FirestoreManagementWrites
import com.example.data.remote.FirestoreOperationalWrites
import com.example.data.remote.FirestoreOrderMaintenance
import com.example.data.remote.ImageUploadQueueState
import com.example.data.remote.MonthlyBatchResetResult
import com.example.data.remote.MonthlyOrderBatchResetUtility
import com.example.data.remote.MutationIdempotencyGuard
import com.example.data.remote.OrderDeletionResult
import com.example.data.remote.OrderPhotoUploadTask
import com.example.data.remote.OrderStatusChangeEvent
import com.example.data.remote.OrderStatusSyncRepository
import com.example.data.remote.OrderSyncCacheState
import com.example.data.remote.FirestorePayrollRawSnapshot
import com.example.data.remote.FirestorePayrollSummaryRepository
import com.example.data.remote.PayrollSummaryFetchState
import com.example.data.remote.SyncStage
import com.example.data.remote.WorkPhotoUploadTask
import com.example.data.remote.WorkshopInvite
import com.example.data.remote.WorkshopMember
import com.example.data.remote.isSessionExpiredError
import com.example.data.localfirst.CloudApplyOutcome
import com.example.data.localfirst.CloudToLocalSyncEngine
import com.example.data.localfirst.LocalFirstCatalogAndManagementRepository
import com.example.data.localfirst.LocalFirstOperationalRepository
import com.example.data.localfirst.LocalFirstSyncSummary
import com.example.data.localfirst.LocalSaveResult
import com.example.data.localfirst.OutboxSyncScheduler
import com.example.data.localfirst.evaluateLocalSyncSummary
import com.example.data.supabase.LocalDatabaseBackupSnapshot
import com.example.data.supabase.SupabaseDataValidationReport
import com.example.data.supabase.SupabaseGatewayStatus
import com.example.data.supabase.SupabaseApiResult
import com.example.data.supabase.SupabaseMigrationBatchReport
import com.example.data.supabase.SupabaseProductionQueueRepository
import com.example.data.supabase.SupabaseReconnectResult
import com.example.data.supabase.SupabaseRepositoryGateway
import com.example.domain.AiNarrativeUiState
import com.example.domain.FinancialCalculationEngine
import com.example.domain.OwnerAiFinancialAnalyst
import com.example.domain.OwnerFinancialAnalytics
import com.example.util.Formatters
import com.example.util.PreparedWorkPhoto
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar

data class DashboardKpis(
    val totalOrders: Int = 0,
    val totalShoes: Int = 0,
    val waitingCount: Int = 0,
    val inProgressCount: Int = 0,
    val pendingQcCount: Int = 0,
    val reworkCount: Int = 0,
    val completedShoesCount: Int = 0,
    val activeTechniciansCount: Int = 0,
    val totalEarningsRp: Long = 0L,
    val outstandingPayrollRp: Long = 0L,
    val totalPaidRp: Long = 0L,
    val qcPassRatePercent: Int = 100,
    val reworkRatePercent: Int = 0,
    val serviceMixCounts: Map<String, Int> = emptyMap()
)

data class EarningsSummary(
    val todayRp: Long = 0L,
    val weekRp: Long = 0L,
    val monthRp: Long = 0L,
    val unpaidRp: Long = 0L,
    val paidRp: Long = 0L,
    val totalRp: Long = 0L
)

data class ReShoesUiState(
    val isInitializing: Boolean = true,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val authErrorMessage: String? = null,
    // Centralized Cloud Auth, RBAC & Real-Time Sync State
    val cloudMembership: CloudMembershipState = CloudMembershipState.Loading,
    val activeMember: WorkshopMember? = null,
    val cloudSyncState: CloudSyncState = CloudSyncState(),
    val orderSyncState: OrderSyncCacheState = OrderSyncCacheState(),
    val recentOrderStatusEvents: List<OrderStatusChangeEvent> = emptyList(),
    val imageUploadState: ImageUploadQueueState = ImageUploadQueueState(),
    val sessionExpired: Boolean = false,
    val workshopMembers: List<WorkshopMember> = emptyList(),
    val workshopInvites: List<WorkshopInvite> = emptyList(),
    val inFlightMutations: Set<String> = emptySet(),
    // Compatible account projection so all existing UI screens work seamlessly
    val loggedInAccount: PinAccount? = null,
    val pinAccounts: List<PinAccount> = emptyList(),
    val settings: SystemSettings? = null,
    val technicians: List<Technician> = emptyList(),
    val serviceTemplates: List<ServiceTemplate> = emptyList(),
    val orders: List<Order> = emptyList(),
    val shoes: List<Shoe> = emptyList(),
    val assignments: List<WorkAssignment> = emptyList(),
    val photos: List<WorkPhoto> = emptyList(),
    val qcInspections: List<QcInspection> = emptyList(),
    val earnings: List<TechnicianEarning> = emptyList(),
    val payrolls: List<Payroll> = emptyList(),
    val payments: List<PayrollPayment> = emptyList(),
    val adjustments: List<FinancialAdjustment> = emptyList(),
    val archiveBatches: List<ArchiveBatch> = emptyList(),
    val auditLogs: List<AuditLog> = emptyList(),
    val selectedPayrollMonth: String = Formatters.currentPeriodMonth(),
    val selectedEarningsPeriod: String = "ALL",
    val lastDryRunSummary: DryRunResetSummary? = null,
    // Owner Financial Intelligence Module State (Strictly gated by isOwner)
    val ownerExpenseCategories: List<OwnerExpenseCategory> = emptyList(),
    val operatingExpenses: List<OperatingExpense> = emptyList(),
    val ownerFinancialTarget: OwnerFinancialTarget = OwnerFinancialTarget(),
    val financialSnapshots: List<FinancialPeriodSnapshot> = emptyList(),
    val otherFinancialEntries: List<OtherFinancialEntry> = emptyList(),
    val selectedFinancialFilter: FinancialPeriodFilter = FinancialPeriodFilter.THIS_MONTH,
    val customFinancialStartMillis: Long? = null,
    val customFinancialEndMillis: Long? = null,
    val aiNarrativeState: AiNarrativeUiState = AiNarrativeUiState.Idle,
    // Additive POS Photo, Thermal Printer/Receipt, WhatsApp & Stage History State
    val orderPhotos: List<OrderPhoto> = emptyList(),
    val printerReceiptSettings: PrinterReceiptSettings = PrinterReceiptSettings(),
    val whatsAppTemplates: List<WhatsAppTemplate> = emptyList(),
    val whatsAppMessageLogs: List<WhatsAppMessageLog> = emptyList(),
    val stageProgressHistory: List<StageProgressHistory> = emptyList(),
    val recentlyCreatedOrderNumber: String? = null,
    // Master Service Catalog (with manual material cost & inventory link) & Workshop Inventory
    val cloudCatalogItems: List<MasterServiceItem> = emptyList(),
    val cloudInventoryItems: List<InventoryItem> = emptyList(),
    val inventoryMovements: List<InventoryMovement> = emptyList(),
    // Live Firestore Payroll Summary Fetch State
    val payrollSummaryFetchState: PayrollSummaryFetchState = PayrollSummaryFetchState.Idle,
    val payrollSummaryLiveSnapshot: FirestorePayrollRawSnapshot? = null,
    // Supabase Cloud Migration & Offline Queue Gateway Status (safe standby until configured)
    val supabaseGatewayStatus: SupabaseGatewayStatus = SupabaseGatewayStatus(),
    // 6-State Local-First Transactional Outbox Summary
    val localFirstSyncSummary: LocalFirstSyncSummary = LocalFirstSyncSummary()
) {
    val effectiveCatalogItems: List<MasterServiceItem>
        get() = CatalogInventoryResolver.mergeCatalogItems(cloudCatalogItems)

    val activeCatalogItems: List<MasterServiceItem>
        get() = effectiveCatalogItems.filter { it.active }

    val effectiveInventoryItems: List<InventoryItem>
        get() = CatalogInventoryResolver.mergeInventoryItems(cloudInventoryItems)

    val lowStockInventoryItems: List<InventoryItem>
        get() = effectiveInventoryItems.filter { it.needsReorder }
    val currentUserId: String get() = loggedInAccount?.id ?: ""
    val currentUserName: String get() = loggedInAccount?.displayName ?: "ReShoes User"
    val currentUserEmail: String get() = activeMember?.email.orEmpty()
    val activeViewRole: AppRole get() = loggedInAccount?.appRole ?: AppRole.TECHNICIAN
    val isOwner: Boolean get() = activeViewRole == AppRole.OWNER
    val isAdmin: Boolean get() = activeViewRole == AppRole.ADMIN
    val isManager: Boolean get() = isOwner || isAdmin
    val isTechnician: Boolean get() = activeViewRole == AppRole.TECHNICIAN

    val currentTechnician: Technician?
        get() = loggedInAccount?.linkedTechnicianId?.let { id ->
            technicians.firstOrNull { it.id == id }
        }

    val activeOrders: List<Order> get() = orders.filter { !it.archived }
    val activeShoes: List<Shoe> get() = shoes.filter { !it.archived }
    val activeAssignments: List<WorkAssignment> get() = assignments.filter { !it.archived }

    val scopedEarnings: List<TechnicianEarning>
        get() = if (isTechnician) {
            val tid = loggedInAccount?.linkedTechnicianId
            if (tid.isNullOrBlank()) emptyList() else earnings.filter { it.technicianId == tid }
        } else earnings

    val scopedPayrolls: List<Payroll>
        get() = if (isTechnician) {
            val tid = loggedInAccount?.linkedTechnicianId
            if (tid.isNullOrBlank()) emptyList() else payrolls.filter { it.technicianId == tid }
        } else payrolls

    val kpis: DashboardKpis
        get() {
            val activeOrd = activeOrders
            val activeSh = activeShoes
            val activeAsg = activeAssignments
            val myTechId = loggedInAccount?.linkedTechnicianId
            val relevantAsg = if (isTechnician && !myTechId.isNullOrBlank()) {
                activeAsg.filter { it.technicianId == myTechId || it.status == AssignmentStatus.WAITING.name }
            } else activeAsg
            val relevantQc = if (isTechnician && !myTechId.isNullOrBlank()) {
                qcInspections.filter { it.technicianId == myTechId }
            } else qcInspections

            val totalQc = relevantQc.size
            val approvedQc = relevantQc.count { it.result == "APPROVED" }
            val rejectedQc = totalQc - approvedQc
            val qcPassRate = if (totalQc > 0) (approvedQc * 100) / totalQc else 100
            val reworkRate = if (totalQc > 0) (rejectedQc * 100) / totalQc else 0
            val mix = activeSh.groupingBy { it.serviceName }.eachCount()

            val myEarnings = scopedEarnings
            val myPayrolls = scopedPayrolls

            return DashboardKpis(
                totalOrders = activeOrd.size,
                totalShoes = activeSh.size,
                waitingCount = activeAsg.count { it.status == AssignmentStatus.WAITING.name },
                inProgressCount = relevantAsg.count {
                    it.status in listOf(AssignmentStatus.CLAIMED.name, AssignmentStatus.IN_PROGRESS.name)
                },
                pendingQcCount = relevantAsg.count { it.status == AssignmentStatus.PENDING_QC.name },
                reworkCount = relevantAsg.count { it.status == AssignmentStatus.REWORK.name },
                completedShoesCount = activeSh.count { it.status == ShoeStatus.COMPLETED.name },
                activeTechniciansCount = technicians.count { it.active },
                totalEarningsRp = myEarnings.sumOf { it.amountRp },
                outstandingPayrollRp = myPayrolls.sumOf { it.outstandingRp }.coerceAtLeast(
                    myEarnings.filter { it.paidStatus != PaidStatus.PAID.name }.sumOf { it.amountRp }
                ),
                totalPaidRp = myPayrolls.sumOf { it.totalPaidRp },
                qcPassRatePercent = qcPassRate,
                reworkRatePercent = reworkRate,
                serviceMixCounts = mix
            )
        }

    fun computeEarningsSummary(filterTechnicianId: String? = null): EarningsSummary {
        val base = scopedEarnings
        val list = if (filterTechnicianId.isNullOrBlank()) base
        else base.filter { it.technicianId == filterTechnicianId }

        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val startOfToday = cal.timeInMillis
        val startOfWeek = startOfToday - (6L * 24L * 3600L * 1000L)
        val currentMonth = Formatters.currentPeriodMonth()

        return EarningsSummary(
            todayRp = list.filter { it.earnedAtMillis >= startOfToday }.sumOf { it.amountRp },
            weekRp = list.filter { it.earnedAtMillis >= startOfWeek }.sumOf { it.amountRp },
            monthRp = list.filter { it.periodMonth == currentMonth }.sumOf { it.amountRp },
            unpaidRp = list.filter { it.paidStatus != PaidStatus.PAID.name }.sumOf { it.amountRp },
            paidRp = list.filter { it.paidStatus == PaidStatus.PAID.name }.sumOf { it.amountRp },
            totalRp = list.sumOf { it.amountRp }
        )
    }

    fun computeOwnerAnalytics(): OwnerFinancialAnalytics? {
        if (!isOwner) return null
        return FinancialCalculationEngine.computeFullAnalytics(
            orders = orders,
            shoes = shoes,
            earnings = earnings,
            operatingExpenses = operatingExpenses,
            otherEntries = otherFinancialEntries,
            qcInspections = qcInspections,
            target = ownerFinancialTarget,
            filter = selectedFinancialFilter,
            customStartMillis = customFinancialStartMillis,
            customEndMillis = customFinancialEndMillis
        )
    }
}

class ReShoesViewModel(
    private val appContext: Context,
    private val repository: ReShoesRepository,
    private val cloudRepo: FirestoreCentralRepository,
    private val isOnlineFlow: Flow<Boolean>,
    private val currentUser: FirebaseUser,
    private val orderStatusSyncRepo: OrderStatusSyncRepository = OrderStatusSyncRepository(
        firestore = cloudRepo.firestore,
        localDb = cloudRepo.localDb,
        auth = cloudRepo.auth
    )
) : ViewModel() {

    private val financeRepo = ReShoesFinanceRepository(repository)
    private val ownerFinanceRepo = OwnerFinancialRepository(repository)
    private val posOpsRepo = PosOperationsRepository(repository)
    private val opsWrites = FirestoreOperationalWrites(cloudRepo)
    private val mgmtWrites = FirestoreManagementWrites(cloudRepo, financeRepo)
    private val catalogInvWrites = FirestoreInventoryAndCatalogWrites(cloudRepo)
    private val orderMaintenance = FirestoreOrderMaintenance(cloudRepo)
    private val monthlyBatchResetUtility = MonthlyOrderBatchResetUtility(cloudRepo, orderMaintenance)
    private val payrollSummaryRepo = FirestorePayrollSummaryRepository(cloudRepo)
    private val supabaseGateway = SupabaseRepositoryGateway(localDb = cloudRepo.localDb)
    private val productionQueueRepo = SupabaseProductionQueueRepository(supabaseGateway)
    private val localOpsRepo = LocalFirstOperationalRepository(cloudRepo.localDb)
    private val localCatalogMgmtRepo = LocalFirstCatalogAndManagementRepository(cloudRepo.localDb)
    private val cloudToLocalSyncEngine = CloudToLocalSyncEngine(cloudRepo.localDb)
    private val aiFinancialAnalyst = OwnerAiFinancialAnalyst()
    private val imageStorageManager = FirebaseImageStorageManager(
        context = appContext,
        db = cloudRepo.firestore,
        roomDb = cloudRepo.localDb,
        scope = viewModelScope,
        onUploadFailure = { msg -> _snackbar.tryEmit(msg) },
        onSessionExpired = {
            _uiState.update {
                it.copy(
                    sessionExpired = true,
                    cloudSyncState = it.cloudSyncState.copy(stage = SyncStage.SESSION_EXPIRED)
                )
            }
        }
    )

    private var aiAnalysisJob: Job? = null
    private var membershipJob: Job? = null
    private var supabaseMembershipLinkJob: Job? = null
    private var ownerAccountJobs = mutableListOf<Job>()
    private var currentActiveRoute: String = "dashboard"
    private var lastLocalSaveDurationMs: Long? = null
    private var lastLocalSaveAtMillis: Long? = null
    private var supabaseLinkedUid: String? = null
    private val idempotencyGuard = MutationIdempotencyGuard(cooldownWindowMs = 2_000L)

    private val _uiState = MutableStateFlow(ReShoesUiState())
    val uiState: StateFlow<ReShoesUiState> = _uiState.asStateFlow()

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbar: SharedFlow<String> = _snackbar.asSharedFlow()

    init {
        bootstrapLocalCacheAndCloudSession()
    }

    private fun bootstrapLocalCacheAndCloudSession() {
        viewModelScope.launch {
            // Seed local reference metadata (OPEX categories, default fallback templates) without dummy transactions
            ownerFinanceRepo.ensureOwnerFinancialMasterInitialized()
            posOpsRepo.ensureDefaultsSeeded()
            OutboxSyncScheduler.ensurePeriodicSync(appContext)
            startLocalRoomObservers()
            observeConnectivity()
            observeImageUploadQueue()
            observeOrderStatusSync()
            observeSupabaseGateway()
            observeLocalFirstOutbox()
            startMembershipWatcher()
        }
    }

    private fun observeLocalFirstOutbox() {
        viewModelScope.launch {
            supabaseGateway.observePendingOperations()
                .catch { /* keep existing summary */ }
                .collect { ops ->
                    val state = _uiState.value
                    val summary = evaluateLocalSyncSummary(
                        operations = ops,
                        isOnline = state.cloudSyncState.isOnline,
                        isCloudConfigured = supabaseGateway.config.isConfigured,
                        hasConfirmedCloudSync = state.supabaseGatewayStatus.lastSyncedAtMillis != null ||
                            state.cloudSyncState.stage == SyncStage.SYNCED,
                        lastLocalSaveDurationMs = lastLocalSaveDurationMs,
                        lastLocalSaveAtMillis = lastLocalSaveAtMillis,
                        lastCloudSyncAtMillis = state.supabaseGatewayStatus.lastSyncedAtMillis
                    )
                    _uiState.update { it.copy(localFirstSyncSummary = summary) }
                }
        }
    }

    private fun observeSupabaseGateway() {
        viewModelScope.launch {
            supabaseGateway.status.collect { gwStatus ->
                _uiState.update { it.copy(supabaseGatewayStatus = gwStatus) }
            }
        }
        viewModelScope.launch {
            supabaseGateway.realtimeClient.connectionState.collect { rtState ->
                supabaseGateway.updateRealtimeState(rtState)
            }
        }
        viewModelScope.launch {
            supabaseGateway.realtimeClient.events.collect { event ->
                cloudToLocalSyncEngine.applyRealtimeEvent(event)
            }
        }
    }

    private fun observeOrderStatusSync() {
        viewModelScope.launch {
            orderStatusSyncRepo.syncState.collect { syncCache ->
                _uiState.update { it.copy(orderSyncState = syncCache) }
            }
        }
        viewModelScope.launch {
            orderStatusSyncRepo.statusChangeEvents.collect { event ->
                _uiState.update { state ->
                    state.copy(
                        recentOrderStatusEvents = (listOf(event) + state.recentOrderStatusEvents).take(20)
                    )
                }
                // Notify user in real time when another workshop account updates an order status
                if (event.changedByUid != null && event.changedByUid != currentUser.uid) {
                    _snackbar.tryEmit(
                        "Update Real-Time: ${event.orderNumber} (${event.previousStatus.labelId} -> ${event.newStatus.labelId})"
                    )
                }
            }
        }
    }

    private fun observeImageUploadQueue() {
        viewModelScope.launch {
            imageStorageManager.queueState.collect { queue ->
                _uiState.update { it.copy(imageUploadState = queue) }
            }
        }
    }

    fun onRouteChanged(route: String) {
        currentActiveRoute = route
        cloudRepo.updateActiveRoute(route)
    }

    fun retryFailedOrderPhoto(photo: OrderPhoto) {
        _snackbar.tryEmit("Mengunggah ulang foto ${photo.caption ?: photo.id}...")
        imageStorageManager.retryOrderPhoto(photo)
    }

    fun retryFailedWorkPhoto(photo: WorkPhoto) {
        _snackbar.tryEmit("Mengunggah ulang foto pekerjaan...")
        imageStorageManager.retryWorkPhoto(photo)
    }

    fun retryAllFailedUploads() {
        val state = _uiState.value
        val failedOrders = state.orderPhotos.count { it.isFailedUpload || it.isWaitingSync }
        val failedWork = state.photos.count { it.isFailedUpload || it.isWaitingSync }
        if (failedOrders + failedWork == 0) {
            _snackbar.tryEmit("Semua foto sudah tersinkronisasi.")
            return
        }
        _snackbar.tryEmit("Mencoba ulang upload ${failedOrders + failedWork} foto yang tertunda/gagal...")
        imageStorageManager.retryAllFailed(state.orderPhotos, state.photos)
    }

    private fun observeConnectivity() {
        viewModelScope.launch {
            isOnlineFlow.collect { online ->
                imageStorageManager.updateConnectivity(online)
                _uiState.update { state ->
                    val nextStage = if (!online) SyncStage.OFFLINE_CACHE else {
                        if (state.cloudSyncState.stage == SyncStage.OFFLINE_CACHE) SyncStage.SYNCED
                        else state.cloudSyncState.stage
                    }
                    state.copy(
                        cloudSyncState = state.cloudSyncState.copy(
                            isOnline = online,
                            stage = nextStage
                        )
                    )
                }
                if (online) {
                    val snap = _uiState.value
                    snap.activeMember?.let(::ensureSupabaseMembershipLinked)
                    imageStorageManager.resumeWaitingSyncOnReconnect(snap.orderPhotos, snap.photos)
                    OutboxSyncScheduler.enqueueImmediateSync(appContext)
                    supabaseGateway.flushPendingQueue(isOnline = true)
                }
            }
        }
    }

    fun startMembershipWatcher() {
        membershipJob?.cancel()
        detachOwnerAccountListeners()
        membershipJob = viewModelScope.launch {
            cloudRepo.resolveAndObserveMembership(currentUser).collect { membership ->
                when (membership) {
                    is CloudMembershipState.Loading -> {
                        _uiState.update {
                            it.copy(cloudMembership = membership, isInitializing = true)
                        }
                    }
                    is CloudMembershipState.Active -> {
                        val member = membership.member
                        imageStorageManager.updateActiveActor(member.displayName, member.role)
                        _uiState.update {
                            it.copy(
                                cloudMembership = membership,
                                activeMember = member,
                                loggedInAccount = member.toCompatAccount(),
                                isInitializing = false,
                                authErrorMessage = null
                            )
                        }
                        ensureSupabaseMembershipLinked(member)
                        orderStatusSyncRepo.startRealtimeOrderSync(
                            member = member,
                            scope = viewModelScope
                        ) { stage, lastSynced, err ->
                            _uiState.update { state ->
                                state.copy(
                                    sessionExpired = state.sessionExpired || stage == SyncStage.SESSION_EXPIRED,
                                    cloudSyncState = state.cloudSyncState.copy(
                                        stage = if (!state.cloudSyncState.isOnline && stage != SyncStage.SESSION_EXPIRED) SyncStage.OFFLINE_CACHE else stage,
                                        lastSyncedAtMillis = lastSynced ?: state.cloudSyncState.lastSyncedAtMillis,
                                        lastError = err ?: state.cloudSyncState.lastError
                                    )
                                )
                            }
                        }
                        cloudRepo.startRealtimeSync(
                            member = member,
                            scope = viewModelScope,
                            initialRoute = currentActiveRoute
                        ) { stage, count, lastSynced, err ->
                            _uiState.update { state ->
                                state.copy(
                                    sessionExpired = state.sessionExpired || stage == SyncStage.SESSION_EXPIRED,
                                    cloudSyncState = state.cloudSyncState.copy(
                                        stage = if (!state.cloudSyncState.isOnline && stage != SyncStage.SESSION_EXPIRED) SyncStage.OFFLINE_CACHE else stage,
                                        activeListenersCount = count + 1,
                                        lastSyncedAtMillis = lastSynced ?: state.cloudSyncState.lastSyncedAtMillis,
                                        lastError = err
                                    )
                                )
                            }
                        }
                        if (member.appRole == AppRole.OWNER) {
                            startOwnerAccountListeners(member.uid)
                        } else {
                            detachOwnerAccountListeners()
                        }
                    }
                    is CloudMembershipState.Deactivated -> {
                        supabaseLinkedUid = null
                        orderStatusSyncRepo.stopRealtimeOrderSync()
                        cloudRepo.stopRealtimeSync()
                        detachOwnerAccountListeners()
                        _uiState.update {
                            it.copy(
                                cloudMembership = membership,
                                activeMember = membership.member,
                                loggedInAccount = null,
                                isInitializing = false
                            )
                        }
                    }
                    is CloudMembershipState.Uninvited -> {
                        supabaseLinkedUid = null
                        orderStatusSyncRepo.stopRealtimeOrderSync()
                        cloudRepo.stopRealtimeSync()
                        detachOwnerAccountListeners()
                        _uiState.update {
                            it.copy(
                                cloudMembership = membership,
                                activeMember = null,
                                loggedInAccount = null,
                                isInitializing = false
                            )
                        }
                    }
                    is CloudMembershipState.Error -> {
                        _uiState.update {
                            it.copy(
                                cloudMembership = membership,
                                isInitializing = false,
                                errorMessage = membership.message
                            )
                        }
                    }
                }
            }
        }
    }

    private fun startOwnerAccountListeners(ownerUid: String) {
        if (ownerAccountJobs.isNotEmpty()) return
        ownerAccountJobs.add(
            viewModelScope.launch {
                cloudRepo.observeWorkshopMembers(ownerUid).collect { members ->
                    _uiState.update { it.copy(workshopMembers = members) }
                }
            }
        )
        ownerAccountJobs.add(
            viewModelScope.launch {
                cloudRepo.observeWorkshopInvites(ownerUid).collect { invites ->
                    _uiState.update { it.copy(workshopInvites = invites) }
                }
            }
        )
    }

    private fun detachOwnerAccountListeners() {
        ownerAccountJobs.forEach { it.cancel() }
        ownerAccountJobs.clear()
    }

    /**
     * Detaches all Firestore real-time snapshot listeners cleanly BEFORE FirebaseAuth.signOut()
     * so no PERMISSION_DENIED errors race during sign-out.
     */
    fun detachCloudListeners() {
        membershipJob?.cancel()
        membershipJob = null
        detachOwnerAccountListeners()
        orderStatusSyncRepo.stopRealtimeOrderSync()
        supabaseGateway.stopRealtime()
        cloudRepo.stopRealtimeSync()
        aiAnalysisJob?.cancel()
    }

    override fun onCleared() {
        detachCloudListeners()
        super.onCleared()
    }

    private fun startLocalRoomObservers() {
        observeFlow(repository.observeSystemSettings()) { settings ->
            if (settings != null) {
                imageStorageManager.updateStorageConfiguration(
                    provider = settings.storageProviderEnum,
                    driveWebAppUrl = settings.driveWebAppUrl
                )
            }
            _uiState.update { it.copy(settings = settings) }
        }
        observeFlow(repository.observeTechnicians()) { list ->
            _uiState.update { it.copy(technicians = list) }
        }
        observeFlow(repository.observeServiceTemplates()) { list ->
            _uiState.update { it.copy(serviceTemplates = list) }
        }
        observeFlow(repository.observeOrders()) { list ->
            _uiState.update { it.copy(orders = list) }
        }
        observeFlow(repository.observeShoes()) { list ->
            _uiState.update { it.copy(shoes = list) }
        }
        observeFlow(repository.observeAssignments()) { list ->
            _uiState.update { it.copy(assignments = list) }
        }
        observeFlow(repository.observeWorkPhotos()) { list ->
            _uiState.update { it.copy(photos = list) }
        }
        observeFlow(repository.observeQcInspections()) { list ->
            _uiState.update { it.copy(qcInspections = list) }
        }
        observeFlow(repository.observeEarnings()) { list ->
            _uiState.update { it.copy(earnings = list) }
        }
        observeFlow(repository.observePayrolls()) { list ->
            _uiState.update { it.copy(payrolls = list) }
        }
        observeFlow(repository.observePayrollPayments()) { list ->
            _uiState.update { it.copy(payments = list) }
        }
        observeFlow(repository.observeFinancialAdjustments()) { list ->
            _uiState.update { it.copy(adjustments = list) }
        }
        observeFlow(repository.observeArchiveBatches()) { list ->
            _uiState.update { it.copy(archiveBatches = list) }
        }
        observeFlow(repository.observeAuditLogs()) { list ->
            _uiState.update { it.copy(auditLogs = list) }
        }
        observeFlow(ownerFinanceRepo.observeExpenseCategories()) { list ->
            _uiState.update { it.copy(ownerExpenseCategories = list) }
        }
        observeFlow(ownerFinanceRepo.observeOperatingExpenses()) { list ->
            _uiState.update { it.copy(operatingExpenses = list) }
        }
        observeFlow(ownerFinanceRepo.observeDefaultTarget()) { target ->
            if (target != null) _uiState.update { it.copy(ownerFinancialTarget = target) }
        }
        observeFlow(ownerFinanceRepo.observeSnapshots()) { list ->
            _uiState.update { it.copy(financialSnapshots = list) }
        }
        observeFlow(ownerFinanceRepo.observeOtherFinancialEntries()) { list ->
            _uiState.update { it.copy(otherFinancialEntries = list) }
        }
        observeFlow(posOpsRepo.observeOrderPhotos()) { list ->
            _uiState.update { it.copy(orderPhotos = list) }
        }
        observeFlow(posOpsRepo.observePrinterReceiptSettings()) { cfg ->
            if (cfg != null) _uiState.update { it.copy(printerReceiptSettings = cfg) }
        }
        observeFlow(posOpsRepo.observeWhatsAppTemplates()) { list ->
            _uiState.update { it.copy(whatsAppTemplates = list) }
        }
        observeFlow(posOpsRepo.observeWhatsAppMessageLogs()) { list ->
            _uiState.update { it.copy(whatsAppMessageLogs = list) }
        }
        observeFlow(posOpsRepo.observeStageProgressHistory()) { list ->
            _uiState.update { it.copy(stageProgressHistory = list) }
        }
        val catalogInvDao = cloudRepo.localDb.inventoryAndCatalogDao()
        observeFlow(catalogInvDao.observeCatalogItems()) { entities ->
            _uiState.update { it.copy(cloudCatalogItems = entities.map { e -> e.toDomain() }) }
        }
        observeFlow(catalogInvDao.observeInventoryItems()) { entities ->
            _uiState.update { it.copy(cloudInventoryItems = entities.map { e -> e.toDomain() }) }
        }
        observeFlow(catalogInvDao.observeInventoryMovements()) { entities ->
            _uiState.update { it.copy(inventoryMovements = entities.map { e -> e.toDomain() }) }
        }
    }

    private fun <T> observeFlow(source: Flow<T>, onValue: (T) -> Unit) {
        viewModelScope.launch {
            source
                .catch { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.localizedMessage ?: "Gagal memuat cache lokal")
                    }
                }
                .collect { value -> onValue(value) }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun setSelectedPayrollMonth(month: String) {
        _uiState.update { it.copy(selectedPayrollMonth = month) }
    }

    private fun launchCloudAction(
        mutationKey: String,
        successMsg: (Any?) -> String? = { null },
        block: suspend () -> Result<Any?>
    ) {
        if (!idempotencyGuard.tryAcquire(mutationKey)) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    errorMessage = null,
                    inFlightMutations = it.inFlightMutations + mutationKey
                )
            }
            var succeeded = false
            val result = try {
                val res = block()
                succeeded = res.isSuccess
                res
            } finally {
                idempotencyGuard.release(mutationKey, succeeded = succeeded)
                _uiState.update {
                    val remaining = it.inFlightMutations - mutationKey
                    it.copy(
                        isBusy = remaining.isNotEmpty(),
                        inFlightMutations = remaining
                    )
                }
            }
            result.onSuccess { data ->
                successMsg(data)?.let { _snackbar.tryEmit(it) }
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Gagal menyimpan perubahan ke database pusat"
                val expired = isSessionExpiredError(err)
                _uiState.update {
                    it.copy(
                        errorMessage = msg,
                        sessionExpired = it.sessionExpired || expired,
                        cloudSyncState = if (expired) it.cloudSyncState.copy(stage = SyncStage.SESSION_EXPIRED, lastError = msg) else it.cloudSyncState
                    )
                }
                _snackbar.tryEmit(msg)
            }
        }
    }

    /**
     * Local-First write executor:
     * 1. Commits atomically into Room v7 + `pending_sync_operations` outbox (target <= 300ms).
     * 2. Immediately returns UI confirmation without waiting for network/cloud latency.
     * 3. Schedules durable Android WorkManager sync (`OutboxSyncScheduler.enqueueImmediateSync`)
     *    plus non-blocking background flush when online.
     */
    private fun <T> launchLocalFirstAction(
        mutationKey: String,
        successMsg: (LocalSaveResult<T>) -> String? = { null },
        block: suspend () -> LocalSaveResult<T>
    ) {
        if (!idempotencyGuard.tryAcquire(mutationKey)) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    errorMessage = null,
                    inFlightMutations = it.inFlightMutations + mutationKey
                )
            }
            var succeeded = false
            val outcome = try {
                val res = block()
                succeeded = true
                Result.success(res)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                Result.failure(err)
            } finally {
                idempotencyGuard.release(mutationKey, succeeded = succeeded)
                _uiState.update {
                    val remaining = it.inFlightMutations - mutationKey
                    it.copy(
                        isBusy = remaining.isNotEmpty(),
                        inFlightMutations = remaining
                    )
                }
            }
            outcome.onSuccess { saved ->
                lastLocalSaveDurationMs = saved.localSaveDurationMs
                lastLocalSaveAtMillis = System.currentTimeMillis()
                successMsg(saved)?.let { _snackbar.tryEmit(it) }
                // Trigger durable WorkManager + non-blocking background flush
                OutboxSyncScheduler.enqueueImmediateSync(appContext)
                if (_uiState.value.cloudSyncState.isOnline && supabaseGateway.config.isConfigured) {
                    viewModelScope.launch {
                        supabaseGateway.flushPendingQueue(isOnline = true)
                    }
                }
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Gagal menyimpan perubahan di perangkat"
                _uiState.update { it.copy(errorMessage = msg) }
                _snackbar.tryEmit(msg)
            }
        }
    }

    private fun ensureSupabaseMembershipLinked(member: WorkshopMember) {
        if (!supabaseGateway.config.isConfigured ||
            !_uiState.value.cloudSyncState.isOnline ||
            supabaseLinkedUid == currentUser.uid ||
            supabaseMembershipLinkJob?.isActive == true
        ) return

        supabaseMembershipLinkJob = viewModelScope.launch {
            try {
                if (!currentUser.isEmailVerified) {
                    throw SecurityException("Email Firebase harus terverifikasi untuk mengaktifkan antrean Supabase.")
                }
                when (val result = productionQueueRepo.linkCurrentMembership()) {
                    is SupabaseApiResult.Success -> {
                        supabaseLinkedUid = currentUser.uid
                        when (val snapshot = productionQueueRepo.fetchActiveAssignments(member.role)) {
                            is SupabaseApiResult.Success -> snapshot.data.forEach { row ->
                                cloudToLocalSyncEngine.applyRealtimeEvent(
                                    com.example.data.supabase.SupabaseRealtimeEvent(
                                        table = "work_assignments",
                                        eventType = "UPDATE",
                                        newRecord = row,
                                        oldRecord = null,
                                        commitTimestamp = row["updated_at"]?.toString()
                                    )
                                )
                            }
                            is SupabaseApiResult.Conflict -> throw IllegalStateException(snapshot.message)
                            is SupabaseApiResult.PermissionDenied -> throw SecurityException(snapshot.message)
                            is SupabaseApiResult.Failure -> throw IllegalStateException(snapshot.message)
                        }
                        supabaseGateway.startRealtimeIfConfigured(
                            scope = viewModelScope,
                            userRole = member.role
                        )
                    }
                    is SupabaseApiResult.Conflict -> throw IllegalStateException(result.message)
                    is SupabaseApiResult.PermissionDenied -> throw SecurityException(result.message)
                    is SupabaseApiResult.Failure -> throw IllegalStateException(result.message)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val message = error.localizedMessage ?: "Gagal menghubungkan akun ke antrean Supabase."
                _uiState.update { it.copy(errorMessage = message) }
                _snackbar.tryEmit(message)
            }
        }
    }

    private fun launchProductionQueueAction(
        mutationKey: String,
        successMessage: String,
        onSuccess: () -> Unit = {},
        action: suspend () -> SupabaseApiResult<Any?>
    ) {
        if (!supabaseGateway.config.isConfigured) {
        _snackbar.tryEmit("Antrean produksi server belum dikonfigurasi pada perangkat ini.")
        return
        }
        if (!_uiState.value.cloudSyncState.isOnline) {
        _snackbar.tryEmit("Aksi antrean memerlukan koneksi. Data lokal tetap tersedia, tetapi status server belum diubah.")
        return
        }
        if (_uiState.value.activeMember == null) {
        _snackbar.tryEmit("Keanggotaan workshop aktif diperlukan untuk mengubah antrean.")
        return
        }
        if (!idempotencyGuard.tryAcquire(mutationKey)) return

        viewModelScope.launch {
        _uiState.update {
            it.copy(
                errorMessage = null,
                inFlightMutations = it.inFlightMutations + mutationKey
            )
            }
        var succeeded = false
        try {
            if (!currentUser.isEmailVerified) {
                throw SecurityException("Akun Firebase harus memiliki email terverifikasi untuk mengakses antrean.")
                }
            if (supabaseLinkedUid != currentUser.uid) {
                when (val link = productionQueueRepo.linkCurrentMembership()) {
                    is SupabaseApiResult.Success -> {
                        supabaseLinkedUid = currentUser.uid
                        supabaseGateway.startRealtimeIfConfigured(
                            scope = viewModelScope,
                            userRole = _uiState.value.activeMember?.role ?: AppRole.TECHNICIAN.name
                        )
                    }
                    is SupabaseApiResult.Conflict -> throw IllegalStateException(link.message)
                    is SupabaseApiResult.PermissionDenied -> throw SecurityException(link.message)
                    is SupabaseApiResult.Failure -> throw IllegalStateException(link.message)
                }
            }

            val payload = when (val result = action()) {
                is SupabaseApiResult.Success -> result.data
                is SupabaseApiResult.Conflict -> throw IllegalStateException(result.message)
                is SupabaseApiResult.PermissionDenied -> throw SecurityException(result.message)
                is SupabaseApiResult.Failure -> throw IllegalStateException(result.message)
            }
            val row = when (payload) {
                is Map<*, *> -> payload.entries.associate { (key, value) -> key.toString() to value }
                is List<*> -> (payload.firstOrNull() as? Map<*, *>)
                    ?.entries
                    ?.associate { (key, value) -> key.toString() to value }
                else -> null
            } ?: throw IllegalStateException(
                "Server mungkin sudah menerima aksi, tetapi respons antrean tidak valid. Sinkronkan ulang sebelum mencoba lagi."
            )

            if (cloudToLocalSyncEngine.applyAuthoritativeQueueRecord(row) != CloudApplyOutcome.APPLIED) {
                throw IllegalStateException(
                    "Server menerima aksi, tetapi status antrean belum tersimpan di perangkat. Sinkronkan ulang."
                )
            }
            succeeded = true
            onSuccess()
            _snackbar.tryEmit(successMessage)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val message = error.localizedMessage ?: "Aksi antrean gagal."
            _uiState.update { it.copy(errorMessage = message) }
            _snackbar.tryEmit(message)
        } finally {
            idempotencyGuard.release(mutationKey, succeeded = succeeded)
            _uiState.update {
                val remaining = it.inFlightMutations - mutationKey
                it.copy(
                    isBusy = remaining.isNotEmpty(),
                    inFlightMutations = remaining
                )
            }
            }
        }
    }

    private fun requireActor(): PinAccount? {
        val acc = _uiState.value.loggedInAccount
        if (acc == null) {
            _snackbar.tryEmit("Sesi akun aktif diperlukan untuk melakukan aksi ini.")
        }
        return acc
    }

    // --- Owner 6-Account Management ---
    fun inviteWorkshopAccount(
        email: String,
        displayName: String,
        role: AppRole,
        slotCode: String,
        linkedTechnicianId: String?,
        onSuccess: () -> Unit = {}
    ) {
        val owner = _uiState.value.activeMember ?: return
        launchCloudAction(
            mutationKey = "invite_${email.trim().lowercase()}",
            successMsg = {
                onSuccess()
                "Undangan untuk ${email.trim()} berhasil dibuat. Minta pengguna masuk dengan akun Google tersebut."
            }
        ) {
            cloudRepo.inviteWorkshopAccount(
                actor = owner,
                email = email,
                displayName = displayName,
                role = role,
                slotCode = slotCode,
                linkedTechnicianId = linkedTechnicianId,
                currentMembers = _uiState.value.workshopMembers,
                currentInvites = _uiState.value.workshopInvites
            )
        }
    }

    fun toggleWorkshopMemberActive(target: WorkshopMember, newActive: Boolean) {
        val owner = _uiState.value.activeMember ?: return
        launchCloudAction(
            mutationKey = "toggle_member_${target.uid}",
            successMsg = {
                if (newActive) "Akun ${target.displayName} diaktifkan kembali"
                else "Akun ${target.displayName} dinonaktifkan secara real-time"
            }
        ) {
            cloudRepo.toggleMemberActive(owner, target, newActive, _uiState.value.workshopMembers)
        }
    }

    fun deleteWorkshopInvite(invite: WorkshopInvite) {
        val owner = _uiState.value.activeMember ?: return
        launchCloudAction(
            mutationKey = "del_invite_${invite.id}",
            successMsg = { "Undangan ${invite.email} dicabut" }
        ) {
            cloudRepo.deleteWorkshopInvite(owner, invite)
        }
    }

    fun deleteWorkshopMember(target: WorkshopMember) {
        val owner = _uiState.value.activeMember ?: return
        launchCloudAction(
            mutationKey = "del_member_${target.uid}",
            successMsg = { "Akun ${target.displayName} dihapus dari akses workshop" }
        ) {
            cloudRepo.deleteWorkshopMember(owner, target)
        }
    }

    // --- POS Orders & Photos (Local-First Instant Save -> Async Outbox + Photo Upload) ---
    fun createOrder(
        customerName: String,
        customerPhone: String,
        notes: String,
        deadlineMillis: Long,
        shoeInputs: List<NewShoeInput>,
        billing: PosOrderBillingInput = PosOrderBillingInput(),
        appContext: Context? = null,
        initialPhotos: List<PendingOrderPhoto> = emptyList(),
        onSuccess: (String) -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "create_order",
            successMsg = { saved ->
                val created = saved.data
                val orderNum = created.orderNumber
                if (orderNum.isNotBlank()) {
                    _uiState.update { it.copy(recentlyCreatedOrderNumber = orderNum) }
                    onSuccess(orderNum)
                }
                val tasks = created.uploadTasks
                val invSummary = created.inventoryDeductionSummary?.takeIf { it.isNotBlank() }
                val baseMsg = if (tasks.isNotEmpty()) {
                    imageStorageManager.enqueueOrderPhotos(tasks)
                    "Order $orderNum tersimpan di perangkat (${saved.localSaveDurationMs}ms) • Menunggu sinkronisasi (${tasks.size} foto)"
                } else {
                    "Order $orderNum tersimpan di perangkat (${saved.localSaveDurationMs}ms) • Menunggu sinkronisasi"
                }
                if (invSummary != null) "$baseMsg • $invSummary" else baseMsg
            }
        ) {
            localOpsRepo.createOrderWithShoes(
                context = appContext ?: this.appContext,
                customerName = customerName,
                customerPhone = customerPhone,
                notes = notes,
                deadlineMillis = deadlineMillis,
                shoeInputs = shoeInputs,
                billing = billing,
                pendingPhotos = initialPhotos,
                templates = _uiState.value.serviceTemplates,
                catalogItems = _uiState.value.effectiveCatalogItems,
                actor = actor
            )
        }
    }

    fun clearRecentlyCreatedOrderNumber() {
        _uiState.update { it.copy(recentlyCreatedOrderNumber = null) }
    }

    /**
     * Updates an order's status Local-First (instant Room commit + Outbox queue + WorkManager sync).
     */
    fun updateOrderStatus(
        orderId: String,
        targetStatus: OrderStatus,
        reason: String = "",
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "order_status_${orderId}_${targetStatus.name}",
            successMsg = { saved ->
                onSuccess()
                "Status ${saved.data.orderNumber} -> ${targetStatus.labelId} tersimpan di perangkat • Menunggu sinkronisasi"
            }
        ) {
            localOpsRepo.updateOrderStatus(
                orderId = orderId,
                targetStatus = targetStatus,
                actor = actor,
                note = reason
            )
        }
    }

    fun addPhotosToOrder(
        context: Context,
        order: Order,
        shoeId: String?,
        pendingPhotos: List<PendingOrderPhoto>,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "add_photos_${order.id}_${shoeId ?: "order"}",
            successMsg = { saved ->
                val tasks = saved.data
                if (tasks.isNotEmpty()) {
                    imageStorageManager.enqueueOrderPhotos(tasks)
                }
                onSuccess()
                "${tasks.size} foto tersimpan di perangkat • Upload cloud berjalan di latar belakang"
            }
        ) {
            localOpsRepo.addPhotosToOrder(
                context = context,
                orderId = order.id,
                orderNumber = order.orderNumber,
                pendingPhotos = pendingPhotos,
                actor = actor
            )
        }
    }

    fun savePrinterReceiptSettings(settings: PrinterReceiptSettings, onSuccess: () -> Unit = {}) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "save_printer_settings",
            successMsg = {
                onSuccess()
                "Pengaturan printer & kwitansi tersimpan di perangkat • Menunggu sinkronisasi"
            }
        ) {
            localCatalogMgmtRepo.savePrinterReceiptSettings(settings, actor)
        }
    }

    fun saveWhatsAppTemplate(template: WhatsAppTemplate, onSuccess: () -> Unit = {}) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "save_wa_${template.templateKey}",
            successMsg = {
                onSuccess()
                "Template WhatsApp '${template.title}' tersimpan di perangkat • Menunggu sinkronisasi"
            }
        ) {
            localCatalogMgmtRepo.saveWhatsAppTemplate(template, actor)
        }
    }

    fun recordWhatsAppMessageLog(
        eventKey: String,
        orderId: String,
        orderNumber: String,
        shoeId: String?,
        stageCode: String?,
        templateKey: String,
        recipientPhone: String,
        messageBody: String,
        attachmentPath: String?,
        status: WhatsAppDeliveryStatus,
        isResend: Boolean,
        errorMessage: String? = null,
        toastMessage: String? = null
    ) {
        val actor = requireActor() ?: return
        viewModelScope.launch {
            runCatching {
                localCatalogMgmtRepo.recordWhatsAppLog(
                    eventKey = eventKey,
                    orderId = orderId,
                    orderNumber = orderNumber,
                    shoeId = shoeId,
                    stageCode = stageCode,
                    templateKey = templateKey,
                    recipientPhone = recipientPhone,
                    messageBody = messageBody,
                    attachmentPath = attachmentPath,
                    status = status,
                    isResend = isResend,
                    errorMessage = errorMessage,
                    actor = actor
                )
            }.onSuccess {
                OutboxSyncScheduler.enqueueImmediateSync(appContext)
            }
            if (!toastMessage.isNullOrBlank()) {
                _snackbar.tryEmit(toastMessage)
            }
        }
    }

    fun recordOrderPosPayment(
        order: Order,
        additionalAmountRp: Long,
        paymentMethod: String,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "pos_pay_${order.id}",
            successMsg = {
                onSuccess()
                "Pembayaran ${Formatters.formatRupiah(additionalAmountRp)} untuk ${order.orderNumber} tersimpan di perangkat • Menunggu sinkronisasi"
            }
        ) {
            localOpsRepo.recordOrderPosPayment(
                orderId = order.id,
                additionalPaymentRp = additionalAmountRp,
                paymentMethod = paymentMethod,
                actor = actor
            )
        }
    }

    fun updateShoeFinancials(
        shoe: Shoe,
        posPriceRp: Long,
        directMaterialCostRp: Long,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "shoe_fin_${shoe.id}",
            successMsg = {
                onSuccess()
                "Harga & biaya bahan ${shoe.shoeCode} tersimpan di perangkat • Menunggu sinkronisasi"
            }
        ) {
            localOpsRepo.updateShoeFinancials(
                shoeId = shoe.id,
                posPriceRp = posPriceRp,
                directMaterialCostRp = directMaterialCostRp,
                actor = actor
            )
        }
    }

    // --- Task Claim, Progress & QC (server-authoritative queue) ---
    fun claimAssignment(assignment: WorkAssignment, technician: Technician) {
        if (requireActor() == null) return
        launchProductionQueueAction(
            mutationKey = "queue_claim_${assignment.id}",
            successMessage = "${assignment.shoeCode} (${assignment.stageName}) berhasil diambil oleh ${technician.name}.",
            action = { productionQueueRepo.claim(assignment.id, technician) }
        )
    }

    fun startAssignment(assignment: WorkAssignment) {
        if (requireActor() == null) return
        launchProductionQueueAction(
            mutationKey = "queue_start_${assignment.id}",
            successMessage = "Pengerjaan ${assignment.shoeCode} - ${assignment.stageName} dimulai.",
            action = { productionQueueRepo.start(assignment.id) }
        )
    }

    fun uploadWorkPhoto(
        assignment: WorkAssignment,
        photoType: PhotoType,
        preparedPhoto: PreparedWorkPhoto,
        caption: String
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "photo_${assignment.id}_${photoType.name}",
            successMsg = { saved ->
                imageStorageManager.enqueueWorkPhoto(saved.data)
                "${photoType.labelId} tersimpan di perangkat • Upload cloud berjalan di latar belakang"
            }
        ) {
            localOpsRepo.saveLocalWorkPhoto(
                context = appContext,
                assignmentId = assignment.id,
                photoType = photoType,
                prepared = preparedPhoto,
                caption = caption,
                actor = actor
            )
        }
    }

    fun submitToQc(
        assignment: WorkAssignment,
        workResult: String,
        workNotes: String,
        onSuccess: () -> Unit = {}
    ) {
        if (requireActor() == null) return
        launchProductionQueueAction(
            mutationKey = "queue_submit_${assignment.id}",
            successMessage = "${assignment.shoeCode} (${assignment.stageName}) dikirim ke Quality Control.",
            onSuccess = onSuccess,
            action = {
                productionQueueRepo.submit(
                    assignmentId = assignment.id,
                    workResult = workResult,
                    workNotes = workNotes
                )
            }
        )
    }

    fun reassignAssignment(assignment: WorkAssignment, newTech: Technician, reason: String) {
        if (requireActor() == null) return
        launchProductionQueueAction(
            mutationKey = "queue_reassign_${assignment.id}",
            successMessage = "Tugas ${assignment.shoeCode} dipindahkan ke ${newTech.name}.",
            action = { productionQueueRepo.reassign(assignment.id, newTech, reason) }
        )
    }

    fun processQcInspection(
        assignment: WorkAssignment,
        inspectorId: String,
        inspectorName: String,
        approved: Boolean,
        notes: String,
        rejectionReason: String,
        evidencePhoto: PreparedWorkPhoto?,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        var pendingPhoto: WorkPhotoUploadTask? = null
        launchProductionQueueAction(
            mutationKey = "queue_qc_${assignment.id}",
            successMessage = if (approved) {
                "QC disetujui. Upah ${Formatters.formatRupiah(assignment.wageSnapshotRp)} dicatat oleh server."
            } else {
                "QC ditolak. Tugas dikembalikan ke antrean perbaikan."
            },
            onSuccess = {
                pendingPhoto?.let(imageStorageManager::enqueueWorkPhoto)
                onSuccess()
            },
            action = {
                if (evidencePhoto != null) {
                    pendingPhoto = localOpsRepo.saveLocalWorkPhoto(
                        context = appContext,
                        assignmentId = assignment.id,
                        photoType = PhotoType.QC_EVIDENCE,
                        prepared = evidencePhoto,
                        caption = if (approved) "Bukti QC Disetujui" else "Bukti QC Rework",
                        actor = actor
                    ).data
                }
                productionQueueRepo.review(
                    assignmentId = assignment.id,
                    approved = approved,
                    notes = notes,
                    rejectionReason = rejectionReason,
                    evidencePhotoId = pendingPhoto?.photoId
                )
            }
        )
    }

    // --- Master Templates, Technicians, Settings, Payroll, Archive ---
    fun saveServiceTemplate(
        template: ServiceTemplate,
        name: String,
        description: String,
        stages: List<ServiceStageConfig>,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "tpl_${template.id}",
            successMsg = {
                onSuccess()
                "Template $name (v${template.version + 1}) tersimpan di perangkat • Menunggu sinkronisasi"
            }
        ) {
            localCatalogMgmtRepo.saveServiceTemplateVersion(
                existing = template,
                code = template.code,
                name = name,
                description = description,
                stages = stages,
                actor = actor
            )
        }
    }

    fun createCustomServiceTemplate(
        name: String,
        description: String,
        baseServiceCode: com.example.data.ServiceCode,
        stages: List<ServiceStageConfig>,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "tpl_create_${name.trim().lowercase()}",
            successMsg = {
                onSuccess()
                "Layanan baru '$name' tersimpan di perangkat • Menunggu sinkronisasi"
            }
        ) {
            localCatalogMgmtRepo.saveServiceTemplateVersion(
                existing = null,
                code = baseServiceCode.name,
                name = name.trim().take(80),
                description = description.trim().take(300).ifBlank { null },
                stages = stages,
                actor = actor
            )
        }
    }

    fun saveTechnician(
        existingId: String?,
        name: String,
        phone: String,
        roleTitle: AppRole,
        skills: List<String>,
        maxActiveTasks: Long,
        active: Boolean,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "save_tech_${existingId ?: "new"}",
            successMsg = {
                onSuccess()
                if (existingId == null) "Profil teknisi $name tersimpan di perangkat • Menunggu sinkronisasi"
                else "Profil $name diperbarui di perangkat • Menunggu sinkronisasi"
            }
        ) {
            localCatalogMgmtRepo.saveTechnician(
                existingId = existingId,
                name = name,
                phone = phone,
                roleTitle = roleTitle.labelId,
                skills = skills,
                active = active,
                maxActiveTasks = maxActiveTasks,
                actor = actor
            )
        }
    }

    fun updateSettings(shopName: String, maxActiveTasks: Long, cycleMonths: Long) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "save_settings",
            successMsg = { "Pengaturan workshop tersimpan di perangkat • Menunggu sinkronisasi" }
        ) {
            localCatalogMgmtRepo.updateSystemSettings(shopName, maxActiveTasks, cycleMonths, actor)
        }
    }

    fun updateDriveStorageConfig(
        provider: ImageStorageProvider,
        driveWebAppUrl: String?,
        driveRootFolderId: String?,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "save_drive_storage_config",
            successMsg = {
                imageStorageManager.updateStorageConfiguration(provider, driveWebAppUrl)
                onSuccess()
                "Konfigurasi ${provider.labelId} tersimpan di perangkat • Menunggu sinkronisasi"
            }
        ) {
            localCatalogMgmtRepo.updateDriveStorageSettings(provider, driveWebAppUrl, driveRootFolderId, actor)
        }
    }

    fun testDriveConnection(
        webAppUrl: String,
        onResult: (DrivePingResult) -> Unit
    ) {
        viewModelScope.launch {
            val result = imageStorageManager.testDriveConnection(webAppUrl)
            onResult(result)
            _snackbar.tryEmit(result.message)
        }
    }

    fun refreshPayrollSummaryFromFirestore(showSuccessToast: Boolean = false) {
        val member = _uiState.value.activeMember ?: return
        if (_uiState.value.payrollSummaryFetchState is PayrollSummaryFetchState.Loading) return
        viewModelScope.launch {
            _uiState.update { it.copy(payrollSummaryFetchState = PayrollSummaryFetchState.Loading) }
            val result = payrollSummaryRepo.fetchTechnicianWorkAndPayrollSnapshot(member)
            result.fold(
                onSuccess = { snapshot ->
                    val recordCount = snapshot.earnings.size + snapshot.payrolls.size + snapshot.assignments.size
                    _uiState.update {
                        it.copy(
                            payrollSummaryLiveSnapshot = snapshot,
                            payrollSummaryFetchState = PayrollSummaryFetchState.Success(
                                fetchedAtMillis = snapshot.fetchedAtMillis,
                                recordCount = recordCount,
                                fromCache = snapshot.fromCache
                            )
                        )
                    }
                    if (showSuccessToast) {
                        val sourceLabel = if (snapshot.fromCache) "cache offline" else "Firestore"
                        _snackbar.tryEmit("Ringkasan payroll diperbarui dari $sourceLabel ($recordCount data)")
                    }
                },
                onFailure = { error ->
                    val expired = isSessionExpiredError(error)
                    _uiState.update {
                        it.copy(
                            sessionExpired = it.sessionExpired || expired,
                            payrollSummaryFetchState = PayrollSummaryFetchState.Error(
                                error.message ?: "Gagal mengambil data payroll dari Firestore"
                            )
                        )
                    }
                }
            )
        }
    }

    fun generateMonthlyPayroll(periodMonth: String) {
        val actor = requireActor() ?: return
        val state = _uiState.value
        launchCloudAction(
            mutationKey = "gen_payroll_$periodMonth",
            successMsg = { count ->
                refreshPayrollSummaryFromFirestore(showSuccessToast = false)
                "Payroll $periodMonth berhasil digenerate untuk $count teknisi"
            }
        ) {
            mgmtWrites.generateMonthlyPayroll(
                actor = actor,
                periodMonth = periodMonth,
                earnings = state.earnings,
                existingPayrolls = state.payrolls,
                existingAdjustments = state.adjustments,
                existingPayments = state.payments
            )
        }
    }

    fun advancePayrollStatus(payroll: Payroll, targetStatus: PayrollStatus) {
        val actor = requireActor() ?: return
        launchCloudAction(
            mutationKey = "adv_payroll_${payroll.id}",
            successMsg = { "Status payroll diubah ke ${targetStatus.labelId}" }
        ) {
            mgmtWrites.advancePayrollStatus(actor, payroll, targetStatus)
        }
    }

    fun addAdjustment(payroll: Payroll, amountRp: Long, reason: String, onSuccess: () -> Unit = {}) {
        val actor = requireActor() ?: return
        launchCloudAction(
            mutationKey = "adj_${payroll.id}",
            successMsg = {
                onSuccess()
                "Adjustment ${Formatters.formatRupiah(amountRp)} berhasil dicatat"
            }
        ) {
            mgmtWrites.addFinancialAdjustment(actor, payroll, amountRp, reason)
        }
    }

    fun recordPayment(
        payroll: Payroll,
        amountRp: Long,
        method: String,
        referenceNote: String,
        receiptPhoto: PreparedWorkPhoto?,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        val earnings = _uiState.value.earnings
        launchCloudAction(
            mutationKey = "pay_payroll_${payroll.id}",
            successMsg = { raw ->
                val task = raw as? WorkPhotoUploadTask
                if (task != null) {
                    imageStorageManager.enqueueWorkPhoto(task)
                }
                onSuccess()
                if (task != null) "Pembayaran ${Formatters.formatRupiah(amountRp)} tercatat. Mengunggah bukti transfer..."
                else "Pembayaran ${Formatters.formatRupiah(amountRp)} berhasil dicatat"
            }
        ) {
            mgmtWrites.recordPayrollPayment(
                context = appContext,
                actor = actor,
                payroll = payroll,
                amountRp = amountRp,
                method = method,
                referenceNote = referenceNote,
                receiptPhoto = receiptPhoto,
                allEarnings = earnings
            )
        }
    }

    fun runArchiveDryRun() {
        val s = _uiState.value
        val summary = financeRepo.evaluateDryRunReset(s.orders, s.shoes, s.assignments, s.payrolls)
        _uiState.update { it.copy(lastDryRunSummary = summary) }
        _snackbar.tryEmit(
            if (summary.canExecute) "Dry-Run lulus: ${summary.eligibleOrders} order siap diarsipkan"
            else "Dry-Run menemukan item tertunda (Pending QC: ${summary.blockedPendingQc}, Rework: ${summary.blockedRework}, Payroll belum lunas: ${summary.blockedUnpaidPayrolls})"
        )
    }

    fun generateArchiveBatch() {
        val actor = requireActor() ?: return
        val s = _uiState.value
        launchCloudAction(
            mutationKey = "gen_archive",
            successMsg = { "Batch arsip dua bulanan berhasil dibuat di cloud" }
        ) {
            mgmtWrites.generateArchiveBatch(actor, s.orders, s.shoes, s.assignments, s.photos, s.earnings, s.payrolls)
        }
    }

    fun verifyArchiveBatch(batch: ArchiveBatch) {
        val actor = requireActor() ?: return
        val s = _uiState.value
        launchCloudAction(
            mutationKey = "verify_archive_${batch.id}",
            successMsg = { "Integritas arsip ${batch.periodLabel} terverifikasi!" }
        ) {
            mgmtWrites.verifyArchiveBatch(actor, batch, s.orders, s.shoes, s.assignments, s.payrolls)
        }
    }

    fun approveArchiveReset(batch: ArchiveBatch) {
        val actor = requireActor() ?: return
        launchCloudAction(
            mutationKey = "approve_archive_${batch.id}",
            successMsg = { "Reset operasional periode ${batch.periodLabel} disetujui Owner" }
        ) {
            mgmtWrites.approveArchiveReset(actor, batch)
        }
    }

    fun executeArchiveReset(batch: ArchiveBatch) {
        val actor = requireActor() ?: return
        val s = _uiState.value
        launchCloudAction(
            mutationKey = "exec_archive_${batch.id}",
            successMsg = { count -> "Reset operasional selesai ($count order dipindah ke Historical Archive). Data keuangan & audit tetap utuh." }
        ) {
            mgmtWrites.executeSafeOperationalReset(actor, batch, s.orders, s.shoes, s.assignments, s.payrolls)
        }
    }

    fun deleteOrder(
        order: Order,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "delete_order_${order.id}",
            successMsg = { saved ->
                onSuccess()
                val totalDocs = saved.data.totalDocumentsDeleted
                "Order ${order.orderNumber} dihapus lokal ($totalDocs item) • Menunggu sinkronisasi"
            }
        ) {
            localOpsRepo.deleteOrderLocally(orderId = order.id, actor = actor)
        }
    }

    fun resetMonthlyOrders(
        periodMonth: String,
        includeActiveOrders: Boolean,
        resetOrderSequence: Boolean,
        onSuccess: (OrderDeletionResult) -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        val s = _uiState.value
        val monthLabel = Formatters.formatPeriodMonthLabel(periodMonth)
        var deletionResult: OrderDeletionResult? = null
        launchCloudAction(
            mutationKey = "monthly_reset_$periodMonth",
            successMsg = {
                val res = deletionResult ?: OrderDeletionResult(0, 0, 0, 0, 0, 0, 0, 0, resetOrderSequence)
                onSuccess(res)
                val seqNote = if (res.sequenceReset) " Nomor urut direset ke ORD-0001." else ""
                "Reset $monthLabel selesai: ${res.deletedOrders} order (${res.totalDocumentsDeleted} dokumen) dihapus.$seqNote"
            }
        ) {
            orderMaintenance.resetMonthlyOrders(
                actor = actor,
                periodMonth = periodMonth,
                includeActiveOrders = includeActiveOrders,
                resetOrderSequence = resetOrderSequence,
                cachedOrders = s.orders,
                cachedShoes = s.shoes,
                cachedAssignments = s.assignments,
                cachedOrderPhotos = s.orderPhotos,
                cachedWorkPhotos = s.photos,
                cachedQcInspections = s.qcInspections,
                cachedStageHistory = s.stageProgressHistory,
                cachedWhatsAppLogs = s.whatsAppMessageLogs
            ).onSuccess { deletionResult = it }
        }
    }

    fun batchResetOrdersByMonth(
        selectedMonths: List<String>,
        includeActiveOrders: Boolean,
        resetOrderSequence: Boolean,
        confirmation: BatchResetConfirmation,
        onSuccess: (MonthlyBatchResetResult) -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        val s = _uiState.value
        val keySuffix = selectedMonths.sorted().joinToString("_").take(48)
        var batchResult: MonthlyBatchResetResult? = null
        launchCloudAction(
            mutationKey = "monthly_batch_reset_$keySuffix",
            successMsg = {
                val res = batchResult
                if (res != null) {
                    onSuccess(res)
                    val seqNote = if (res.deletionResult.sequenceReset) " Nomor urut direset ke ORD-0001." else ""
                    val monthSummary = res.resetMonths.joinToString(", ") { Formatters.formatPeriodMonthLabel(it) }
                    "Batch reset (${res.resetMonths.size} bulan: $monthSummary) selesai: ${res.deletionResult.deletedOrders} order (${res.deletionResult.totalDocumentsDeleted} dokumen) dihapus.$seqNote"
                } else {
                    "Batch reset bulanan selesai."
                }
            }
        ) {
            monthlyBatchResetUtility.batchResetOrdersByMonth(
                actor = actor,
                selectedMonths = selectedMonths,
                includeActiveOrders = includeActiveOrders,
                resetOrderSequence = resetOrderSequence,
                confirmation = confirmation,
                cachedOrders = s.orders,
                cachedShoes = s.shoes,
                cachedAssignments = s.assignments,
                cachedOrderPhotos = s.orderPhotos,
                cachedWorkPhotos = s.photos,
                cachedQcInspections = s.qcInspections,
                cachedStageHistory = s.stageProgressHistory,
                cachedWhatsAppLogs = s.whatsAppMessageLogs
            ).onSuccess { batchResult = it }
        }
    }

    // --- Owner Financial Intelligence Center Actions (Strictly Owner Only) ---
    fun setFinancialPeriodFilter(
        filter: FinancialPeriodFilter,
        customStartMillis: Long? = null,
        customEndMillis: Long? = null
    ) {
        if (!_uiState.value.isOwner) return
        _uiState.update {
            it.copy(
                selectedFinancialFilter = filter,
                customFinancialStartMillis = customStartMillis ?: it.customFinancialStartMillis,
                customFinancialEndMillis = customEndMillis ?: it.customFinancialEndMillis,
                aiNarrativeState = AiNarrativeUiState.Idle
            )
        }
    }

    fun saveOperatingExpense(
        existingId: String?,
        expenseDateMillis: Long,
        categoryCode: OpexCategoryCode,
        title: String,
        description: String,
        amountRp: Long,
        paymentMethod: String,
        vendorName: String,
        paymentAccount: String,
        receiptImageBase64: String?,
        status: OpexStatus,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "save_opex_${existingId ?: "new"}",
            successMsg = {
                onSuccess()
                if (existingId == null) "Pengeluaran OPEX tersimpan di perangkat • Menunggu sinkronisasi"
                else "Pengeluaran OPEX diperbarui di perangkat • Menunggu sinkronisasi"
            }
        ) {
            localCatalogMgmtRepo.saveOperatingExpense(
                expenseId = existingId,
                expenseDateMillis = expenseDateMillis,
                category = categoryCode,
                title = title,
                description = description,
                amountRp = amountRp,
                paymentMethod = paymentMethod,
                vendorName = vendorName,
                paymentAccount = paymentAccount,
                receiptImageBase64 = receiptImageBase64,
                status = status,
                actor = actor
            )
        }
    }

    fun updateOperatingExpenseStatus(expenseId: String, targetStatus: OpexStatus) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "opex_status_$expenseId",
            successMsg = { "Status OPEX diubah ke ${targetStatus.labelId} • Menunggu sinkronisasi" }
        ) {
            localCatalogMgmtRepo.updateOperatingExpenseStatus(expenseId, targetStatus, actor)
        }
    }

    fun deleteOperatingExpense(expenseId: String) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "opex_del_$expenseId",
            successMsg = { "Pengeluaran OPEX dihapus lokal • Menunggu sinkronisasi" }
        ) {
            localCatalogMgmtRepo.deleteOperatingExpense(expenseId, actor)
        }
    }

    fun saveFinancialTarget(
        targetMonthlyRevenueRp: Long,
        targetContributionMarginPct: Double,
        targetOperatingProfitMarginPct: Double,
        maxOpexRatioPct: Double,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        val currentTarget = _uiState.value.ownerFinancialTarget
        launchLocalFirstAction(
            mutationKey = "save_fin_target",
            successMsg = {
                onSuccess()
                "Target keuangan Owner tersimpan di perangkat • Menunggu sinkronisasi"
            }
        ) {
            localCatalogMgmtRepo.saveFinancialTarget(
                target = currentTarget.copy(
                    targetMonthlyRevenueRp = targetMonthlyRevenueRp,
                    targetContributionMarginPct = targetContributionMarginPct,
                    targetOperatingProfitMarginPct = targetOperatingProfitMarginPct,
                    maxOpexRatioPct = maxOpexRatioPct
                ),
                actor = actor
            )
        }
    }

    fun saveOtherFinancialEntry(
        entryDateMillis: Long,
        entryType: OtherFinancialType,
        title: String,
        notes: String,
        amountRp: Long,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "save_other_fin",
            successMsg = {
                onSuccess()
                "${entryType.labelId} tersimpan di perangkat • Menunggu sinkronisasi"
            }
        ) {
            localCatalogMgmtRepo.saveOtherFinancialEntry(entryDateMillis, entryType, title, notes, amountRp, actor)
        }
    }

    fun deleteOtherFinancialEntry(entryId: String) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "del_other_fin_$entryId",
            successMsg = { "Pos non-operasional dihapus lokal • Menunggu sinkronisasi" }
        ) {
            localCatalogMgmtRepo.deleteOtherFinancialEntry(entryId, actor)
        }
    }

    fun lockCurrentFinancialSnapshot() {
        val actor = requireActor() ?: return
        val analytics = _uiState.value.computeOwnerAnalytics() ?: run {
            _snackbar.tryEmit("Akses ditolak: Khusus Owner.")
            return
        }
        val c = analytics.current
        val snapshot = FinancialPeriodSnapshot(
            periodLabel = analytics.window.label,
            periodStartMillis = analytics.window.startMillis,
            periodEndMillis = analytics.window.endMillis,
            recognizedRevenueRp = c.recognizedRevenueRp,
            directMaterialCostRp = c.directMaterialCostRp,
            approvedTechnicianWagesRp = c.approvedTechnicianWagesRp,
            contributionProfitRp = c.contributionProfitRp,
            totalOpexRp = c.totalOpexRp,
            operatingProfitRp = c.operatingProfitRp,
            otherIncomeRp = c.otherIncomeRp,
            otherExpenseRp = c.otherExpenseRp,
            taxExpenseRp = c.taxExpenseRp,
            netProfitRp = c.netProfitRp,
            totalOrdersCount = c.newOrdersCount,
            totalPairsCount = c.completedPairsCount
        )
        launchLocalFirstAction(
            mutationKey = "lock_snapshot",
            successMsg = { "Snapshot Laba Rugi ${analytics.window.label} tersimpan di perangkat • Menunggu sinkronisasi" }
        ) {
            localCatalogMgmtRepo.lockPeriodSnapshot(snapshot, actor)
        }
    }

    fun runAiFinancialAnalysis() {
        val state = _uiState.value
        if (!state.isOwner) {
            _snackbar.tryEmit("Akses ditolak: Analisis AI Keuangan khusus Owner.")
            return
        }
        val analytics = state.computeOwnerAnalytics() ?: return
        aiAnalysisJob?.cancel()
        aiAnalysisJob = viewModelScope.launch {
            aiFinancialAnalyst.streamExecutiveAnalysis(analytics).collect { aiState ->
                _uiState.update { it.copy(aiNarrativeState = aiState) }
            }
        }
    }

    // --- Master Service Catalog & Material Cost CRUD (Local-First) ---
    fun saveCatalogItem(
        item: MasterServiceItem,
        isNew: Boolean,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "save_catalog_${item.catalogCode.ifBlank { "new" }}",
            successMsg = { saved ->
                onSuccess()
                val label = saved.data.displayName
                val matCost = Formatters.formatRupiah(saved.data.defaultDirectMaterialCostRp)
                if (isNew) "Layanan '$label' tersimpan di perangkat (Biaya bahan $matCost) • Menunggu sinkronisasi"
                else "Katalog '$label' diperbarui di perangkat (Biaya bahan $matCost) • Menunggu sinkronisasi"
            }
        ) {
            localCatalogMgmtRepo.saveCatalogItem(item = item, actor = actor)
        }
    }

    fun deleteCatalogItem(
        item: MasterServiceItem,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "del_catalog_${item.catalogCode}",
            successMsg = {
                onSuccess()
                "Layanan '${item.displayName}' dihapus lokal • Menunggu sinkronisasi"
            }
        ) {
            localCatalogMgmtRepo.deleteCatalogItem(catalogCode = item.catalogCode, actor = actor)
        }
    }

    // --- Workshop Inventory & Reorder Management (Local-First) ---
    fun saveInventoryItem(
        item: InventoryItem,
        isNew: Boolean,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "save_inv_${item.id.ifBlank { "new" }}",
            successMsg = { saved ->
                onSuccess()
                val label = saved.data.name
                if (isNew) "Barang inventory '$label' tersimpan di perangkat • Menunggu sinkronisasi"
                else "Pengaturan stok '$label' diperbarui di perangkat • Menunggu sinkronisasi"
            }
        ) {
            localCatalogMgmtRepo.saveInventoryItem(item = item, actor = actor)
        }
    }

    fun recordInventoryMovement(
        item: InventoryItem,
        movementType: InventoryMovementType,
        quantity: Long,
        unitCostRp: Long,
        supplierName: String? = null,
        notes: String? = null,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "inv_move_${item.id}_${movementType.name}",
            successMsg = { saved ->
                onSuccess()
                val stockNow = saved.data.currentStock
                val verb = when (movementType) {
                    InventoryMovementType.STOCK_IN -> "Stok masuk +$quantity"
                    InventoryMovementType.REORDER_RESTOCK -> "Reorder restock +$quantity"
                    InventoryMovementType.STOCK_OUT_MANUAL -> "Stok keluar -$quantity"
                    InventoryMovementType.STOCK_OUT_ORDER -> "Pengurangan order -$quantity"
                    InventoryMovementType.ADJUSTMENT -> "Penyesuaian stok"
                }
                "$verb untuk ${item.name} • Sisa: $stockNow ${item.unit} (tersimpan lokal)"
            }
        ) {
            localCatalogMgmtRepo.recordStockMovement(
                item = item.copy(supplierName = supplierName ?: item.supplierName),
                movementType = movementType,
                quantity = quantity,
                unitCostRp = unitCostRp,
                notes = notes,
                actor = actor
            )
        }
    }

    fun deleteInventoryItem(
        item: InventoryItem,
        onSuccess: () -> Unit = {}
    ) {
        val actor = requireActor() ?: return
        launchLocalFirstAction(
            mutationKey = "del_inv_${item.id}",
            successMsg = {
                onSuccess()
                "Item inventory '${item.name}' dihapus lokal • Menunggu sinkronisasi"
            }
        ) {
            localCatalogMgmtRepo.deleteInventoryItem(itemId = item.id, actor = actor)
        }
    }

    // --- Local-First Outbox Sync, Retry & Conflict Resolution Controls ---

    fun triggerOutboxSyncNow() {
        val isOnline = _uiState.value.cloudSyncState.isOnline
        if (!isOnline) {
            _snackbar.tryEmit("Perangkat sedang offline. Antrean akan dikirim otomatis saat koneksi kembali.")
            return
        }
        OutboxSyncScheduler.enqueueImmediateSync(appContext)
        viewModelScope.launch {
            val res = supabaseGateway.flushPendingQueue(isOnline = true)
            val msg = when {
                res.skippedUnconfigured -> "Konfigurasi Supabase belum aktif; data tetap aman di perangkat."
                res.conflictCount > 0 -> "Sinkronisasi selesai dengan ${res.conflictCount} konflik data yang perlu dikonfirmasi."
                res.failedCount > 0 -> "Sebagian gagal dikirim (${res.failedCount}). Data lokal aman, silakan coba ulang."
                res.syncedCount > 0 -> "${res.syncedCount} antrean lokal berhasil tersinkronisasi ke cloud."
                else -> "Semua data lokal sudah tersinkron."
            }
            _snackbar.tryEmit(msg)
        }
    }

    fun retryFailedOutboxOperations() {
        val isOnline = _uiState.value.cloudSyncState.isOnline
        viewModelScope.launch {
            val res = supabaseGateway.retryFailedOperations(isOnline = isOnline)
            OutboxSyncScheduler.enqueueImmediateSync(appContext)
            _snackbar.tryEmit(
                if (isOnline) "Coba ulang antrean: ${res.syncedCount} berhasil, ${res.failedCount} gagal."
                else "Antrean gagal dikembalikan ke status menunggu koneksi."
            )
        }
    }

    fun resolveOutboxConflictKeepLocal(operationId: String) {
        val isOnline = _uiState.value.cloudSyncState.isOnline
        viewModelScope.launch {
            val status = supabaseGateway.resolveConflictKeepLocal(operationId, isOnline = isOnline)
            OutboxSyncScheduler.enqueueImmediateSync(appContext)
            _snackbar.tryEmit("Konflik diselesaikan dengan mempertahankan versi lokal (${status.name}).")
        }
    }

    fun resolveOutboxConflictAcceptServer(operationId: String) {
        val role = _uiState.value.activeMember?.role ?: AppRole.TECHNICIAN.name
        viewModelScope.launch {
            val ok = cloudToLocalSyncEngine.acceptServerVersionForConflict(
                operationId = operationId,
                gateway = supabaseGateway,
                userRole = role
            )
            _snackbar.tryEmit(
                if (ok) "Konflik diselesaikan: data lokal diperbarui dengan versi server."
                else "Gagal mengambil versi server. Periksa koneksi internet lalu coba lagi."
            )
        }
    }

    // --- Supabase Phase 5A/5B/5C Owner Backup, Migration & Parity Validation ---

    fun exportLocalDatabaseBackupSnapshot(
        onComplete: (LocalDatabaseBackupSnapshot) -> Unit = {}
    ) {
        if (!_uiState.value.isOwner) {
            _snackbar.tryEmit("Hanya Owner yang dapat mengekspor backup database lokal.")
            return
        }
        viewModelScope.launch {
            val snapshot = supabaseGateway.migrationEngine.createLocalBackupSnapshot()
            onComplete(snapshot)
            _snackbar.tryEmit(
                "Backup lokal selesai (${snapshot.totalRecords} record • SHA-256 ${snapshot.sha256Checksum.take(10)}...)"
            )
        }
    }

    fun runSupabaseMigrationBatch(
        onComplete: (SupabaseMigrationBatchReport?) -> Unit = {}
    ) {
        if (!_uiState.value.isOwner) {
            _snackbar.tryEmit("Hanya Owner yang dapat menjalankan migrasi ke Supabase.")
            onComplete(null)
            return
        }
        if (!supabaseGateway.config.isConfigured) {
            _snackbar.tryEmit(supabaseGateway.config.validation.reason)
            onComplete(null)
            return
        }
        viewModelScope.launch {
            val backup = supabaseGateway.migrationEngine.createLocalBackupSnapshot()
            val report = supabaseGateway.migrationEngine.migrateSnapshotToSupabase(
                snapshot = backup,
                userRole = AppRole.OWNER.name
            )
            onComplete(report)
            val msg = if (report.allSucceeded) {
                "Migrasi Supabase selesai (${report.totalUploaded} record tersinkron)."
            } else {
                "Migrasi Supabase parsial (${report.totalUploaded} record); periksa detail error tabel."
            }
            _snackbar.tryEmit(msg)
        }
    }

    fun validateSupabaseDataParity(
        onComplete: (SupabaseDataValidationReport?) -> Unit = {}
    ) {
        if (!_uiState.value.isOwner) {
            _snackbar.tryEmit("Hanya Owner yang dapat menjalankan validasi paritas Supabase.")
            onComplete(null)
            return
        }
        if (!supabaseGateway.config.isConfigured) {
            _snackbar.tryEmit(supabaseGateway.config.validation.reason)
            onComplete(null)
            return
        }
        viewModelScope.launch {
            val backup = supabaseGateway.migrationEngine.createLocalBackupSnapshot()
            val report = supabaseGateway.migrationEngine.validateDataParity(
                localCounts = backup.tableRecordCounts,
                userRole = AppRole.OWNER.name
            )
            onComplete(report)
            val msg = if (report.allMatched) {
                "Validasi paritas Supabase COCOK 100% di seluruh tabel."
            } else {
                "Ditemukan ${report.discrepancyCount} perbedaan jumlah record antara lokal & Supabase."
            }
            _snackbar.tryEmit(msg)
        }
    }

    fun reconnectSupabase(
        onComplete: (SupabaseReconnectResult) -> Unit = {}
    ) {
        val state = _uiState.value
        val role = state.activeMember?.role ?: AppRole.TECHNICIAN.name
        val isOnline = state.cloudSyncState.isOnline
        viewModelScope.launch {
            val result = supabaseGateway.reconnect(
                scope = viewModelScope,
                userRole = role,
                isOnline = isOnline
            )
            onComplete(result)
            _snackbar.tryEmit(result.message)
        }
    }
}
