package com.example.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import androidx.credentials.CredentialManager
import com.example.R
import com.example.ui.theme.CallAnswerGreen
import com.example.ui.theme.FiraCodeFontFamily
import com.example.ui.theme.GlassBackground
import com.example.ui.theme.GlassInversePrimary
import com.example.ui.theme.GlassOnSurface
import com.example.ui.theme.GlassOnSurfaceVariant
import com.example.ui.theme.GlassOnTertiary
import com.example.ui.theme.GlassPrimaryContainer
import com.example.ui.theme.GlassSecondary
import com.example.ui.theme.GlassSurfaceContainer
import com.example.ui.theme.GlassSurfaceContainerHigh
import com.example.ui.theme.GlassSurfaceContainerLow
import com.example.ui.theme.GlassSurfaceContainerLowest
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay

@Composable
fun EmailOtpVerificationScreen(
    uiState: EmailOtpUiState,
    onVerifyOtp: (String) -> Unit,
    onResendOtp: () -> Unit,
    onClearFeedback: () -> Unit,
    onBackToLogin: () -> Unit,
    onAuthReady: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val otpFocusRequester = remember { FocusRequester() }

    val targetEmail = uiState.activeEmail.orEmpty()
    var otpCode by rememberSaveable(targetEmail, uiState.expiresAtMillis) { mutableStateOf("") }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var isLinkingGoogle by remember { mutableStateOf(false) }
    var googleLinkError by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = !isLinkingGoogle) {
        onBackToLogin()
    }

    LaunchedEffect(uiState.expiresAtMillis, uiState.resendAvailableAtMillis, uiState.isVerified) {
        nowMillis = System.currentTimeMillis()
        while (!uiState.isVerified) {
            delay(1000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    fun launchGoogleAuthCompletion() {
        if (Firebase.auth.currentUser != null) {
            onAuthReady()
            return
        }
        isLinkingGoogle = true
        googleLinkError = null
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                isLinkingGoogle = false
                onAuthReady()
            },
            onUnauthenticated = {
                onGoogleSignInClicked(
                    context = context,
                    credentialManager = credentialManager,
                    onAuthSuccess = {
                        isLinkingGoogle = false
                        onAuthReady()
                    },
                    onAuthError = { msg ->
                        isLinkingGoogle = false
                        googleLinkError = msg
                    },
                    scope = scope,
                    onAuthCancelled = {
                        isLinkingGoogle = false
                    }
                )
            },
            scope = scope
        )
    }

    LaunchedEffect(uiState.isVerified) {
        if (uiState.isVerified) {
            launchGoogleAuthCompletion()
        }
    }

    val remainingValiditySec = ((uiState.expiresAtMillis - nowMillis) / 1000L).coerceAtLeast(0L)
    val resendCooldownSec = (((uiState.resendAvailableAtMillis - nowMillis) + 999L) / 1000L)
        .coerceAtLeast(0L)
        .toInt()
    val expiryMin = remainingValiditySec / 60L
    val expirySec = remainingValiditySec % 60L
    val expiryFormatted = "%02d:%02d".format(expiryMin, expirySec)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        GlassSurfaceContainerLowest,
                        GlassBackground,
                        GlassOnTertiary.copy(alpha = 0.72f)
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
                    .widthIn(max = 400.dp)
                    .fillMaxWidth()
                    .shadow(
                        elevation = 28.dp,
                        shape = RoundedCornerShape(28.dp),
                        ambientColor = GlassSecondary.copy(alpha = 0.35f),
                        spotColor = GlassSecondary.copy(alpha = 0.45f)
                    )
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                GlassSurfaceContainer.copy(alpha = 0.88f),
                                GlassSurfaceContainerLow.copy(alpha = 0.82f)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.28f),
                                GlassSecondary.copy(alpha = 0.52f),
                                GlassSecondary.copy(alpha = 0.24f)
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuadCallLogoBadge(modifier = Modifier.size(44.dp))
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            color = GlassOnSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = GlassSecondary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, GlassSecondary.copy(alpha = 0.38f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (uiState.isVerified) {
                                    Icons.Rounded.CheckCircle
                                } else {
                                    Icons.Rounded.MarkEmailRead
                                },
                                contentDescription = null,
                                tint = if (uiState.isVerified) CallAnswerGreen else GlassSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.otp_badge_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.isVerified) CallAnswerGreen else GlassSecondary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.otp_screen_title),
                            style = MaterialTheme.typography.headlineLarge,
                            color = GlassOnSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = stringResource(R.string.otp_screen_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = GlassOnSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }

                    // Target Email Pill
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = GlassSurfaceContainerHigh.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, GlassSecondary.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Email,
                                contentDescription = null,
                                tint = GlassSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = targetEmail,
                                style = MaterialTheme.typography.bodyMedium,
                                color = GlassOnSurface,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (!uiState.isVerified) {
                        // 5-Minute Validity Pill
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Timer,
                                contentDescription = null,
                                tint = if (remainingValiditySec == 0L) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    GlassSecondary
                                },
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (remainingValiditySec > 0L) {
                                    "Valid for $expiryFormatted"
                                } else {
                                    "OTP expired • tap Resend OTP"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (remainingValiditySec == 0L) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    GlassSecondary
                                }
                            )
                        }

                        // 6-Digit OTP Slots
                        BasicTextField(
                            value = otpCode,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(6)
                                otpCode = digits
                                if (uiState.isError) onClearFeedback()
                                if (digits.length == 6 && !uiState.isSending && !uiState.isLockedOrExpired) {
                                    focusManager.clearFocus()
                                    onVerifyOtp(digits)
                                }
                            },
                            enabled = !uiState.isSending,
                            singleLine = true,
                            cursorBrush = SolidColor(GlassSecondary),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    focusManager.clearFocus()
                                    onVerifyOtp(otpCode)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(otpFocusRequester)
                                .testTag("google_otp_input"),
                            decorationBox = {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { otpFocusRequester.requestFocus() },
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    repeat(6) { index ->
                                        val ch = otpCode.getOrNull(index)?.toString().orEmpty()
                                        val isFocusedSlot = index == otpCode.length.coerceAtMost(5)
                                        val borderColor = when {
                                            uiState.isError -> MaterialTheme.colorScheme.error
                                            ch.isNotEmpty() || isFocusedSlot -> GlassSecondary
                                            else -> GlassSecondary.copy(alpha = 0.30f)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(54.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(GlassSurfaceContainerLow.copy(alpha = 0.72f))
                                                .border(1.2.dp, borderColor, RoundedCornerShape(14.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = ch.ifEmpty { "•" },
                                                style = MaterialTheme.typography.headlineSmall.copy(
                                                    fontFamily = FiraCodeFontFamily
                                                ),
                                                color = if (ch.isNotEmpty()) {
                                                    GlassOnSurface
                                                } else {
                                                    GlassOnSurfaceVariant.copy(alpha = 0.45f)
                                                },
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        )
                    }

                    val bannerText = googleLinkError ?: uiState.feedbackMessage
                    val bannerIsError = googleLinkError != null || uiState.isError
                    if (bannerText != null) {
                        val isSuccessTone = !bannerIsError
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = when {
                                bannerIsError -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                                isSuccessTone -> CallAnswerGreen.copy(alpha = 0.16f)
                                else -> GlassSurfaceContainerHigh.copy(alpha = 0.85f)
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = when {
                                    bannerIsError -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                                    isSuccessTone -> CallAnswerGreen.copy(alpha = 0.50f)
                                    else -> GlassSecondary.copy(alpha = 0.40f)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("otp_feedback_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                if ((uiState.isSending || isLinkingGoogle) && !bannerIsError) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = GlassSecondary
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                }
                                Text(
                                    text = bannerText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = when {
                                        bannerIsError -> MaterialTheme.colorScheme.onErrorContainer
                                        else -> CallAnswerGreen
                                    },
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    if (uiState.isVerified) {
                        Text(
                            text = stringResource(R.string.otp_verified_sync_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = GlassOnSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = { launchGoogleAuthCompletion() },
                            enabled = !isLinkingGoogle,
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.Transparent,
                                contentColor = Color.White,
                                disabledContainerColor = Color.Transparent
                            ),
                            border = BorderStroke(1.dp, GlassSecondary.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .background(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(GlassPrimaryContainer, GlassInversePrimary)
                                    ),
                                    shape = RoundedCornerShape(999.dp)
                                )
                                .testTag("otp_complete_google_signin_button")
                        ) {
                            if (isLinkingGoogle) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                            }
                            Text(
                                text = stringResource(R.string.otp_complete_signin_cta),
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White
                            )
                        }
                    } else {
                        val canVerify = otpCode.length == 6 &&
                            !uiState.isSending &&
                            !uiState.isLockedOrExpired &&
                            remainingValiditySec > 0L
                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                onVerifyOtp(otpCode)
                            },
                            enabled = canVerify,
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.Transparent,
                                contentColor = Color.White,
                                disabledContainerColor = Color.Transparent
                            ),
                            border = BorderStroke(
                                1.dp,
                                GlassSecondary.copy(alpha = if (canVerify) 0.65f else 0.25f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .shadow(
                                    elevation = if (canVerify) 18.dp else 0.dp,
                                    shape = RoundedCornerShape(999.dp),
                                    ambientColor = GlassPrimaryContainer.copy(alpha = 0.65f),
                                    spotColor = GlassSecondary.copy(alpha = 0.55f)
                                )
                                .background(
                                    brush = Brush.horizontalGradient(
                                        colors = if (canVerify) {
                                            listOf(GlassPrimaryContainer, GlassInversePrimary)
                                        } else {
                                            listOf(
                                                GlassSurfaceContainerHigh.copy(alpha = 0.55f),
                                                GlassSurfaceContainerHigh.copy(alpha = 0.55f)
                                            )
                                        }
                                    ),
                                    shape = RoundedCornerShape(999.dp)
                                )
                                .testTag("verify_otp_button")
                        ) {
                            Text(
                                text = stringResource(R.string.otp_verify_cta),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (canVerify) Color.White else GlassOnSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!uiState.isVerified) {
                            TextButton(
                                onClick = {
                                    otpCode = ""
                                    onResendOtp()
                                },
                                enabled = !uiState.isSending && resendCooldownSec == 0,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("resend_otp_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = if (resendCooldownSec == 0) GlassSecondary else GlassOnSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (resendCooldownSec > 0) {
                                        "${stringResource(R.string.otp_resend_cta)} (${resendCooldownSec}s)"
                                    } else {
                                        stringResource(R.string.otp_resend_cta)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (resendCooldownSec == 0) GlassSecondary else GlassOnSurfaceVariant
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }

                        TextButton(
                            onClick = onBackToLogin,
                            enabled = !isLinkingGoogle && !uiState.isSending,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("otp_back_to_login_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = GlassOnSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.otp_switch_account_cta),
                                style = MaterialTheme.typography.labelMedium,
                                color = GlassOnSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
