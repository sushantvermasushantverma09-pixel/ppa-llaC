package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.CallMode
import com.example.data.model.ContactEntry
import com.example.data.model.PhonebookContact
import com.example.data.model.SyncedContactItem
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.ui.components.CreateGroupRoomDialog
import com.example.ui.components.InviteFriendsDialog
import com.example.ui.components.LinkPhoneNumberDialog
import com.example.ui.components.PrivacySecurityDialog
import com.example.ui.components.ProfileDialCodeDialog
import com.example.ui.components.QuickContactOption
import com.example.ui.components.QuickNewCallDialog
import com.example.ui.theme.CallAnswerGreen
import com.example.ui.theme.LocalQuadCallColors
import com.example.ui.theme.WixMadeforDisplayFontFamily
import kotlinx.coroutines.launch

private sealed interface ChatListRow {
    val stableKey: String
    val displayName: String

    data class QuadCallUser(
        val uid: String,
        override val displayName: String,
        val dialCode: String,
        val phoneDisplay: String,
        override val stableKey: String = "qc_$uid"
    ) : ChatListRow

    data class PhonebookInvite(
        val phonebook: PhonebookContact,
        override val displayName: String = phonebook.displayName,
        override val stableKey: String = "inv_${phonebook.phoneHash}"
    ) : ChatListRow
}

