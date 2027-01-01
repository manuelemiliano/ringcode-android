package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Doorbell
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Doorbell
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.telecom.TimbreConnectionService
import com.example.telecom.TimbreTelecomManager
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BlockedCallersScreen
import com.example.ui.screens.CallLogsScreen
import com.example.ui.screens.DoorbellDetailScreen
import com.example.ui.screens.DoorbellsScreen
import com.example.ui.screens.IncomingCallScreen
import com.example.ui.screens.InvitationsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VisitorScreen
import com.example.ui.theme.TimbreQRTheme
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.CallViewModel
import com.example.ui.viewmodel.DoorbellsViewModel

private const val ROUTE_DOORBELLS = "doorbells"
private const val ROUTE_INVITATIONS = "invitations"
private const val ROUTE_LOGS = "logs"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_DOORBELL_DETAIL = "doorbell_detail/{uuid}"
private const val ROUTE_BLOCKED_CALLERS = "blocked_callers"
private const val ROUTE_VISITOR = "visitor"

private data class NavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val TopDestinations = listOf(
    NavDestination(ROUTE_DOORBELLS, "Timbres", Icons.Rounded.Doorbell, Icons.Outlined.Doorbell),
    NavDestination(ROUTE_INVITATIONS, "Invitaciones", Icons.Rounded.Mail, Icons.Outlined.MailOutline),
    NavDestination(ROUTE_LOGS, "Bitácora", Icons.Rounded.History, Icons.Outlined.History),
    NavDestination(ROUTE_SETTINGS, "Ajustes", Icons.Rounded.Settings, Icons.Outlined.Settings),
)

class MainActivity : ComponentActivity() {
    private var deepLinkQrHash by mutableStateOf<String?>(null)
    private var pendingAnswerCallUuid by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        val container = (application as TimbreApplication).container

