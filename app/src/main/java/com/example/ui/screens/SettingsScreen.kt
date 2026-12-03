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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NoPhotography
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AppPreferences
import com.example.data.model.ThemeMode

@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    userEmail: String?,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAiNoiseCancellation: (Boolean) -> Unit,
    onSetSpatialAudio: (Boolean) -> Unit,
    onSetLowDataMode: (Boolean) -> Unit,
    onSetHighVolumeRingtone: (Boolean) -> Unit,
    onSetVibrate: (Boolean) -> Unit,
    onTestIncomingAlert: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Audio, Alerts & Theme",
            style = MaterialTheme.typography.headlineMedium
        )

        // Theme Selector
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Display Theme",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            label = {
                                Text(mode.name.lowercase().replaceFirstChar { it.uppercase() })
                            },
                            modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                        )
                    }
                }
            }
        }

        // Audio & Bandwidth Controls
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "AI Audio & Data Efficiency",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))

                SettingToggleRow(
                    icon = Icons.Rounded.GraphicEq,
                    title = "Deep-Learning Noise Cancellation",
                    subtitle = "Removes 80–90% of traffic, fan, and ambient noise in real time",
                    checked = preferences.aiNoiseCancellation,
                    onCheckedChange = onSetAiNoiseCancellation,
                    testTag = "toggle_ai_noise"
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SettingToggleRow(
                    icon = Icons.Rounded.SpatialAudio,
                    title = "3D Spatial Audio Soundstage",
                    subtitle = "Places each of the 4 callers in a distinct directional position",
                    checked = preferences.spatialAudio,
                    onCheckedChange = onSetSpatialAudio,
                    testTag = "toggle_spatial_audio"
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SettingToggleRow(
                    icon = Icons.Rounded.DataSaverOn,
                    title = "Low-Data Mode",
                    subtitle = "Scales video to 240p @ 180 kbps for limited mobile data plans",
                    checked = preferences.lowDataMode,
                    onCheckedChange = onSetLowDataMode,
                    testTag = "toggle_low_data"
                )
            }
        }

        // Background Notification & High-Volume Ringtone System
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "High-Volume Ringtone & Alerts",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))

                SettingToggleRow(
                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                    title = "Full-Volume Ringtone Override",
                    subtitle = "Plays QuadCall's custom chime at full volume even when phone is muted",
                    checked = preferences.highVolumeRingtoneOverride,
                    onCheckedChange = onSetHighVolumeRingtone,
                    testTag = "toggle_high_volume_ringtone"
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SettingToggleRow(
                    icon = Icons.Rounded.Vibration,
                    title = "Incoming Call Vibration",
                    subtitle = "Haptic ring pulse alongside the colorful Answer/Decline bar",
                    checked = preferences.vibrateOnIncoming,
                    onCheckedChange = onSetVibrate,
                    testTag = "toggle_vibration"
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onTestIncomingAlert,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_test_ringtone_button")
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Test High-Volume Ringtone & Banner")
                }
            }
        }

        // Security & Scope Guarantees
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "End-to-End Encrypted (DTLS-SRTP)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.NoPhotography, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Text(
                        text = "Screen Sharing Permanently Disabled • Max 4 Callers",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Account & Sign Out
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Signed in as ${userEmail ?: "Google Account"}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Button(
                    onClick = onSignOut,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sign Out")
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
