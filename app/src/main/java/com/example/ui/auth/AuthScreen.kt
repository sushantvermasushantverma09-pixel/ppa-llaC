package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.ui.theme.GlassBackground
import com.example.ui.theme.GlassInversePrimary
import com.example.ui.theme.GlassOnSurface
import com.example.ui.theme.GlassOnSurfaceVariant
import com.example.ui.theme.GlassPrimary
import com.example.ui.theme.GlassPrimaryContainer
import com.example.ui.theme.GlassSecondary
import com.example.ui.theme.GlassSurfaceContainer
import com.example.ui.theme.GlassSurfaceContainerHigh
import com.example.ui.theme.GlassSurfaceContainerLow
import com.example.ui.theme.GlassSurfaceContainerLowest
import com.example.ui.theme.GlassTertiary
import com.example.ui.theme.GlassTertiaryContainer
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal fun resolveWebClientId(context: Context): String? {
    return try {
        context.getString(R.string.default_web_client_id)
            .trim()
            .takeIf { it.isNotBlank() && !it.startsWith("TODO", ignoreCase = true) }
    } catch (_: Exception) {
        null
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val clientId = resolveWebClientId(context)
    val activity = context.findActivity()
    if (clientId == null || activity == null) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: NoCredentialException) {
            onUnauthenticated()
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val clientId = resolveWebClientId(context)
    if (clientId == null) {
        onAuthError(context.getString(R.string.auth_missing_client_id_error))
        return
    }
    val activity = context.findActivity()
    if (activity == null) {
        onAuthError("Unable to launch Google Sign-In from this screen context.")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential response received from Google.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In cancelled: ${e.message}", e)
            onAuthCancelled()
        } catch (e: NoCredentialException) {
            Log.w("Auth", "No Google credentials found on device: ${e.message}", e)
            onAuthError("No Google account found on this device. Add a Google account in device Settings and try again.")
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Google Sign-In failed. Please try again.")
        }
    }
}

fun signOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onBeforeSignOut: suspend () -> Unit = {},
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                onBeforeSignOut()
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