        setContent {
            TimbreQRTheme {
                TimbreQRAppRoot(
                    container = container,
                    initialDeepLinkQr = deepLinkQrHash,
                    onConsumeDeepLink = { deepLinkQrHash = null },
                    pendingAnswerCallUuid = pendingAnswerCallUuid,
                    onConsumePendingAnswer = { pendingAnswerCallUuid = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val callAction = intent?.getStringExtra(TimbreTelecomManager.EXTRA_CALL_ACTION)
        val callUuid = intent?.getStringExtra(TimbreConnectionService.EXTRA_CALL_UUID)
        if (callAction == TimbreTelecomManager.ACTION_ANSWER && !callUuid.isNullOrBlank()) {
            pendingAnswerCallUuid = callUuid
        }

        val data = intent?.data ?: return
        if (data.scheme == "timbreqr" && data.host == "qr") {
            val hash = data.pathSegments.firstOrNull()
            if (!hash.isNullOrBlank()) {
                deepLinkQrHash = hash
            }
        }
    }
}

@Composable
private fun TimbreQRAppRoot(
    container: AppContainer,
    initialDeepLinkQr: String?,
    onConsumeDeepLink: () -> Unit,
    pendingAnswerCallUuid: String?,
    onConsumePendingAnswer: () -> Unit
) {
    val authViewModel: AuthViewModel = viewModel(factory = AuthViewModel.factory(container.repository))
    val doorbellsViewModel: DoorbellsViewModel = viewModel(factory = DoorbellsViewModel.factory(container.repository))
    val callViewModel: CallViewModel = viewModel(
        factory = CallViewModel.factory(
            context = container.repository.let { (androidx.compose.ui.platform.LocalContext.current) },
            repository = container.repository,
            reverbClient = container.reverbClient,
            telecomManager = container.telecomManager,
            webRtcManager = container.webRtcManager
        )
    )

    val session by authViewModel.session.collectAsStateWithLifecycle()
    val authUiState by authViewModel.uiState.collectAsStateWithLifecycle()
    val doorbellsState by doorbellsViewModel.uiState.collectAsStateWithLifecycle()
    val localLogs by doorbellsViewModel.callLogs.collectAsStateWithLifecycle()
    val blockedCallers by doorbellsViewModel.blockedCallers.collectAsStateWithLifecycle()
    val callState by callViewModel.state.collectAsStateWithLifecycle()
    val reverbState by callViewModel.reverbState.collectAsStateWithLifecycle()
    val webRtcState by callViewModel.webRtcState.collectAsStateWithLifecycle()

    var showVisitorOverlay by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    // Request POST_NOTIFICATIONS runtime permission on Android 13+ when signed in
    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(session.isAuthenticated, session.userId, session.reverbWsUrl) {
        if (session.isAuthenticated) {
            callViewModel.connectReverbForAuthenticatedUser()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            callViewModel.disconnectReverb()
        }
    }

    LaunchedEffect(initialDeepLinkQr) {
        if (!initialDeepLinkQr.isNullOrBlank()) {
            showVisitorOverlay = true
            callViewModel.resolveVisitorQr(initialDeepLinkQr)
            onConsumeDeepLink()
        }
    }

    LaunchedEffect(pendingAnswerCallUuid, callState.incomingCall?.callUuid) {
        val targetUuid = pendingAnswerCallUuid
        val incoming = callState.incomingCall
        if (!targetUuid.isNullOrBlank() && incoming != null && incoming.callUuid == targetUuid) {
            callViewModel.answerIncomingCall()
            onConsumePendingAnswer()
        }
    }

    LaunchedEffect(callState.statusBanner) {
        val msg = callState.statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            callViewModel.clearBanner()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Priority 1: Active Bidirectional WebRTC Video Call (RF-09 & RF-11)
        val activeCall = callState.activeCall
        val incomingCall = callState.incomingCall

        when {
            activeCall != null -> {
                ActiveCallScreen(
                    callContext = activeCall,
                    webRtcState = webRtcState,
                    webRtcManager = callViewModel.webRtcManager,
                    onToggleMute = { callViewModel.webRtcManager.toggleMute() },
                    onToggleCamera = { callViewModel.webRtcManager.toggleCamera() },
                    onFlipCamera = { callViewModel.webRtcManager.flipCamera() },
                    onToggleSpeaker = { callViewModel.webRtcManager.toggleSpeaker() },
                    onToggleRecording = { callViewModel.toggleRecording() },
                    onEndCall = { callViewModel.endActiveCall() }
                )
            }
            // Priority 2: Incoming Call Screen with Visitor Photo Preview BEFORE Answering (RF-08)
            incomingCall != null -> {
                IncomingCallScreen(
                    payload = incomingCall,
                    onAnswer = { callViewModel.answerIncomingCall() },
                    onReject = { callViewModel.rejectIncomingCall() },
                    onBlock = { callViewModel.blockIncomingCaller() }
                )
            }
            // Priority 3: Visitor Mode (Section F public endpoints, accessible before or after login)
            showVisitorOverlay -> {
                VisitorScreen(
                    visitorState = callState.visitor,
                    onBack = {
                        callViewModel.resetVisitorFlow()
                        showVisitorOverlay = false
                    },
                    onResolveQr = { callViewModel.resolveVisitorQr(it) },
                    onSelectUnit = { uuid, label -> callViewModel.selectVisitorUnit(uuid, label) },
                    onUpdateLocation = { lat, lng -> callViewModel.updateVisitorLocation(lat, lng) },
                    onSetSnapshot = { callViewModel.setVisitorSnapshot(it) },
                    onInitiateCall = { callViewModel.initiateVisitorCall() },
                    onCancelRing = { callViewModel.cancelVisitorRing() },
                    onReset = { callViewModel.resetVisitorFlow() }
                )
            }
            // Priority 4: Resident Authentication Flow (RF-01)
            !session.isAuthenticated -> {
                AuthScreen(
                    uiState = authUiState,
                    session = session,
                    onSwitchMode = authViewModel::switchMode,
                    onLogin = authViewModel::login,
                    onRegister = authViewModel::register,
                    onVerifyEmail = authViewModel::verifyEmail,
                    onResendVerification = authViewModel::resendVerification,
                    onForgotPassword = authViewModel::forgotPassword,
                    onResetPassword = authViewModel::resetPassword,
                    onSaveServerConfig = authViewModel::saveServerConfig,
                    onOpenVisitorMode = { showVisitorOverlay = true }
                )
            }
            // Priority 5: Authenticated Adaptive Resident Shell
            else -> {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route
                val showTopNav = TopDestinations.any { it.route == currentRoute }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useRail = maxWidth >= 600.dp

                    Scaffold(
                        contentWindowInsets = WindowInsets.safeDrawing,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            if (!useRail && showTopNav) {
                                NavigationBar {
                                    TopDestinations.forEach { dest ->
                                        val selected = currentRoute == dest.route
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = {
                                                if (!selected) {
                                                    doorbellsViewModel.clearFeedback()
                                                    navController.navigate(dest.route) {
                                                        popUpTo(ROUTE_DOORBELLS) { saveState = true }
                                                        launchSingleTop = true
                                                        restoreState = true
                                                    }
                                                }
                                            },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = dest.label
                                                )
                                            },
                                            label = { Text(dest.label) },
                                            modifier = Modifier.testTag("nav_${dest.route}")
                                        )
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
                            if (useRail && showTopNav) {
                                NavigationRail {
                                    TopDestinations.forEach { dest ->
                                        val selected = currentRoute == dest.route
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = {
                                                if (!selected) {
                                                    doorbellsViewModel.clearFeedback()
                                                    navController.navigate(dest.route) {
                                                        popUpTo(ROUTE_DOORBELLS) { saveState = true }
                                                        launchSingleTop = true
                                                        restoreState = true
                                                    }
                                                }
                                            },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = dest.label
                                                )
                                            },
                                            label = { Text(dest.label) },
                                            modifier = Modifier.testTag("rail_${dest.route}")
                                        )
                                    }
                                }
                            }

                            NavHost(
                                navController = navController,
                                startDestination = ROUTE_DOORBELLS,
                                modifier = Modifier.weight(1f)
                            ) {
                                composable(ROUTE_DOORBELLS) {
                                    DoorbellsScreen(
                                        uiState = doorbellsState,
                                        reverbState = reverbState,
                                        onRefresh = { doorbellsViewModel.refreshDoorbells() },
                                        onSelectRoleFilter = doorbellsViewModel::setRoleFilter,
                                        onOpenDoorbell = { uuid ->
                                            doorbellsViewModel.clearFeedback()
                                            navController.navigate("doorbell_detail/$uuid")
                                        },
                                        onCreateDoorbell = { name, type, cat, geo, lat, lng, radius ->
                                            doorbellsViewModel.createDoorbell(name, type, cat, geo, lat, lng, radius)
                                        },
                                        onResumeDoorbell = doorbellsViewModel::resumeDoorbell
                                    )
                                }

                                composable(
                                    route = ROUTE_DOORBELL_DETAIL,
                                    arguments = listOf(navArgument("uuid") { type = NavType.StringType })
                                ) { entry ->
                                    val uuid = entry.arguments?.getString("uuid").orEmpty()
                                    DoorbellDetailScreen(
                                        doorbellUuid = uuid,
                                        uiState = doorbellsState,
                                        currentUserId = session.userId,
                                        onLoad = doorbellsViewModel::loadDoorbellDetail,
                                        onBack = { navController.popBackStack() },
                                        onSaveQrStyle = { db, style ->
                                            doorbellsViewModel.updateDoorbellConfig(db, qrStyle = style)
                                        },
                                        onSaveGeofence = { db, enabled, lat, lng, radius ->
                                            doorbellsViewModel.updateDoorbellConfig(
                                                doorbell = db,
                                                geofenceEnabled = enabled,
                                                lat = lat,
                                                lng = lng,
                                                radiusMeters = radius
                                            )
                                        },
                                        onPauseDoorbell = doorbellsViewModel::pauseDoorbell,
                                        onResumeDoorbell = doorbellsViewModel::resumeDoorbell,
                                        onDeleteDoorbell = { id ->
                                            doorbellsViewModel.deleteDoorbell(id) {
                                                navController.popBackStack()
                                            }
                                        },
                                        onCreateUnit = doorbellsViewModel::createUnit,
                                        onDeleteUnit = doorbellsViewModel::deleteUnit,
                                        onInviteEmail = doorbellsViewModel::inviteMemberByEmail,
                                        onGenerateInviteCode = doorbellsViewModel::generateInviteCode,
                                        onRemoveMember = doorbellsViewModel::removeMember
                                    )
                                }

                                composable(ROUTE_INVITATIONS) {
                                    InvitationsScreen(
                                        uiState = doorbellsState,
                                        onRefresh = doorbellsViewModel::refreshInvitations,
                                        onRedeemCode = doorbellsViewModel::redeemInviteCode,
                                        onAcceptInvitation = doorbellsViewModel::acceptInvitation,
                                        onRejectInvitation = doorbellsViewModel::rejectInvitation
                                    )
                                }

                                composable(ROUTE_LOGS) {
                                    CallLogsScreen(
                                        logs = localLogs,
                                        uiState = doorbellsState,
                                        onSyncAll = doorbellsViewModel::syncAllLogs,
                                        onDownloadSnapshot = doorbellsViewModel::downloadSnapshot,
                                        onDeleteLog = doorbellsViewModel::deleteLocalLog,
                                        onBlockCaller = doorbellsViewModel::blockCaller
                                    )
                                }

                                composable(ROUTE_SETTINGS) {
                                    SettingsScreen(
                                        session = session,
                                        uiState = doorbellsState,
                                        reverbState = reverbState,
                                        onReconnectReverb = callViewModel::connectReverbForAuthenticatedUser,
                                        onSaveServerConfig = { api, ws ->
                                            doorbellsViewModel.saveServerConfig(api, ws)
                                            callViewModel.connectReverbForAuthenticatedUser()
                                        },
                                        onSaveRingtone = doorbellsViewModel::saveRingtone,
                                        onSaveAlertPrefs = doorbellsViewModel::saveAlertPrefs,
                                        onSyncFcmToken = doorbellsViewModel::syncFcmToken,
                                        onOpenVisitorMode = { showVisitorOverlay = true },
                                        onOpenBlockedCallers = { navController.navigate(ROUTE_BLOCKED_CALLERS) },
                                        blockedCount = blockedCallers.size,
                                        onLogout = {
                                            callViewModel.disconnectReverb()
                                            authViewModel.logout {}
                                        }
                                    )
                                }

                                composable(ROUTE_BLOCKED_CALLERS) {
                                    BlockedCallersScreen(
                                        blockedCallers = blockedCallers,
                                        onBack = { navController.popBackStack() },
                                        onUnblock = doorbellsViewModel::unblockCaller
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
