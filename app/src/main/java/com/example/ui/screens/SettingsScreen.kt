package com.example.ui.screens

import android.os.Build
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NoPhotography
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.ui.text.style.TextOverflow
import com.example.R
import com.example.data.model.AppPreferences
import com.example.data.model.ThemeMode
import com.example.rtc.AudioAppliedDiagnostics
import com.example.rtc.LiveKitConfigStatus
import com.example.ui.auth.GoogleAvatarCircle
import com.example.ui.components.AudioAppliedSettingsCard
import com.example.ui.components.BackgroundCallReadinessDialog
import com.example.util.BackgroundCallReadinessHelper

@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    userDisplayName: String? = null,
    userEmail: String?,
    userPhotoUrl: String? = null,
    linkedPhoneNumber: String?,
    liveKitConfigStatus: LiveKitConfigStatus,
    audioDiagnostics: AudioAppliedDiagnostics = AudioAppliedDiagnostics(),
    onRefreshAudioDiagnostics: () -> Unit = {},
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAiNoiseCancellation: (Boolean) -> Unit,
    onSetAutoGainControl: (Boolean) -> Unit,
    onSetOpusCodecEnabled: (Boolean) -> Unit,
    onSetSpatialAudio: (Boolean) -> Unit,
    onSetLowDataMode: (Boolean) -> Unit,
    onSetHighVolumeRingtone: (Boolean) -> Unit,
    onSetVibrate: (Boolean) -> Unit,
    onSetMessageNotifications: (Boolean) -> Unit = {},
    onSetCallJoinLeaveSounds: (Boolean) -> Unit = {},
    onSetSettingsLocked: (Boolean) -> Unit = {},
    onTestIncomingAlert: () -> Unit,
    onLinkPhoneNumber: (String) -> Unit,
    onSignOut: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showPhoneDialog by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }
    var showReadinessDialog by remember { mutableStateOf(false) }
    var readinessStatus by remember {
        mutableStateOf(BackgroundCallReadinessHelper.readStatus(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                readinessStatus = BackgroundCallReadinessHelper.readStatus(context)
                onRefreshAudioDiagnostics()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        val resolvedName = userDisplayName?.takeIf { it.isNotBlank() }
            ?: userEmail?.substringBefore("@")?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.settings_google_account_title)

        // Signed-In Google Account Header Card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.28f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_account_card")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    GoogleAvatarCircle(
                        name = resolvedName,
                        photoUrl = userPhotoUrl,
                        sizeDp = 56
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = resolvedName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("settings_account_name")
                        )
                        if (!userEmail.isNullOrBlank()) {
                            Text(
                                text = userEmail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("settings_account_email")
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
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
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = linkedPhoneNumber?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.settings_phone_not_linked),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (linkedPhoneNumber.isNullOrBlank()) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.testTag("settings_account_phone")
                        )
                    }
                    TextButton(
                        onClick = { showPhoneDialog = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_link_phone_button")
                    ) {
                        Text(if (linkedPhoneNumber.isNullOrBlank()) "Link Number" else "Edit")
                    }
                }
            }
        }

        val controlsEnabled = !preferences.settingsLocked

        // Account Settings Cloud Sync & Lock Protection
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (!userEmail.isNullOrBlank()) {
                                "${stringResource(R.string.settings_sync_title)} • $userEmail"
                            } else {
                                stringResource(R.string.settings_sync_title)
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.settings_sync_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                SettingToggleRow(
                    icon = if (preferences.settingsLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    title = stringResource(R.string.settings_lock_title),
                    subtitle = stringResource(R.string.settings_lock_subtitle),
                    checked = preferences.settingsLocked,
                    onCheckedChange = onSetSettingsLocked,
                    testTag = "toggle_settings_locked"
                )
                if (preferences.settingsLocked) {
                    Text(
                        text = stringResource(R.string.settings_locked_banner),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.testTag("settings_locked_banner")
                    )
                }
            }
        }

        // Dark / Light Theme Toggle
        val isDarkActive = preferences.themeMode == ThemeMode.DARK
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Dark / Light Theme",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = when (preferences.themeMode) {
                                ThemeMode.DARK -> "Dark Mode active"
                                ThemeMode.LIGHT -> "Light Mode active"
                                ThemeMode.SYSTEM -> "Following device system theme"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isDarkActive,
                        enabled = controlsEnabled,
                        onCheckedChange = { dark ->
                            onSetThemeMode(if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("toggle_dark_light_theme")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.themeMode == mode,
                            enabled = controlsEnabled,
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
                    title = stringResource(R.string.settings_rnnoise_title),
                    subtitle = stringResource(R.string.settings_rnnoise_subtitle),
                    checked = preferences.aiNoiseCancellation,
                    enabled = controlsEnabled,
                    onCheckedChange = onSetAiNoiseCancellation,
                    testTag = "toggle_ai_noise"
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SettingToggleRow(
                    icon = Icons.Rounded.Tune,
                    title = "Automatic Gain Control (AGC)",
                    subtitle = "Automatically balances microphone volume to maintain a steady level",
                    checked = preferences.autoGainControl,
                    enabled = controlsEnabled,
                    onCheckedChange = onSetAutoGainControl,
                    testTag = "toggle_auto_gain_control"
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SettingToggleRow(
                    icon = Icons.Rounded.Audiotrack,
                    title = stringResource(R.string.settings_opus_title),
                    subtitle = stringResource(R.string.settings_opus_subtitle),
                    checked = preferences.opusCodecEnabled,
                    enabled = controlsEnabled,
                    onCheckedChange = onSetOpusCodecEnabled,
                    testTag = "toggle_opus_codec"
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SettingToggleRow(
                    icon = Icons.Rounded.SpatialAudio,
                    title = "3D Spatial Audio Soundstage",
                    subtitle = "Places each of the 4 callers in a distinct directional position",
                    checked = preferences.spatialAudio,
                    enabled = controlsEnabled,
                    onCheckedChange = onSetSpatialAudio,
                    testTag = "toggle_spatial_audio"
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SettingToggleRow(
                    icon = Icons.Rounded.DataSaverOn,
                    title = "Low-Data Mode",
                    subtitle = "Scales video to 240p @ 180 kbps for limited mobile data plans",
                    checked = preferences.lowDataMode,
                    enabled = controlsEnabled,
                    onCheckedChange = onSetLowDataMode,
                    testTag = "toggle_low_data"
                )
            }
        }

        // Live Audio Applied Settings Diagnostic Card
        AudioAppliedSettingsCard(
            diagnostics = audioDiagnostics,
            onRefresh = onRefreshAudioDiagnostics
        )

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
                    enabled = controlsEnabled,
                    onCheckedChange = onSetHighVolumeRingtone,
                    testTag = "toggle_high_volume_ringtone"
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SettingToggleRow(
                    icon = Icons.Rounded.Vibration,
                    title = "Incoming Call Vibration",
                    subtitle = "Haptic ring pulse alongside the colorful Answer/Decline bar",
                    checked = preferences.vibrateOnIncoming,
                    enabled = controlsEnabled,
                    onCheckedChange = onSetVibrate,
                    testTag = "toggle_vibration"
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SettingToggleRow(
                    icon = Icons.Rounded.Notifications,
                    title = stringResource(R.string.settings_msg_notif_title),
                    subtitle = stringResource(R.string.settings_msg_notif_subtitle),
                    checked = preferences.messageNotificationsEnabled,
                    enabled = controlsEnabled,
                    onCheckedChange = onSetMessageNotifications,
                    testTag = "toggle_message_notifications"
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SettingToggleRow(
                    icon = Icons.Rounded.Audiotrack,
                    title = stringResource(R.string.settings_call_sounds_title),
                    subtitle = stringResource(R.string.settings_call_sounds_subtitle),
                    checked = preferences.callJoinLeaveSoundsEnabled,
                    enabled = controlsEnabled,
                    onCheckedChange = onSetCallJoinLeaveSounds,
                    testTag = "toggle_call_join_leave_sounds"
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
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                    !readinessStatus.canFullScreenIntent
                ) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { BackgroundCallReadinessHelper.openFullScreenIntentSettings(context) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_fullscreen_intent_button")
                    ) {
                        Text("Allow Lockscreen Call Pop-Up (Android 14+)")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { BackgroundCallReadinessHelper.openBatteryOptimizationSettings(context) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_battery_optimization_button")
                ) {
                    Text(
                        if (readinessStatus.isBatteryUnrestricted) {
                            "Battery Optimization: Unrestricted ✓"
                        } else {
                            "Allow Background Calls (Unrestricted Battery)"
                        }
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        val openedDirect = BackgroundCallReadinessHelper.openAutoStartSettings(context)
                        if (!openedDirect) {
                            onShowMessage("Open Battery -> Unrestricted & enable Auto-Start in App Info")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_autostart_button")
                ) {
                    Text("Auto-Start Settings (Redmi, Vivo, Oppo, Realme)")
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(
                    onClick = { showReadinessDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_background_guide_button")
                ) {
                    Text("Background & Lockscreen Call Setup Guide")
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
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                val lkSummary = when (liveKitConfigStatus) {
                    is LiveKitConfigStatus.Ready ->
                        "LiveKit SDK Initialized • ${liveKitConfigStatus.config.hostLabel} (${liveKitConfigStatus.config.maskedKeyHint})"
                    is LiveKitConfigStatus.MissingOrPlaceholder ->
                        "LiveKit SFU: Awaiting Secrets (using E2EE P2P mesh fallback)"
                    is LiveKitConfigStatus.InvalidUrl ->
                        "LiveKit SFU: Invalid wss:// URL in Secrets (using E2EE P2P mesh fallback)"
                }
                Text(
                    text = lkSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("settings_livekit_status")
                )
            }
        }

        // Sign Out Action Card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { showSignOutDialog = true },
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

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            title = { Text(stringResource(R.string.settings_sign_out_dialog_title)) },
            text = {
                Text(
                    text = stringResource(R.string.settings_sign_out_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutDialog = false
                        onSignOut()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_sign_out_button")
                ) {
                    Text(stringResource(R.string.settings_sign_out_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSignOutDialog = false },
                    modifier = Modifier.testTag("cancel_sign_out_button")
                ) {
                    Text(stringResource(R.string.settings_sign_out_cancel))
                }
            }
        )
    }

    if (showPhoneDialog) {
        var phoneDraft by remember { mutableStateOf(linkedPhoneNumber?.takeIf { it.isNotBlank() } ?: "+91 ") }
        AlertDialog(
            onDismissRequest = { showPhoneDialog = false },
            title = { Text("Link Phone Number") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Your number is SHA-256 hashed so friends with your contact saved can find and call you on QuadCall.",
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
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onLinkPhoneNumber(phoneDraft)
                        showPhoneDialog = false
                    },
                    enabled = phoneDraft.count { it.isDigit() } >= 7
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPhoneDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showReadinessDialog) {
        BackgroundCallReadinessDialog(
            onDismiss = { showReadinessDialog = false },
            onOpenFallbackInfoToast = onShowMessage
        )
    }
}

@Composable
private fun SettingToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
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
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag(testTag)
        )
    }
}
