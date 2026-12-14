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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.data.model.CallInvite
import com.example.data.model.CallMode
import com.example.data.model.InviteStatus
import com.example.data.model.UiState
import com.example.data.preferences.UserPreferencesRepository
import com.example.service.ActiveChatTracker
import com.example.service.CallNotificationService
import com.example.service.ChatNotificationHelper
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.ConfirmPhoneNumberScreen
import com.example.ui.auth.EmailOtpVerificationScreen
import com.example.ui.auth.EmailOtpViewModel
import com.example.ui.auth.attemptAutoSignIn
import com.example.ui.auth.signOut
import com.example.ui.components.IncomingCallBanner
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.CallHistoryScreen
import com.example.ui.screens.ChatThreadScreen
import com.example.ui.screens.ChatsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.LocalQuadCallColors
import com.example.ui.theme.QuadCallTheme
import com.example.ui.viewmodel.QuadCallViewModel
import com.example.util.QrCodeHelper
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data object ChatsRoute

@Serializable
data object SettingsRoute

@Serializable
data object CallHistoryRoute

@Serializable
data class ChatThreadRoute(
    val peerUid: String,
    val peerName: String,
    val peerDialCode: String = "",
    val peerPhone: String = ""
)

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
    val callerName: String? = null,
    val roomName: String? = null,
    val callMode: String? = null,
    val fromAnswerAction: Boolean = false,
    val showIncomingPromptOnly: Boolean = false
)

private data class PendingChatIntent(
    val peerUid: String,
    val peerName: String
)

class MainActivity : ComponentActivity() {

    private var pendingCallIntent by mutableStateOf<PendingCallIntent?>(null)
    private var pendingChatIntent by mutableStateOf<PendingChatIntent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        val prefsRepo = UserPreferencesRepository(applicationContext)

