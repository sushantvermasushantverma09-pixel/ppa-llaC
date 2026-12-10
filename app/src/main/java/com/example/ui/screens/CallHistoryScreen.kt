package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CallHistoryDirection
import com.example.data.model.CallHistoryItem
import com.example.data.model.CallMode
import com.example.data.model.UiState
import com.example.ui.theme.CallAnswerGreen
import com.example.ui.theme.CallDeclineRed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CallHistoryScreen(
    historyState: UiState<List<CallHistoryItem>>,
    onCallbackPeer: (peerUid: String, peerName: String, mode: CallMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val dateFormatter = remember { SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()) }
    val timeFormatter = remember { SimpleDateFormat("hh:mm:ss a", Locale.getDefault()) }

    Column(modifier = modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "Call History",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Incoming, outgoing & missed calls with exact date and time",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        when (historyState) {
            is UiState.Loading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
            is UiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = historyState.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }
            is UiState.Success -> {
                val items = historyState.data
                if (items.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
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
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                            Text(
                                text = "No Call History Yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Your incoming, outgoing, and missed QuadCall voice and video calls will appear here with exact timestamps.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(items, key = { it.id }) { item ->
                            val dateObj = Date(item.timestampMillis)
                            val dateStr = dateFormatter.format(dateObj)
                            val timeStr = timeFormatter.format(dateObj)

                            CallHistoryRowCard(
                                item = item,
                                dateLabel = dateStr,
                                timeLabel = timeStr,
                                onCallback = {
                                    onCallbackPeer(item.peerUid, item.peerName, item.callMode)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallHistoryRowCard(
    item: CallHistoryItem,
    dateLabel: String,
    timeLabel: String,
    onCallback: () -> Unit
) {
    val initial = item.peerName.firstOrNull()?.uppercaseChar()?.toString() ?: "Q"
    val isMissed = item.direction == CallHistoryDirection.MISSED
    val statusIcon = when (item.direction) {
        CallHistoryDirection.INCOMING -> Icons.AutoMirrored.Rounded.CallReceived
        CallHistoryDirection.OUTGOING -> Icons.AutoMirrored.Rounded.CallMade
        CallHistoryDirection.MISSED -> Icons.AutoMirrored.Rounded.CallMissed
    }
    val statusTint = when (item.direction) {
        CallHistoryDirection.INCOMING -> CallAnswerGreen
        CallHistoryDirection.OUTGOING -> MaterialTheme.colorScheme.primary
        CallHistoryDirection.MISSED -> CallDeclineRed
    }
    val statusLabel = when (item.direction) {
        CallHistoryDirection.INCOMING -> "Incoming"
        CallHistoryDirection.OUTGOING -> "Outgoing"
        CallHistoryDirection.MISSED -> "Missed"
    }
    val modeLabel = if (item.callMode == CallMode.VIDEO) "Video" else "Voice"

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("call_history_item_${item.id}")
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
                color = if (isMissed) {
                    CallDeclineRed.copy(alpha = 0.14f)
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = initial,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isMissed) CallDeclineRed else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.peerName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isMissed) CallDeclineRed else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = statusLabel,
                        tint = statusTint,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "$statusLabel $modeLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = statusTint,
                        fontWeight = FontWeight.Medium
                    )
                }
                Text(
                    text = "$dateLabel • $timeLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onCallback,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("call_history_callback_${item.id}")
            ) {
                Icon(
                    imageVector = if (item.callMode == CallMode.VIDEO) Icons.Rounded.Videocam else Icons.Rounded.Call,
                    contentDescription = "Call ${item.peerName} back",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