@Composable
fun AuthScreen(
    otpUiState: EmailOtpUiState = EmailOtpUiState(),
    onSendEmailOtp: (String) -> Unit = {},
    onClearOtpFeedback: () -> Unit = {},
    onAuthSuccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val webClientId = remember(context) { resolveWebClientId(context) }

    var emailInput by rememberSaveable { mutableStateOf("") }
    var isGoogleLoading by remember { mutableStateOf(false) }
    var googleFeedbackMessage by remember { mutableStateOf<String?>(null) }

    val combinedError = googleFeedbackMessage ?: otpUiState.feedbackMessage?.takeIf { otpUiState.isError }
    val anyBusy = isGoogleLoading || otpUiState.isSending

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
                        .padding(horizontal = 24.dp, vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Brand Logo & Wordmark
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        QuadCallLogoBadge(modifier = Modifier.size(48.dp))
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineSmall,
                            color = GlassOnSurface,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // E2EE Encrypted Calling Badge
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = GlassSecondary.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, GlassSecondary.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("auth_e2ee_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = GlassSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.auth_e2ee_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = GlassSecondary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Headline & Subtitle
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.auth_welcome_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = GlassOnSurface,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = stringResource(R.string.auth_welcome_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = GlassOnSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }

                    // Key QuadCall Highlights
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WelcomeFeatureRow(
                            icon = Icons.Rounded.Lock,
                            text = "DTLS-SRTP encrypted voice, video & private chats"
                        )
                        WelcomeFeatureRow(
                            icon = Icons.Rounded.GraphicEq,
                            text = "Real-time RNNoise cancellation & 3D spatial audio"
                        )
                        WelcomeFeatureRow(
                            icon = Icons.Rounded.Group,
                            text = "Up to 4 callers with SHA-256 phonebook sync"
                        )
                    }

                    // Missing Web Client ID Setup Warning (Graceful Fallback, Never Crashes)
                    if (webClientId == null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_missing_config_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.auth_missing_client_id_error),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }

                    // Error Feedback Banner (Email OTP or Google Sign-In)
                    if (combinedError != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_feedback_banner")
                        ) {
                            Text(
                                text = combinedError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }

                    // Email OTP Sign-In Form
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = emailInput,
                            onValueChange = { next ->
                                emailInput = next
                                googleFeedbackMessage = null
                                onClearOtpFeedback()
                            },
                            enabled = !anyBusy,
                            singleLine = true,
                            label = { Text(stringResource(R.string.auth_email_otp_label)) },
                            placeholder = { Text(stringResource(R.string.auth_email_otp_placeholder)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Email,
                                    contentDescription = null,
                                    tint = GlassSecondary
                                )
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Send
                            ),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    focusManager.clearFocus()
                                    googleFeedbackMessage = null
                                    onSendEmailOtp(emailInput)
                                }
                            ),
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = GlassSecondary,
                                unfocusedBorderColor = GlassSecondary.copy(alpha = 0.35f),
                                focusedLabelColor = GlassSecondary,
                                unfocusedLabelColor = GlassOnSurfaceVariant,
                                focusedTextColor = GlassOnSurface,
                                unfocusedTextColor = GlassOnSurface,
                                cursorColor = GlassSecondary,
                                focusedContainerColor = GlassSurfaceContainerLow.copy(alpha = 0.72f),
                                unfocusedContainerColor = GlassSurfaceContainerLow.copy(alpha = 0.65f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("email_otp_input")
                        )

                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                googleFeedbackMessage = null
                                onSendEmailOtp(emailInput)
                            },
                            enabled = !anyBusy,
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
                                .height(50.dp)
                                .shadow(
                                    elevation = 14.dp,
                                    shape = RoundedCornerShape(999.dp),
                                    ambientColor = GlassPrimaryContainer.copy(alpha = 0.55f),
                                    spotColor = GlassSecondary.copy(alpha = 0.45f)
                                )
                                .background(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(GlassPrimaryContainer, GlassInversePrimary)
                                    ),
                                    shape = RoundedCornerShape(999.dp)
                                )
                                .testTag("send_email_otp_button")
                        ) {
                            if (otpUiState.isSending) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.auth_sending_otp),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Email,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.auth_send_otp_cta),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    // OR Divider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = GlassSecondary.copy(alpha = 0.25f)
                        )
                        Text(
                            text = stringResource(R.string.auth_or),
                            style = MaterialTheme.typography.labelMedium,
                            color = GlassOnSurfaceVariant
                        )
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = GlassSecondary.copy(alpha = 0.25f)
                        )
                    }

                    // Continue with Google Pill Button
                    Button(
                        onClick = {
                            googleFeedbackMessage = null
                            onClearOtpFeedback()
                            isGoogleLoading = true
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                onAuthSuccess = {
                                    isGoogleLoading = false
                                    onAuthSuccess()
                                },
                                onAuthError = { msg ->
                                    isGoogleLoading = false
                                    googleFeedbackMessage = msg
                                },
                                scope = scope,
                                onAuthCancelled = {
                                    isGoogleLoading = false
                                }
                            )
                        },
                        enabled = !anyBusy,
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GlassSurfaceContainerHigh,
                            contentColor = GlassOnSurface,
                            disabledContainerColor = GlassSurfaceContainerHigh.copy(alpha = 0.7f)
                        ),
                        border = BorderStroke(1.2.dp, GlassSecondary.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .shadow(
                                elevation = 12.dp,
                                shape = RoundedCornerShape(999.dp),
                                ambientColor = GlassSecondary.copy(alpha = 0.28f),
                                spotColor = GlassSecondary.copy(alpha = 0.36f)
                            )
                            .testTag("google_sign_in_button")
                    ) {
                        if (isGoogleLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = GlassSecondary,
                                strokeWidth = 2.2.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.auth_signing_in),
                                style = MaterialTheme.typography.labelLarge,
                                color = GlassOnSurface
                            )
                        } else {
                            GoogleGIcon(modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.auth_continue_google),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = GlassOnSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeFeatureRow(
    icon: ImageVector,
    text: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = GlassSurfaceContainerLow.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, GlassSecondary.copy(alpha = 0.16f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(GlassSecondary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = GlassSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = GlassOnSurface
            )
        }
    }
}

