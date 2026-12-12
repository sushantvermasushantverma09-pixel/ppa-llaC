package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.util.BackgroundCallReadinessHelper

@Composable
fun BackgroundCallReadinessDialog(
    onDismiss: () -> Unit,
    onOpenFallbackInfoToast: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var status by remember { mutableStateOf(BackgroundCallReadinessHelper.readStatus(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = BackgroundCallReadinessHelper.readStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Receive Calls When App Is Closed",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "To ring reliably even when your phone is locked or QuadCall is swiped away from recents, enable these system settings:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ReadinessActionCard(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "Lockscreen Call Pop-Up (Android 14+)",
                        subtitle = if (status.canFullScreenIntent) {
                            "Allowed — Incoming calls can wake the lock screen"
                        } else {
                            "Turn on Full-Screen Notifications so calls wake your lock screen"
                        },
                        isReady = status.canFullScreenIntent,
                        buttonLabel = if (status.canFullScreenIntent) "Allowed" else "Allow Pop-Up",
                        testTag = "dialog_fullscreen_intent_button",
                        onClick = { BackgroundCallReadinessHelper.openFullScreenIntentSettings(context) }
                    )
                }

                ReadinessActionCard(
                    icon = Icons.Rounded.BatterySaver,
                    title = "Battery Optimization → Unrestricted",
                    subtitle = if (status.isBatteryUnrestricted) {
                        "Unrestricted — Background calls will not be delayed"
                    } else {
                        "Set Battery to Unrestricted so Android does not pause incoming call alerts"
                    },
                    isReady = status.isBatteryUnrestricted,
                    buttonLabel = if (status.isBatteryUnrestricted) "Unrestricted" else "Set Unrestricted",
                    testTag = "dialog_battery_unrestricted_button",
                    onClick = { BackgroundCallReadinessHelper.openBatteryOptimizationSettings(context) }
                )

                ReadinessActionCard(
                    icon = Icons.Rounded.PowerSettingsNew,
                    title = "Auto-Start (Redmi, Vivo, Oppo, Realme)",
                    subtitle = if (status.isChineseOem) {
                        "${status.manufacturerDisplayName} devices stop background calls after swipe-kill unless Auto-Start is enabled"
                    } else {
                        "If your phone kills background apps (Xiaomi/Redmi, Vivo, Oppo, Realme), turn on Auto-Start in App Info"
                    },
                    isReady = false,
                    buttonLabel = "Open Auto-Start",
                    testTag = "dialog_autostart_button",
                    onClick = {
                        val openedDirect = BackgroundCallReadinessHelper.openAutoStartSettings(context)
                        if (!openedDirect) {
                            onOpenFallbackInfoToast("Enable Auto-Start & Unrestricted Battery in App Info")
                        }
                    }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("dialog_readiness_done_button")
            ) {
                Text("Done")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dialog_readiness_later_button")
            ) {
                Text("Later")
            }
        }
    )
}

@Composable
private fun ReadinessActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isReady: Boolean,
    buttonLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isReady) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (isReady) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                    contentDescription = if (isReady) "Enabled" else "Action recommended",
                    tint = if (isReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag(testTag)
            ) {
                Text(buttonLabel)
            }
        }
    }
}
