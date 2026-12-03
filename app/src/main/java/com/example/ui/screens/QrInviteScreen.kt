package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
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
import com.example.data.model.CallRoom
import com.example.data.model.UiState
import com.example.ui.components.QrInviteCard
import com.example.ui.components.QrScannerPanel

@Composable
fun QrInviteScreen(
    activeRoomsState: UiState<List<CallRoom>>,
    onRoomScanned: (String) -> Unit,
    onCreateInstantQrRoom: (CallMode) -> Unit,
    onCopiedToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showScanner by remember { mutableStateOf(true) }
    val rooms = (activeRoomsState as? UiState.Success)?.data.orEmpty()
    val latestRoom = rooms.firstOrNull()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "QR Code Invites",
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            text = "Scan a friend's QR code or generate an encrypted 4-person room invite QR without typing links.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(
                selected = showScanner,
                onClick = { showScanner = true },
                label = { Text("Scan Invite QR") },
                leadingIcon = { Icon(Icons.Rounded.QrCodeScanner, contentDescription = null) },
                modifier = Modifier.testTag("qr_tab_scan")
            )
            FilterChip(
                selected = !showScanner,
                onClick = { showScanner = false },
                label = { Text("Generate Room QR") },
                leadingIcon = { Icon(Icons.Rounded.QrCode2, contentDescription = null) },
                modifier = Modifier.testTag("qr_tab_generate")
            )
        }

        if (showScanner) {
            QrScannerPanel(
                onRoomCodeScanned = onRoomScanned
            )
        } else {
            if (latestRoom != null) {
                QrInviteCard(
                    roomCode = latestRoom.roomCode,
                    roomName = latestRoom.roomName,
                    callMode = latestRoom.parsedCallMode,
                    onCopied = { onCopiedToast("Room code ${latestRoom.roomCode} copied") }
                )
            } else {
                Text(
                    text = "You don't have an active room yet. Create one right now to generate a scannable QR invite:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { onCreateInstantQrRoom(CallMode.VIDEO) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("create_qr_room_button")
                ) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Create 4-Person Room & Generate QR")
                }
            }
        }
    }
}
