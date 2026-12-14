package com.example.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.GlassBackground
import com.example.ui.theme.GlassInversePrimary
import com.example.ui.theme.GlassOnSurface
import com.example.ui.theme.GlassOnSurfaceVariant
import com.example.ui.theme.GlassOutline
import com.example.ui.theme.GlassPrimaryContainer
import com.example.ui.theme.GlassSecondary
import com.example.ui.theme.GlassSurfaceContainer
import com.example.ui.theme.GlassSurfaceContainerLow
import com.example.ui.theme.GlassSurfaceContainerLowest
import com.example.util.PhoneNumberHelper

@Composable
fun ConfirmPhoneNumberScreen(
    userName: String,
    userEmail: String?,
    userPhotoUrl: String?,
    isSaving: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onConfirmPhone: (String) -> Unit,
    onSwitchAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var phoneInput by rememberSaveable { mutableStateOf("+91 ") }
    var localValidationError by remember { mutableStateOf<String?>(null) }

    val activeError = localValidationError ?: errorMessage
    val canSubmit = phoneInput.count { it.isDigit() } >= 9 && !isSaving

    fun submitPhone() {
        focusManager.clearFocus()
        val iso = PhoneNumberHelper.resolveDefaultCountryIso(context)
        val normalized = PhoneNumberHelper.normalizeToE164(phoneInput, iso)
        if (normalized == null || normalized.length !in 7..20) {
            localValidationError = context.getString(R.string.phone_confirm_invalid)
            return
        }
        localValidationError = null
        onConfirmPhone(normalized)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        GlassSurfaceContainerLowest,
                        GlassBackground,
                        Color(0xFF0E1730)
                    )
                )
            )
    ) {
        GlassmorphismBackdropSpheres(modifier = Modifier.fillMaxSize())

        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .shadow(
                        elevation = 28.dp,
                        shape = RoundedCornerShape(28.dp),
                        ambientColor = GlassSecondary.copy(alpha = 0.28f),
                        spotColor = GlassSecondary.copy(alpha = 0.36f)
                    )
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                GlassSurfaceContainer.copy(alpha = 0.94f),
                                GlassSurfaceContainerLow.copy(alpha = 0.92f)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                GlassSecondary.copy(alpha = 0.55f),
                                GlassSecondary.copy(alpha = 0.22f)
                            )
                        ),
                        shape = RoundedCornerShape(28.dp)
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // Signed-in Google Profile Pill
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = GlassSurfaceContainerLow.copy(alpha = 0.9f),
                        border = BorderStroke(1.dp, GlassSecondary.copy(alpha = 0.30f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GoogleAvatarCircle(
                                name = userName,
                                photoUrl = userPhotoUrl,
                                sizeDp = 36
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = userName.ifBlank { "Google Account" },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = GlassOnSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!userEmail.isNullOrBlank()) {
                                    Text(
                                        text = userEmail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = GlassOnSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Phone Sync Badge
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = GlassSecondary.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, GlassSecondary.copy(alpha = 0.42f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Contacts,
                                contentDescription = null,
                                tint = GlassSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stringResource(R.string.phone_confirm_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = GlassSecondary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Title & Description
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.phone_confirm_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = GlassOnSurface,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = stringResource(R.string.phone_confirm_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = GlassOnSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }

                    // Pre-filled +91 Phone Input
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.phone_confirm_input_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = GlassOnSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        OutlinedTextField(
                            value = phoneInput,
                            onValueChange = { raw ->
                                phoneInput = raw.filter { it.isDigit() || it == '+' || it == ' ' }.take(20)
                                if (localValidationError != null) localValidationError = null
                                if (errorMessage != null) onClearError()
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.phone_confirm_placeholder),
                                    color = GlassOutline
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.PhoneAndroid,
                                    contentDescription = null,
                                    tint = GlassSecondary
                                )
                            },
                            singleLine = true,
                            enabled = !isSaving,
                            shape = RoundedCornerShape(18.dp),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Phone,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { if (canSubmit) submitPhone() }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = GlassSurfaceContainerLow.copy(alpha = 0.72f),
                                unfocusedContainerColor = GlassSurfaceContainerLow.copy(alpha = 0.55f),
                                focusedBorderColor = GlassSecondary,
                                unfocusedBorderColor = GlassSecondary.copy(alpha = 0.42f),
                                focusedTextColor = GlassOnSurface,
                                unfocusedTextColor = GlassOnSurface,
                                cursorColor = GlassSecondary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("confirm_phone_input")
                        )
                    }

                    if (!activeError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("confirm_phone_error_banner")
                        ) {
                            Text(
                                text = activeError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }

                    Button(
                        onClick = { submitPhone() },
                        enabled = canSubmit,
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            contentColor = Color.White,
                            disabledContainerColor = Color.Transparent
                        ),
                        border = BorderStroke(
                            width = 1.dp,
                            color = GlassSecondary.copy(alpha = if (canSubmit) 0.7f else 0.3f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .background(
                                brush = Brush.horizontalGradient(
                                    colors = if (canSubmit) {
                                        listOf(GlassPrimaryContainer, GlassInversePrimary)
                                    } else {
                                        listOf(
                                            GlassSurfaceContainerLow.copy(alpha = 0.7f),
                                            GlassSurfaceContainerLow.copy(alpha = 0.7f)
                                        )
                                    }
                                ),
                                shape = RoundedCornerShape(999.dp)
                            )
                            .testTag("confirm_phone_submit_button")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = Color.White,
                                strokeWidth = 2.2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.phone_confirm_saving),
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.phone_confirm_cta),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (canSubmit) Color.White else GlassOnSurfaceVariant
                            )
                        }
                    }

                    TextButton(
                        onClick = onSwitchAccount,
                        enabled = !isSaving,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("confirm_phone_sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = null,
                            tint = GlassOnSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.phone_confirm_switch_account),
                            style = MaterialTheme.typography.labelMedium,
                            color = GlassOnSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GoogleAvatarCircle(
    name: String,
    photoUrl: String?,
    sizeDp: Int,
    modifier: Modifier = Modifier
) {
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "Q"
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(GlassPrimaryContainer, GlassSecondary)
                )
            )
            .border(1.5.dp, GlassSecondary.copy(alpha = 0.65f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
        if (!photoUrl.isNullOrBlank()) {
            AsyncImage(
                model = photoUrl,
                contentDescription = "$name profile photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        }
    }
}