@Composable
internal fun GlassmorphismBackdropSpheres(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "sphereFloat")
    val floatOffset by transition.animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floatY"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Ambient indigo top-left radial glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(GlassTertiaryContainer.copy(alpha = 0.30f), Color.Transparent),
                center = Offset(w * 0.05f, h * 0.08f),
                radius = w * 0.65f
            ),
            radius = w * 0.65f,
            center = Offset(w * 0.05f, h * 0.08f)
        )

        // Ambient cyan bottom-right radial glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(GlassSecondary.copy(alpha = 0.22f), Color.Transparent),
                center = Offset(w * 0.92f, h * 0.90f),
                radius = w * 0.68f
            ),
            radius = w * 0.68f,
            center = Offset(w * 0.92f, h * 0.90f)
        )

        // Sphere 1: Large Indigo Orb (top-left)
        val indigoRadius = 84.dp.toPx()
        val indigoCenter = Offset(w * 0.04f, h * 0.14f + floatOffset.dp.toPx())
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GlassTertiary,
                    GlassTertiaryContainer,
                    Color(0xFF1E1B4B)
                ),
                center = indigoCenter - Offset(indigoRadius * 0.32f, indigoRadius * 0.34f),
                radius = indigoRadius * 1.45f
            ),
            radius = indigoRadius,
            center = indigoCenter,
            alpha = 0.86f
        )

        // Sphere 2: Small Cyan Orb (top-right)
        val smallCyanRadius = 15.dp.toPx()
        val smallCyanCenter = Offset(w * 0.88f, h * 0.17f - (floatOffset * 0.7f).dp.toPx())
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFE0F2FE),
                    GlassSecondary,
                    Color(0xFF075985)
                ),
                center = smallCyanCenter - Offset(smallCyanRadius * 0.30f, smallCyanRadius * 0.32f),
                radius = smallCyanRadius * 1.4f
            ),
            radius = smallCyanRadius,
            center = smallCyanCenter,
            alpha = 0.90f
        )

        // Sphere 3: Large Cyan Orb (bottom-right)
        val largeCyanRadius = 92.dp.toPx()
        val largeCyanCenter = Offset(w * 0.96f, h * 0.86f - floatOffset.dp.toPx())
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFE0F2FE),
                    GlassSecondary,
                    Color(0xFF0C4A6E)
                ),
                center = largeCyanCenter - Offset(largeCyanRadius * 0.32f, largeCyanRadius * 0.34f),
                radius = largeCyanRadius * 1.45f
            ),
            radius = largeCyanRadius,
            center = largeCyanCenter,
            alpha = 0.78f
        )

        // Sphere 4: Small Cyan-Blue Orb (bottom-left)
        val smallBlueRadius = 12.dp.toPx()
        val smallBlueCenter = Offset(w * 0.10f, h * 0.81f + (floatOffset * 0.8f).dp.toPx())
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GlassPrimary,
                    GlassPrimaryContainer,
                    Color(0xFF0C4A6E)
                ),
                center = smallBlueCenter - Offset(smallBlueRadius * 0.30f, smallBlueRadius * 0.32f),
                radius = smallBlueRadius * 1.4f
            ),
            radius = smallBlueRadius,
            center = smallBlueCenter,
            alpha = 0.88f
        )
    }
}

@Composable
internal fun QuadCallLogoBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .shadow(
                elevation = 14.dp,
                shape = RoundedCornerShape(14.dp),
                ambientColor = GlassSecondary.copy(alpha = 0.5f),
                spotColor = GlassSecondary.copy(alpha = 0.55f)
            )
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        GlassPrimaryContainer,
                        GlassInversePrimary,
                        GlassTertiaryContainer
                    )
                )
            )
            .border(
                width = 1.dp,
                color = GlassSecondary.copy(alpha = 0.70f),
                shape = RoundedCornerShape(14.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(28.dp)) {
            val s = size.minDimension / 40f

            val handset = Path().apply {
                moveTo(13.5f * s, 9.5f * s)
                cubicTo(14.3f * s, 9.5f * s, 15.05f * s, 9.95f * s, 15.4f * s, 10.68f * s)
                lineTo(17.15f * s, 14.35f * s)
                cubicTo(17.46f * s, 15.01f * s, 17.34f * s, 15.79f * s, 16.84f * s, 16.32f * s)
                lineTo(15.12f * s, 18.13f * s)
                cubicTo(16.24f * s, 20.54f * s, 18.18f * s, 22.48f * s, 20.59f * s, 23.6f * s)
                lineTo(22.4f * s, 21.88f * s)
                cubicTo(22.93f * s, 21.38f * s, 23.71f * s, 21.26f * s, 24.37f * s, 21.57f * s)
                lineTo(28.04f * s, 23.32f * s)
                cubicTo(28.77f * s, 23.67f * s, 29.22f * s, 24.42f * s, 29.22f * s, 25.22f * s)
                lineTo(29.22f * s, 28.25f * s)
                cubicTo(29.22f * s, 29.49f * s, 28.18f * s, 30.48f * s, 26.94f * s, 30.39f * s)
                cubicTo(16.78f * s, 29.65f * s, 9.07f * s, 21.94f * s, 8.33f * s, 11.78f * s)
                cubicTo(8.24f * s, 10.54f * s, 9.23f * s, 9.5f * s, 10.47f * s, 9.5f * s)
                close()
            }
            drawPath(path = handset, color = Color.White)

            drawArc(
                color = GlassSecondary,
                startAngle = -90f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(18f * s, 11.5f * s),
                size = Size(11f * s, 11f * s),
                style = Stroke(width = 2.2f * s, cap = StrokeCap.Round)
            )
            drawArc(
                color = GlassSecondary.copy(alpha = 0.7f),
                startAngle = -90f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(14f * s, 7.5f * s),
                size = Size(19f * s, 19f * s),
                style = Stroke(width = 2.2f * s, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
private fun GoogleGIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.21f
        val inset = strokeWidth / 2f
        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
        val topLeft = Offset(inset, inset)

        drawArc(
            color = Color(0xFFEA4335),
            startAngle = -145f,
            sweepAngle = 95f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 145f,
            sweepAngle = 72f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 38f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -5f,
            sweepAngle = 52f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(size.width * 0.50f, size.height * 0.50f),
            end = Offset(size.width - inset, size.height * 0.50f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Butt
        )
    }
}
