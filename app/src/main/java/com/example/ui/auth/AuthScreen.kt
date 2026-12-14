package com.example.ui.auth

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.util.Log
import android.util.Patterns
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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
import com.example.ui.theme.GlassOnTertiary
import com.example.ui.theme.GlassOutline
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
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

@SuppressLint("DiscouragedApi")
private fun resolveWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    if (resId == 0) return null
    return runCatching { context.getString(resId) }.getOrNull()?.takeIf { it.isNotBlank() }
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
    if (clientId == null) {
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
            val cred = credentialManager.getCredential(context, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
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
        onAuthError("Google Sign-In configuration missing: add app/google-services.json and rebuild.")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    scope.launch {
        try {
            val activityContext = context as? Activity ?: context
            val cred = credentialManager.getCredential(activityContext, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: NoCredentialException) {
            Log.w("Auth", "No Google credentials found on device: ${e.message}", e)
            onAuthError("No Google account found on this device. Add a Google account in Settings and try again.")
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Sign in failed")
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
    onAuthSuccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var isSignUpMode by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var isGoogleLoading by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var isFeedbackError by remember { mutableStateOf(false) }
    var showForgotDialog by remember { mutableStateOf(false) }

    val anyBusy = isLoading || isGoogleLoading

    fun submitEmailPassword() {
        focusManager.clearFocus()
        val trimmedId = identifier.trim()
        val trimmedPw = password.trim()
        if (trimmedId.isEmpty() || trimmedPw.isEmpty()) {
            isFeedbackError = true
            feedbackMessage = "Enter your email or phone and password to continue."
            return
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(trimmedId).matches()) {
            isFeedbackError = true
            feedbackMessage = "Please enter a valid email address for password login, or tap Continue with Google."
            return
        }
        if (isSignUpMode && trimmedPw.length < 6) {
            isFeedbackError = true
            feedbackMessage = "Password must be at least 6 characters."
            return
        }

        isLoading = true
        isFeedbackError = false
        feedbackMessage = if (isSignUpMode) {
            "Creating your encrypted QuadCall account..."
        } else {
            "Connecting to QuadCall encrypted servers..."
        }

        scope.launch {
            try {
                if (isSignUpMode) {
                    Firebase.auth.createUserWithEmailAndPassword(trimmedId, trimmedPw).await()
                } else {
                    Firebase.auth.signInWithEmailAndPassword(trimmedId, trimmedPw).await()
                }
                isLoading = false
                onAuthSuccess()
            } catch (e: FirebaseAuthException) {
                isLoading = false
                isFeedbackError = true
                feedbackMessage = when (e.errorCode) {
                    "ERROR_OPERATION_NOT_ALLOWED" ->
                        "Email/Password sign-in is disabled on this project. Use Continue with Google below."
                    "ERROR_INVALID_CREDENTIAL",
                    "ERROR_WRONG_PASSWORD",
                    "ERROR_USER_NOT_FOUND" ->
                        "Incorrect email or password. Try again or use Continue with Google."
                    "ERROR_EMAIL_ALREADY_IN_USE" ->
                        "An account with this email already exists. Switch to Login."
                    else -> e.localizedMessage ?: "Authentication failed. Try Continue with Google."
                }
            } catch (e: Exception) {
                isLoading = false
                isFeedbackError = true
                feedbackMessage = e.localizedMessage ?: "Unable to connect. Try Continue with Google."
            }
        }
    }

    fun sendPasswordReset(targetEmail: String) {
        val clean = targetEmail.trim()
        if (!Patterns.EMAIL_ADDRESS.matcher(clean).matches()) {
            isFeedbackError = true
            feedbackMessage = "Enter a valid email address to receive a password reset link."
            return
        }
        isLoading = true
        isFeedbackError = false
        feedbackMessage = "Sending password reset email..."
        scope.launch {
            try {
                Firebase.auth.sendPasswordResetEmail(clean).await()
                isLoading = false
                isFeedbackError = false
                feedbackMessage = "Password reset link sent to $clean."
            } catch (e: Exception) {
                isLoading = false
                isFeedbackError = true
                feedbackMessage = e.localizedMessage ?: "Unable to send reset email."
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
        // Atmospheric Glows & 3D Floating Spheres behind the Frosted Glass Card
        GlassmorphismBackdropSpheres(modifier = Modifier.fillMaxSize())

        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            // Frosted 3D Glass Login Card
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
                                GlassSurfaceContainer.copy(alpha = 0.72f),
                                GlassSurfaceContainerLow.copy(alpha = 0.62f)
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
                    // Brand Logo & Welcome Header
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            QuadCallLogoBadge(modifier = Modifier.size(48.dp))
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                color = GlassOnSurface,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        AnimatedContent(
                            targetState = isSignUpMode,
                            label = "auth_header_transition"
                        ) { signUp ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(
                                        if (signUp) R.string.auth_create_account else R.string.auth_welcome_back
                                    ),
                                    style = MaterialTheme.typography.headlineLarge,
                                    color = GlassOnSurface,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = stringResource(
                                        if (signUp) R.string.auth_signup_subtitle else R.string.auth_login_subtitle
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = GlassOnSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    // Email or Phone Pill Input
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.auth_email_or_phone_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = GlassOnSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        OutlinedTextField(
                            value = identifier,
                            onValueChange = {
                                identifier = it
                                if (feedbackMessage != null) feedbackMessage = null
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.auth_email_placeholder),
                                    color = GlassOutline
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = GlassSecondary.copy(alpha = 0.85f)
                                )
                            },
                            singleLine = true,
                            enabled = !anyBusy,
                            shape = RoundedCornerShape(999.dp),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = GlassSurfaceContainerLow.copy(alpha = 0.55f),
                                unfocusedContainerColor = GlassSurfaceContainerLow.copy(alpha = 0.40f),
                                focusedBorderColor = GlassSecondary,
                                unfocusedBorderColor = GlassSecondary.copy(alpha = 0.40f),
                                focusedTextColor = GlassOnSurface,
                                unfocusedTextColor = GlassOnSurface,
                                cursorColor = GlassSecondary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_identifier_input")
                        )
                    }

                    // Password Pill Input + Visibility Eye Toggle
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.auth_password_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = GlassOnSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                if (feedbackMessage != null) feedbackMessage = null
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.auth_password_placeholder),
                                    color = GlassOutline
                                )
                            },
                            visualTransformation = if (passwordVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { passwordVisible = !passwordVisible },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("login_password_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (passwordVisible) {
                                            Icons.Rounded.Visibility
                                        } else {
                                            Icons.Rounded.VisibilityOff
                                        },
                                        contentDescription = stringResource(
                                            if (passwordVisible) R.string.auth_hide_password else R.string.auth_show_password
                                        ),
                                        tint = GlassOnSurfaceVariant
                                    )
                                }
                            },
                            singleLine = true,
                            enabled = !anyBusy,
                            shape = RoundedCornerShape(999.dp),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { submitEmailPassword() }
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = GlassSurfaceContainerLow.copy(alpha = 0.55f),
                                unfocusedContainerColor = GlassSurfaceContainerLow.copy(alpha = 0.40f),
                                focusedBorderColor = GlassSecondary,
                                unfocusedBorderColor = GlassSecondary.copy(alpha = 0.40f),
                                focusedTextColor = GlassOnSurface,
                                unfocusedTextColor = GlassOnSurface,
                                cursorColor = GlassSecondary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_password_input")
                        )
                    }

                    // Forgot Password Link
                    if (!isSignUpMode) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            TextButton(
                                onClick = {
                                    if (Patterns.EMAIL_ADDRESS.matcher(identifier.trim()).matches()) {
                                        sendPasswordReset(identifier)
                                    } else {
                                        showForgotDialog = true
                                    }
                                },
                                enabled = !anyBusy,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .minimumInteractiveComponentSize()
                                    .testTag("forgot_password_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.auth_forgot_password),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = GlassSecondary
                                )
                            }
                        }
                    }

                    // Inline Status / Error Feedback
                    if (feedbackMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isFeedbackError) {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                            } else {
                                GlassSurfaceContainerHigh.copy(alpha = 0.88f)
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isFeedbackError) {
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                                } else {
                                    GlassSecondary.copy(alpha = 0.45f)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_feedback_banner")
                        ) {
                            Text(
                                text = feedbackMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isFeedbackError) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    GlassSecondary
                                },
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }

                    // Glowing Electric Blue LOGIN / SIGN UP Button
                    Button(
                        onClick = { submitEmailPassword() },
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
                            .height(52.dp)
                            .shadow(
                                elevation = 18.dp,
                                shape = RoundedCornerShape(999.dp),
                                ambientColor = GlassPrimaryContainer.copy(alpha = 0.65f),
                                spotColor = GlassSecondary.copy(alpha = 0.55f)
                            )
                            .background(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(GlassPrimaryContainer, GlassInversePrimary)
                                ),
                                shape = RoundedCornerShape(999.dp)
                            )
                            .testTag("email_login_button")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = Color.White,
                                strokeWidth = 2.2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                        }
                        Text(
                            text = stringResource(
                                if (isSignUpMode) R.string.auth_signup_cta else R.string.auth_login_cta
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }

                    // OR Divider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                        )
                        Text(
                            text = stringResource(R.string.auth_or),
                            style = MaterialTheme.typography.labelSmall,
                            color = GlassOnSurfaceVariant
                        )
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                        )
                    }

                    // Continue with Google Pill Button
                    OutlinedButton(
                        onClick = {
                            feedbackMessage = null
                            isFeedbackError = false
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
                                    isFeedbackError = true
                                    feedbackMessage = msg
                                },
                                scope = scope,
                                onAuthCancelled = {
                                    isGoogleLoading = false
                                }
                            )
                        },
                        enabled = !anyBusy,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, GlassSecondary.copy(alpha = 0.38f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = GlassSurfaceContainerHigh.copy(alpha = 0.45f),
                            contentColor = GlassOnSurface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("google_sign_in_button")
                    ) {
                        if (isGoogleLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = GlassSecondary,
                                strokeWidth = 2.2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Signing in...",
                                style = MaterialTheme.typography.labelLarge,
                                color = GlassOnSurface
                            )
                        } else {
                            GoogleGIcon(modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.auth_continue_google),
                                style = MaterialTheme.typography.labelLarge,
                                color = GlassOnSurface
                            )
                        }
                    }

                    // Sign Up / Login Mode Toggle Footer
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (isSignUpMode) R.string.auth_has_account else R.string.auth_no_account
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = GlassOnSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (isSignUpMode) R.string.auth_login_link else R.string.auth_sign_up_link
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = GlassSecondary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = !anyBusy) {
                                    isSignUpMode = !isSignUpMode
                                    feedbackMessage = null
                                }
                                .padding(horizontal = 6.dp, vertical = 10.dp)
                                .testTag("toggle_signup_mode_button")
                        )
                    }
                }
            }
        }
    }

    if (showForgotDialog) {
        var resetEmailDraft by remember { mutableStateOf(identifier.trim()) }
        AlertDialog(
            onDismissRequest = { showForgotDialog = false },
            containerColor = GlassSurfaceContainerHigh,
            titleContentColor = GlassOnSurface,
            textContentColor = GlassOnSurfaceVariant,
            title = { Text("Reset Password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter your QuadCall account email to receive a password reset link.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = resetEmailDraft,
                        onValueChange = { resetEmailDraft = it },
                        label = { Text("Email address") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showForgotDialog = false
                        sendPasswordReset(resetEmailDraft)
                    },
                    enabled = Patterns.EMAIL_ADDRESS.matcher(resetEmailDraft.trim()).matches()
                ) {
                    Text("Send Link")
                }
            },
            dismissButton = {
                TextButton(onClick = { showForgotDialog = false }) {
                    Text("Cancel")
                }
            }
        )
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

        // Ambient violet top-left radial glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(GlassTertiaryContainer.copy(alpha = 0.34f), Color.Transparent),
                center = Offset(w * 0.05f, h * 0.08f),
                radius = w * 0.65f
            ),
            radius = w * 0.65f,
            center = Offset(w * 0.05f, h * 0.08f)
        )

        // Ambient electric blue bottom-right radial glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(GlassPrimaryContainer.copy(alpha = 0.28f), Color.Transparent),
                center = Offset(w * 0.92f, h * 0.90f),
                radius = w * 0.68f
            ),
            radius = w * 0.68f,
            center = Offset(w * 0.92f, h * 0.90f)
        )

        // Sphere 1: Large 3D Purple Orb (top-left)
        val purpleRadius = 88.dp.toPx()
        val purpleCenter = Offset(w * 0.04f, h * 0.14f + floatOffset.dp.toPx())
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GlassTertiary,
                    GlassTertiaryContainer,
                    Color(0xFF25005A)
                ),
                center = purpleCenter - Offset(purpleRadius * 0.32f, purpleRadius * 0.34f),
                radius = purpleRadius * 1.45f
            ),
            radius = purpleRadius,
            center = purpleCenter,
            alpha = 0.92f
        )

        // Sphere 2: Small 3D Cyan Orb (top-right)
        val smallCyanRadius = 16.dp.toPx()
        val smallCyanCenter = Offset(w * 0.88f, h * 0.17f - (floatOffset * 0.7f).dp.toPx())
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFD8F6FF),
                    GlassSecondary,
                    Color(0xFF004E5C)
                ),
                center = smallCyanCenter - Offset(smallCyanRadius * 0.30f, smallCyanRadius * 0.32f),
                radius = smallCyanRadius * 1.4f
            ),
            radius = smallCyanRadius,
            center = smallCyanCenter,
            alpha = 0.88f
        )

        // Sphere 3: Large 3D Cyan Orb (bottom-right)
        val largeCyanRadius = 96.dp.toPx()
        val largeCyanCenter = Offset(w * 0.96f, h * 0.86f - floatOffset.dp.toPx())
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFD8F6FF),
                    GlassSecondary,
                    Color(0xFF004E5C)
                ),
                center = largeCyanCenter - Offset(largeCyanRadius * 0.32f, largeCyanRadius * 0.34f),
                radius = largeCyanRadius * 1.45f
            ),
            radius = largeCyanRadius,
            center = largeCyanCenter,
            alpha = 0.84f
        )

        // Sphere 4: Small 3D Blue Orb (bottom-left)
        val smallBlueRadius = 12.dp.toPx()
        val smallBlueCenter = Offset(w * 0.10f, h * 0.81f + (floatOffset * 0.8f).dp.toPx())
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GlassPrimary,
                    GlassPrimaryContainer,
                    Color(0xFF00174B)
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
                color = GlassSecondary.copy(alpha = 0.65f),
                shape = RoundedCornerShape(14.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(28.dp)) {
            val s = size.minDimension / 40f

            // Classic phone handset path scaled from the 40x40 SVG viewBox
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

            // Inner cyan signal arc
            drawArc(
                color = GlassSecondary,
                startAngle = -90f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(18f * s, 11.5f * s),
                size = Size(11f * s, 11f * s),
                style = Stroke(width = 2.2f * s, cap = StrokeCap.Round)
            )
            // Outer cyan signal arc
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

        // Red top-left/top arc
        drawArc(
            color = Color(0xFFEA4335),
            startAngle = -145f,
            sweepAngle = 95f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Yellow left arc
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 145f,
            sweepAngle = 72f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Green bottom arc
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 38f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Blue right arc
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -5f,
            sweepAngle = 52f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Blue horizontal bar
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(size.width * 0.50f, size.height * 0.50f),
            end = Offset(size.width - inset, size.height * 0.50f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Butt
        )
    }
}
