package com.example.data.firestore

import android.content.Context
import com.example.R
import com.example.data.model.AppPreferences
import com.example.data.model.CallInvite
import com.example.data.model.CallMode
import com.example.data.model.CallRoom
import com.example.data.model.ChatMessage
import com.example.data.model.ContactEntry
import com.example.data.model.DialCodeMapping
import com.example.data.model.InviteStatus
import com.example.data.model.MessageAlert
import com.example.data.model.NetworkQuality
import com.example.data.model.PhoneHashMapping
import com.example.data.model.RoomParticipant
import com.example.data.model.RoomStatus
import com.example.data.model.SignalType
import com.example.data.model.UserProfile
import com.example.data.model.UserSettings
import com.example.data.model.WebRtcSignal
import com.example.util.PhoneNumberHelper
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import java.security.MessageDigest
import kotlin.math.absoluteValue
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class QuadCallRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun <T> Flow<T>.guardFirestoreErrors(
        operationType: OperationType,
        path: String,
        expectedUid: String
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }

    // --- USER PROFILE & DIAL CODE ---

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val docRef = db.collection("users").document(uid)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .guardFirestoreErrors(OperationType.GET, docRef.path, uid)
        )
    }

    suspend fun ensureUserProfile(preferredEmail: String? = null): Result<UserProfile> {
        val currentUser = auth.currentUser
            ?: return Result.failure(IllegalStateException("Not signed in"))
        val uid = currentUser.uid
        val userPath = "users/$uid"
        val cleanPreferredEmail = preferredEmail?.trim()?.takeIf { it.contains("@") }?.take(160)
        val authEmail = cleanPreferredEmail
            ?: currentUser.email?.takeIf { it.isNotBlank() }?.take(160)
        val authDisplayName = (currentUser.displayName?.takeIf { it.isNotBlank() }
            ?: authEmail?.substringBefore("@")
            ?: "QuadCall User").take(60)
        val authPhotoUrl = currentUser.photoUrl?.toString()?.takeIf { it.isNotBlank() }?.take(500)
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                if (existing != null) {
                    val resolvedEmail = cleanPreferredEmail ?: existing.email?.takeIf { it.isNotBlank() } ?: authEmail
                    val syncUpdates = mutableMapOf<String, Any>()
                    if (existing.uid != uid) syncUpdates["uid"] = uid
                    if (existing.name.isBlank()) syncUpdates["name"] = existing.displayName.ifBlank { authDisplayName }.take(60)
                    if (resolvedEmail != null && existing.email != resolvedEmail) syncUpdates["email"] = resolvedEmail
                    if (authPhotoUrl != null && existing.photoUrl != authPhotoUrl) syncUpdates["photoUrl"] = authPhotoUrl
                    if (syncUpdates.isNotEmpty()) {
                        syncUpdates["updatedAt"] = FieldValue.serverTimestamp()
                        docRef.update(syncUpdates).await()
                    }
                    ensureDialCodeRegistered(uid, existing.displayName, existing.dialCode)
                    existing.phoneHash?.takeIf { it.length == 64 }?.let { hash ->
                        ensurePhoneHashRegistered(uid, existing.displayName, existing.dialCode, hash)
                    }
                    return Result.success(
                        existing.copy(
                            uid = uid,
                            name = existing.name.ifBlank { existing.displayName.ifBlank { authDisplayName } },
                            email = resolvedEmail,
                            photoUrl = authPhotoUrl ?: existing.photoUrl
                        )
                    )
                }
            }
            val dialCode = generateDeterministicSixDigitCode(uid)
            val authPhone = currentUser.phoneNumber?.let { PhoneNumberHelper.normalizeToE164(it) }
                ?.takeIf { it.length in 7..20 }
            val authPhoneHash = authPhone?.let { PhoneNumberHelper.hashPhoneE164(it) }
            val payload = mapOf(
                "userId" to uid,
                "uid" to uid,
                "displayName" to authDisplayName,
                "name" to authDisplayName,
                "email" to authEmail,
                "dialCode" to dialCode,
                "photoUrl" to authPhotoUrl,
                "phoneNumber" to authPhone,
                "phoneHash" to authPhoneHash,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            ensureDialCodeRegistered(uid, authDisplayName, dialCode)
            if (authPhoneHash != null) {
                ensurePhoneHashRegistered(uid, authDisplayName, dialCode, authPhoneHash)
            }
            Result.success(
                UserProfile(
                    id = uid,
                    userId = uid,
                    uid = uid,
                    displayName = authDisplayName,
                    name = authDisplayName,
                    email = authEmail,
                    dialCode = dialCode,
                    photoUrl = authPhotoUrl,
                    phoneNumber = authPhone,
                    phoneHash = authPhoneHash
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, userPath)
            Result.failure(e)
        }
    }

    suspend fun linkPhoneNumber(
        rawPhone: String,
        countryIso: String,
        fcmToken: String? = null,
        preferredEmail: String? = null
    ): Result<UserProfile> {
        val currentUser = auth.currentUser
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val normalized = PhoneNumberHelper.normalizeToE164(rawPhone, countryIso)
            ?: return Result.failure(IllegalArgumentException("Enter a valid mobile number (e.g. +91 98765 43210)"))
        if (normalized.length !in 7..20) {
            return Result.failure(IllegalArgumentException("Phone number must be 7 to 20 characters"))
        }
        val newHash = PhoneNumberHelper.hashPhoneE164(normalized)
        val userPath = "users/$uid"
        return try {
            val userRef = db.collection("users").document(uid)
            val snap = userRef.get().await()
            val existing = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: ensureUserProfile(preferredEmail).getOrThrow()

            val oldHash = existing.phoneHash
            if (!oldHash.isNullOrBlank() && oldHash != newHash && oldHash.length == 64) {
                runCatching {
                    db.collection("phone_hashes").document(oldHash).delete().await()
                }
            }

            val cleanPreferredEmail = preferredEmail?.trim()?.takeIf { it.contains("@") }?.take(160)
            val resolvedEmail = (cleanPreferredEmail
                ?: existing.email?.takeIf { it.isNotBlank() }
                ?: currentUser?.email?.takeIf { it.isNotBlank() })?.take(160)
            val resolvedName = (existing.displayName.takeIf { it.isNotBlank() }
                ?: existing.name.takeIf { it.isNotBlank() }
                ?: currentUser?.displayName?.takeIf { it.isNotBlank() }
                ?: resolvedEmail?.substringBefore("@")
                ?: "QuadCall User").take(60)
            val resolvedPhoto = (currentUser?.photoUrl?.toString()?.takeIf { it.isNotBlank() }
                ?: existing.photoUrl?.takeIf { it.isNotBlank() })?.take(500)
            val cleanFcmToken = fcmToken?.trim()?.takeIf { it.length >= 10 }?.take(512)
                ?: existing.fcmToken?.trim()?.takeIf { it.length >= 10 }?.take(512)

            val updates = mutableMapOf<String, Any>(
                "uid" to uid,
                "displayName" to resolvedName,
                "name" to resolvedName,
                "phoneNumber" to normalized,
                "phoneHash" to newHash,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (resolvedEmail != null) updates["email"] = resolvedEmail
            if (resolvedPhoto != null) updates["photoUrl"] = resolvedPhoto
            if (cleanFcmToken != null) updates["fcmToken"] = cleanFcmToken

            userRef.update(updates).await()

            ensurePhoneHashRegistered(
                uid = uid,
                displayName = resolvedName,
                dialCode = existing.dialCode,
                phoneHash = newHash,
                updateIfExists = true
            )

            Result.success(
                existing.copy(
                    uid = uid,
                    displayName = resolvedName,
                    name = resolvedName,
                    email = resolvedEmail,
                    photoUrl = resolvedPhoto,
                    phoneNumber = normalized,
                    phoneHash = newHash,
                    fcmToken = cleanFcmToken
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, userPath)
            Result.failure(e)
        }
    }

    suspend fun updateFcmToken(token: String): Result<Unit> {
        val cleanToken = token.trim()
        if (cleanToken.length < 10) {
            return Result.failure(IllegalArgumentException("Invalid FCM token"))
        }
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("User not signed in"))
        val userPath = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                ensureUserProfile()
            }
            docRef.update(
                mapOf(
                    "fcmToken" to cleanToken.take(512),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, userPath)
            Result.failure(e)
        }
    }

    // --- PER-ACCOUNT SETTINGS SYNC ---

    fun observeUserSettings(userId: String): Flow<UserSettings?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val docRef = db.collection("users").document(uid)
            .collection("settings").document("preferences")
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .guardFirestoreErrors(OperationType.GET, docRef.path, uid)
        )
    }

    suspend fun saveUserSettings(prefs: AppPreferences): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val docRef = db.collection("users").document(uid)
            .collection("settings").document("preferences")
        val path = docRef.path
        return try {
            val snap = docRef.get().await()
            val wallpaper = prefs.chatWallpaperUri?.trim()?.takeIf { it.isNotBlank() }?.take(500)
            val music = prefs.chatMusicUri?.trim()?.takeIf { it.isNotBlank() }?.take(500)

            if (!snap.exists()) {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "themeMode" to prefs.themeMode.name,
                    "aiNoiseCancellation" to prefs.aiNoiseCancellation,
                    "autoGainControl" to prefs.autoGainControl,
                    "opusCodecEnabled" to prefs.opusCodecEnabled,
                    "spatialAudio" to prefs.spatialAudio,
                    "lowDataMode" to prefs.lowDataMode,
                    "highVolumeRingtoneOverride" to prefs.highVolumeRingtoneOverride,
                    "vibrateOnIncoming" to prefs.vibrateOnIncoming,
                    "messageNotificationsEnabled" to prefs.messageNotificationsEnabled,
                    "callJoinLeaveSoundsEnabled" to prefs.callJoinLeaveSoundsEnabled,
                    "settingsLocked" to prefs.settingsLocked,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (wallpaper != null) payload["chatWallpaperUri"] = wallpaper
                if (music != null) payload["chatMusicUri"] = music
                docRef.set(payload).await()
            } else {
                val updates = mapOf<String, Any?>(
                    "themeMode" to prefs.themeMode.name,
                    "aiNoiseCancellation" to prefs.aiNoiseCancellation,
                    "autoGainControl" to prefs.autoGainControl,
                    "opusCodecEnabled" to prefs.opusCodecEnabled,
                    "spatialAudio" to prefs.spatialAudio,
                    "lowDataMode" to prefs.lowDataMode,
                    "highVolumeRingtoneOverride" to prefs.highVolumeRingtoneOverride,
                    "vibrateOnIncoming" to prefs.vibrateOnIncoming,
                    "messageNotificationsEnabled" to prefs.messageNotificationsEnabled,
                    "callJoinLeaveSoundsEnabled" to prefs.callJoinLeaveSoundsEnabled,
                    "settingsLocked" to prefs.settingsLocked,
                    "chatWallpaperUri" to (wallpaper ?: FieldValue.delete()),
                    "chatMusicUri" to (music ?: FieldValue.delete()),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val op = OperationType.WRITE
            handleFirestoreError(e, op, path)
            Result.failure(e)
        }
    }

    private suspend fun ensureDialCodeRegistered(
        uid: String,
        displayName: String,
        dialCode: String
    ) {
        val ref = db.collection("dial_codes").document(dialCode)
        val snap = ref.get().await()
        if (!snap.exists()) {
            ref.set(
                mapOf(
                    "ownerUid" to uid,
                    "displayName" to displayName.take(60),
                    "dialCode" to dialCode,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    private suspend fun ensurePhoneHashRegistered(
        uid: String,
        displayName: String,
        dialCode: String,
        phoneHash: String,
        updateIfExists: Boolean = false
    ) {
        if (!phoneHash.matches(Regex("^[a-f0-9]{64}$"))) return
        val ref = db.collection("phone_hashes").document(phoneHash)
        val snap = ref.get().await()
        if (!snap.exists()) {
            ref.set(
                mapOf(
                    "ownerUid" to uid,
                    "displayName" to displayName.take(60),
                    "dialCode" to dialCode,
                    "phoneHash" to phoneHash,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else if (updateIfExists && snap.getString("ownerUid") == uid) {
            ref.update(
                mapOf(
                    "displayName" to displayName.take(60),
                    "dialCode" to dialCode,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    suspend fun matchPhoneHashes(hashes: List<String>): Result<Map<String, PhoneHashMapping>> {
        val path = "phone_hashes"
        return try {
            requireUserId()
            val validHashes = hashes
                .asSequence()
                .map { it.trim().lowercase() }
                .filter { it.matches(Regex("^[a-f0-9]{64}$")) }
                .distinct()
                .take(400)
                .toList()
            if (validHashes.isEmpty()) return Result.success(emptyMap())

            val matched = LinkedHashMap<String, PhoneHashMapping>()
            coroutineScope {
                validHashes.chunked(25).forEach { chunk ->
                    val snaps = chunk.map { hash ->
                        async {
                            runCatching {
                                db.collection("phone_hashes").document(hash).get().await()
                            }.getOrNull()
                        }
                    }.awaitAll()
                    snaps.forEach { snap ->
                        if (snap != null && snap.exists()) {
                            val mapping = snap.toObject(
                                PhoneHashMapping::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                            if (mapping != null && mapping.phoneHash.isNotBlank()) {
                                matched[mapping.phoneHash] = mapping
                            }
                        }
                    }
                }
            }
            Result.success(matched)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun lookupByDialCode(code: String): Result<DialCodeMapping?> {
        val sanitized = code.filter { it.isDigit() }
        if (sanitized.length != 6) {
            return Result.failure(IllegalArgumentException("Dial code must be 6 digits"))
        }
        val path = "dial_codes/$sanitized"
        return try {
            requireUserId()
            val snap = db.collection("dial_codes").document(sanitized).get().await()
            val mapping = if (snap.exists()) {
                snap.toObject(DialCodeMapping::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else null
            Result.success(mapping)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun lookupByPhoneNumber(rawPhone: String, countryIso: String): Result<PhoneHashMapping?> {
        val normalized = PhoneNumberHelper.normalizeToE164(rawPhone, countryIso)
            ?: return Result.failure(IllegalArgumentException("Enter a valid phone number or 6-digit QuadCall code"))
        val hash = PhoneNumberHelper.hashPhoneE164(normalized)
        val path = "phone_hashes/$hash"
        return try {
            requireUserId()
            val snap = db.collection("phone_hashes").document(hash).get().await()
            val mapping = if (snap.exists()) {
                snap.toObject(PhoneHashMapping::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else null
            Result.success(mapping)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    // --- CONTACTS & SPEED DIAL ---

    fun observeContacts(userId: String): Flow<List<ContactEntry>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/contacts"
        emitAll(
            db.collection("users").document(uid).collection("contacts")
                .snapshots()
                .map { qs ->
                    qs.toObjects(ContactEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareBy({ if (it.speedDialSlot == 0L) 99L else it.speedDialSlot }, { it.displayName }))
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun addContactByDialCode(
        dialCode: String,
        speedDialSlot: Int = 0
    ): Result<ContactEntry> {
        val sanitized = dialCode.filter { it.isDigit() }
        if (sanitized.length != 6) {
            return Result.failure(IllegalArgumentException("Enter a valid 6-digit QuadCall code"))
        }
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/contacts"
        return try {
            val mapping = lookupByDialCode(sanitized).getOrThrow()
                ?: return Result.failure(IllegalStateException("No QuadCall user found for code $sanitized"))
            if (mapping.ownerUid == uid) {
                return Result.failure(IllegalArgumentException("That is your own QuadCall dial code"))
            }
            val safeSlot = speedDialSlot.coerceIn(0, 9).toLong()
            val docRef = db.collection("users").document(uid)
                .collection("contacts").document(mapping.ownerUid)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "displayName" to mapping.displayName.take(60),
                        "dialCode" to mapping.dialCode,
                        "speedDialSlot" to safeSlot,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "ownerId" to uid,
                        "contactUid" to mapping.ownerUid,
                        "displayName" to mapping.displayName.take(60),
                        "dialCode" to mapping.dialCode,
                        "speedDialSlot" to safeSlot,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(
                ContactEntry(
                    id = mapping.ownerUid,
                    ownerId = uid,
                    contactUid = mapping.ownerUid,
                    displayName = mapping.displayName,
                    dialCode = mapping.dialCode,
                    speedDialSlot = safeSlot
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeContact(contactId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid/contacts/$contactId"
        return try {
            require(contactId.isNotBlank())
            db.collection("users").document(uid).collection("contacts").document(contactId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- 4-PERSON CALL ROOMS ---

    fun observeMyActiveRooms(userId: String): Flow<List<CallRoom>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "call_rooms"
        emitAll(
            db.collection("call_rooms")
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { qs ->
                    qs.toObjects(CallRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.parsedStatus == RoomStatus.ACTIVE }
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeRoom(roomCode: String): Flow<CallRoom?> = flow {
        val uid = requireUserId()
        val docRef = db.collection("call_rooms").document(roomCode)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(CallRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .guardFirestoreErrors(OperationType.GET, docRef.path, uid)
        )
    }

    fun observeParticipant(roomCode: String, participantUid: String): Flow<RoomParticipant?> = flow {
        val uid = requireUserId()
        val docRef = db.collection("call_rooms").document(roomCode)
            .collection("participants").document(participantUid)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(RoomParticipant::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .guardFirestoreErrors(OperationType.GET, docRef.path, uid)
        )
    }

    suspend fun createCallRoom(
        roomName: String,
        callMode: CallMode,
        lowDataMode: Boolean,
        noiseCancellationEnabled: Boolean,
        spatialAudioEnabled: Boolean,
        displayName: String,
        preferredRoomCode: String? = null
    ): Result<CallRoom> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanName = roomName.trim().ifBlank { "QuadCall Room" }.take(50)
        var roomCode = preferredRoomCode?.filter { it.isDigit() }?.takeIf { it.length == 6 }
            ?: Random.nextInt(100000, 999999).toString()
        val path = "call_rooms/$roomCode"
        return try {
            var roomRef = db.collection("call_rooms").document(roomCode)
            val existingSnap = roomRef.get().await()
            if (existingSnap.exists()) {
                val existingRoom = existingSnap.toObject(
                    CallRoom::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                if (existingRoom != null &&
                    existingRoom.parsedStatus == RoomStatus.ACTIVE &&
                    existingRoom.hostUid == uid
                ) {
                    return Result.success(existingRoom)
                }
                roomCode = Random.nextInt(100000, 999999).toString()
                roomRef = db.collection("call_rooms").document(roomCode)
            }
            val fingerprint = generateE2eeFingerprint(roomCode, uid)
            val payload = mapOf(
                "hostUid" to uid,
                "roomName" to cleanName,
                "roomCode" to roomCode,
                "callMode" to callMode.name,
                "status" to RoomStatus.ACTIVE.name,
                "participantUids" to listOf(uid),
                "maxParticipants" to 4L,
                "lowDataMode" to lowDataMode,
                "noiseCancellationEnabled" to noiseCancellationEnabled,
                "spatialAudioEnabled" to spatialAudioEnabled,
                "e2eeFingerprint" to fingerprint,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            roomRef.set(payload).await()
            upsertParticipantDoc(
                roomCode = roomCode,
                uid = uid,
                displayName = displayName,
                audioMuted = false,
                videoEnabled = callMode == CallMode.VIDEO,
                spatialSlot = 0,
                noiseCancellationActive = noiseCancellationEnabled,
                networkQuality = if (lowDataMode) NetworkQuality.LOW_DATA else NetworkQuality.EXCELLENT,
                isCreate = true
            )
            Result.success(
                CallRoom(
                    id = roomCode,
                    hostUid = uid,
                    roomName = cleanName,
                    roomCode = roomCode,
                    callMode = callMode.name,
                    status = RoomStatus.ACTIVE.name,
                    participantUids = listOf(uid),
                    maxParticipants = 4L,
                    lowDataMode = lowDataMode,
                    noiseCancellationEnabled = noiseCancellationEnabled,
                    spatialAudioEnabled = spatialAudioEnabled,
                    e2eeFingerprint = fingerprint
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinCallRoom(
        roomCode: String,
        displayName: String,
        lowDataMode: Boolean,
        noiseCancellationEnabled: Boolean
    ): Result<CallRoom> {
        val cleanCode = roomCode.filter { it.isDigit() }
        if (cleanCode.length != 6) {
            return Result.failure(IllegalArgumentException("Room code must be 6 digits"))
        }
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "call_rooms/$cleanCode"
        return try {
            val roomRef = db.collection("call_rooms").document(cleanCode)
            val snap = roomRef.get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalStateException("Room $cleanCode was not found"))
            }
            val room = snap.toObject(CallRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Invalid room data"))
            if (room.parsedStatus != RoomStatus.ACTIVE) {
                return Result.failure(IllegalStateException("This call room has already ended"))
            }
            val updatedList = if (uid in room.participantUids) {
                room.participantUids
            } else {
                if (room.participantUids.size >= 4) {
                    return Result.failure(IllegalStateException("Room is full (4/4 participants maximum)"))
                }
                room.participantUids + uid
            }
            if (updatedList != room.participantUids) {
                roomRef.update(
                    mapOf(
                        "participantUids" to updatedList,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val slot = updatedList.indexOf(uid).coerceIn(0, 3)
            val partRef = roomRef.collection("participants").document(uid)
            val partSnap = partRef.get().await()
            upsertParticipantDoc(
                roomCode = cleanCode,
                uid = uid,
                displayName = displayName,
                audioMuted = false,
                videoEnabled = room.parsedCallMode == CallMode.VIDEO,
                spatialSlot = slot,
                noiseCancellationActive = noiseCancellationEnabled,
                networkQuality = if (lowDataMode) NetworkQuality.LOW_DATA else NetworkQuality.GOOD,
                isCreate = !partSnap.exists()
            )
            Result.success(room.copy(participantUids = updatedList))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertParticipantState(
        roomCode: String,
        displayName: String,
        audioMuted: Boolean,
        videoEnabled: Boolean,
        spatialSlot: Int,
        noiseCancellationActive: Boolean,
        networkQuality: NetworkQuality
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "call_rooms/$roomCode/participants/$uid"
        return try {
            val partRef = db.collection("call_rooms").document(roomCode)
                .collection("participants").document(uid)
            val exists = partRef.get().await().exists()
            upsertParticipantDoc(
                roomCode = roomCode,
                uid = uid,
                displayName = displayName,
                audioMuted = audioMuted,
                videoEnabled = videoEnabled,
                spatialSlot = spatialSlot,
                noiseCancellationActive = noiseCancellationActive,
                networkQuality = networkQuality,
                isCreate = !exists
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private suspend fun upsertParticipantDoc(
        roomCode: String,
        uid: String,
        displayName: String,
        audioMuted: Boolean,
        videoEnabled: Boolean,
        spatialSlot: Int,
        noiseCancellationActive: Boolean,
        networkQuality: NetworkQuality,
        isCreate: Boolean
    ) {
        val partRef = db.collection("call_rooms").document(roomCode)
            .collection("participants").document(uid)
        val safeName = displayName.trim().ifBlank { "Caller" }.take(60)
        val safeSlot = spatialSlot.coerceIn(0, 3).toLong()
        if (isCreate) {
            partRef.set(
                mapOf(
                    "uid" to uid,
                    "displayName" to safeName,
                    "audioMuted" to audioMuted,
                    "videoEnabled" to videoEnabled,
                    "spatialSlot" to safeSlot,
                    "noiseCancellationActive" to noiseCancellationActive,
                    "networkQuality" to networkQuality.name,
                    "joinedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            partRef.update(
                mapOf(
                    "displayName" to safeName,
                    "audioMuted" to audioMuted,
                    "videoEnabled" to videoEnabled,
                    "spatialSlot" to safeSlot,
                    "noiseCancellationActive" to noiseCancellationActive,
                    "networkQuality" to networkQuality.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    suspend fun updateRoomMediaFlags(
        roomCode: String,
        callMode: CallMode,
        lowDataMode: Boolean,
        noiseCancellationEnabled: Boolean,
        spatialAudioEnabled: Boolean
    ): Result<Unit> {
        val path = "call_rooms/$roomCode"
        return try {
            requireUserId()
            db.collection("call_rooms").document(roomCode).update(
                mapOf(
                    "callMode" to callMode.name,
                    "lowDataMode" to lowDataMode,
                    "noiseCancellationEnabled" to noiseCancellationEnabled,
                    "spatialAudioEnabled" to spatialAudioEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun leaveCallRoom(roomCode: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "call_rooms/$roomCode"
        return try {
            val roomRef = db.collection("call_rooms").document(roomCode)
            val snap = roomRef.get().await()
            if (snap.exists()) {
                val room = snap.toObject(CallRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (room != null && room.parsedStatus == RoomStatus.ACTIVE) {
                    val remaining = room.participantUids.filter { it != uid }
                    if (room.hostUid == uid && remaining.isEmpty()) {
                        roomRef.update(
                            mapOf(
                                "status" to RoomStatus.ENDED.name,
                                "participantUids" to emptyList<String>(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    } else if (uid in room.participantUids) {
                        roomRef.update(
                            mapOf(
                                "participantUids" to remaining,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            }
            try {
                roomRef.collection("participants").document(uid).delete().await()
            } catch (_: Exception) {
                // Ignore if already removed
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- WEBRTC SIGNALING ---

    fun observeIncomingSignals(roomCode: String, userId: String): Flow<List<WebRtcSignal>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "call_rooms/$roomCode/signals"
        emitAll(
            db.collection("call_rooms").document(roomCode).collection("signals")
                .whereEqualTo("toUid", uid)
                .snapshots()
                .map { qs ->
                    qs.toObjects(WebRtcSignal::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareBy<WebRtcSignal>(
                                { it.createdAt?.seconds ?: Long.MAX_VALUE },
                                { it.createdAt?.nanoseconds ?: Int.MAX_VALUE },
                                {
                                    when (it.parsedType) {
                                        SignalType.OFFER -> 0
                                        SignalType.ANSWER -> 1
                                        SignalType.ICE -> 2
                                    }
                                }
                            )
                        )
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun sendWebRtcSignal(
        roomCode: String,
        toUid: String,
        signalType: SignalType,
        payload: String,
        sdpMid: String? = null,
        sdpMLineIndex: Int? = null
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "call_rooms/$roomCode/signals"
        return try {
            require(toUid != uid) { "Cannot signal self" }
            val sigRef = db.collection("call_rooms").document(roomCode)
                .collection("signals").document()
            val data = mapOf(
                "fromUid" to uid,
                "toUid" to toUid,
                "signalType" to signalType.name,
                "payload" to payload.take(32768),
                "sdpMid" to sdpMid?.take(64),
                "sdpMLineIndex" to sdpMLineIndex?.coerceIn(0, 32)?.toLong(),
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            sigRef.set(data).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSignal(roomCode: String, signalId: String): Result<Unit> {
        val path = "call_rooms/$roomCode/signals/$signalId"
        return try {
            requireUserId()
            db.collection("call_rooms").document(roomCode)
                .collection("signals").document(signalId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- INCOMING CALL INVITES & HIGH-VOLUME ALERTS ---

    fun observeIncomingInvites(userId: String): Flow<List<CallInvite>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "call_invites"
        emitAll(
            db.collection("call_invites")
                .whereEqualTo("calleeUid", uid)
                .snapshots()
                .map { qs ->
                    qs.toObjects(CallInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.parsedStatus == InviteStatus.RINGING }
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    fun observeCallHistory(userId: String): Flow<List<CallInvite>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "call_invites"
        val incomingFlow = db.collection("call_invites")
            .whereEqualTo("calleeUid", uid)
            .snapshots()
            .map { qs ->
                qs.toObjects(CallInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        val outgoingFlow = db.collection("call_invites")
            .whereEqualTo("callerUid", uid)
            .snapshots()
            .map { qs ->
                qs.toObjects(CallInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

        emitAll(
            combine(incomingFlow, outgoingFlow) { incoming, outgoing ->
                (incoming + outgoing)
                    .distinctBy { it.id }
                    .sortedByDescending { invite ->
                        val ts = invite.createdAt ?: invite.updatedAt
                        (ts?.seconds ?: 0L) * 1_000_000_000L + (ts?.nanoseconds ?: 0)
                    }
            }.guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun sendCallInvite(
        calleeUid: String,
        callerName: String,
        roomCode: String,
        roomName: String,
        callMode: CallMode,
        calleeName: String? = null
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "call_invites"
        return try {
            val docRef = db.collection("call_invites").document()
            val payload = mapOf(
                "callerUid" to uid,
                "callerName" to callerName.trim().ifBlank { "Friend" }.take(60),
                "calleeUid" to calleeUid,
                "calleeName" to calleeName?.trim()?.takeIf { it.isNotBlank() }?.take(60),
                "roomId" to roomCode,
                "roomName" to roomName.trim().ifBlank { "QuadCall Room" }.take(50),
                "callMode" to callMode.name,
                "status" to InviteStatus.RINGING.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun respondToInvite(inviteId: String, status: InviteStatus): Result<Unit> {
        if (inviteId.isBlank()) return Result.success(Unit)
        val path = "call_invites/$inviteId"
        return try {
            requireUserId()
            val docRef = db.collection("call_invites").document(inviteId)
            val snap = docRef.get().await()
            if (!snap.exists()) return Result.success(Unit)
            val currentStatus = snap.getString("status")
            if (currentStatus != InviteStatus.RINGING.name) {
                return Result.success(Unit)
            }
            docRef.update(
                mapOf(
                    "status" to status.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- 1:1 CHAT MESSAGES ---

    fun observeChatMessages(userId: String, peerUid: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val chatId = chatIdForPair(uid, peerUid)
        val path = "chats/$chatId/messages"
        emitAll(
            db.collection("chats").document(chatId).collection("messages")
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { qs ->
                    qs.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { msg ->
                            (msg.createdAt?.seconds ?: Long.MAX_VALUE) * 1_000_000_000L +
                                (msg.createdAt?.nanoseconds ?: 0)
                        }
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun sendChatMessage(
        peerUid: String,
        rawText: String,
        senderDisplayName: String = ""
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val text = rawText.trim().take(2000)
        if (text.isEmpty()) {
            return Result.failure(IllegalArgumentException("Message cannot be empty"))
        }
        val chatId = chatIdForPair(uid, peerUid)
        val path = "chats/$chatId/messages"
        return try {
            require(peerUid != uid) { "Cannot message yourself" }
            val msgRef = db.collection("chats").document(chatId)
                .collection("messages").document()
            msgRef.set(
                mapOf(
                    "chatId" to chatId,
                    "senderUid" to uid,
                    "recipientUid" to peerUid,
                    "participantUids" to listOf(uid, peerUid).sorted(),
                    "text" to text,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val cleanSenderName = senderDisplayName.trim()
                .ifBlank {
                    auth.currentUser?.displayName?.trim()
                        ?: auth.currentUser?.email?.substringBefore("@")
                        ?: "QuadCall User"
                }
                .take(60)
            runCatching {
                db.collection("message_alerts").document(msgRef.id).set(
                    mapOf(
                        "chatId" to chatId,
                        "messageId" to msgRef.id,
                        "senderUid" to uid,
                        "senderName" to cleanSenderName,
                        "recipientUid" to peerUid,
                        "text" to text.take(500),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeIncomingMessageAlerts(userId: String): Flow<List<MessageAlert>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "message_alerts"
        emitAll(
            db.collection("message_alerts")
                .whereEqualTo("recipientUid", uid)
                .snapshots()
                .map { qs ->
                    qs.toObjects(MessageAlert::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { alert ->
                            (alert.createdAt?.seconds ?: 0L) * 1_000_000_000L +
                                (alert.createdAt?.nanoseconds ?: 0)
                        }
                }
                .guardFirestoreErrors(OperationType.LIST, path, uid)
        )
    }

    suspend fun consumeMessageAlert(alertId: String): Result<Unit> {
        if (alertId.isBlank()) return Result.success(Unit)
        val path = "message_alerts/$alertId"
        return try {
            requireUserId()
            db.collection("message_alerts").document(alertId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    companion object {
        fun chatIdForPair(uidA: String, uidB: String): String =
            listOf(uidA, uidB).sorted().joinToString("_")

        fun generateDeterministicSixDigitCode(seed: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
            val num = ((digest[0].toInt() and 0xFF) shl 24) or
                ((digest[1].toInt() and 0xFF) shl 16) or
                ((digest[2].toInt() and 0xFF) shl 8) or
                (digest[3].toInt() and 0xFF)
            val sixDigit = 100000 + (num.absoluteValue % 900000)
            return sixDigit.toString()
        }

        fun generateE2eeFingerprint(roomCode: String, hostUid: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$roomCode:$hostUid:DTLS-SRTP-AES128".toByteArray())
            return digest.take(8).joinToString("") { "%02X".format(it) }
                .chunked(4)
                .joinToString("-")
        }
    }
}