        setContent {
            val isFirebaseReady = remember(applicationContext) {
                FirebaseApp.getApps(applicationContext).isNotEmpty() ||
                    runCatching { FirebaseApp.initializeApp(applicationContext) != null }.getOrDefault(false)
            }
            var activeUid by remember(isFirebaseReady) {
                mutableStateOf(
                    if (isFirebaseReady) Firebase.auth.currentUser?.uid else null
                )
            }
            DisposableEffect(isFirebaseReady) {
                if (!isFirebaseReady) return@DisposableEffect onDispose {}
                val listener = FirebaseAuth.AuthStateListener { auth ->
                    activeUid = auth.currentUser?.uid
                }
                Firebase.auth.addAuthStateListener(listener)
                onDispose { Firebase.auth.removeAuthStateListener(listener) }
            }

            val loadedPrefs by remember(prefsRepo, activeUid) {
                prefsRepo.preferencesFlowForUser(activeUid).map<AppPreferences, AppPreferences?> { it }
            }.collectAsStateWithLifecycle(initialValue = null)
            val prefs = loadedPrefs ?: AppPreferences()
            QuadCallTheme(themeMode = prefs.themeMode) {
                if (loadedPrefs == null) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {}
                } else {
                    QuadCallRoot(
                        prefsRepo = prefsRepo,
                        pendingCallIntent = pendingCallIntent,
                        onConsumePendingRoom = { pendingCallIntent = null },
                        pendingChatIntent = pendingChatIntent,
                        onConsumePendingChat = { pendingChatIntent = null }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ActiveChatTracker.isAppForeground = true
    }

    override fun onPause() {
        ActiveChatTracker.isAppForeground = false
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == ChatNotificationHelper.ACTION_OPEN_CHAT ||
            intent.hasExtra(ChatNotificationHelper.EXTRA_CHAT_PEER_UID)
        ) {
            val chatPeerUid = intent.getStringExtra(ChatNotificationHelper.EXTRA_CHAT_PEER_UID)
            if (!chatPeerUid.isNullOrBlank()) {
                val chatPeerName = intent.getStringExtra(ChatNotificationHelper.EXTRA_CHAT_PEER_NAME)
                    ?.takeIf { it.isNotBlank() } ?: "QuadCall Contact"
                ChatNotificationHelper.dismissForPeer(applicationContext, chatPeerUid)
                pendingChatIntent = PendingChatIntent(
                    peerUid = chatPeerUid,
                    peerName = chatPeerName
                )
                return
            }
        }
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
        val extraCallerName = intent.getStringExtra(CallNotificationService.EXTRA_CALLER_NAME)
        val extraRoomName = intent.getStringExtra(CallNotificationService.EXTRA_ROOM_NAME)
        val extraCallMode = intent.getStringExtra(CallNotificationService.EXTRA_CALL_MODE)
        val isAnswerAction = intent.action == CallNotificationService.ACTION_ANSWER_CALL
        val isShowIncomingUi = intent.action == CallNotificationService.ACTION_SHOW_INCOMING_UI ||
            (!extraInviteId.isNullOrBlank() && !isAnswerAction)

        if ((isAnswerAction || isShowIncomingUi) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }

        if (!extraRoom.isNullOrBlank() && extraRoom.length == 6) {
            pendingCallIntent = PendingCallIntent(
                roomCode = extraRoom,
                inviteId = extraInviteId,
                callerName = extraCallerName,
                roomName = extraRoomName,
                callMode = extraCallMode,
                fromAnswerAction = isAnswerAction,
                showIncomingPromptOnly = isShowIncomingUi
            )
        }
    }
}

@Composable
private fun QuadCallRoot(
    prefsRepo: UserPreferencesRepository,
    pendingCallIntent: PendingCallIntent?,
    onConsumePendingRoom: () -> Unit,
    pendingChatIntent: PendingChatIntent?,
    onConsumePendingChat: () -> Unit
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

    val emailOtpViewModel: EmailOtpViewModel = viewModel()
    val otpUiState by emailOtpViewModel.uiState.collectAsStateWithLifecycle()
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
        if (otpUiState.activeEmail != null) {
            EmailOtpVerificationScreen(
                uiState = otpUiState,
                onVerifyOtp = { code -> emailOtpViewModel.verifyCode(code) },
                onResendOtp = {
                    otpUiState.activeEmail?.let { target ->
                        emailOtpViewModel.sendOtp(target)
                    }
                },
                onClearFeedback = { emailOtpViewModel.clearFeedback() },
                onBackToLogin = { emailOtpViewModel.backToLogin() },
                onAuthReady = { currentUser = Firebase.auth.currentUser }
            )
        } else {
            AuthScreen(
                otpUiState = otpUiState,
                onSendEmailOtp = { rawEmail -> emailOtpViewModel.sendOtp(rawEmail) },
                onClearOtpFeedback = { emailOtpViewModel.clearFeedback() },
                onAuthSuccess = { currentUser = Firebase.auth.currentUser }
            )
        }
    } else {
        key(user.uid) {
            AuthenticatedQuadCallApp(
                currentUserId = user.uid,
                userDisplayName = user.displayName,
                userEmail = otpUiState.verifiedEmail ?: user.email,
                userPhotoUrl = user.photoUrl?.toString(),
                verifiedOtpEmail = otpUiState.verifiedEmail,
                onResetOtpSession = { emailOtpViewModel.resetAll() },
                prefsRepo = prefsRepo,
                pendingCallIntent = pendingCallIntent,
                onConsumePendingRoom = onConsumePendingRoom,
                pendingChatIntent = pendingChatIntent,
                onConsumePendingChat = onConsumePendingChat
            )
        }
    }
}

