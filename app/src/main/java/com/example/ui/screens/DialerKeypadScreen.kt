package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.CallMode
import com.example.data.model.ContactEntry
import com.example.data.model.UiState
import com.example.ui.components.DialerKeypad

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DialerKeypadScreen(
    contactsState: UiState<List<ContactEntry>>,
    onJoinRoomCode: (String) -> Unit,
    onDialFriendCode: (String, CallMode) -> Unit,
    onToggleMuteShortcut: () -> Unit,
    modifier: Modifier = Modifier
) {
    var dialTargetIsRoom by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    val contacts = (contactsState as? UiState.Success)?.data.orEmpty()
    val speedDialContacts = contacts.filter { it.speedDialSlot in 1L..9L }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Keypad Navigation",
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            text = "Touch or use hardware keys (0–9, *, #, Enter) for fast dialing, speed-dialing, and joining 4-person rooms.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(
                selected = !dialTargetIsRoom,
                onClick = { dialTargetIsRoom = false },
                label = { Text("Dial Friend Code") },
                modifier = Modifier.testTag("mode_dial_friend_chip")
            )
            FilterChip(
                selected = dialTargetIsRoom,
                onClick = { dialTargetIsRoom = true },
                label = { Text("Join Room Code") },
                modifier = Modifier.testTag("mode_join_room_chip")
            )
        }

        if (speedDialContacts.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                speedDialContacts.forEach { entry ->
                    AssistChip(
                        onClick = { code = entry.dialCode },
                        label = { Text("${entry.speedDialSlot}: ${entry.displayName}") }
                    )
                }
            }
        }

        DialerKeypad(
            codeValue = code,
            onDigitPressed = { digit ->
                if (code.length < 6) code += digit
            },
            onBackspace = {
                if (code.isNotEmpty()) code = code.dropLast(1)
            },
            onClear = { code = "" },
            onSubmit = {
                if (code.length == 6) {
                    if (dialTargetIsRoom) onJoinRoomCode(code)
                    else onDialFriendCode(code, CallMode.VIDEO)
                } else if (code.length == 1) {
                    val slot = code.toLongOrNull()
                    val match = speedDialContacts.firstOrNull { it.speedDialSlot == slot }
                    if (match != null) {
                        onDialFriendCode(match.dialCode, CallMode.VIDEO)
                    }
                }
            },
            onStarAction = onToggleMuteShortcut
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (dialTargetIsRoom) {
                Button(
                    onClick = { if (code.length == 6) onJoinRoomCode(code) },
                    enabled = code.length == 6,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("keypad_join_room_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Join 4-Person Room")
                }
            } else {
                FilledTonalButton(
                    onClick = { if (code.length == 6) onDialFriendCode(code, CallMode.VOICE) },
                    enabled = code.length == 6,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("keypad_voice_call_button")
                ) {
                    Icon(Icons.Rounded.Call, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Voice Call")
                }
                Button(
                    onClick = { if (code.length == 6) onDialFriendCode(code, CallMode.VIDEO) },
                    enabled = code.length == 6,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("keypad_video_call_button")
                ) {
                    Icon(Icons.Rounded.Videocam, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Video Call")
                }
            }
        }
    }
}
