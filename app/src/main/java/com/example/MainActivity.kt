package com.example

import android.app.Application
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ReShoesRepository
import com.example.data.local.ReShoesDatabase
import com.example.data.remote.CloudMembershipState
import com.example.data.remote.CloudSyncState
import com.example.data.remote.FirestoreCentralRepository
import com.example.data.remote.ImageUploadQueueState
import com.example.data.remote.OrderStatusSyncRepository
import com.example.data.remote.SyncStage
import com.example.data.remote.attemptAutoGoogleSignIn
import com.example.data.remote.authStateFlow
import com.example.data.remote.launchInteractiveGoogleSignIn
import com.example.data.remote.performSafeGoogleSignOut
import com.example.ui.ReShoesViewModel
import com.example.ui.components.LiveSystemHealthDialog
import com.example.ui.components.LiveSystemHealthSnapshot
import com.example.ui.components.LiveSystemStatusBadge
import com.example.ui.components.evaluateLiveSystemHealth
import com.example.ui.screens.ArchiveScreen
import com.example.ui.screens.AuditAndProfileScreen
import com.example.ui.screens.CreateOrderDialog
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.FinanceScreen
import com.example.ui.screens.GoogleSignInScreen
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.MembershipGateScreen
import com.example.ui.screens.OrderReceiptAndWhatsAppDialog
import com.example.ui.screens.OrdersScreen
import com.example.ui.screens.PayrollSummaryScreen
import com.example.ui.screens.PosPrinterWhatsAppScreen
import com.example.ui.screens.QualityControlScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.ServicesScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.screens.TechniciansScreen
import com.example.ui.screens.WaitingListScreen
import com.example.ui.screens.owner.OwnerFinancialCenterScreen
import com.example.ui.theme.AppBreakpoints
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppComponentSize
import com.example.ui.theme.AppIconSize
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.ReShoesTheme
import com.example.ui.theme.ThemeController
import com.example.ui.theme.ThemePreferenceManager
import com.example.ui.theme.tabular
import com.example.util.ConnectivityMonitor
import com.example.util.configureAppCheck
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            val themePreferences = remember { ThemePreferenceManager(applicationContext) }
            val themeMode by themePreferences.themeMode.collectAsStateWithLifecycle()
            val isDark = when (themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }
            val themeController = remember(themeMode, isDark) {
                ThemeController(
                    mode = themeMode,
                    isDark = isDark,
                    onSelectMode = themePreferences::setThemeMode,
                    onToggleQuick = { themePreferences.toggleLightDark(isDark) }
                )
            }
            ReShoesTheme(darkTheme = isDark, themeController = themeController) {
                ReShoesAppRoot()
            }
        }
    }
}

private data class PrimaryNavItem(
    val route: String,
    val label: String,
    val iconOutlined: ImageVector,
    val iconFilled: ImageVector,
    val badgeCount: Int = 0
)

/**
 * Root auth-gated composition.
 * While unauthenticated, ONLY GoogleSignInScreen is mounted (zero Firestore queries).
 * Once signed in, key(user.uid) scopes the ViewModel & listeners strictly to the active UID.
 */
@Composable
private fun ReShoesAppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val currentUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    var isSigningIn by remember { mutableStateOf(false) }
    var signInError by remember { mutableStateOf<String?>(null) }
    var attemptedAutoSignIn by remember { mutableStateOf(false) }

    LaunchedEffect(currentUser) {
        if (currentUser == null && !attemptedAutoSignIn) {
            attemptedAutoSignIn = true
            attemptAutoGoogleSignIn(
                context = context,
                credentialManager = credentialManager,
                scope = scope,
                onAuthSuccess = {
                    isSigningIn = false
                    signInError = null
                },
                onUnauthenticated = {
                    isSigningIn = false
                }
            )
        } else if (currentUser != null) {
            isSigningIn = false
            signInError = null
        }
    }

    val signedInUser = currentUser
    if (signedInUser == null) {
        GoogleSignInScreen(
            isBusy = isSigningIn,
            errorMessage = signInError,
            onSignInWithGoogle = {
                isSigningIn = true
                signInError = null
                launchInteractiveGoogleSignIn(
                    context = context,
                    credentialManager = credentialManager,
                    scope = scope,
                    onAuthSuccess = {
                        isSigningIn = false
                        signInError = null
                    },
                    onAuthError = { msg ->
                        isSigningIn = false
                        signInError = msg
                    },
                    onAuthCancelled = {
                        isSigningIn = false
                    }
                )
            },
            onClearError = { signInError = null }
        )
        return
    }

    key(signedInUser.uid) {
        AuthenticatedReShoesWorkspace(
            currentUser = signedInUser,
            credentialManager = credentialManager
        )
    }
}

