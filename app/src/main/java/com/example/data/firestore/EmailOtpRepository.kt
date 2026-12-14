package com.example.data.firestore

import android.content.Context
import com.example.R
import com.example.data.model.EmailOtpChallenge
import com.example.ui.auth.EmailOtpConfig
import com.example.ui.auth.EmailOtpConfigStatus
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

sealed interface OtpVerifyOutcome {
    data object Verified : OtpVerifyOutcome
    data class InvalidCode(val remainingAttempts: Int) : OtpVerifyOutcome
    data class LockedOrExpired(val reason: String) : OtpVerifyOutcome
}

class EmailOtpRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val secureRandom = SecureRandom()

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Google account must be signed in before requesting an OTP.")
    }

    suspend fun createAndDispatchChallenge(targetEmail: String): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanEmail = targetEmail.trim().take(160)
        if (cleanEmail.length < 3 || !cleanEmail.contains("@")) {
            return Result.failure(IllegalArgumentException("Valid Google email address is required."))
        }

        val challengeId = "otp_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val docRef = db.collection("users").document(uid)
            .collection("otp_challenges").document(challengeId)

        return try {
            when (val configStatus = EmailOtpConfig.fromBuildConfig()) {
                is EmailOtpConfigStatus.Ready -> {
                    val otpCode = (100000 + secureRandom.nextInt(900000)).toString()
                    val salt = randomSaltHex()
                    val otpHash = sha256Hex("$otpCode:$salt")
                    val expiresAt = System.currentTimeMillis() + OTP_EXPIRY_MILLIS

                    val createPayload = mapOf(
                        "userId" to uid,
                        "email" to cleanEmail,
                        "deliveryMode" to "DIRECT_API",
                        "status" to "DISPATCHING",
                        "otpHash" to otpHash,
                        "otpSalt" to salt,
                        "attempts" to 0L,
                        "maxAttempts" to MAX_ATTEMPTS,
                        "expiresAtMillis" to expiresAt,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    docRef.set(createPayload).await()

                    val sendResult = EmailOtpConfig.sendOtpEmail(
                        config = configStatus.config,
                        toEmail = cleanEmail,
                        otpCode = otpCode
                    )
                    sendResult.fold(
                        onSuccess = {
                            docRef.update(
                                mapOf(
                                    "status" to "SENT",
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                            Result.success(challengeId)
                        },
                        onFailure = { sendErr ->
                            val msg = (sendErr.localizedMessage ?: "Failed to deliver OTP email").take(290)
                            runCatching {
                                docRef.update(
                                    mapOf(
                                        "status" to "FAILED",
                                        "errorMessage" to msg,
                                        "updatedAt" to FieldValue.serverTimestamp()
                                    )
                                ).await()
                            }
                            Result.failure(sendErr)
                        }
                    )
                }

                is EmailOtpConfigStatus.MissingOrPlaceholder -> {
                    val expiresAt = System.currentTimeMillis() + OTP_EXPIRY_MILLIS
                    val createPayload = mapOf(
                        "userId" to uid,
                        "email" to cleanEmail,
                        "deliveryMode" to "CLOUD_FUNCTION",
                        "status" to "PENDING",
                        "otpHash" to "",
                        "otpSalt" to "",
                        "attempts" to 0L,
                        "maxAttempts" to MAX_ATTEMPTS,
                        "expiresAtMillis" to expiresAt,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    docRef.set(createPayload).await()
                    Result.success(challengeId)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    fun observeChallenge(challengeId: String): Flow<EmailOtpChallenge?> = flow {
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid)
            .collection("otp_challenges").document(challengeId)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            EmailOtpChallenge::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null) {
                        handleFirestoreError(toLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun verifyOtpCode(challengeId: String, enteredCode: String): Result<OtpVerifyOutcome> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanCode = enteredCode.filter { it.isDigit() }
        if (cleanCode.length != 6) {
            return Result.failure(IllegalArgumentException("Enter the 6-digit OTP sent to your email."))
        }

        val docRef = db.collection("users").document(uid)
            .collection("otp_challenges").document(challengeId)

        return try {
            val snap = docRef.get().await()
            val challenge = snap.toObject(
                EmailOtpChallenge::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return Result.failure(IllegalStateException("OTP session expired. Please resend a new OTP."))

            if (challenge.status == "VERIFIED") {
                return Result.success(OtpVerifyOutcome.Verified)
            }
            if (challenge.status == "LOCKED" || challenge.attempts >= challenge.maxAttempts) {
                return Result.success(
                    OtpVerifyOutcome.LockedOrExpired("Too many incorrect attempts. Tap Resend OTP for a fresh code.")
                )
            }
            if (challenge.status == "FAILED") {
                return Result.success(
                    OtpVerifyOutcome.LockedOrExpired(
                        challenge.errorMessage ?: "OTP delivery failed. Tap Resend OTP."
                    )
                )
            }
            if (challenge.otpHash.length != 64 || challenge.otpSalt.isBlank()) {
                return Result.success(
                    OtpVerifyOutcome.LockedOrExpired("OTP is still being sent. Wait a moment or tap Resend OTP.")
                )
            }
            if (System.currentTimeMillis() > challenge.expiresAtMillis) {
                return Result.success(
                    OtpVerifyOutcome.LockedOrExpired("This OTP has expired. Tap Resend OTP to get a new code.")
                )
            }

            val candidateHash = sha256Hex("$cleanCode:${challenge.otpSalt}")
            val matches = MessageDigest.isEqual(
                candidateHash.toByteArray(Charsets.UTF_8),
                challenge.otpHash.toByteArray(Charsets.UTF_8)
            )
            val nextAttempts = (challenge.attempts + 1L).coerceAtMost(MAX_ATTEMPTS)

            if (matches) {
                docRef.update(
                    mapOf(
                        "attempts" to nextAttempts,
                        "status" to "VERIFIED",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(OtpVerifyOutcome.Verified)
            } else {
                val locked = nextAttempts >= challenge.maxAttempts
                docRef.update(
                    mapOf(
                        "attempts" to nextAttempts,
                        "status" to if (locked) "LOCKED" else challenge.status,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                if (locked) {
                    Result.success(
                        OtpVerifyOutcome.LockedOrExpired("Too many wrong OTPs. Tap Resend OTP for a new code.")
                    )
                } else {
                    Result.success(
                        OtpVerifyOutcome.InvalidCode((challenge.maxAttempts - nextAttempts).toInt())
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    private fun randomSaltHex(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val MAX_ATTEMPTS = 5L
        const val OTP_EXPIRY_MILLIS = 10 * 60 * 1000L
    }
}