@Composable
private fun AuthenticatedQuadCallApp(
    currentUserId: String,
    userDisplayName: String?,
    userEmail: String?,
    userPhotoUrl: String?,
    verifiedOtpEmail: String?,
    onResetOtpSession: () -> Unit,
    prefsRepo: UserPreferencesRepository,
    pendingCallIntent: PendingCallIntent?,
    onConsumePendingRoom: () -> Unit,
    pendingChatIntent: PendingChatIntent?,
    onConsumePendingChat: () -> Unit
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
                    currentUserId = currentUserId,
                    preferredEmail = verifiedOtpEmail
                )
            }
        }
    )

    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val userProfileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val isSavingPhone by viewModel.isSavingPhone.collectAsStateWithLifecycle()
    val phoneConfirmError by viewModel.phoneConfirmError.collectAsStateWithLifecycle()
    val contactsState by viewModel.contacts.collectAsStateWithLifecycle()
    val hasContactsPermission by viewModel.hasContactsPermission.collectAsStateWithLifecycle()
    val syncedContactsState by viewModel.syncedContacts.collectAsStateWithLifecycle()
    val isSyncingPhonebook by viewModel.isSyncingPhonebook.collectAsStateWithLifecycle()
    val contactsSearchQuery by viewModel.contactsSearchQuery.collectAsStateWithLifecycle()
    val callHistoryState by viewModel.callHistory.collectAsStateWithLifecycle()
    val incomingInvite by viewModel.incomingInvite.collectAsStateWithLifecycle()
    val activeCallState by viewModel.activeCallState.collectAsStateWithLifecycle()
    val rtcState by viewModel.rtcState.collectAsStateWithLifecycle()
    val liveKitState by viewModel.liveKitState.collectAsStateWithLifecycle()
    val audioDiagnostics by viewModel.audioDiagnostics.collectAsStateWithLifecycle()

    val startupPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val contactsGranted = results[Manifest.permission.READ_CONTACTS]
            ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED)
        viewModel.syncPhonebookContacts(contactsGranted)
    }

    val hasSavedPhone = !(userProfileState as? UiState.Success)?.data?.phoneNumber.isNullOrBlank()

    LaunchedEffect(currentUserId, hasSavedPhone) {
        if (!hasSavedPhone) return@LaunchedEffect
        val hasContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

        if (hasContacts) {
            viewModel.syncPhonebookContacts(granted = true)
        }

        val toRequest = buildList {
            if (!hasContacts) add(Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (toRequest.isNotEmpty()) {
            startupPermissionLauncher.launch(toRequest.toTypedArray())
        }
    }

    when (val profileState = userProfileState) {
        UiState.Loading -> {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding(),
                color = MaterialTheme.colorScheme.background
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                }
            }
            return
        }
        is UiState.Success -> {
            val profile = profileState.data
            if (profile == null || profile.phoneNumber.isNullOrBlank()) {
                ConfirmPhoneNumberScreen(
                    userName = profile?.name?.takeIf { it.isNotBlank() }
                        ?: profile?.displayName?.takeIf { it.isNotBlank() }
                        ?: userDisplayName
                        ?: userEmail?.substringBefore("@")
                        ?: "QuadCall User",
                    userEmail = profile?.email ?: userEmail,
                    userPhotoUrl = profile?.photoUrl ?: userPhotoUrl,
                    isSaving = isSavingPhone,
                    errorMessage = phoneConfirmError,
                    onClearError = { viewModel.clearPhoneConfirmError() },
                    onConfirmPhone = { normalizedPhone ->
                        viewModel.confirmAndSavePhoneNumber(normalizedPhone)
                    },
                    onSwitchAccount = {
                        signOut(
                            credentialManager = credentialManager,
                            scope = scope,
                            onBeforeSignOut = {
                                viewModel.leaveActiveCall()
                                onResetOtpSession()
                            }
                        )
                    }
                )
                return
            }
        }
        is UiState.Error -> {
            ConfirmPhoneNumberScreen(
                userName = userDisplayName ?: userEmail?.substringBefore("@") ?: "QuadCall User",
                userEmail = userEmail,
                userPhotoUrl = userPhotoUrl,
                isSaving = isSavingPhone,
                errorMessage = phoneConfirmError ?: profileState.message,
                onClearError = { viewModel.clearPhoneConfirmError() },
                onConfirmPhone = { normalizedPhone ->
                    viewModel.confirmAndSavePhoneNumber(normalizedPhone)
                },
                onSwitchAccount = {
                    signOut(
                        credentialManager = credentialManager,
                        scope = scope,
                        onBeforeSignOut = {
                            viewModel.leaveActiveCall()
                            onResetOtpSession()
                        }
                    )
                }
            )
            return
        }
    }

    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isInActiveCall = currentDestination?.hasRoute<ActiveCallRoute>() == true
    val isInChatThread = currentDestination?.hasRoute<ChatThreadRoute>() == true
    val showBottomBar = !isInActiveCall && !isInChatThread

    var openProfileSignal by remember { mutableIntStateOf(0) }
    var openPrivacySignal by remember { mutableIntStateOf(0) }
    var pendingWakeInvite by remember { mutableStateOf<CallInvite?>(null) }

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

    LaunchedEffect(incomingInvite) {
        if (incomingInvite != null) {
            pendingWakeInvite = null
        }
    }

    LaunchedEffect(pendingCallIntent) {
        if (pendingCallIntent != null) {
            if (pendingCallIntent.showIncomingPromptOnly) {
                pendingWakeInvite = CallInvite(
                    id = pendingCallIntent.inviteId.orEmpty(),
                    callerName = pendingCallIntent.callerName?.takeIf { it.isNotBlank() } ?: "Incoming Call",
                    calleeUid = currentUserId,
                    roomId = pendingCallIntent.roomCode,
                    roomName = pendingCallIntent.roomName?.takeIf { it.isNotBlank() } ?: "4-Person Room",
                    callMode = pendingCallIntent.callMode ?: CallMode.VIDEO.name,
                    status = InviteStatus.RINGING.name
                )
            } else {
                pendingWakeInvite = null
                viewModel.handlePendingRoomIntent(
                    roomCode = pendingCallIntent.roomCode,
                    inviteId = pendingCallIntent.inviteId,
                    fromAnswerAction = pendingCallIntent.fromAnswerAction
                ) { code ->
                    navController.navigate(ActiveCallRoute(code)) {
                        launchSingleTop = true
                    }
                }
            }
            onConsumePendingRoom()
        }
    }

    LaunchedEffect(pendingChatIntent) {
        if (pendingChatIntent != null) {
            navController.navigate(
                ChatThreadRoute(
                    peerUid = pendingChatIntent.peerUid,
                    peerName = pendingChatIntent.peerName
                )
            ) {
                launchSingleTop = true
            }
            onConsumePendingChat()
        }
    }

    // 3-tab order: 1) Chats, 2) Settings, 3) Call History
    val destinations = remember {
        listOf(
            TopLevelDestination(
                route = ChatsRoute,
                labelRes = R.string.nav_chats,
                selectedIcon = Icons.AutoMirrored.Rounded.Chat,
                unselectedIcon = Icons.AutoMirrored.Outlined.Chat,
                testTag = "nav_chats"
            ),
            TopLevelDestination(
                route = SettingsRoute,
                labelRes = R.string.nav_settings,
                selectedIcon = Icons.Rounded.Settings,
                unselectedIcon = Icons.Outlined.Settings,
                testTag = "nav_settings"
            ),
            TopLevelDestination(
                route = CallHistoryRoute,
                labelRes = R.string.nav_call_history,
                selectedIcon = Icons.Rounded.History,
                unselectedIcon = Icons.Outlined.History,
                testTag = "nav_call_history"
            )
        )
    }

    val currentProfile = (userProfileState as? UiState.Success)?.data
    val drawerDisplayName = currentProfile?.displayName?.takeIf { it.isNotBlank() }
        ?: userEmail?.substringBefore("@")?.takeIf { it.isNotBlank() }
        ?: "QuadCall User"

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = showBottomBar && currentDestination?.hasRoute<ChatsRoute>() == true,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.width(300.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)) {
                                        append("Quad")
                                    }
                                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)) {
                                        append("Call")
                                    }
                                },
                                style = MaterialTheme.typography.headlineSmall
                            )
                            IconButton(
                                onClick = { scope.launch { drawerState.close() } },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.chats_close_menu)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = drawerDisplayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!userEmail.isNullOrBlank()) {
                                    Text(
                                        text = userEmail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                val code = currentProfile?.dialCode.orEmpty()
                                if (code.isNotBlank()) {
                                    Text(
                                        text = "Dial Code: $code",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            NavigationDrawerItem(
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.AccountCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary
                                    )
                                },
                                label = { Text(stringResource(R.string.drawer_my_profile)) },
                                selected = false,
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    openProfileSignal += 1
                                },
                                colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent)
                            )
                            NavigationDrawerItem(
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                label = { Text(stringResource(R.string.drawer_privacy_security)) },
                                selected = false,
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    openPrivacySignal += 1
                                },
                                colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent)
                            )
                            NavigationDrawerItem(
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                label = { Text(stringResource(R.string.drawer_settings)) },
                                selected = currentDestination?.hasRoute<SettingsRoute>() == true,
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    navController.navigate(SettingsRoute) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent)
                            )
                            NavigationDrawerItem(
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                label = { Text(stringResource(R.string.drawer_call_history)) },
                                selected = currentDestination?.hasRoute<CallHistoryRoute>() == true,
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    navController.navigate(CallHistoryRoute) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent)
                            )
                        }
                    }

                    NavigationDrawerItem(
                        icon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.drawer_sign_out),
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            signOut(
                                credentialManager = credentialManager,
                                scope = scope,
                                onBeforeSignOut = {
                                    viewModel.leaveActiveCall()
                                    prefsRepo.setVerifiedGoogleOtpSessionKey(null)
                                    onResetOtpSession()
                                }
                            )
                        },
                        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent)
                    )
                }
            }
        }
    ) {
        Scaffold(
            contentWindowInsets = when {
                isInActiveCall -> WindowInsets(0, 0, 0, 0)
                isInChatThread -> WindowInsets.statusBars
                else -> WindowInsets.safeDrawing
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showBottomBar) {
                    val extraColors = LocalQuadCallColors.current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(extraColors.homeNavBg)
                            .navigationBarsPadding()
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        destinations.forEach { dest ->
                            val selected = when (dest.route) {
                                is ChatsRoute -> currentDestination?.hasRoute<ChatsRoute>() == true
                                is SettingsRoute -> currentDestination?.hasRoute<SettingsRoute>() == true
                                is CallHistoryRoute -> currentDestination?.hasRoute<CallHistoryRoute>() == true
                                else -> false
                            }
                            Column(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(
                                        if (selected) extraColors.homeNavSelectedPill else Color.Transparent
                                    )
                                    .clickable {
                                        navController.navigate(dest.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                    .padding(horizontal = 20.dp, vertical = 8.dp)
                                    .testTag(dest.testTag),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                    contentDescription = stringResource(dest.labelRes),
                                    tint = if (selected) extraColors.homeCyan else extraColors.homeSilver
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(dest.labelRes),
                                    color = extraColors.homeSilver,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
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
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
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
                val displayedInvite = incomingInvite ?: pendingWakeInvite
                IncomingCallBanner(
                    invite = displayedInvite,
                    highVolumeActive = preferences.highVolumeRingtoneOverride,
                    onAnswer = { invite ->
                        pendingWakeInvite = null
                        viewModel.answerIncomingInvite(invite)
                    },
                    onDecline = { invite ->
                        pendingWakeInvite = null
                        viewModel.declineIncomingInvite(invite)
                    }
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
                    startDestination = ChatsRoute,
                    modifier = if (isInActiveCall) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxSize()
                    }
                ) {
                    composable<ChatsRoute> {
                        ChatsScreen(
                            userProfileState = userProfileState,
                            userEmail = userEmail,
                            openProfileSignal = openProfileSignal,
                            openPrivacySignal = openPrivacySignal,
                            savedContactsState = contactsState,
                            hasContactsPermission = hasContactsPermission,
                            syncedContactsState = syncedContactsState,
                            isSyncing = isSyncingPhonebook,
                            searchQuery = contactsSearchQuery,
                            onContactsPermissionResult = { granted ->
                                viewModel.syncPhonebookContacts(granted)
                            },
                            onRefreshSync = {
                                viewModel.syncPhonebookContacts()
                            },
                            onSearchQueryChange = { q ->
                                viewModel.updateContactsSearchQuery(q)
                            },
                            onLinkPhoneNumber = { raw ->
                                viewModel.linkMyPhoneNumber(raw)
                            },
                            onAddContactByDialCode = { code ->
                                viewModel.addContactByDialCode(code)
                            },
                            onOpenChat = { peerUid, peerName, peerDialCode, peerPhone ->
                                navController.navigate(
                                    ChatThreadRoute(
                                        peerUid = peerUid,
                                        peerName = peerName,
                                        peerDialCode = peerDialCode,
                                        peerPhone = peerPhone
                                    )
                                )
                            },
                            onStartDirectCall = { calleeUid, calleeName, callMode ->
                                viewModel.startDirectCall(
                                    calleeUid = calleeUid,
                                    calleeName = calleeName,
                                    callMode = callMode
                                ) { roomCode ->
                                    navController.navigate(ActiveCallRoute(roomCode)) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onCreateGroupRoom = { roomName, callMode ->
                                viewModel.createAndEnterRoom(
                                    roomName = roomName,
                                    callMode = callMode
                                ) { roomCode ->
                                    navController.navigate(ActiveCallRoute(roomCode)) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onJoinRoomCode = { roomCode ->
                                viewModel.joinRoomByCode(roomCode) { joinedCode ->
                                    navController.navigate(ActiveCallRoute(joinedCode)) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onInviteOnWhatsApp = { contact ->
                                viewModel.inviteContactOnWhatsApp(context, contact)
                            },
                            onOpenMenu = {
                                scope.launch { drawerState.open() }
                            },
                            onNavigateToSettings = {
                                navController.navigate(SettingsRoute) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        )
                    }

                    composable<ChatThreadRoute> { backStackEntry ->
                        val route = backStackEntry.toRoute<ChatThreadRoute>()
                        DisposableEffect(route.peerUid) {
                            ActiveChatTracker.activeChatPeerUid = route.peerUid
                            ChatNotificationHelper.dismissForPeer(context, route.peerUid)
                            onDispose {
                                if (ActiveChatTracker.activeChatPeerUid == route.peerUid) {
                                    ActiveChatTracker.activeChatPeerUid = null
                                }
                            }
                        }
                        val messagesFlow = remember(route.peerUid) {
                            viewModel.observeChatMessages(route.peerUid)
                        }
                        val messagesState by messagesFlow.collectAsStateWithLifecycle(
                            initialValue = UiState.Loading
                        )
                        ChatThreadScreen(
                            currentUserId = currentUserId,
                            peerName = route.peerName,
                            peerPhone = route.peerPhone,
                            messagesState = messagesState,
                            wallpaperUriString = preferences.chatWallpaperUri,
                            songUriString = preferences.chatMusicUri,
                            onWallpaperChanged = { uri -> viewModel.setChatWallpaperUri(uri) },
                            onSongChanged = { uri -> viewModel.setChatMusicUri(uri) },
                            onBack = { navController.popBackStack() },
                            onVoiceCall = {
                                viewModel.startDirectCall(
                                    calleeUid = route.peerUid,
                                    calleeName = route.peerName,
                                    callMode = CallMode.VOICE
                                ) { roomCode ->
                                    navController.navigate(ActiveCallRoute(roomCode)) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onVideoCall = {
                                viewModel.startDirectCall(
                                    calleeUid = route.peerUid,
                                    calleeName = route.peerName,
                                    callMode = CallMode.VIDEO
                                ) { roomCode ->
                                    navController.navigate(ActiveCallRoute(roomCode)) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onSendMessage = { text ->
                                viewModel.sendChatMessage(route.peerUid, text)
                            },
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        )
                    }

                    composable<SettingsRoute> {
                        val profile = (userProfileState as? UiState.Success)?.data
                        SettingsScreen(
                            preferences = preferences,
                            userDisplayName = profile?.name?.takeIf { it.isNotBlank() }
                                ?: profile?.displayName?.takeIf { it.isNotBlank() }
                                ?: userDisplayName,
                            userEmail = profile?.email?.takeIf { it.isNotBlank() } ?: userEmail,
                            userPhotoUrl = profile?.photoUrl?.takeIf { it.isNotBlank() } ?: userPhotoUrl,
                            linkedPhoneNumber = profile?.phoneNumber,
                            liveKitConfigStatus = liveKitState.configStatus,
                            audioDiagnostics = audioDiagnostics,
                            onRefreshAudioDiagnostics = { viewModel.refreshAudioDiagnostics() },
                            onSetThemeMode = { viewModel.setThemeMode(it) },
                            onSetAiNoiseCancellation = { viewModel.setAiNoiseCancellation(it) },
                            onSetAutoGainControl = { viewModel.setAutoGainControl(it) },
                            onSetOpusCodecEnabled = { viewModel.setOpusCodecEnabled(it) },
                            onSetSpatialAudio = { viewModel.setSpatialAudio(it) },
                            onSetLowDataMode = { viewModel.setLowDataMode(it) },
                            onSetHighVolumeRingtone = { viewModel.setHighVolumeRingtoneOverride(it) },
                            onSetVibrate = { viewModel.setVibrateOnIncoming(it) },
                            onSetMessageNotifications = { viewModel.setMessageNotificationsEnabled(it) },
                            onSetCallJoinLeaveSounds = { viewModel.setCallJoinLeaveSoundsEnabled(it) },
                            onSetSettingsLocked = { viewModel.setSettingsLocked(it) },
                            onTestIncomingAlert = { viewModel.triggerTestIncomingAlert() },
                            onLinkPhoneNumber = { raw -> viewModel.linkMyPhoneNumber(raw) },
                            onSignOut = {
                                signOut(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onBeforeSignOut = {
                                        viewModel.leaveActiveCall()
                                        prefsRepo.setVerifiedGoogleOtpSessionKey(null)
                                        onResetOtpSession()
                                    }
                                )
                            },
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        )
                    }

                    composable<CallHistoryRoute> {
                        CallHistoryScreen(
                            historyState = callHistoryState,
                            onCallbackPeer = { peerUid, peerName, mode ->
                                viewModel.startDirectCall(
                                    calleeUid = peerUid,
                                    calleeName = peerName,
                                    callMode = mode
                                ) { roomCode ->
                                    navController.navigate(ActiveCallRoute(roomCode)) {
                                        launchSingleTop = true
                                    }
                                }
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
                            audioDiagnostics = audioDiagnostics,
                            onRefreshAudioDiagnostics = { viewModel.refreshAudioDiagnostics() },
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
