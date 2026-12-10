package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.firestore.QuadCallRepository
import com.example.data.model.AppPreferences
import com.example.data.model.UiState
import com.example.data.preferences.UserPreferencesRepository
import com.example.service.CallNotificationService
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.attemptAutoSignIn
import com.example.ui.auth.signOut
import com.example.ui.components.IncomingCallBanner
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.ContactsSyncScreen
import com.example.ui.screens.DialerKeypadScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.QrInviteScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.QuadCallTheme
import com.example.ui.viewmodel.QuadCallViewModel
import com.example.util.QrCodeHelper
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data object ContactsRoute

@Serializable
data object KeypadRoute

@Serializable
data object QrRoute

@Serializable
data object SettingsRoute

@Serializable
data class ActiveCallRoute(val roomCode: String)

private data class TopLevelDestination(
    val route: Any,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private data class PendingCallIntent(
    val roomCode: String,
    val inviteId: String? = null,
    val fromAnswerAction: Boolean = false
)

class MainActivity : ComponentActivity() {

    private var pendingCallIntent by mutableStateOf<PendingCallIntent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        val prefsRepo = UserPreferencesRepository(applicationContext)

        setContent {
            val prefs by prefsRepo.preferencesFlow.collectAsStateWithLifecycle(
                initialValue = AppPreferences()
            )
            QuadCallTheme(themeMode = prefs.themeMode) {
                QuadCallRoot(
                    prefsRepo = prefsRepo,
                    pendingCallIntent = pendingCallIntent,
                    onConsumePendingRoom = { pendingCallIntent = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val dataString = intent.dataString
        if (dataString != null) {
            val parsed = QrCodeHelper.parseInvitePayload(dataString)
            if (parsed != null) {
                pendingCallIntent = PendingCallIntent(roomCode = parsed.roomCode)
                return
            }
        }
        val extraRoom = intent.getStringExtra(CallNotificationService.EXTRA_ROOM_CODE)
        val extraInviteId = intent.getStringExtra(CallNotificationService.EXTRA_INVITE_ID)
        val isAnswerAction = intent.action == CallNotificationService.ACTION_ANSWER_CALL
        if (!extraRoom.isNullOrBlank() && extraRoom.length == 6) {
            pendingCallIntent = PendingCallIntent(
                roomCode = extraRoom,
                inviteId = extraInviteId,
                fromAnswerAction = isAnswerAction
            )
        }
    }
}

@Composable
private fun QuadCallRoot(
    prefsRepo: UserPreferencesRepository,
    pendingCallIntent: PendingCallIntent?,
    onConsumePendingRoom: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isFirebaseReady = remember(context) {
        FirebaseApp.getApps(context).isNotEmpty() ||
            runCatching { FirebaseApp.initializeApp(context) != null }.getOrDefault(false)
    }

    if (!isFirebaseReady) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            color = MaterialTheme.colorScheme.background
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Firebase Config Missing",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "app/google-services.json was not included when this APK was built. Add app/google-services.json to the app/ directory and rebuild.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        return
    }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(Unit) {
        if (Firebase.auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = CredentialManager.create(context),
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        key(user.uid) {
            AuthenticatedQuadCallApp(
                currentUserId = user.uid,
                userEmail = user.email,
                prefsRepo = prefsRepo,
                pendingCallIntent = pendingCallIntent,
                onConsumePendingRoom = onConsumePendingRoom
            )
        }
    }
}

@Composable
private fun AuthenticatedQuadCallApp(
    currentUserId: String,
    userEmail: String?,
    prefsRepo: UserPreferencesRepository,
    pendingCallIntent: PendingCallIntent?,
    onConsumePendingRoom: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: QuadCallViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                QuadCallViewModel(
                    repository = QuadCallRepository(db),
                    prefsRepository = prefsRepo,
                    appContext = app.applicationContext,
                    currentUserId = currentUserId
                )
            }
        }
    )

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {}

    LaunchedEffect(currentUserId) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val userProfileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val contactsState by viewModel.contacts.collectAsStateWithLifecycle()
    val hasContactsPermission by viewModel.hasContactsPermission.collectAsStateWithLifecycle()
    val syncedContactsState by viewModel.syncedContacts.collectAsStateWithLifecycle()
    val isSyncingPhonebook by viewModel.isSyncingPhonebook.collectAsStateWithLifecycle()
    val contactsSearchQuery by viewModel.contactsSearchQuery.collectAsStateWithLifecycle()
    val contactsFilter by viewModel.contactsFilter.collectAsStateWithLifecycle()
    val pendingWhatsAppInvite by viewModel.pendingWhatsAppInvite.collectAsStateWithLifecycle()
    val activeRoomsState by viewModel.activeRooms.collectAsStateWithLifecycle()
    val incomingInvite by viewModel.incomingInvite.collectAsStateWithLifecycle()
    val activeCallState by viewModel.activeCallState.collectAsStateWithLifecycle()
    val rtcState by viewModel.rtcState.collectAsStateWithLifecycle()
    val liveKitState by viewModel.liveKitState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isInActiveCall = currentDestination?.hasRoute<ActiveCallRoute>() == true

    LaunchedEffect(Unit) {
        viewModel.toastEvents.collectLatest { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.navigateToCallEvent.collectLatest { roomCode ->
            navController.navigate(ActiveCallRoute(roomCode)) {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.callEndedEvent.collectLatest {
            if (navController.currentBackStackEntry?.destination?.hasRoute<ActiveCallRoute>() == true) {
                navController.popBackStack()
            }
        }
    }

    LaunchedEffect(pendingCallIntent) {
        if (pendingCallIntent != null) {
            viewModel.handlePendingRoomIntent(
                roomCode = pendingCallIntent.roomCode,
                inviteId = pendingCallIntent.inviteId,
                fromAnswerAction = pendingCallIntent.fromAnswerAction
            ) { code ->
                navController.navigate(ActiveCallRoute(code)) {
                    launchSingleTop = true
                }
            }
            onConsumePendingRoom()
        }
    }

    val destinations = remember {
        listOf(
            TopLevelDestination(
                route = HomeRoute,
                labelRes = R.string.nav_rooms,
                selectedIcon = Icons.Rounded.Groups,
                unselectedIcon = Icons.Outlined.Groups,
                testTag = "nav_rooms"
            ),
            TopLevelDestination(
                route = ContactsRoute,
                labelRes = R.string.nav_contacts,
                selectedIcon = Icons.Rounded.Contacts,
                unselectedIcon = Icons.Outlined.Contacts,
                testTag = "nav_contacts"
            ),
            TopLevelDestination(
                route = KeypadRoute,
                labelRes = R.string.nav_keypad,
                selectedIcon = Icons.Rounded.Dialpad,
                unselectedIcon = Icons.Outlined.Dialpad,
                testTag = "nav_keypad"
            ),
            TopLevelDestination(
                route = QrRoute,
                labelRes = R.string.nav_qr,
                selectedIcon = Icons.Rounded.QrCode2,
                unselectedIcon = Icons.Outlined.QrCode2,
                testTag = "nav_qr"
            ),
            TopLevelDestination(
                route = SettingsRoute,
                labelRes = R.string.nav_settings,
                selectedIcon = Icons.Rounded.Settings,
                unselectedIcon = Icons.Outlined.Settings,
                testTag = "nav_settings"
            )
        )
    }

    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val useNavigationRail = screenWidthDp >= 600

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (!isInActiveCall && !useNavigationRail) {
                NavigationBar {
                    destinations.forEach { dest ->
                        val selected = when (dest.route) {
                            is HomeRoute -> currentDestination?.hasRoute<HomeRoute>() == true
                            is ContactsRoute -> currentDestination?.hasRoute<ContactsRoute>() == true
                            is KeypadRoute -> currentDestination?.hasRoute<KeypadRoute>() == true
                            is QrRoute -> currentDestination?.hasRoute<QrRoute>() == true
                            is SettingsRoute -> currentDestination?.hasRoute<SettingsRoute>() == true
                            else -> false
                        }
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                    contentDescription = stringResource(dest.labelRes)
                                )
                            },
                            label = { Text(stringResource(dest.labelRes)) },
                            modifier = Modifier.testTag(dest.testTag)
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
            if (!isInActiveCall && useNavigationRail) {
                NavigationRail(modifier = Modifier.fillMaxHeight()) {
                    destinations.forEach { dest ->
                        val selected = when (dest.route) {
                            is HomeRoute -> currentDestination?.hasRoute<HomeRoute>() == true
                            is ContactsRoute -> currentDestination?.hasRoute<ContactsRoute>() == true
                            is KeypadRoute -> currentDestination?.hasRoute<KeypadRoute>() == true
                            is QrRoute -> currentDestination?.hasRoute<QrRoute>() == true
                            is SettingsRoute -> currentDestination?.hasRoute<SettingsRoute>() == true
                            else -> false
                        }
                        NavigationRailItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                    contentDescription = stringResource(dest.labelRes)
                                )
                            },
                            label = { Text(stringResource(dest.labelRes)) },
                            modifier = Modifier.testTag(dest.testTag)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                if (!isInActiveCall) {
                    val activeRoom = activeCallState.room
                    if (activeRoom != null) {
                        Surface(
                            onClick = { navController.navigate(ActiveCallRoute(activeRoom.roomCode)) },
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("minimized_call_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Call,
                                        contentDescription = "Return to active call",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "Tap to return to call • ${activeRoom.roomName}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.leaveActiveCall() },
                                    modifier = Modifier.testTag("minimized_call_hangup_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CallEnd,
                                        contentDescription = "End ongoing call",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                    IncomingCallBanner(
                        invite = incomingInvite,
                        highVolumeActive = preferences.highVolumeRingtoneOverride,
                        onAnswer = { invite -> viewModel.answerIncomingInvite(invite) },
                        onDecline = { invite -> viewModel.declineIncomingInvite(invite) }
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = HomeRoute,
                        modifier = if (isInActiveCall) {
                            Modifier.fillMaxSize()
                        } else {
                            Modifier
                                .widthIn(max = 760.dp)
                                .fillMaxSize()
                        }
                    ) {
                        composable<HomeRoute> {
                            val syncedList = (syncedContactsState as? UiState.Success)?.data.orEmpty()
                            HomeDashboardScreen(
                                userProfileState = userProfileState,
                                contactsState = contactsState,
                                activeRoomsState = activeRoomsState,
                                preferences = preferences,
                                hasContactsPermission = hasContactsPermission,
                                onQuadCallSyncedCount = syncedList.count { it.isOnQuadCall },
                                invitableContactsCount = syncedList.count { !it.isOnQuadCall },
                                onToggleTheme = { viewModel.toggleThemeLightDark() },
                                onOpenContactsSync = {
                                    navController.navigate(ContactsRoute) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                onCreateRoom = { roomName, mode ->
                                    viewModel.createAndEnterRoom(roomName, mode) { code ->
                                        navController.navigate(ActiveCallRoute(code))
                                    }
                                },
                                onJoinRoom = { code ->
                                    viewModel.joinRoomByCode(code) { joinedCode ->
                                        navController.navigate(ActiveCallRoute(joinedCode))
                                    }
                                },
                                onDialFriendCode = { dialCode, mode ->
                                    viewModel.dialFriendByCode(dialCode, mode) { code ->
                                        navController.navigate(ActiveCallRoute(code))
                                    }
                                },
                                onAddContact = { dialCode, slot ->
                                    viewModel.addContactByDialCode(dialCode, slot)
                                },
                                onRemoveContact = { contactId ->
                                    viewModel.removeContact(contactId)
                                },
                                onTestIncomingAlert = {
                                    viewModel.triggerTestIncomingAlert()
                                },
                                onCopiedToast = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }

                        composable<ContactsRoute> {
                            ContactsSyncScreen(
                                userProfileState = userProfileState,
                                hasContactsPermission = hasContactsPermission,
                                syncedContactsState = syncedContactsState,
                                isSyncing = isSyncingPhonebook,
                                searchQuery = contactsSearchQuery,
                                selectedFilter = contactsFilter,
                                pendingWhatsAppInvite = pendingWhatsAppInvite,
                                onContactsPermissionResult = { granted ->
                                    viewModel.syncPhonebookContacts(granted)
                                },
                                onRefreshSync = {
                                    viewModel.syncPhonebookContacts()
                                },
                                onSearchQueryChange = { q ->
                                    viewModel.updateContactsSearchQuery(q)
                                },
                                onFilterChange = { filter ->
                                    viewModel.updateContactsFilter(filter)
                                },
                                onLinkPhoneNumber = { raw ->
                                    viewModel.linkMyPhoneNumber(raw)
                                },
                                onCallContact = { item, mode ->
                                    val code = item.matchedUser?.dialCode
                                    if (!code.isNullOrBlank()) {
                                        viewModel.dialFriendByCode(code, mode) { roomCode ->
                                            navController.navigate(ActiveCallRoute(roomCode))
                                        }
                                    }
                                },
                                onSaveToSpeedDial = { item ->
                                    viewModel.saveSyncedContact(item)
                                },
                                onOpenWhatsAppInvite = { contact, mode ->
                                    viewModel.openWhatsAppInviteForContact(contact, mode)
                                },
                                onInviteModeChange = { mode ->
                                    viewModel.updatePendingWhatsAppInviteMode(mode)
                                },
                                onSendWhatsAppInvite = { shareQr ->
                                    viewModel.sendWhatsAppInvite(context, shareQr)
                                },
                                onJoinInvitedRoom = {
                                    viewModel.joinPendingInviteRoom { code ->
                                        navController.navigate(ActiveCallRoute(code))
                                    }
                                },
                                onDismissInvite = {
                                    viewModel.dismissWhatsAppInvite()
                                }
                            )
                        }

                        composable<KeypadRoute> {
                            DialerKeypadScreen(
                                contactsState = contactsState,
                                onJoinRoomCode = { code ->
                                    viewModel.joinRoomByCode(code) { joinedCode ->
                                        navController.navigate(ActiveCallRoute(joinedCode))
                                    }
                                },
                                onDialFriendCode = { dialCode, mode ->
                                    viewModel.dialFriendByCode(dialCode, mode) { code ->
                                        navController.navigate(ActiveCallRoute(code))
                                    }
                                },
                                onToggleMuteShortcut = {
                                    viewModel.toggleLocalMute()
                                }
                            )
                        }

                        composable<QrRoute> {
                            QrInviteScreen(
                                activeRoomsState = activeRoomsState,
                                onRoomScanned = { scannedCode ->
                                    viewModel.joinRoomByCode(scannedCode) { joinedCode ->
                                        navController.navigate(ActiveCallRoute(joinedCode))
                                    }
                                },
                                onCreateInstantQrRoom = { mode ->
                                    viewModel.createAndEnterRoom("QR Invite Room", mode) { code ->
                                        navController.navigate(ActiveCallRoute(code))
                                    }
                                },
                                onCopiedToast = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }

                        composable<SettingsRoute> {
                            val profile = (userProfileState as? UiState.Success)?.data
                            SettingsScreen(
                                preferences = preferences,
                                userEmail = userEmail,
                                linkedPhoneNumber = profile?.phoneNumber,
                                liveKitConfigStatus = liveKitState.configStatus,
                                onSetThemeMode = { viewModel.setThemeMode(it) },
                                onSetAiNoiseCancellation = { viewModel.setAiNoiseCancellation(it) },
                                onSetAutoGainControl = { viewModel.setAutoGainControl(it) },
                                onSetOpusCodecEnabled = { viewModel.setOpusCodecEnabled(it) },
                                onSetSpatialAudio = { viewModel.setSpatialAudio(it) },
                                onSetLowDataMode = { viewModel.setLowDataMode(it) },
                                onSetHighVolumeRingtone = { viewModel.setHighVolumeRingtoneOverride(it) },
                                onSetVibrate = { viewModel.setVibrateOnIncoming(it) },
                                onTestIncomingAlert = { viewModel.triggerTestIncomingAlert() },
                                onLinkPhoneNumber = { raw -> viewModel.linkMyPhoneNumber(raw) },
                                onSignOut = {
                                    signOut(
                                        credentialManager = credentialManager,
                                        scope = scope,
                                        onBeforeSignOut = {
                                            viewModel.leaveActiveCall()
                                        }
                                    )
                                }
                            )
                        }

                        composable<ActiveCallRoute> { backStackEntry ->
                            val route = backStackEntry.toRoute<ActiveCallRoute>()
                            ActiveCallScreen(
                                roomCode = route.roomCode,
                                currentUserId = currentUserId,
                                callState = activeCallState,
                                rtcState = rtcState,
                                liveKitState = liveKitState,
                                eglBase = viewModel.rtcEngine.eglBase,
                                onInitLiveKitRenderer = { renderer ->
                                    viewModel.liveKitCallingService.initVideoRenderer(renderer)
                                },
                                preferences = preferences,
                                contactsState = contactsState,
                                syncedContactsState = syncedContactsState,
                                onAttachRoom = { hasMic, hasCam ->
                                    viewModel.attachToCallRoom(route.roomCode, hasMic, hasCam)
                                },
                                onToggleMute = { viewModel.toggleLocalMute() },
                                onToggleVideo = { hasCam -> viewModel.toggleLocalVideo(hasCam) },
                                onSwitchCamera = { viewModel.switchCamera() },
                                onToggleSpeaker = { viewModel.toggleSpeakerphone() },
                                onToggleLowData = { viewModel.setLowDataMode(!preferences.lowDataMode) },
                                onToggleAiNoise = { viewModel.setAiNoiseCancellation(!preferences.aiNoiseCancellation) },
                                onToggleAutoGainControl = { viewModel.setAutoGainControl(!preferences.autoGainControl) },
                                onToggleOpusCodec = { viewModel.setOpusCodecEnabled(!preferences.opusCodecEnabled) },
                                onToggleSpatialAudio = { viewModel.setSpatialAudio(!preferences.spatialAudio) },
                                onRingContact = { friend -> viewModel.ringContactInActiveRoom(friend) },
                                onMinimize = { navController.popBackStack() },
                                onLeaveCall = {
                                    viewModel.leaveActiveCall()
                                    navController.popBackStack()
                                },
                                onCopiedToast = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
