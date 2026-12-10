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
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.CallMode
import com.example.data.model.ContactEntry
import com.example.data.model.UiState
import com.example.ui.components.DialerKeypad

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DialerKeypadScreen(
    contactsState: UiState<List<ContactEntry>>,
    onDialInput: (String, CallMode) -> Unit,
    onToggleMuteShortcut: () -> Unit,
    modifier: Modifier = Modifier
) {
    var dialInput by remember { mutableStateOf("") }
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
            text = "Keypad",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Enter a phone number, 6-digit QuadCall code, or 1-digit speed dial to ring directly.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (speedDialContacts.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                speedDialContacts.forEach { entry ->
                    AssistChip(
                        onClick = { dialInput = entry.dialCode },
                        label = { Text("${entry.speedDialSlot}: ${entry.displayName}") }
                    )
                }
            }
        }

        DialerKeypad(
            codeValue = dialInput,
            onDigitPressed = { digit ->
                if (dialInput.length < 15) dialInput += digit
            },
            onBackspace = {
                if (dialInput.isNotEmpty()) dialInput = dialInput.dropLast(1)
            },
            onClear = { dialInput = "" },
            onSubmit = {
                if (dialInput.isNotEmpty()) {
                    onDialInput(dialInput, CallMode.VOICE)
                }
            },
            onStarAction = onToggleMuteShortcut
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = { if (dialInput.isNotEmpty()) onDialInput(dialInput, CallMode.VOICE) },
                enabled = dialInput.isNotEmpty(),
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
            FilledTonalButton(
                onClick = { if (dialInput.isNotEmpty()) onDialInput(dialInput, CallMode.VIDEO) },
                enabled = dialInput.isNotEmpty(),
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
