package com.example.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

object OtpChallengeLogic {
    const val OTP_VALIDITY_MILLIS = 5 * 60 * 1000L
    const val RESEND_COOLDOWN_MILLIS = 60 * 1000L
    const val MAX_ATTEMPTS = 5

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    data class ChallengeRecord(
        val email: String,
        val otpHash: String,
        val otpSalt: String,
        val expiresAtMillis: Long,
        val resendAvailableAtMillis: Long,
        val attemptsUsed: Int = 0,
        val isVerified: Boolean = false
    )

    sealed interface VerifyResult {
        data object Verified : VerifyResult
        data class InvalidCode(val remainingAttempts: Int) : VerifyResult
        data class ExpiredOrLocked(val reason: String) : VerifyResult
    }

    fun isValidEmail(rawEmail: String): Boolean {
        val trimmed = rawEmail.trim()
        return trimmed.length in 5..160 && EMAIL_REGEX.matches(trimmed)
    }

    fun generateSixDigitOtp(random: SecureRandom = SecureRandom()): String {
        return (100000 + random.nextInt(900000)).toString()
    }

    fun createChallenge(
        email: String,
        otpCode: String,
        nowMillis: Long = System.currentTimeMillis(),
        random: SecureRandom = SecureRandom()
    ): ChallengeRecord {
        val cleanEmail = email.trim()
        val saltBytes = ByteArray(16).also { random.nextBytes(it) }
        val salt = saltBytes.joinToString("") { "%02x".format(it) }
        val otpHash = sha256Hex("$otpCode:$salt")
        return ChallengeRecord(
            email = cleanEmail,
            otpHash = otpHash,
            otpSalt = salt,
            expiresAtMillis = nowMillis + OTP_VALIDITY_MILLIS,
            resendAvailableAtMillis = nowMillis + RESEND_COOLDOWN_MILLIS,
            attemptsUsed = 0,
            isVerified = false
        )
    }

