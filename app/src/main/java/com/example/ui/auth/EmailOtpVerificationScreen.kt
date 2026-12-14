package com.example.ui.auth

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
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.firestore.EmailOtpRepository
import com.example.data.firestore.OtpVerifyOutcome
import com.example.data.model.EmailOtpChallenge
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@Composable
fun EmailOtpVerificationScreen(
    userEmail: String,
    sessionKey: String,
    onOtpVerified: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val otpFocusRequester = remember { FocusRequester() }
    val repository = remember(context) { EmailOtpRepository(context) }

    var challengeId by remember(sessionKey) { mutableStateOf<String?>(null) }
    var otpCode by remember(sessionKey) { mutableStateOf("") }
    var isSending by remember(sessionKey) { mutableStateOf(true) }
    var isVerifying by remember(sessionKey) { mutableStateOf(false) }
    var feedbackMessage by remember(sessionKey) { mutableStateOf<String?>("Sending 6-digit OTP to $userEmail...") }
    var isFeedbackError by remember(sessionKey) { mutableStateOf(false) }
    var resendCooldownSec by remember(sessionKey) { mutableIntStateOf(30) }
    var pendingTimedOut by remember(sessionKey) { mutableStateOf(false) }

    val challengeFlow = remember(challengeId) {
        challengeId?.let { id ->
            repository.observeChallenge(id).catch { emit(null) }
        }
    }
    val activeChallenge: EmailOtpChallenge? = if (challengeFlow != null) {
        challengeFlow.collectAsStateWithLifecycle(initialValue = null).value
    } else {
        null
    }

    fun dispatchNewOtp() {
        scope.launch {
            isSending = true
            isFeedbackError = false
            pendingTimedOut = false
            otpCode = ""
            feedbackMessage = "Sending 6-digit OTP to $userEmail..."
            resendCooldownSec = 30

            val result = repository.createAndDispatchChallenge(userEmail)
            isSending = false
            result.fold(
                onSuccess = { newId ->
                    challengeId = newId
                },
                onFailure = { err ->
                    isFeedbackError = true
                    feedbackMessage = err.localizedMessage ?: "Failed to send OTP email. Tap Resend OTP."
                }
            )
        }
    }

    fun submitOtpVerification() {
        val currentId = challengeId ?: return
        val clean = otpCode.filter { it.isDigit() }
        if (clean.length != 6 || isVerifying || isSending) return
        focusManager.clearFocus()
        scope.launch {
            isVerifying = true
            isFeedbackError = false
            val verifyResult = repository.verifyOtpCode(currentId, clean)
            isVerifying = false
            verifyResult.fold(
                onSuccess = { outcome ->
                    when (outcome) {
                        OtpVerifyOutcome.Verified -> {
                            isFeedbackError = false
                            feedbackMessage = "Email verified! Unlocking QuadCall..."
                            onOtpVerified()
                        }
                        is OtpVerifyOutcome.InvalidCode -> {
                            isFeedbackError = true
                            feedbackMessage = "Incorrect OTP. ${outcome.remainingAttempts} attempts remaining."
                        }
                        is OtpVerifyOutcome.LockedOrExpired -> {
                            isFeedbackError = true
                            feedbackMessage = outcome.reason
                        }
                    }
                },
                onFailure = { err ->
                    isFeedbackError = true
                    feedbackMessage = err.localizedMessage ?: "Unable to verify OTP. Please try again."
                }
            )
        }
    }

    LaunchedEffect(sessionKey) {
        dispatchNewOtp()
    }

    LaunchedEffect(resendCooldownSec, challengeId) {
        if (resendCooldownSec > 0) {
            delay(1000L)
            resendCooldownSec -= 1
        }
    }

    LaunchedEffect(activeChallenge?.id, activeChallenge?.status) {
        val status = activeChallenge?.status ?: return@LaunchedEffect
        when (status) {
            "SENT" -> {
                pendingTimedOut = false
                if (!isFeedbackError) {
                    feedbackMessage = "6-digit OTP sent! Check your inbox (and Spam folder)."
                }
            }
            "FAILED" -> {
                pendingTimedOut = false
                isFeedbackError = true
                feedbackMessage = activeChallenge.errorMessage
                    ?: "Email delivery failed. Check email provider configuration and tap Resend OTP."
            }
            "PENDING" -> {
                pendingTimedOut = false
                delay(8000L)
                if (activeChallenge.status == "PENDING") {
                    pendingTimedOut = true
                    isFeedbackError = true
                    feedbackMessage = "Waiting for email server. Configure EMAIL_OTP_PROVIDER_API_KEY & EMAIL_OTP_FROM_ADDRESS in Secrets, or deploy Cloud Function sendGoogleLoginOtp."
                }
            }
        }
    }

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
                                GlassSurfaceContainer.copy(alpha = 0.76f),
                                GlassSurfaceContainerLow.copy(alpha = 0.66f)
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
                                imageVector = Icons.Rounded.MarkEmailRead,
                                contentDescription = null,
                                tint = GlassSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.otp_badge_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = GlassSecondary,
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

                    // Target Google Email Pill
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = GlassSurfaceContainerHigh.copy(alpha = 0.55f),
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
                                text = userEmail,
                                style = MaterialTheme.typography.bodyMedium,
                                color = GlassOnSurface,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // 6-Digit OTP Boxes backed by a single accessible BasicTextField
                    BasicTextField(
                        value = otpCode,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }.take(6)
                            otpCode = digits
                            if (isFeedbackError) {
                                isFeedbackError = false
                                feedbackMessage = null
                            }
                            if (digits.length == 6 && activeChallenge?.status == "SENT") {
                                submitOtpVerification()
                            }
                        },
                        enabled = !isSending && !isVerifying,
                        singleLine = true,
                        cursorBrush = SolidColor(GlassSecondary),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { submitOtpVerification() }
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
                                        isFeedbackError -> MaterialTheme.colorScheme.error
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
                                            color = if (ch.isNotEmpty()) GlassOnSurface else GlassOnSurfaceVariant.copy(alpha = 0.45f),
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    )

                    if (feedbackMessage != null) {
                        val isSuccessTone = activeChallenge?.status == "SENT" && !isFeedbackError
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = when {
                                isFeedbackError -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                                isSuccessTone -> CallAnswerGreen.copy(alpha = 0.16f)
                                else -> GlassSurfaceContainerHigh.copy(alpha = 0.85f)
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = when {
                                    isFeedbackError -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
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
                                if ((isSending || (activeChallenge?.status == "PENDING" && !pendingTimedOut)) && !isFeedbackError) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = GlassSecondary
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                }
                                Text(
                                    text = feedbackMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = when {
                                        isFeedbackError -> MaterialTheme.colorScheme.onErrorContainer
                                        isSuccessTone -> CallAnswerGreen
                                        else -> GlassSecondary
                                    },
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    // Glowing Verify OTP Button
                    val canVerify = otpCode.length == 6 && !isSending && !isVerifying &&
                        activeChallenge?.status != "FAILED" && activeChallenge?.status != "LOCKED"
                    Button(
                        onClick = { submitOtpVerification() },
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
                        if (isVerifying) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = Color.White,
                                strokeWidth = 2.2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                        }
                        Text(
                            text = stringResource(R.string.otp_verify_cta),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (canVerify) Color.White else GlassOnSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { dispatchNewOtp() },
                            enabled = !isSending && !isVerifying && resendCooldownSec == 0,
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

                        TextButton(
                            onClick = onSignOut,
                            enabled = !isVerifying,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("otp_sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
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
