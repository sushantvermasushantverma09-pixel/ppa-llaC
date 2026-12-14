package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NoPhotography
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CallMode
import com.example.data.model.UserProfile
import com.example.ui.theme.CallAnswerGreen
import com.example.ui.theme.FiraCodeFontFamily
import com.example.ui.theme.LocalQuadCallColors
import com.example.util.BackgroundCallReadinessHelper
import com.example.util.WhatsAppInviteHelper

data class QuickContactOption(
    val uid: String,
    val displayName: String,
    val dialCode: String,
    val phoneDisplay: String
)

@Composable
fun ProfileDialCodeDialog(
    profile: UserProfile?,
    userEmail: String?,
    onDismiss: () -> Unit,
    onOpenLinkPhone: () -> Unit,
    onAddContactByDialCode: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val extraColors = LocalQuadCallColors.current
    val displayName = profile?.displayName?.takeIf { it.isNotBlank() }
        ?: userEmail?.substringBefore("@")?.takeIf { it.isNotBlank() }
        ?: "QuadCall User"
    val initial = displayName.firstOrNull()?.uppercaseChar()?.toString() ?: "Q"
    val dialCode = profile?.dialCode.orEmpty()
    var friendCodeDraft by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(modifier = Modifier.size(46.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = initial,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .align(Alignment.BottomEnd)
                            .clip(CircleShape)
                            .background(CallAnswerGreen)
                            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleLarge,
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
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = extraColors.glassSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "My QuadCall Dial Code",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (dialCode.isNotBlank()) dialCode else "Syncing...",
                                style = MaterialTheme.typography.titleLarge.copy(fontFamily = FiraCodeFontFamily),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (dialCode.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    copyToClipboard(context, "QuadCall Dial Code", dialCode)
                                    onShowMessage("Dial code $dialCode copied")
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy dial code"
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = extraColors.glassSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Linked Phone Number",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = profile?.phoneNumber?.takeIf { it.isNotBlank() } ?: "Not linked yet",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        TextButton(
                            onClick = {
                                onDismiss()
                                onOpenLinkPhone()
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("chats_link_phone_button")
                        ) {
                            Text(if (profile?.phoneNumber.isNullOrBlank()) "Link" else "Edit")
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Text(
                    text = "Add Friend by 6-Digit Dial Code",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = friendCodeDraft,
                        onValueChange = { raw ->
                            friendCodeDraft = raw.filter { it.isDigit() }.take(6)
                        },
                        placeholder = { Text("123456") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            onAddContactByDialCode(friendCodeDraft)
                            friendCodeDraft = ""
                        },
                        enabled = friendCodeDraft.length == 6,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Add")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
fun LinkPhoneNumberDialog(
    initialPhone: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var phoneDraft by remember(initialPhone) { mutableStateOf(initialPhone) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.PhoneAndroid,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary
            )
        },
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
                    onSave(phoneDraft)
                    onDismiss()
                },
                enabled = phoneDraft.count { it.isDigit() } >= 7,
                modifier = Modifier.testTag("link_phone_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun QuickNewCallDialog(
    contacts: List<QuickContactOption>,
    onDismiss: () -> Unit,
    onStartDirectCall: (uid: String, name: String, mode: CallMode) -> Unit,
    onOpenChat: (uid: String, name: String, dialCode: String, phone: String) -> Unit,
    onJoinRoomCode: (String) -> Unit,
    onCreateInstantGroup: () -> Unit
) {
    var roomCodeDraft by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Call,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
                Text("Start Encrypted Call")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = roomCodeDraft,
                        onValueChange = { raw ->
                            roomCodeDraft = raw.filter { it.isDigit() }.take(6)
                        },
                        label = { Text("6-Digit Room Code") },
                        placeholder = { Text("482910") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_join_room_code_input")
                    )
                    Button(
                        onClick = {
                            onDismiss()
                            onJoinRoomCode(roomCodeDraft)
                        },
                        enabled = roomCodeDraft.length == 6,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Join")
                    }
                }

                if (contacts.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Text(
                        text = "Call or Chat with Contacts",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(contacts, key = { it.uid }) { contact ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismiss()
                                        onOpenChat(
                                            contact.uid,
                                            contact.displayName,
                                            contact.dialCode,
                                            contact.phoneDisplay
                                        )
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = contact.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row {
                                        IconButton(
                                            onClick = {
                                                onDismiss()
                                                onStartDirectCall(contact.uid, contact.displayName, CallMode.VOICE)
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Call,
                                                contentDescription = "Voice call ${contact.displayName}",
                                                tint = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                onDismiss()
                                                onStartDirectCall(contact.uid, contact.displayName, CallMode.VIDEO)
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Videocam,
                                                contentDescription = "Video call ${contact.displayName}",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Enter a 6-digit room code or start a new 4-person group room.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onCreateInstantGroup()
                }
            ) {
                Text("New Group Room")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun CreateGroupRoomDialog(
    onDismiss: () -> Unit,
    onCreateRoom: (roomName: String, callMode: CallMode) -> Unit
) {
    var roomName by remember { mutableStateOf("4-Person Room") }
    var selectedMode by remember { mutableStateOf(CallMode.VIDEO) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Group,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary
            )
        },
        title = { Text("Create 4-Person Group Room") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = roomName,
                    onValueChange = { roomName = it.take(40) },
                    label = { Text("Room Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_group_room_name_input")
                )
                Text(
                    text = "Call Mode",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedMode == CallMode.VIDEO,
                        onClick = { selectedMode = CallMode.VIDEO },
                        leadingIcon = {
                            Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("HD Video") }
                    )
                    FilterChip(
                        selected = selectedMode == CallMode.VOICE,
                        onClick = { selectedMode = CallMode.VOICE },
                        leadingIcon = {
                            Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Voice Only") }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = roomName.trim().ifBlank { "4-Person Room" }
                    onDismiss()
                    onCreateRoom(cleanName, selectedMode)
                },
                modifier = Modifier.testTag("create_group_confirm_button")
            ) {
                Text("Create & Join")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun InviteFriendsDialog(
    inviterName: String,
    myDialCode: String,
    hasPhonebookInviteRows: Boolean,
    onDismiss: () -> Unit,
    onJumpToPhonebookInvites: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val extraColors = LocalQuadCallColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.PersonAdd,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary
            )
        },
        title = { Text("Invite to QuadCall") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Invite friends via WhatsApp or share your 6-digit Dial Code so they can call you directly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (myDialCode.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = extraColors.glassSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "Your Dial Code",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = myDialCode,
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = FiraCodeFontFamily),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            IconButton(
                                onClick = {
                                    copyToClipboard(context, "QuadCall Dial Code", myDialCode)
                                    onShowMessage("Dial code $myDialCode copied")
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy dial code")
                            }
                        }
                    }
                }
                Button(
                    onClick = {
                        val base = WhatsAppInviteHelper.buildAppInviteMessage(inviterName)
                        val msg = if (myDialCode.isNotBlank()) {
                            "$base\nMy QuadCall Dial Code: $myDialCode"
                        } else {
                            base
                        }
                        val ok = WhatsAppInviteHelper.openWhatsAppTextShare(context, msg)
                        if (!ok) onShowMessage("Unable to open share sheet")
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Share via WhatsApp / Apps")
                }
                if (hasPhonebookInviteRows) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onJumpToPhonebookInvites()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Browse Phonebook Invites")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
fun PrivacySecurityDialog(
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val readiness = remember(context) { BackgroundCallReadinessHelper.readStatus(context) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary
            )
        },
        title = { Text(stringResource(R.string.privacy_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PrivacyBulletRow(
                    icon = Icons.Rounded.Lock,
                    title = "DTLS-SRTP End-to-End Encryption",
                    subtitle = "All voice, video, and chat streams use encrypted media & transport.",
                    isGood = true
                )
                PrivacyBulletRow(
                    icon = Icons.Rounded.NoPhotography,
                    title = "Screen Sharing Permanently Disabled",
                    subtitle = "No participant can capture or broadcast your screen during calls.",
                    isGood = true
                )
                PrivacyBulletRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Background Ringing & Lock-Screen Alerts",
                    subtitle = if (readiness.needsAttention) {
                        "Tap Settings to allow unrestricted background alerts on ${readiness.manufacturerDisplayName}."
                    } else {
                        "Full-screen alerts & battery unrestricted are active."
                    },
                    isGood = !readiness.needsAttention
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onOpenSettings()
                }
            ) {
                Text("Open Settings")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

@Composable
private fun PrivacyBulletRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    isGood: Boolean
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isGood) CallAnswerGreen else MaterialTheme.colorScheme.tertiary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (isGood) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = if (isGood) CallAnswerGreen else MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}