@Composable
private fun AuthenticatedReShoesWorkspace(
    currentUser: FirebaseUser,
    credentialManager: CredentialManager
) {
    val context = LocalContext.current
    val app = context.applicationContext as Application
    val scope = rememberCoroutineScope()

    val viewModel: ReShoesViewModel = viewModel(
        key = currentUser.uid,
        factory = viewModelFactory {
            initializer {
                val databaseId = app.getString(R.string.firestore_database_id)
                val firestore = FirebaseFirestore.getInstance(databaseId).apply {
                    // Explicit 100 MB persistent local disk cache to handle mobile network latency & offline resilience
                    runCatching {
                        firestoreSettings = firestoreSettings {
                            setLocalCacheSettings(
                                persistentCacheSettings {
                                    setSizeBytes(100L * 1024L * 1024L)
                                }
                            )
                        }
                    }
                }
                val db = ReShoesDatabase.getInstance(app)
                val repository = ReShoesRepository(db = db)
                val orderStatusSyncRepo = OrderStatusSyncRepository(
                    firestore = firestore,
                    localDb = db,
                    auth = Firebase.auth
                )
                val cloudRepo = FirestoreCentralRepository(
                    firestore = firestore,
                    localDb = db,
                    auth = Firebase.auth,
                    manageOrdersListener = false
                )
                ReShoesViewModel(
                    appContext = app,
                    repository = repository,
                    cloudRepo = cloudRepo,
                    orderStatusSyncRepo = orderStatusSyncRepo,
                    isOnlineFlow = ConnectivityMonitor.observeIsOnline(app),
                    currentUser = currentUser
                )
            }
        }
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.snackbar.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val performSignOut: () -> Unit = {
        performSafeGoogleSignOut(
            credentialManager = credentialManager,
            scope = scope,
            beforeFirebaseSignOut = { viewModel.detachCloudListeners() }
        )
    }

    // Membership Gate: Loading / Uninvited / Deactivated / Error
    if (uiState.cloudMembership !is CloudMembershipState.Active || uiState.loggedInAccount == null) {
        MembershipGateScreen(
            state = uiState.cloudMembership,
            onRetry = { viewModel.startMembershipWatcher() },
            onSignOut = performSignOut
        )
        return
    }

    var currentRoute by rememberSaveable(uiState.currentUserId) { mutableStateOf("dashboard") }
    var showCreateOrderDialog by rememberSaveable { mutableStateOf(false) }
    var showLiveHealthDialog by rememberSaveable { mutableStateOf(false) }

    // Route-scoped real-time listener management (avoids reading unused collections)
    LaunchedEffect(currentRoute) {
        viewModel.onRouteChanged(currentRoute)
    }

    val navItems = if (uiState.isManager) {
        listOf(
            PrimaryNavItem("dashboard", "Beranda", Icons.Outlined.Dashboard, Icons.Filled.Dashboard),
            PrimaryNavItem("waiting", "Antrean", Icons.Outlined.HourglassTop, Icons.Filled.HourglassTop, uiState.kpis.waitingCount),
            PrimaryNavItem("tasks", "Tugas", Icons.Outlined.Build, Icons.Filled.Build, uiState.kpis.inProgressCount + uiState.kpis.reworkCount),
            PrimaryNavItem("qc", "QC", Icons.Outlined.Verified, Icons.Filled.Verified, uiState.kpis.pendingQcCount),
            PrimaryNavItem("finance", "Keuangan", Icons.Outlined.AccountBalanceWallet, Icons.Filled.AccountBalanceWallet)
        )
    } else {
        listOf(
            PrimaryNavItem("dashboard", "Beranda", Icons.Outlined.Dashboard, Icons.Filled.Dashboard),
            PrimaryNavItem("waiting", "Antrean", Icons.Outlined.HourglassTop, Icons.Filled.HourglassTop, uiState.kpis.waitingCount),
            PrimaryNavItem("tasks", "Tugas", Icons.Outlined.Build, Icons.Filled.Build, uiState.kpis.inProgressCount + uiState.kpis.reworkCount),
            PrimaryNavItem("finance", "Upah", Icons.Outlined.AccountBalanceWallet, Icons.Filled.AccountBalanceWallet),
            PrimaryNavItem("audit_profile", "Akun", Icons.Outlined.Key, Icons.Filled.Key)
        )
    }

    val primaryRoutes = remember(navItems) { navItems.map { it.route }.toSet() }
    val isPrimaryRoute = currentRoute in primaryRoutes

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        val useNavRail = maxWidth >= AppBreakpoints.TabletRail
        val hasNavigationRail = useNavRail && isPrimaryRoute
        val navigationRailWidth = if (hasNavigationRail) 81.dp else 0.dp
        val contentInset = (
            (maxWidth - navigationRailWidth - AppComponentSize.MaxContentWidth) / 2f
        ).coerceAtLeast(0.dp)

        Scaffold(
            containerColor = AppColors.Background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = AppColors.DeepNavy,
                        contentColor = AppColors.OnNavyPrimary,
                        actionColor = AppColors.BrandGold,
                        shape = RoundedCornerShape(AppRadius.Lg)
                    )
                }
            },
            bottomBar = {
                if (!useNavRail && isPrimaryRoute) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(
                            thickness = AppComponentSize.BorderHairline,
                            color = AppColors.OnNavyDivider
                        )
                        NavigationBar(
                            containerColor = AppColors.DeepNavy,
                            tonalElevation = 0.dp
                        ) {
                            navItems.forEach { item ->
                                val selected = currentRoute == item.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentRoute = item.route },
                                    modifier = Modifier.testTag("nav_${item.route}"),
                                    icon = {
                                        val iconVec = if (selected) item.iconFilled else item.iconOutlined
                                        if (item.badgeCount > 0) {
                                            BadgedBox(
                                                badge = {
                                                    Badge(
                                                        containerColor = AppColors.BrandGold,
                                                        contentColor = AppColors.DeepNavy
                                                    ) {
                                                        Text(
                                                            text = if (item.badgeCount > 99) "99+" else "${item.badgeCount}",
                                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = iconVec,
                                                    contentDescription = item.label,
                                                    modifier = Modifier.size(AppIconSize.Nav)
                                                )
                                            }
                                        } else {
                                            Icon(
                                                imageVector = iconVec,
                                                contentDescription = item.label,
                                                modifier = Modifier.size(AppIconSize.Nav)
                                            )
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = item.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = AppColors.BrandGold,
                                        selectedTextColor = AppColors.OnNavyPrimary,
                                        indicatorColor = AppColors.BrandGold.copy(alpha = 0.18f),
                                        unselectedIconColor = AppColors.OnNavySecondary,
                                        unselectedTextColor = AppColors.OnNavySecondary
                                    )
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (hasNavigationRail) {
                    NavigationRail(
                        containerColor = AppColors.DeepNavy,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.height(AppSpacing.Sm))
                        navItems.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentRoute = item.route },
                                modifier = Modifier.testTag("rail_${item.route}"),
                                icon = {
                                    val iconVec = if (selected) item.iconFilled else item.iconOutlined
                                    if (item.badgeCount > 0) {
                                        BadgedBox(
                                            badge = {
                                                Badge(
                                                    containerColor = AppColors.BrandGold,
                                                    contentColor = AppColors.DeepNavy
                                                ) {
                                                    Text(
                                                        text = "${item.badgeCount}",
                                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        ) {
                                            Icon(iconVec, contentDescription = item.label, modifier = Modifier.size(AppIconSize.Nav))
                                        }
                                    } else {
                                        Icon(iconVec, contentDescription = item.label, modifier = Modifier.size(AppIconSize.Nav))
                                    }
                                },
                                label = {
                                    Text(
                                        text = item.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = AppColors.BrandGold,
                                    selectedTextColor = AppColors.OnNavyPrimary,
                                    indicatorColor = AppColors.BrandGold.copy(alpha = 0.18f),
                                    unselectedIconColor = AppColors.OnNavySecondary,
                                    unselectedTextColor = AppColors.OnNavySecondary
                                )
                            )
                        }
                    }
                    VerticalDivider(
                        thickness = AppComponentSize.BorderHairline,
                        color = AppColors.OnNavyDivider
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .imePadding()
                        .padding(horizontal = contentInset)
                ) {
                    // Compact Live Connection, Identity, Async Upload & Real-Time Sync Status Strip
                    val failedOrderPhotoCount = remember(uiState.orderPhotos) {
                        uiState.orderPhotos.count { it.isFailedUpload }
                    }
                    val failedWorkPhotoCount = remember(uiState.photos) {
                        uiState.photos.count { it.isFailedUpload }
                    }
                    val waitingSyncOrderCount = remember(uiState.orderPhotos) {
                        uiState.orderPhotos.count { it.isWaitingSync }
                    }
                    val waitingSyncWorkCount = remember(uiState.photos) {
                        uiState.photos.count { it.isWaitingSync }
                    }
                    val totalFailedPhotoCount = failedOrderPhotoCount + failedWorkPhotoCount
                    val liveSystemHealth = remember(
                        uiState.cloudSyncState,
                        uiState.orderSyncState,
                        uiState.activeMember,
                        uiState.sessionExpired,
                        uiState.supabaseGatewayStatus,
                        uiState.localFirstSyncSummary,
                        uiState.serviceTemplates.size,
                        uiState.activeCatalogItems.size,
                        uiState.effectiveInventoryItems.size,
                        totalFailedPhotoCount
                    ) {
                        evaluateLiveSystemHealth(
                            cloudSyncState = uiState.cloudSyncState,
                            orderSyncState = uiState.orderSyncState,
                            hasActiveMember = uiState.activeMember != null,
                            sessionExpired = uiState.sessionExpired,
                            supabaseStatus = uiState.supabaseGatewayStatus,
                            hasServiceTemplates = uiState.serviceTemplates.isNotEmpty(),
                            hasCatalogItems = uiState.activeCatalogItems.isNotEmpty(),
                            hasInventoryItems = uiState.effectiveInventoryItems.isNotEmpty(),
                            totalFailedPhotos = totalFailedPhotoCount,
                            localFirstSyncSummary = uiState.localFirstSyncSummary
                        )
                    }
                    CloudSyncStatusStrip(
                        userName = uiState.currentUserName,
                        roleLabel = uiState.activeViewRole.labelId,
                        syncState = uiState.cloudSyncState,
                        uploadState = uiState.imageUploadState,
                        totalFailedPhotos = totalFailedPhotoCount,
                        totalWaitingSyncPhotos = waitingSyncOrderCount + waitingSyncWorkCount,
                        sessionExpired = uiState.sessionExpired,
                        liveSystemHealth = liveSystemHealth,
                        onOpenLiveHealthDialog = { showLiveHealthDialog = true },
                        onRetryAllUploads = { viewModel.retryAllFailedUploads() },
                        onReauthenticate = performSignOut
                    )

                    if (uiState.isBusy) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp),
                            color = AppColors.Primary,
                            trackColor = AppColors.SurfaceElevated
                        )
                    }

                    if (!uiState.errorMessage.isNullOrBlank()) {
                        Surface(
                            color = AppColors.ErrorContainer,
                            shape = RoundedCornerShape(AppRadius.Lg),
                            border = BorderStroke(1.dp, AppColors.Error.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AppSpacing.Md, vertical = AppSpacing.Xs)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = AppSpacing.Sm, vertical = AppSpacing.Xs),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = uiState.errorMessage ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppColors.Error,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(AppSpacing.Xs))
                                IconButton(
                                    onClick = { viewModel.clearError() },
                                    modifier = Modifier.size(AppComponentSize.MinTouchTarget)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Tutup pesan galat",
                                        tint = AppColors.Error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.isInitializing && uiState.serviceTemplates.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
                            ) {
                                CircularProgressIndicator(
                                    color = AppColors.Primary,
                                    trackColor = AppColors.SurfaceElevated,
                                    strokeWidth = 2.5.dp
                                )
                                Text(
                                    text = "Menyinkronkan workspace ReShoes...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AppColors.TextSecondary
                                )
                            }
                        }
                    } else {
                        when (currentRoute) {
                            "dashboard" -> DashboardScreen(
                                uiState = uiState,
                                onNavigateRoute = { route -> currentRoute = route },
                                onOpenNewOrder = {
                                    if (uiState.isManager) showCreateOrderDialog = true
                                }
                            )
                            "waiting" -> WaitingListScreen(
                                uiState = uiState,
                                onClaimTask = { assignment, tech ->
                                    viewModel.claimAssignment(assignment, tech)
                                }
                            )
                            "tasks" -> TasksScreen(
                                uiState = uiState,
                                onStartTask = { assignment -> viewModel.startAssignment(assignment) },
                                onUploadPhoto = { assignment, type, preparedPhoto, caption ->
                                    viewModel.uploadWorkPhoto(assignment, type, preparedPhoto, caption)
                                },
                                onSubmitToQc = { assignment, workResult, notes, onDone ->
                                    viewModel.submitToQc(assignment, workResult, notes, onDone)
                                },
                                onReassignTask = { assignment, newTech, reason ->
                                    viewModel.reassignAssignment(assignment, newTech, reason)
                                },
                                onRecordWhatsAppLog = { eventKey, orderId, orderNumber, shoeId, stageCode, templateKey, recipientPhone, messageBody, attachmentPath, status, isResend, errorMessage, toastMessage ->
                                    viewModel.recordWhatsAppMessageLog(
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
                                        toastMessage = toastMessage
                                    )
                                },
                                onRetryWorkPhoto = { photo -> viewModel.retryFailedWorkPhoto(photo) },
                                onRetryOrderPhoto = { photo -> viewModel.retryFailedOrderPhoto(photo) }
                            )
                            "qc" -> QualityControlScreen(
                                uiState = uiState,
                                onProcessQc = { assignment, inspectorId, inspectorName, approved, notes, rejectionReason, evidencePhoto ->
                                    viewModel.processQcInspection(
                                        assignment = assignment,
                                        inspectorId = inspectorId,
                                        inspectorName = inspectorName,
                                        approved = approved,
                                        notes = notes,
                                        rejectionReason = rejectionReason,
                                        evidencePhoto = evidencePhoto
                                    )
                                },
                                onRetryWorkPhoto = { photo -> viewModel.retryFailedWorkPhoto(photo) }
                            )
                            "finance" -> FinanceScreen(
                                uiState = uiState,
                                onSelectPayrollMonth = { viewModel.setSelectedPayrollMonth(it) },
                                onGeneratePayroll = { viewModel.generateMonthlyPayroll(it) },
                                onAdvancePayrollStatus = { payroll, status ->
                                    viewModel.advancePayrollStatus(payroll, status)
                                },
                                onAddAdjustment = { payroll, amount, reason ->
                                    viewModel.addAdjustment(payroll, amount, reason)
                                },
                                onRecordPayment = { payroll, amount, method, ref, receiptPhoto ->
                                    viewModel.recordPayment(payroll, amount, method, ref, receiptPhoto)
                                },
                                onOpenPayrollSummary = { currentRoute = "payroll_summary" }
                            )
                            "payroll_summary" -> PayrollSummaryScreen(
                                uiState = uiState,
                                onSelectMonth = { viewModel.setSelectedPayrollMonth(it) },
                                onRefreshFromFirestore = { showToast ->
                                    viewModel.refreshPayrollSummaryFromFirestore(showSuccessToast = showToast)
                                },
                                onGeneratePayroll = { viewModel.generateMonthlyPayroll(it) },
                                onOpenFinanceDetail = { currentRoute = "finance" },
                                onBack = { currentRoute = "finance" }
                            )
                            "orders" -> OrdersScreen(
                                uiState = uiState,
                                onOpenNewOrder = {
                                    if (uiState.isManager) showCreateOrderDialog = true
                                },
                                onRecordOrderPayment = { order, amount, method, onDone ->
                                    viewModel.recordOrderPosPayment(order, amount, method, onDone)
                                },
                                onUpdateShoeFinancials = { shoe, price, materialCost, onDone ->
                                    viewModel.updateShoeFinancials(shoe, price, materialCost, onDone)
                                },
                                onAddPhotosToOrder = { ctx, order, shoe, photos ->
                                    viewModel.addPhotosToOrder(ctx, order, shoe?.id, photos)
                                },
                                onRecordWhatsAppLog = { eventKey, orderId, orderNumber, shoeId, stageCode, templateKey, recipientPhone, messageBody, attachmentPath, status, isResend, errorMessage, toastMessage ->
                                    viewModel.recordWhatsAppMessageLog(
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
                                        toastMessage = toastMessage
                                    )
                                },
                                onRetryOrderPhoto = { photo -> viewModel.retryFailedOrderPhoto(photo) },
                                onDeleteOrder = { order, onDone -> viewModel.deleteOrder(order, onDone) },
                                onOpenMonthlyReset = { currentRoute = "archive" },
                                onBack = { currentRoute = "dashboard" }
                            )
                            "pos_printer_whatsapp" -> PosPrinterWhatsAppScreen(
                                uiState = uiState,
                                onSavePrinterSettings = { settings, onDone ->
                                    viewModel.savePrinterReceiptSettings(settings, onDone)
                                },
                                onSaveWhatsAppTemplate = { template, onDone ->
                                    viewModel.saveWhatsAppTemplate(template, onDone)
                                },
                                onRecordWhatsAppLog = { eventKey, orderId, orderNumber, shoeId, stageCode, templateKey, recipientPhone, messageBody, attachmentPath, status, isResend, errorMessage, toastMessage ->
                                    viewModel.recordWhatsAppMessageLog(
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
                                        toastMessage = toastMessage
                                    )
                                },
                                onBack = { currentRoute = "dashboard" }
                            )
                            "owner_financial_center" -> OwnerFinancialCenterScreen(
                                uiState = uiState,
                                onSelectPeriodFilter = { filter, startMs, endMs ->
                                    viewModel.setFinancialPeriodFilter(filter, startMs, endMs)
                                },
                                onSaveOpex = { existingId, dateMs, catCode, title, desc, amt, method, vendor, account, receipt, status, onDone ->
                                    viewModel.saveOperatingExpense(
                                        existingId = existingId,
                                        expenseDateMillis = dateMs,
                                        categoryCode = catCode,
                                        title = title,
                                        description = desc,
                                        amountRp = amt,
                                        paymentMethod = method,
                                        vendorName = vendor,
                                        paymentAccount = account,
                                        receiptImageBase64 = receipt,
                                        status = status,
                                        onSuccess = onDone
                                    )
                                },
                                onUpdateOpexStatus = { id, status ->
                                    viewModel.updateOperatingExpenseStatus(id, status)
                                },
                                onDeleteOpex = { id ->
                                    viewModel.deleteOperatingExpense(id)
                                },
                                onSaveTarget = { rev, cmPct, opmPct, maxOpex, onDone ->
                                    viewModel.saveFinancialTarget(rev, cmPct, opmPct, maxOpex, onDone)
                                },
                                onSaveOtherEntry = { dateMs, type, title, notes, amt, onDone ->
                                    viewModel.saveOtherFinancialEntry(dateMs, type, title, notes, amt, onDone)
                                },
                                onDeleteOtherEntry = { id ->
                                    viewModel.deleteOtherFinancialEntry(id)
                                },
                                onLockSnapshot = { viewModel.lockCurrentFinancialSnapshot() },
                                onRunAiAnalysis = { viewModel.runAiFinancialAnalysis() },
                                onBack = { currentRoute = "dashboard" }
                            )
                            "services" -> ServicesScreen(
                                uiState = uiState,
                                onSaveTemplate = { tpl, name, desc, stages, onDone ->
                                    viewModel.saveServiceTemplate(tpl, name, desc, stages, onDone)
                                },
                                onCreateCustomTemplate = { name, desc, baseCode, stages, onDone ->
                                    viewModel.createCustomServiceTemplate(name, desc, baseCode, stages, onDone)
                                },
                                onSaveCatalogItem = { item, isNew, onDone ->
                                    viewModel.saveCatalogItem(item, isNew, onDone)
                                },
                                onDeleteCatalogItem = { item, onDone ->
                                    viewModel.deleteCatalogItem(item, onDone)
                                },
                                onBack = { currentRoute = "dashboard" }
                            )
                            "inventory" -> InventoryScreen(
                                uiState = uiState,
                                onSaveInventoryItem = { item, isNew, onDone ->
                                    viewModel.saveInventoryItem(item, isNew, onDone)
                                },
                                onRecordStockMovement = { item, type, qty, unitCost, supplier, notes, onDone ->
                                    viewModel.recordInventoryMovement(item, type, qty, unitCost, supplier, notes, onDone)
                                },
                                onDeleteInventoryItem = { item, onDone ->
                                    viewModel.deleteInventoryItem(item, onDone)
                                },
                                onBack = { currentRoute = "dashboard" }
                            )
                            "technicians" -> TechniciansScreen(
                                uiState = uiState,
                                onSaveTechnician = { id, name, phone, role, skills, maxTasks, active, onDone ->
                                    viewModel.saveTechnician(id, name, phone, role, skills, maxTasks, active, onDone)
                                },
                                onBack = { currentRoute = "dashboard" }
                            )
                            "reports" -> ReportsScreen(
                                uiState = uiState,
                                onBack = { currentRoute = "dashboard" }
                            )
                            "archive" -> ArchiveScreen(
                                uiState = uiState,
                                onRunDryRun = { viewModel.runArchiveDryRun() },
                                onGenerateArchive = { viewModel.generateArchiveBatch() },
                                onVerifyArchive = { viewModel.verifyArchiveBatch(it) },
                                onApproveReset = { viewModel.approveArchiveReset(it) },
                                onExecuteReset = { viewModel.executeArchiveReset(it) },
                                onResetMonthlyOrders = { periodMonth, includeActive, resetSeq, onDone ->
                                    viewModel.resetMonthlyOrders(periodMonth, includeActive, resetSeq, onDone)
                                },
                                onBatchResetMonthlyOrders = { months, includeActive, resetSeq, confirmation, onDone ->
                                    viewModel.batchResetOrdersByMonth(months, includeActive, resetSeq, confirmation, onDone)
                                },
                                onBack = { currentRoute = "dashboard" }
                            )
                            "audit_profile" -> AuditAndProfileScreen(
                                uiState = uiState,
                                onUpdateSettings = { shopName, maxTasks, cycleMonths ->
                                    viewModel.updateSettings(shopName, maxTasks, cycleMonths)
                                },
                                onUpdateDriveStorageConfig = { provider, webAppUrl, rootFolderId ->
                                    viewModel.updateDriveStorageConfig(provider, webAppUrl, rootFolderId)
                                },
                                onTestDriveConnection = { webAppUrl, onResult ->
                                    viewModel.testDriveConnection(webAppUrl, onResult)
                                },
                                onInviteAccount = { email, displayName, role, slotCode, linkedTechId, onDone ->
                                    viewModel.inviteWorkshopAccount(email, displayName, role, slotCode, linkedTechId, onDone)
                                },
                                onToggleMemberActive = { member, active ->
                                    viewModel.toggleWorkshopMemberActive(member, active)
                                },
                                onDeleteInvite = { invite ->
                                    viewModel.deleteWorkshopInvite(invite)
                                },
                                onDeleteMember = { member ->
                                    viewModel.deleteWorkshopMember(member)
                                },
                                onSignOut = performSignOut,
                                onBack = { currentRoute = "dashboard" },
                                showBackButton = uiState.isManager
                            )
                            else -> DashboardScreen(
                                uiState = uiState,
                                onNavigateRoute = { route -> currentRoute = route },
                                onOpenNewOrder = {
                                    if (uiState.isManager) showCreateOrderDialog = true
                                }
                            )
                        }
                    }
                }
            }
        }

        if (showCreateOrderDialog && uiState.isManager) {
            CreateOrderDialog(
                serviceTemplates = uiState.serviceTemplates,
                catalogItems = uiState.activeCatalogItems,
                inventoryItems = uiState.effectiveInventoryItems,
                isSubmitting = "create_order" in uiState.inFlightMutations,
                onDismiss = {
                    if ("create_order" !in uiState.inFlightMutations) showCreateOrderDialog = false
                },
                onCreateOrder = { customerName, customerPhone, notes, deadlineMillis, shoeInputs, billing, appContext, initialPhotos ->
                    viewModel.createOrder(
                        customerName = customerName,
                        customerPhone = customerPhone,
                        notes = notes,
                        deadlineMillis = deadlineMillis,
                        shoeInputs = shoeInputs,
                        billing = billing,
                        appContext = appContext,
                        initialPhotos = initialPhotos,
                        onSuccess = { showCreateOrderDialog = false }
                    )
                }
            )
        }

        val createdOrderNum = uiState.recentlyCreatedOrderNumber
        val createdOrder = remember(createdOrderNum, uiState.orders) {
            if (createdOrderNum.isNullOrBlank()) null
            else uiState.orders.firstOrNull { it.orderNumber == createdOrderNum }
        }
        if (createdOrder != null) {
            OrderReceiptAndWhatsAppDialog(
                order = createdOrder,
                shoes = uiState.shoes.filter { it.orderId == createdOrder.id },
                orderPhotos = uiState.orderPhotos.filter { it.orderId == createdOrder.id },
                uiState = uiState,
                onRecordWhatsAppLog = { eventKey, orderId, orderNumber, shoeId, stageCode, templateKey, recipientPhone, messageBody, attachmentPath, status, isResend, errorMessage, toastMessage ->
                    viewModel.recordWhatsAppMessageLog(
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
                        toastMessage = toastMessage
                    )
                },
                onRetryOrderPhoto = { photo -> viewModel.retryFailedOrderPhoto(photo) },
                onDismiss = { viewModel.clearRecentlyCreatedOrderNumber() }
            )
        }

        if (showLiveHealthDialog) {
            val failedPhotosNow = uiState.orderPhotos.count { it.isFailedUpload } +
                uiState.photos.count { it.isFailedUpload }
            val dialogHealth = evaluateLiveSystemHealth(
                cloudSyncState = uiState.cloudSyncState,
                orderSyncState = uiState.orderSyncState,
                hasActiveMember = uiState.activeMember != null,
                sessionExpired = uiState.sessionExpired,
                supabaseStatus = uiState.supabaseGatewayStatus,
                hasServiceTemplates = uiState.serviceTemplates.isNotEmpty(),
                hasCatalogItems = uiState.activeCatalogItems.isNotEmpty(),
                hasInventoryItems = uiState.effectiveInventoryItems.isNotEmpty(),
                totalFailedPhotos = failedPhotosNow,
                localFirstSyncSummary = uiState.localFirstSyncSummary
            )
            LiveSystemHealthDialog(
                snapshot = dialogHealth,
                totalFailedPhotos = failedPhotosNow,
                localFirstSyncSummary = uiState.localFirstSyncSummary,
                onReconnectSupabase = { viewModel.reconnectSupabase() },
                onRetryFailedPhotos = { viewModel.retryAllFailedUploads() },
                onRetryFailedOutbox = { viewModel.retryFailedOutboxOperations() },
                onResolveConflictKeepLocal = { viewModel.resolveOutboxConflictKeepLocal(it) },
                onResolveConflictAcceptServer = { viewModel.resolveOutboxConflictAcceptServer(it) },
                onDismiss = { showLiveHealthDialog = false }
            )
        }
    }
}