    fun verifyChallenge(
        record: ChallengeRecord,
        enteredCode: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<ChallengeRecord, VerifyResult> {
        if (record.isVerified) {
            return record to VerifyResult.Verified
        }
        val cleanCode = enteredCode.filter { it.isDigit() }
        if (cleanCode.length != 6) {
            return record to VerifyResult.InvalidCode((MAX_ATTEMPTS - record.attemptsUsed).coerceAtLeast(1))
        }
        if (record.attemptsUsed >= MAX_ATTEMPTS) {
            return record to VerifyResult.ExpiredOrLocked(
                "Too many incorrect attempts. Tap Resend OTP for a new code."
            )
        }
        if (nowMillis > record.expiresAtMillis) {
            return record to VerifyResult.ExpiredOrLocked(
                "This OTP expired after 5 minutes. Tap Resend OTP to get a new code."
            )
        }

        val candidateHash = sha256Hex("$cleanCode:${record.otpSalt}")
        val matches = MessageDigest.isEqual(
            candidateHash.toByteArray(Charsets.UTF_8),
            record.otpHash.toByteArray(Charsets.UTF_8)
        )
        val nextAttempts = (record.attemptsUsed + 1).coerceAtMost(MAX_ATTEMPTS)
        return if (matches) {
            record.copy(attemptsUsed = nextAttempts, isVerified = true) to VerifyResult.Verified
        } else {
            val updated = record.copy(attemptsUsed = nextAttempts)
            if (nextAttempts >= MAX_ATTEMPTS) {
                updated to VerifyResult.ExpiredOrLocked(
                    "Too many incorrect attempts. Tap Resend OTP for a new code."
                )
            } else {
                updated to VerifyResult.InvalidCode(MAX_ATTEMPTS - nextAttempts)
            }
        }
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

data class EmailOtpUiState(
    val activeEmail: String? = null,
    val isSending: Boolean = false,
    val isVerified: Boolean = false,
    val verifiedEmail: String? = null,
    val feedbackMessage: String? = null,
    val isError: Boolean = false,
    val expiresAtMillis: Long = 0L,
    val resendAvailableAtMillis: Long = 0L,
    val attemptsRemaining: Int = OtpChallengeLogic.MAX_ATTEMPTS,
    val isLockedOrExpired: Boolean = false
)

class EmailOtpViewModel(
    private val sendEmail: suspend (SendGridRuntimeConfig, String, String) -> Result<Unit> =
        { config, toEmail, otpCode -> EmailOtpConfig.sendOtpEmail(config, toEmail, otpCode) }
) : ViewModel() {

    private val secureRandom = SecureRandom()
    private var activeChallenge: OtpChallengeLogic.ChallengeRecord? = null

    private val _uiState = MutableStateFlow(EmailOtpUiState())
    val uiState: StateFlow<EmailOtpUiState> = _uiState.asStateFlow()

    fun sendOtp(rawEmail: String, nowMillis: Long = System.currentTimeMillis()) {
        val cleanEmail = rawEmail.trim()
        if (!OtpChallengeLogic.isValidEmail(cleanEmail)) {
            _uiState.update {
                it.copy(
                    isSending = false,
                    isError = true,
                    feedbackMessage = "Enter a valid email address to receive your 6-digit OTP."
                )
            }
            return
        }

        val existing = activeChallenge
        if (existing != null && existing.email.equals(cleanEmail, ignoreCase = true) &&
            nowMillis < existing.resendAvailableAtMillis && _uiState.value.activeEmail != null
        ) {
            val waitSec = (((existing.resendAvailableAtMillis - nowMillis) + 999L) / 1000L).toInt()
            _uiState.update {
                it.copy(
                    isError = true,
                    feedbackMessage = "Please wait ${waitSec}s before requesting another OTP."
                )
            }
            return
        }

        when (val configStatus = EmailOtpConfig.fromBuildConfig()) {
            is SendGridConfigStatus.MissingOrPlaceholder -> {
                _uiState.update {
                    it.copy(
                        isSending = false,
                        isError = true,
                        feedbackMessage = configStatus.reason
                    )
                }
            }

            is SendGridConfigStatus.Ready -> {
                val otpCode = OtpChallengeLogic.generateSixDigitOtp(secureRandom)
                val record = OtpChallengeLogic.createChallenge(
                    email = cleanEmail,
                    otpCode = otpCode,
                    nowMillis = nowMillis,
                    random = secureRandom
                )
                _uiState.update {
                    it.copy(
                        isSending = true,
                        isError = false,
                        feedbackMessage = if (it.activeEmail != null) {
                            "Sending new 6-digit OTP to $cleanEmail…"
                        } else {
                            null
                        }
                    )
                }
                viewModelScope.launch {
                    val result = sendEmail(configStatus.config, cleanEmail, otpCode)
                    result.fold(
                        onSuccess = {
                            activeChallenge = record
                            _uiState.value = EmailOtpUiState(
                                activeEmail = cleanEmail,
                                isSending = false,
                                isVerified = false,
                                verifiedEmail = null,
                                feedbackMessage = "6-digit OTP sent! Valid for 5 minutes — check your inbox or Spam folder.",
                                isError = false,
                                expiresAtMillis = record.expiresAtMillis,
                                resendAvailableAtMillis = record.resendAvailableAtMillis,
                                attemptsRemaining = OtpChallengeLogic.MAX_ATTEMPTS,
                                isLockedOrExpired = false
                            )
                        },
                        onFailure = { err ->
                            _uiState.update {
                                it.copy(
                                    isSending = false,
                                    isError = true,
                                    feedbackMessage = err.localizedMessage
                                        ?: "Failed to send OTP email via SendGrid. Please try again."
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    fun verifyCode(enteredCode: String, nowMillis: Long = System.currentTimeMillis()) {
        val current = activeChallenge
        if (current == null) {
            _uiState.update {
                it.copy(
                    isError = true,
                    isLockedOrExpired = true,
                    feedbackMessage = "No active OTP challenge. Tap Resend OTP for a new code."
                )
            }
            return
        }

        val cleanDigits = enteredCode.filter { it.isDigit() }
        if (cleanDigits.length != 6) {
            _uiState.update {
                it.copy(
                    isError = true,
                    feedbackMessage = "Enter the complete 6-digit OTP sent to ${current.email}."
                )
            }
            return
        }

        val (updatedRecord, outcome) = OtpChallengeLogic.verifyChallenge(
            record = current,
            enteredCode = cleanDigits,
            nowMillis = nowMillis
        )
        activeChallenge = updatedRecord

        when (outcome) {
            OtpChallengeLogic.VerifyResult.Verified -> {
                _uiState.update {
                    it.copy(
                        isVerified = true,
                        verifiedEmail = updatedRecord.email,
                        isError = false,
                        isLockedOrExpired = false,
                        feedbackMessage = "Email verified! Completing QuadCall sign-in…"
                    )
                }
            }

            is OtpChallengeLogic.VerifyResult.InvalidCode -> {
                _uiState.update {
                    it.copy(
                        isError = true,
                        attemptsRemaining = outcome.remainingAttempts,
                        feedbackMessage = "Incorrect OTP. ${outcome.remainingAttempts} attempts remaining."
                    )
                }
            }

            is OtpChallengeLogic.VerifyResult.ExpiredOrLocked -> {
                _uiState.update {
                    it.copy(
                        isError = true,
                        isLockedOrExpired = true,
                        attemptsRemaining = 0,
                        feedbackMessage = outcome.reason
                    )
                }
            }
        }
    }

    fun clearFeedback() {
        _uiState.update {
            if (it.isError) it.copy(isError = false, feedbackMessage = null) else it
        }
    }

    fun backToLogin() {
        activeChallenge = null
        _uiState.value = EmailOtpUiState()
    }

    fun resetAll() {
        activeChallenge = null
        _uiState.value = EmailOtpUiState()
    }
}
