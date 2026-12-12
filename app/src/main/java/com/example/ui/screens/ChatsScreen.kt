package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ContactEntry
import com.example.data.model.PhonebookContact
import com.example.data.model.SyncedContactItem
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.ui.theme.CallAnswerGreen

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
    modifier: Modifier = Modifier
) {
    val profile = (userProfileState as? UiState.Success)?.data
    val syncedContacts = (syncedContactsState as? UiState.Success)?.data.orEmpty()
    val savedContacts = (savedContactsState as? UiState.Success)?.data.orEmpty()

    var showLinkPhoneDialog by remember { mutableStateOf(false) }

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
    val inviteRows = remember(allRows) { allRows.filterIsInstance<ChatListRow.PhonebookInvite>() }

    Column(modifier = modifier.fillMaxSize()) {
        // WhatsApp-style Top Header + Search Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "QuadCall",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "End-to-end encrypted calls & chats",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showLinkPhoneDialog = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("chats_link_phone_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhoneAndroid,
                                contentDescription = "Link your phone number",
                                tint = if (profile?.phoneNumber.isNullOrBlank()) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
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
                                        contentDescription = "Refresh contacts"
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Search contacts or chats...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(999.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chats_search_input")
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 20.dp)
        ) {
            if (profile != null && profile.phoneNumber.isNullOrBlank()) {
                item {
                    Surface(
                        onClick = { showLinkPhoneDialog = true },
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("link_phone_banner"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhoneAndroid,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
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
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            if (!hasContactsPermission) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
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
                                modifier = Modifier.size(56.dp)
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
                            CircularProgressIndicator()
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
                item {
                    Text(
                        text = "CHATS ON QUADCALL",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
                items(quadCallRows, key = { it.stableKey }) { row ->
                    QuadCallChatListRow(
                        item = row,
                        onClick = {
                            onOpenChat(row.uid, row.displayName, row.dialCode, row.phoneDisplay)
                        }
                    )
                }
            }

            if (inviteRows.isNotEmpty()) {
                item {
                    Text(
                        text = "INVITE TO QUADCALL",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
                items(inviteRows, key = { it.stableKey }) { row ->
                    InviteContactListRow(
                        contact = row.phonebook,
                        onInviteClick = { onInviteOnWhatsApp(row.phonebook) }
                    )
                }
            }

            if (hasContactsPermission &&
                syncedContactsState is UiState.Success &&
                quadCallRows.isEmpty() &&
                inviteRows.isEmpty()
            ) {
                item {
                    Text(
                        text = if (searchQuery.isBlank()) {
                            "No phonebook contacts found on this device."
                        } else {
                            "No contacts matched \"$searchQuery\"."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp)
                    )
                }
            }
        }
    }

    if (showLinkPhoneDialog) {
        var phoneDraft by remember(profile?.phoneNumber) {
            mutableStateOf(profile?.phoneNumber.orEmpty())
        }
        AlertDialog(
            onDismissRequest = { showLinkPhoneDialog = false },
            title = { Text("Link Your Phone Number") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Your number is SHA-256 hashed so friends who saved you in their phonebook can chat and call you on QuadCall.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = phoneDraft,
                        onValueChange = { raw ->
                            phoneDraft = raw.filter { it.isDigit() || it == '+' || it == ' ' }.take(20)
                        },
                        label = { Text("Mobile Number") },
                        placeholder = { Text("+91 98765 43210") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("link_phone_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onLinkPhoneNumber(phoneDraft)
                        showLinkPhoneDialog = false
                    },
                    enabled = phoneDraft.count { it.isDigit() } >= 7,
                    modifier = Modifier.testTag("link_phone_button")
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLinkPhoneDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun QuadCallChatListRow(
    item: ChatListRow.QuadCallUser,
    onClick: () -> Unit
) {
    val initial = item.displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "Q"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("chat_contact_row_${item.uid}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = Icons.Rounded.VerifiedUser,
                    contentDescription = "On QuadCall",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = "Tap to chat or ring via LiveKit",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun InviteContactListRow(
    contact: PhonebookContact,
    onInviteClick: () -> Unit
) {
    val initial = contact.displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(46.dp)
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
                text = "Invite",
                color = CallAnswerGreen,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