@Composable
private fun CloudSyncStatusStrip(
    userName: String,
    roleLabel: String,
    syncState: CloudSyncState,
    uploadState: ImageUploadQueueState,
    totalFailedPhotos: Int,
    totalWaitingSyncPhotos: Int,
    sessionExpired: Boolean,
    liveSystemHealth: LiveSystemHealthSnapshot,
    onOpenLiveHealthDialog: () -> Unit,
    onRetryAllUploads: () -> Unit,
    onReauthenticate: () -> Unit
) {
    val dotColor = when {
        sessionExpired || syncState.stage == SyncStage.SESSION_EXPIRED -> androidx.compose.ui.graphics.Color(0xFFF87171)
        !syncState.isOnline -> AppColors.BrandGold
        syncState.stage == SyncStage.ERROR -> androidx.compose.ui.graphics.Color(0xFFF87171)
        syncState.stage == SyncStage.SYNCING || syncState.stage == SyncStage.PENDING_WRITES -> AppColors.BrandGold
        else -> androidx.compose.ui.graphics.Color(0xFF34D399)
    }
    val statusText = when {
        sessionExpired || syncState.stage == SyncStage.SESSION_EXPIRED -> "Sesi Berakhir"
        !syncState.isOnline -> "Offline"
        else -> syncState.stage.labelId
    }

    Surface(
        color = AppColors.DarkNavy,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cloud_sync_status_strip")
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isCompactPhone = maxWidth < 440.dp
            val compactStatusText = when {
                sessionExpired || syncState.stage == SyncStage.SESSION_EXPIRED -> "Sesi Berakhir"
                !syncState.isOnline -> "Offline"
                isCompactPhone && statusText.contains("Real-Time") -> "Real-Time"
                else -> statusText
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.Md, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = userName,
                            style = MaterialTheme.typography.labelMedium,
                            color = AppColors.OnNavyPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            color = AppColors.BrandGold.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(AppRadius.Sm),
                            border = BorderStroke(1.dp, AppColors.BrandGold.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = roleLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.BrandGold,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (uploadState.activeUploadCount > 0) {
                            Surface(
                                color = AppColors.BrandGold.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(AppRadius.Pill),
                                border = BorderStroke(1.dp, AppColors.BrandGold.copy(alpha = 0.5f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CloudUpload,
                                        contentDescription = "Mengunggah foto",
                                        tint = AppColors.BrandGold,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "Upload ${uploadState.activeUploadCount}",
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = AppColors.BrandGold,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        } else if (totalFailedPhotos > 0) {
                            Surface(
                                color = androidx.compose.ui.graphics.Color(0xFF45161B),
                                shape = RoundedCornerShape(AppRadius.Pill),
                                border = BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0xFFF87171).copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(AppRadius.Pill))
                                    .clickable(onClick = onRetryAllUploads)
                                    .testTag("retry_all_failed_uploads_pill")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = "Coba lagi upload foto gagal",
                                        tint = androidx.compose.ui.graphics.Color(0xFFFCA5A5),
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = if (isCompactPhone) "$totalFailedPhotos Gagal" else "$totalFailedPhotos Gagal • Coba Lagi",
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = androidx.compose.ui.graphics.Color(0xFFFCA5A5),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        } else if (totalWaitingSyncPhotos > 0) {
                            Surface(
                                color = AppColors.BrandGold.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(AppRadius.Pill),
                                border = BorderStroke(1.dp, AppColors.BrandGold.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(AppRadius.Pill))
                                    .clickable(onClick = onRetryAllUploads)
                                    .testTag("waiting_sync_uploads_pill")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CloudUpload,
                                        contentDescription = "Foto menunggu sinkronisasi",
                                        tint = AppColors.BrandGold,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = if (isCompactPhone) "$totalWaitingSyncPhotos Sync" else "$totalWaitingSyncPhotos Menunggu Sync",
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = AppColors.BrandGold,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        LiveSystemStatusBadge(
                            snapshot = liveSystemHealth,
                            compact = isCompactPhone,
                            onClick = onOpenLiveHealthDialog
                        )
                        if (!isCompactPhone || !liveSystemHealth.allSystemsLive) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Text(
                                    text = compactStatusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = dotColor,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                if (sessionExpired || syncState.stage == SyncStage.SESSION_EXPIRED) {
                    Surface(
                        color = AppColors.ErrorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("session_expired_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AppSpacing.Md, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Warning,
                                contentDescription = "Sesi berakhir",
                                tint = AppColors.Error,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Sesi akun Google berakhir. Masuk ulang agar sinkronisasi kembali aktif.",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.Error,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onReauthenticate) {
                                Text(
                                    text = "Masuk Ulang",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AppColors.Error,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(
                    thickness = AppComponentSize.BorderHairline,
                    color = AppColors.OnNavyDivider
                )
            }
        }
    }
}