@Composable
fun ChatsScreen(
    userProfileState: UiState<UserProfile?>,
    savedContactsState: UiState<List<ContactEntry>>,
    hasContactsPermission: Boolean,
    syncedContactsState: UiState<List<SyncedContactItem>>,
    isSyncing: Boolean,
    searchQuery: String,
    onContactsPermissionResult: (Boolean) -> Unit,
    onRefreshSync: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onLinkPhoneNumber: (String) -> Unit,
    onOpenChat: (peerUid: String, peerName: String, peerDialCode: String, peerPhone: String) -> Unit,
    onInviteOnWhatsApp: (PhonebookContact) -> Unit,
    userEmail: String? = null,
    openProfileSignal: Int = 0,
    openPrivacySignal: Int = 0,
    onAddContactByDialCode: (String) -> Unit = {},
    onStartDirectCall: (calleeUid: String, calleeName: String, callMode: CallMode) -> Unit = { _, _, _ -> },
    onCreateGroupRoom: (roomName: String, callMode: CallMode) -> Unit = { _, _ -> },
    onJoinRoomCode: (String) -> Unit = {},
    onOpenMenu: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val profile = (userProfileState as? UiState.Success)?.data
    val syncedContacts = (syncedContactsState as? UiState.Success)?.data.orEmpty()
    val savedContacts = (savedContactsState as? UiState.Success)?.data.orEmpty()
    val extraColors = LocalQuadCallColors.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var showLinkPhoneDialog by remember { mutableStateOf(false) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showNewCallDialog by remember { mutableStateOf(false) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showInviteDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showQuadCallOnly by remember { mutableStateOf(false) }

    LaunchedEffect(openProfileSignal) {
        if (openProfileSignal > 0) showProfileDialog = true
    }
    LaunchedEffect(openPrivacySignal) {
        if (openPrivacySignal > 0) showPrivacyDialog = true
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onContactsPermissionResult(granted)
    }

    val allRows = remember(syncedContacts, savedContacts, searchQuery) {
        val q = searchQuery.trim().lowercase()
        val matchedRows = mutableListOf<ChatListRow.QuadCallUser>()
        val seenUids = mutableSetOf<String>()

        syncedContacts.filter { it.isOnQuadCall }.forEach { item ->
            val matched = item.matchedUser ?: return@forEach
            if (seenUids.add(matched.ownerUid)) {
                matchedRows.add(
                    ChatListRow.QuadCallUser(
                        uid = matched.ownerUid,
                        displayName = item.phonebook.displayName,
                        dialCode = matched.dialCode,
                        phoneDisplay = item.phonebook.displayPhone
                    )
                )
            }
        }

        savedContacts.forEach { entry ->
            if (seenUids.add(entry.contactUid)) {
                matchedRows.add(
                    ChatListRow.QuadCallUser(
                        uid = entry.contactUid,
                        displayName = entry.displayName,
                        dialCode = entry.dialCode,
                        phoneDisplay = "QuadCall contact"
                    )
                )
            }
        }

        val inviteRows = syncedContacts
            .filter { !it.isOnQuadCall }
            .map { ChatListRow.PhonebookInvite(phonebook = it.phonebook) }

        val combined: List<ChatListRow> = matchedRows.sortedBy { it.displayName.lowercase() } +
            inviteRows.sortedBy { it.displayName.lowercase() }

        if (q.isBlank()) {
            combined
        } else {
            combined.filter { row ->
                when (row) {
                    is ChatListRow.QuadCallUser ->
                        row.displayName.lowercase().contains(q) ||
                            row.phoneDisplay.lowercase().contains(q)
                    is ChatListRow.PhonebookInvite ->
                        row.displayName.lowercase().contains(q) ||
                            row.phonebook.displayPhone.lowercase().contains(q) ||
                            row.phonebook.normalizedE164.lowercase().contains(q)
                }
            }
        }
    }

    val quadCallRows = remember(allRows) { allRows.filterIsInstance<ChatListRow.QuadCallUser>() }
    val inviteRows = remember(allRows, showQuadCallOnly) {
        if (showQuadCallOnly) emptyList() else allRows.filterIsInstance<ChatListRow.PhonebookInvite>()
    }
    val quickCallOptions = remember(quadCallRows) {
        quadCallRows.map {
            QuickContactOption(
                uid = it.uid,
                displayName = it.displayName,
                dialCode = it.dialCode,
                phoneDisplay = it.phoneDisplay
            )
        }
    }

    val userInitial = remember(profile?.displayName, userEmail) {
        profile?.displayName?.trim()?.firstOrNull()?.uppercaseChar()?.toString()
            ?: userEmail?.trim()?.firstOrNull()?.uppercaseChar()?.toString()
            ?: "Q"
    }

    val searchFocusRequester = remember { FocusRequester() }
    val cardBorderColor = extraColors.homeCardBorder

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        extraColors.homeBgTop,
                        extraColors.homeBgMid,
                        extraColors.homeBgBottom
                    )
                )
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top App Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 16.dp, top = 16.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(
                        onClick = onOpenMenu,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("chats_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Menu,
                            contentDescription = stringResource(R.string.chats_open_menu),
                            tint = extraColors.homeSilver,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Column {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(
                                    SpanStyle(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Bold
                                    )
                                ) {
                                    append("Quad")
                                }
                                withStyle(
                                    SpanStyle(
                                        color = extraColors.homeSilver,
                                        fontWeight = FontWeight.Bold
                                    )
                                ) {
                                    append("Call")
                                }
                            },
                            fontSize = 28.sp,
                            fontFamily = WixMadeforDisplayFontFamily
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = extraColors.homeSilver,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = stringResource(R.string.chats_e2ee_tagline),
                                fontSize = 12.sp,
                                color = extraColors.homeSilver,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (hasContactsPermission) {
                        IconButton(
                            onClick = onRefreshSync,
                            enabled = !isSyncing,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("refresh_contacts_sync_button")
                        ) {
                            if (isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = extraColors.homeCyan
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = stringResource(R.string.action_refresh),
                                    tint = extraColors.homeSilver
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable { showProfileDialog = true }
                            .testTag("chats_profile_avatar_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(modifier = Modifier.size(52.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .background(extraColors.homeCard, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = userInitial,
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .align(Alignment.BottomEnd)
                                    .clip(CircleShape)
                                    .background(CallAnswerGreen)
                                    .border(2.dp, extraColors.homeBgTop, CircleShape)
                            )
                        }
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Pill Search Input
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(30.dp))
                            .background(extraColors.homeCard)
                            .border(1.dp, extraColors.homeCardBorder, RoundedCornerShape(30.dp))
                            .clickable { searchFocusRequester.requestFocus() }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = extraColors.homeSilver
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.chats_search_placeholder),
                                    color = extraColors.homeSilver,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchQueryChange,
                                singleLine = true,
                                cursorBrush = SolidColor(extraColors.homeCyan),
                                textStyle = TextStyle(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 15.sp
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocusRequester)
                                    .testTag("chats_search_input")
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.chats_clear_search),
                                tint = extraColors.homeSilver,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .clickable { onSearchQueryChange("") }
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = stringResource(R.string.chats_search_placeholder),
                                tint = extraColors.homeSilver,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        searchFocusRequester.requestFocus()
                                    }
                            )
                        }
                    }
                }

                // 4-Column Quick Actions Row
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickActionTile(
                            icon = Icons.Rounded.Call,
                            label = stringResource(R.string.chats_action_new_call),
                            gradTop = extraColors.homeActionGradTop,
                            gradBottom = extraColors.homeActionGradBottom,
                            borderColor = extraColors.homeActionBorder,
                            iconTint = extraColors.homeSilver,
                            testTag = "quick_action_new_call",
                            onClick = { showNewCallDialog = true },
                            modifier = Modifier.weight(1f)
                        )
                        QuickActionTile(
                            icon = Icons.Rounded.Groups,
                            label = stringResource(R.string.chats_action_new_group),
                            gradTop = extraColors.homeActionGradTop,
                            gradBottom = extraColors.homeActionGradBottom,
                            borderColor = extraColors.homeActionBorder,
                            iconTint = extraColors.homeSilver,
                            testTag = "quick_action_new_group",
                            onClick = { showCreateGroupDialog = true },
                            modifier = Modifier.weight(1f)
                        )
                        QuickActionTile(
                            icon = Icons.Rounded.PersonAdd,
                            label = stringResource(R.string.chats_action_invite),
                            gradTop = extraColors.homeActionGradTop,
                            gradBottom = extraColors.homeActionGradBottom,
                            borderColor = extraColors.homeActionBorder,
                            iconTint = extraColors.homeSilver,
                            testTag = "quick_action_invite",
                            onClick = { showInviteDialog = true },
                            modifier = Modifier.weight(1f)
                        )
                        QuickActionTile(
                            icon = Icons.Rounded.Security,
                            label = stringResource(R.string.chats_action_privacy),
                            gradTop = extraColors.homeActionGradTop,
                            gradBottom = extraColors.homeActionGradBottom,
                            borderColor = extraColors.homeActionBorder,
                            iconTint = extraColors.homeSilver,
                            testTag = "quick_action_privacy",
                            onClick = { showPrivacyDialog = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Link Phone Banner
                if (profile != null && profile.phoneNumber.isNullOrBlank()) {
                    item {
                        Surface(
                            onClick = { showLinkPhoneDialog = true },
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .testTag("link_phone_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhoneAndroid,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Text(
                                    text = "Link your phone number so friends can find & call you directly",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "Link",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }

                // Contacts Permission Card
                if (!hasContactsPermission) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = extraColors.glassSurface,
                            border = BorderStroke(1.dp, cardBorderColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(54.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Contacts,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                                Text(
                                    text = "Sync Phonebook Contacts",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Allow Contacts access to chat and call friends on QuadCall directly, or invite others on WhatsApp.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = { permissionLauncher.launch(Manifest.permission.READ_CONTACTS) },
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("grant_contacts_permission_button")
                                ) {
                                    Text("Allow Contacts")
                                }
                            }
                        }
                    }
                }

                // Chats Section Header
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Chat,
                                contentDescription = null,
                                tint = extraColors.homeSilver,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = stringResource(R.string.chats_section_title),
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (showQuadCallOnly) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = extraColors.homeCyan.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = stringResource(R.string.chats_filter_active_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extraColors.homeCyan,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { showQuadCallOnly = !showQuadCallOnly },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("chats_filter_toggle_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = stringResource(R.string.chats_filter_toggle),
                                tint = if (showQuadCallOnly) {
                                    extraColors.homeCyan
                                } else {
                                    extraColors.homeSilver
                                }
                            )
                        }
                    }
                }

                if (syncedContactsState is UiState.Loading && allRows.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                                Text(
                                    text = "Loading phonebook contacts...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (quadCallRows.isNotEmpty()) {
                    items(quadCallRows, key = { it.stableKey }) { row ->
                        QuadCallChatListRow(
                            item = row,
                            gradStart = extraColors.homeChatGradStart,
                            gradEnd = extraColors.homeChatGradEnd,
                            borderColor = extraColors.homeChatBorder,
                            avatarStart = extraColors.homeAvatarGradStart,
                            avatarEnd = extraColors.homeAvatarGradEnd,
                            avatarBorder = extraColors.homeAvatarBorder,
                            silverColor = extraColors.homeSilver,
                            cyanColor = extraColors.homeCyan,
                            onClick = {
                                onOpenChat(row.uid, row.displayName, row.dialCode, row.phoneDisplay)
                            }
                        )
                    }
                } else if (hasContactsPermission && syncedContactsState !is UiState.Loading) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = extraColors.glassSurface,
                            border = BorderStroke(1.dp, cardBorderColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (searchQuery.isBlank()) {
                                        "No QuadCall chats yet"
                                    } else {
                                        "No matching chats or contacts found."
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Tap New Call or Invite below to start an encrypted call with a friend.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                if (inviteRows.isNotEmpty()) {
                    item {
                        Text(
                            text = "INVITE TO QUADCALL",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                        )
                    }
                    items(inviteRows, key = { it.stableKey }) { row ->
                        InviteContactListRow(
                            contact = row.phonebook,
                            glassColor = extraColors.glassSurface,
                            borderColor = cardBorderColor,
                            onInviteClick = { onInviteOnWhatsApp(row.phonebook) }
                        )
                    }
                }
            }
        }

        // Floating New Chat / Call Button
        FloatingActionButton(
            onClick = { showNewCallDialog = true },
            shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 18.dp)
                .size(56.dp)
                .testTag("chats_fab_new_chat")
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = stringResource(R.string.chats_start_new_chat)
            )
        }
    }

    if (showLinkPhoneDialog) {
        LinkPhoneNumberDialog(
            initialPhone = profile?.phoneNumber.orEmpty(),
            onDismiss = { showLinkPhoneDialog = false },
            onSave = onLinkPhoneNumber
        )
    }

    if (showProfileDialog) {
        ProfileDialCodeDialog(
            profile = profile,
            userEmail = userEmail,
            onDismiss = { showProfileDialog = false },
            onOpenLinkPhone = { showLinkPhoneDialog = true },
            onAddContactByDialCode = onAddContactByDialCode,
            onShowMessage = onShowMessage
        )
    }

    if (showNewCallDialog) {
        QuickNewCallDialog(
            contacts = quickCallOptions,
            onDismiss = { showNewCallDialog = false },
            onStartDirectCall = onStartDirectCall,
            onOpenChat = onOpenChat,
            onJoinRoomCode = onJoinRoomCode,
            onCreateInstantGroup = { showCreateGroupDialog = true }
        )
    }

    if (showCreateGroupDialog) {
        CreateGroupRoomDialog(
            onDismiss = { showCreateGroupDialog = false },
            onCreateRoom = onCreateGroupRoom
        )
    }

    if (showInviteDialog) {
        val inviterName = profile?.displayName?.takeIf { it.isNotBlank() } ?: "Your friend"
        InviteFriendsDialog(
            inviterName = inviterName,
            myDialCode = profile?.dialCode.orEmpty(),
            hasPhonebookInviteRows = inviteRows.isNotEmpty() || (!showQuadCallOnly && allRows.any { it is ChatListRow.PhonebookInvite }),
            onDismiss = { showInviteDialog = false },
            onJumpToPhonebookInvites = {
                showQuadCallOnly = false
                val targetIndex = 4 + quadCallRows.size
                scope.launch {
                    listState.animateScrollToItem(targetIndex.coerceAtLeast(0))
                }
            },
            onShowMessage = onShowMessage
        )
    }

    if (showPrivacyDialog) {
        PrivacySecurityDialog(
            onDismiss = { showPrivacyDialog = false },
            onOpenSettings = onNavigateToSettings
        )
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    gradTop: Color,
    gradBottom: Color,
    borderColor: Color,
    iconTint: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(114.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.verticalGradient(listOf(gradTop, gradBottom)))
            .border(1.dp, borderColor, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(32.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QuadCallChatListRow(
    item: ChatListRow.QuadCallUser,
    gradStart: Color,
    gradEnd: Color,
    borderColor: Color,
    avatarStart: Color,
    avatarEnd: Color,
    avatarBorder: Color,
    silverColor: Color,
    cyanColor: Color,
    onClick: () -> Unit
) {
    val initial = item.displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "Q"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.horizontalGradient(listOf(gradStart, gradEnd)))
            .border(1.dp, borderColor, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(13.dp)
            .testTag("chat_contact_row_${item.uid}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(56.dp)) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(
                        Brush.linearGradient(listOf(avatarStart, avatarEnd)),
                        CircleShape
                    )
                    .border(2.dp, avatarBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initial,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(CallAnswerGreen)
                    .border(2.dp, gradEnd, CircleShape)
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.displayName,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Icon(
                    imageVector = Icons.Rounded.Verified,
                    contentDescription = "On QuadCall",
                    tint = cyanColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = item.phoneDisplay,
                color = silverColor,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = if (item.dialCode.isNotBlank()) "#${item.dialCode}" else "Encrypted",
                color = silverColor,
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            Icon(
                imageVector = Icons.Rounded.DoneAll,
                contentDescription = null,
                tint = cyanColor,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun InviteContactListRow(
    contact: PhonebookContact,
    glassColor: Color,
    borderColor: Color,
    onInviteClick: () -> Unit
) {
    val initial = contact.displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = glassColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = initial,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = contact.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = contact.displayPhone,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledTonalButton(
                onClick = onInviteClick,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("invite_whatsapp_button_${contact.contactId}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = null,
                    tint = CallAnswerGreen,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.chats_action_invite),
                    color = CallAnswerGreen,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
