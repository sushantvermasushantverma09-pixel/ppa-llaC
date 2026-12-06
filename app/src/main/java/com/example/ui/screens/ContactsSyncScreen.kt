package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.CallMode
import com.example.data.model.ContactsFilter
import com.example.data.model.PendingWhatsAppInvite
import com.example.data.model.PhonebookContact
import com.example.data.model.SyncedContactItem
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.QrCodeHelper

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ContactsSyncScreen(
    userProfileState: UiState<UserProfile?>,
    hasContactsPermission: Boolean,
    syncedContactsState: UiState<List<SyncedContactItem>>,
    isSyncing: Boolean,
    searchQuery: String,
    selectedFilter: ContactsFilter,
    pendingWhatsAppInvite: PendingWhatsAppInvite?,
    onContactsPermissionResult: (Boolean) -> Unit,
    onRefreshSync: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onFilterChange: (ContactsFilter) -> Unit,
    onLinkPhoneNumber: (String) -> Unit,
    onCallContact: (SyncedContactItem, CallMode) -> Unit,
    onSaveToSpeedDial: (SyncedContactItem) -> Unit,
    onOpenWhatsAppInvite: (PhonebookContact, CallMode) -> Unit,
    onInviteModeChange: (CallMode) -> Unit,
    onSendWhatsAppInvite: (shareQrImage: Boolean) -> Unit,
    onJoinInvitedRoom: () -> Unit,
    onDismissInvite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val profile = (userProfileState as? UiState.Success)?.data
    val allContacts = (syncedContactsState as? UiState.Success)?.data.orEmpty()

    var hasAskedOnce by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onContactsPermissionResult(granted)
    }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            onContactsPermissionResult(true)
        } else if (!hasAskedOnce) {
            hasAskedOnce = true
            permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
    }

    val filteredContacts = remember(allContacts, searchQuery, selectedFilter) {
        val q = searchQuery.trim().lowercase()
        allContacts.filter { item ->
            val matchesFilter = when (selectedFilter) {
                ContactsFilter.ALL -> true
                ContactsFilter.ON_QUADCALL -> item.isOnQuadCall
                ContactsFilter.WHATSAPP -> item.phonebook.hasWhatsApp
                ContactsFilter.INVITE -> !item.isOnQuadCall
            }
            val matchesQuery = q.isBlank() ||
                item.phonebook.displayName.lowercase().contains(q) ||
                item.phonebook.displayPhone.lowercase().contains(q) ||
                item.phonebook.normalizedE164.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    val onQuadCount = remember(allContacts) { allContacts.count { it.isOnQuadCall } }
    val whatsAppCount = remember(allContacts) { allContacts.count { it.phonebook.hasWhatsApp } }
    val inviteCount = remember(allContacts) { allContacts.count { !it.isOnQuadCall } }

    var editingPhone by remember(profile?.phoneNumber) {
        mutableStateOf(profile?.phoneNumber.isNullOrBlank())
    }
    var phoneInput by remember(profile?.phoneNumber) {
        mutableStateOf(profile?.phoneNumber.orEmpty())
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Phonebook Contacts",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Call QuadCall users in-app or invite others on WhatsApp",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = "Sync phonebook contacts"
                            )
                        }
                    }
                }
            }
        }

        // Link User's Own Phone Number for Auto-Discovery
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhoneAndroid,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = if (profile?.phoneNumber.isNullOrBlank()) {
                                        "Link Your Phone Number"
                                    } else {
                                        "Your Linked Number: ${profile.phoneNumber}"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Hashed with SHA-256 so friends who have your number can call you directly in QuadCall.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (!profile?.phoneNumber.isNullOrBlank() && !editingPhone) {
                            TextButton(
                                onClick = { editingPhone = true },
                                modifier = Modifier.testTag("edit_linked_phone_button")
                            ) {
                                Text("Change")
                            }
                        }
                    }

                    if (editingPhone) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = phoneInput,
                                onValueChange = { raw ->
                                    phoneInput = raw.filter { it.isDigit() || it == '+' || it == ' ' }.take(20)
                                },
                                placeholder = { Text("+91 98765 43210") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("link_phone_input")
                            )
                            Button(
                                onClick = {
                                    onLinkPhoneNumber(phoneInput)
                                    editingPhone = false
                                },
                                enabled = phoneInput.count { it.isDigit() } >= 7,
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("link_phone_button")
                            ) {
                                Text("Save")
                            }
                        }
                    }
                }
            }
        }

        if (!hasContactsPermission) {
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Contacts,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                        Text(
                            text = "Sync Phonebook & WhatsApp Contacts",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Allow Contacts access to auto-sync your saved numbers. Friends using QuadCall show direct Voice & Video Call buttons; others get a 1-tap WhatsApp invite link & QR code.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.READ_CONTACTS) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("grant_contacts_permission_button")
                        ) {
                            Icon(Icons.Rounded.Contacts, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Allow Contacts Sync")
                        }
                    }
                }
            }
        } else {
            // Search & Filter Bar
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = { Text("Search name or phone number") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contacts_search_input")
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedFilter == ContactsFilter.ALL,
                            onClick = { onFilterChange(ContactsFilter.ALL) },
                            label = { Text("All (${allContacts.size})") },
                            modifier = Modifier.testTag("filter_contacts_all")
                        )
                        FilterChip(
                            selected = selectedFilter == ContactsFilter.ON_QUADCALL,
                            onClick = { onFilterChange(ContactsFilter.ON_QUADCALL) },
                            label = { Text("On QuadCall ($onQuadCount)") },
                            modifier = Modifier.testTag("filter_contacts_quadcall")
                        )
                        FilterChip(
                            selected = selectedFilter == ContactsFilter.WHATSAPP,
                            onClick = { onFilterChange(ContactsFilter.WHATSAPP) },
                            label = { Text("WhatsApp ($whatsAppCount)") },
                            modifier = Modifier.testTag("filter_contacts_whatsapp")
                        )
                        FilterChip(
                            selected = selectedFilter == ContactsFilter.INVITE,
                            onClick = { onFilterChange(ContactsFilter.INVITE) },
                            label = { Text("Invite ($inviteCount)") },
                            modifier = Modifier.testTag("filter_contacts_invite")
                        )
                    }
                }
            }

            when (syncedContactsState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = "Syncing phonebook contacts...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = syncedContactsState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                TextButton(onClick = onRefreshSync) {
                                    Text("Retry Sync")
                                }
                            }
                        }
                    }
                }
                is UiState.Success -> {
                    if (filteredContacts.isEmpty()) {
                        item {
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                )
                            ) {
                                Text(
                                    text = if (allContacts.isEmpty()) {
                                        "No phone numbers found in your device contacts."
                                    } else {
                                        "No contacts match your current filter or search."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(18.dp)
                                )
                            }
                        }
                    } else {
                        items(filteredContacts, key = { it.phonebook.phoneHash }) { item ->
                            SyncedPhonebookContactCard(
                                item = item,
                                onVoiceCall = { onCallContact(item, CallMode.VOICE) },
                                onVideoCall = { onCallContact(item, CallMode.VIDEO) },
                                onSaveSpeedDial = { onSaveToSpeedDial(item) },
                                onInviteViaWhatsApp = {
                                    onOpenWhatsAppInvite(item.phonebook, CallMode.VIDEO)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (pendingWhatsAppInvite != null) {
        WhatsAppInviteBottomSheet(
            invite = pendingWhatsAppInvite,
            onModeChange = onInviteModeChange,
            onSendDirectWhatsApp = { onSendWhatsAppInvite(false) },
            onShareQrWhatsApp = { onSendWhatsAppInvite(true) },
            onEnterRoomNow = onJoinInvitedRoom,
            onDismiss = onDismissInvite
        )
    }
}

@Composable
private fun SyncedPhonebookContactCard(
    item: SyncedContactItem,
    onVoiceCall: () -> Unit,
    onVideoCall: () -> Unit,
    onSaveSpeedDial: () -> Unit,
    onInviteViaWhatsApp: () -> Unit
) {
    val contact = item.phonebook
    val initial = contact.displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "?"

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = if (item.isOnQuadCall) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = initial,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (item.isOnQuadCall) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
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
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (item.isOnQuadCall) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "On QuadCall",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    if (contact.hasWhatsApp) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFF25D366).copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "WhatsApp",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF15803D),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            if (item.isOnQuadCall) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onVoiceCall,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("contact_voice_call_${contact.contactId}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = "Voice call ${contact.displayName}"
                        )
                    }
                    IconButton(
                        onClick = onVideoCall,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("contact_video_call_${contact.contactId}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = "Video call ${contact.displayName}",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onSaveSpeedDial,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BookmarkAdd,
                            contentDescription = "Save ${contact.displayName} to Friends",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                FilledTonalButton(
                    onClick = onInviteViaWhatsApp,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color(0xFF25D366).copy(alpha = 0.18f),
                        contentColor = Color(0xFF15803D)
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("invite_whatsapp_button_${contact.contactId}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Invite")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhatsAppInviteBottomSheet(
    invite: PendingWhatsAppInvite,
    onModeChange: (CallMode) -> Unit,
    onSendDirectWhatsApp: () -> Unit,
    onShareQrWhatsApp: () -> Unit,
    onEnterRoomNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val inviteWebUrl = remember(invite.roomCode, invite.callMode) {
        QrCodeHelper.buildWebInviteLink(invite.roomCode, invite.callMode)
    }
    val qrBitmap = remember(inviteWebUrl) {
        QrCodeHelper.generateQrBitmap(inviteWebUrl, 512)
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Invite ${invite.contact.displayName} via WhatsApp",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Send this encrypted 4-person WebRTC invite link & QR code to ${invite.contact.displayPhone}. Calling stays inside QuadCall.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = invite.callMode == CallMode.VIDEO,
                    onClick = { onModeChange(CallMode.VIDEO) },
                    label = { Text("Video Call") },
                    leadingIcon = { Icon(Icons.Rounded.Videocam, contentDescription = null) }
                )
                FilterChip(
                    selected = invite.callMode == CallMode.VOICE,
                    onClick = { onModeChange(CallMode.VOICE) },
                    label = { Text("Voice Call") },
                    leadingIcon = { Icon(Icons.Rounded.Call, contentDescription = null) }
                )
            }

            if (qrBitmap != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White,
                    shadowElevation = 2.dp,
                    modifier = Modifier.size(176.dp)
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "WhatsApp QR Invite for room ${invite.roomCode}",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Room #${invite.roomCode} • $inviteWebUrl",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Button(
                onClick = onSendDirectWhatsApp,
                enabled = !invite.isBusy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF16A34A),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("send_whatsapp_invite_button")
            ) {
                if (invite.isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Send Invite Link on WhatsApp")
                }
            }

            OutlinedButton(
                onClick = onShareQrWhatsApp,
                enabled = !invite.isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("share_whatsapp_qr_button")
            ) {
                Icon(Icons.Rounded.QrCode2, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Share QR Image + Link on WhatsApp")
            }

            FilledTonalButton(
                onClick = onEnterRoomNow,
                enabled = !invite.isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("join_invited_room_button")
            ) {
                Text("Enter Call Room & Wait for Friend")
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}
