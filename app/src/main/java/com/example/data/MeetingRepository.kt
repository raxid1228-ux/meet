package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom

class MeetingRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    companion object {
        const val MAX_PARTICIPANTS = 500L
        private const val CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private val CODE_REGEX = Regex("^[A-Za-z0-9_\\-]{6,16}$")
        private val FILENAME_REGEX = Regex("^[a-zA-Z0-9_\\-]+\\.(m4a|mp4)$")
        private val random = SecureRandom()

        fun generateMeetingCode(): String {
            val suffix = (1..5).map { CODE_CHARS[random.nextInt(CODE_CHARS.length)] }.joinToString("")
            return "ZRK$suffix"
        }

        fun normalizeCode(raw: String): String =
            raw.trim().uppercase().replace(" ", "").replace("-", "")
    }

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("UYGHUR_MSG:ئالدى بىلەن گىمەئىل ھېساباتىڭىز بىلەن كىرىڭ.")
    }

    suspend fun syncUserProfile(
        displayName: String,
        email: String,
        photoUrl: String?
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            val safeName = displayName.trim().ifBlank { "ئۇيغۇر ئىشلەتكۈچى" }.take(80)
            val safeEmail = email.trim().ifBlank { "user@gmail.com" }.take(200)
            val safePhoto = photoUrl?.trim()?.takeIf { it.isNotBlank() }?.take(500)
            if (existing.exists()) {
                val updateMap = buildMap<String, Any> {
                    put("displayName", safeName)
                    if (safePhoto != null) put("photoUrl", safePhoto)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(updateMap).await()
            } else {
                val createMap = buildMap<String, Any> {
                    put("userId", uid)
                    put("displayName", safeName)
                    put("email", safeEmail)
                    if (safePhoto != null) put("photoUrl", safePhoto)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(createMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeRecentMeetings(userId: String): Flow<List<RecentMeeting>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "User mismatch" }
        val path = "users/$uid/recentMeetings"
        emitAll(
            db.collection("users").document(uid).collection("recentMeetings")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(20)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        RecentMeeting::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeRecordings(userId: String): Flow<List<LocalRecording>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "User mismatch" }
        val path = "users/$uid/recordings"
        emitAll(
            db.collection("users").document(uid).collection("recordings")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        LocalRecording::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createMeeting(
        title: String,
        hostName: String,
        photoUrl: String?,
        audioEnabled: Boolean,
        videoEnabled: Boolean
    ): Result<String> {
        var path = "meetings"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().ifBlank { "زېرەك يىغىن" }.take(120)
            val cleanHost = hostName.trim().ifBlank { "رىياسەتچى" }.take(80)
            val code = generateMeetingCode()
            path = "meetings/$code"

            val meetingRef = db.collection("meetings").document(code)
            val meetingPayload = mapOf(
                "hostUid" to uid,
                "hostName" to cleanHost,
                "title" to cleanTitle,
                "meetingCode" to code,
                "status" to "active",
                "maxParticipants" to MAX_PARTICIPANTS,
                "participantCount" to 0L,
                "screenSharingUid" to "",
                "screenSharingName" to "",
                "recordingActive" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            meetingRef.set(meetingPayload).await()

            val participantPayload = buildMap<String, Any> {
                put("uid", uid)
                put("meetingId", code)
                put("displayName", cleanHost)
                photoUrl?.trim()?.takeIf { it.isNotBlank() }?.take(500)?.let { put("photoUrl", it) }
                put("role", "host")
                put("audioEnabled", audioEnabled)
                put("videoEnabled", videoEnabled)
                put("screenSharing", false)
                put("handRaised", false)
                put("audioLevel", 0L)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }
            meetingRef.collection("participants").document(uid).set(participantPayload).await()
            meetingRef.update(
                mapOf(
                    "participantCount" to 1L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            saveRecentMeeting(uid, code, cleanTitle, cleanHost, "host")
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinMeetingByCode(
        rawCode: String,
        displayName: String,
        photoUrl: String?,
        audioEnabled: Boolean,
        videoEnabled: Boolean
    ): Result<String> {
        val code = normalizeCode(rawCode)
        var path = "meetings/$code"
        return try {
            val uid = requireUserId()
            if (!CODE_REGEX.matches(code)) {
                return Result.failure(
                    IllegalArgumentException("UYGHUR_MSG:يىغىن كودى 6 دىن 16 گىچە ھەرپ ياكى رەقەم بولۇشى كېرەك.")
                )
            }
            val meetingRef = db.collection("meetings").document(code)
            val snapshot = meetingRef.get().await()
            if (!snapshot.exists()) {
                return Result.failure(
                    IllegalStateException("UYGHUR_MSG:بۇ كودتىكى يىغىن تېپىلمىدى. كودنى تەكشۈرۈپ سىناڭ.")
                )
            }
            val meeting = snapshot.toObject(Meeting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("UYGHUR_MSG:يىغىن ئۇچۇرىنى ئوقۇغىلى بولمىدى."))

            if (meeting.status == "ended") {
                return Result.failure(IllegalStateException("UYGHUR_MSG:بۇ يىغىن ئاللىقاچان ئاخىرلاشقان."))
            }

            val partRef = meetingRef.collection("participants").document(uid)
            val existingParticipant = partRef.get().await()
            val cleanName = displayName.trim().ifBlank { "قاتناشقۇچى" }.take(80)
            val role = if (meeting.hostUid == uid) "host" else "participant"

            if (!existingParticipant.exists()) {
                if (meeting.participantCount >= meeting.maxParticipants) {
                    return Result.failure(
                        IllegalStateException("UYGHUR_MSG:يىغىن 500 كىشىلىك ئەڭ چوڭ سىغىمچانلىققا يەتتى.")
                    )
                }
                val partPayload = buildMap<String, Any> {
                    put("uid", uid)
                    put("meetingId", code)
                    put("displayName", cleanName)
                    photoUrl?.trim()?.takeIf { it.isNotBlank() }?.take(500)?.let { put("photoUrl", it) }
                    put("role", role)
                    put("audioEnabled", audioEnabled)
                    put("videoEnabled", videoEnabled)
                    put("screenSharing", false)
                    put("handRaised", false)
                    put("audioLevel", 0L)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                partRef.set(partPayload).await()
                meetingRef.update(
                    mapOf(
                        "participantCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                partRef.update(
                    mapOf(
                        "audioEnabled" to audioEnabled,
                        "videoEnabled" to videoEnabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            saveRecentMeeting(uid, code, meeting.title, meeting.hostName, role)
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private suspend fun saveRecentMeeting(
        uid: String,
        meetingCode: String,
        title: String,
        hostName: String,
        role: String
    ) {
        val recentRef = db.collection("users").document(uid)
            .collection("recentMeetings").document(meetingCode)
        val snap = recentRef.get().await()
        if (snap.exists()) {
            recentRef.update(
                mapOf(
                    "title" to title.take(120),
                    "hostName" to hostName.take(80),
                    "role" to role,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            recentRef.set(
                mapOf(
                    "userId" to uid,
                    "meetingId" to meetingCode,
                    "meetingCode" to meetingCode,
                    "title" to title.take(120),
                    "hostName" to hostName.take(80),
                    "role" to role,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    fun observeMeeting(meetingId: String): Flow<Meeting?> = flow {
        requireUserId()
        val path = "meetings/$meetingId"
        emitAll(
            db.collection("meetings").document(meetingId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(Meeting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    handleFirestoreError(fsError ?: error, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeParticipants(meetingId: String): Flow<List<Participant>> = flow {
        requireUserId()
        val path = "meetings/$meetingId/participants"
        emitAll(
            db.collection("meetings").document(meetingId)
                .collection("participants")
                .whereEqualTo("meetingId", meetingId)
                .limit(500)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Participant::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeMessages(meetingId: String): Flow<List<ChatMessage>> = flow {
        requireUserId()
        val path = "meetings/$meetingId/messages"
        emitAll(
            db.collection("meetings").document(meetingId)
                .collection("messages")
                .whereEqualTo("meetingId", meetingId)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limit(200)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun updateSelfMedia(
        meetingId: String,
        audioEnabled: Boolean,
        videoEnabled: Boolean,
        screenSharing: Boolean,
        handRaised: Boolean,
        audioLevel: Int
    ): Result<Unit> {
        var path = "meetings/$meetingId/participants"
        return try {
            val uid = requireUserId()
            path = "meetings/$meetingId/participants/$uid"
            db.collection("meetings").document(meetingId)
                .collection("participants").document(uid)
                .update(
                    mapOf(
                        "audioEnabled" to audioEnabled,
                        "videoEnabled" to videoEnabled,
                        "screenSharing" to screenSharing,
                        "handRaised" to handRaised,
                        "audioLevel" to audioLevel.coerceIn(0, 100).toLong(),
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

    suspend fun setScreenSharingState(
        meetingId: String,
        sharing: Boolean,
        displayName: String
    ): Result<Unit> {
        val path = "meetings/$meetingId"
        return try {
            val uid = requireUserId()
            val meetingRef = db.collection("meetings").document(meetingId)
            val updates = if (sharing) {
                mapOf(
                    "screenSharingUid" to uid,
                    "screenSharingName" to displayName.trim().ifBlank { "ئىشلەتكۈچى" }.take(80),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            } else {
                mapOf(
                    "screenSharingUid" to "",
                    "screenSharingName" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            }
            meetingRef.update(updates).await()
            meetingRef.collection("participants").document(uid)
                .update(
                    mapOf(
                        "screenSharing" to sharing,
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

    suspend fun setRecordingIndicator(meetingId: String, active: Boolean): Result<Unit> {
        val path = "meetings/$meetingId"
        return try {
            requireUserId()
            db.collection("meetings").document(meetingId)
                .update(
                    mapOf(
                        "recordingActive" to active,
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

    suspend fun sendMessage(
        meetingId: String,
        senderName: String,
        text: String
    ): Result<Unit> {
        val path = "meetings/$meetingId/messages"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim()
            if (cleanText.isEmpty()) return Result.success(Unit)
            val msgRef = db.collection("meetings").document(meetingId)
                .collection("messages").document()
            msgRef.set(
                mapOf(
                    "meetingId" to meetingId,
                    "senderUid" to uid,
                    "senderName" to senderName.trim().ifBlank { "قاتناشقۇچى" }.take(80),
                    "text" to cleanText.take(1000),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun hostMuteParticipant(meetingId: String, targetUid: String): Result<Unit> {
        val path = "meetings/$meetingId/participants/$targetUid"
        return try {
            requireUserId()
            db.collection("meetings").document(meetingId)
                .collection("participants").document(targetUid)
                .update(
                    mapOf(
                        "audioEnabled" to false,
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

    suspend fun hostRemoveParticipant(meetingId: String, targetUid: String): Result<Unit> {
        val path = "meetings/$meetingId/participants/$targetUid"
        return try {
            requireUserId()
            val meetingRef = db.collection("meetings").document(meetingId)
            meetingRef.collection("participants").document(targetUid).delete().await()
            meetingRef.update(
                mapOf(
                    "participantCount" to FieldValue.increment(-1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun endMeeting(meetingId: String): Result<Unit> {
        val path = "meetings/$meetingId"
        return try {
            requireUserId()
            db.collection("meetings").document(meetingId)
                .update(
                    mapOf(
                        "status" to "ended",
                        "screenSharingUid" to "",
                        "screenSharingName" to "",
                        "recordingActive" to false,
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

    suspend fun leaveMeeting(meetingId: String): Result<Unit> {
        var path = "meetings/$meetingId"
        return try {
            val uid = requireUserId()
            val meetingRef = db.collection("meetings").document(meetingId)
            val partRef = meetingRef.collection("participants").document(uid)
            path = partRef.path
            val partSnap = partRef.get().await()
            if (partSnap.exists()) {
                partRef.delete().await()
                val meetingSnap = meetingRef.get().await()
                val meeting = meetingSnap.toObject(Meeting::class.java)
                if (meeting != null && meeting.status == "active") {
                    if (meeting.screenSharingUid == uid) {
                        meetingRef.update(
                            mapOf(
                                "screenSharingUid" to "",
                                "screenSharingName" to "",
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                    if (meeting.participantCount > 0L) {
                        meetingRef.update(
                            mapOf(
                                "participantCount" to FieldValue.increment(-1L),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveRecordingMetadata(
        meetingId: String,
        meetingTitle: String,
        fileName: String,
        durationSeconds: Long,
        fileSizeBytes: Long
    ): Result<Unit> {
        var path = "users/recordings"
        return try {
            val uid = requireUserId()
            require(FILENAME_REGEX.matches(fileName)) { "Invalid recording file name" }
            val docRef = db.collection("users").document(uid)
                .collection("recordings").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "meetingId" to meetingId,
                    "meetingTitle" to meetingTitle.trim().ifBlank { "يىغىن خاتىرىسى" }.take(120),
                    "fileName" to fileName,
                    "durationSeconds" to durationSeconds.coerceIn(0L, 86400L),
                    "fileSizeBytes" to fileSizeBytes.coerceIn(0L, Int.MAX_VALUE.toLong()),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteRecordingMetadata(recordingId: String): Result<Unit> {
        var path = "users/recordings/$recordingId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("recordings").document(recordingId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeIncomingSignals(meetingId: String): Flow<List<WebRtcSignal>> = flow {
        val uid = requireUserId()
        val path = "meetings/$meetingId/signals"
        emitAll(
            db.collection("meetings").document(meetingId)
                .collection("signals")
                .whereEqualTo("meetingId", meetingId)
                .whereEqualTo("targetUid", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        WebRtcSignal::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun sendSignal(
        meetingId: String,
        targetUid: String,
        type: String,
        sessionId: String,
        sdp: String = "",
        sdpMid: String = "",
        sdpMLineIndex: Int = 0
    ): Result<Unit> {
        val path = "meetings/$meetingId/signals"
        return try {
            val uid = requireUserId()
            if (targetUid.isBlank() || targetUid == uid) return Result.success(Unit)
            val safeType = if (type in setOf("offer", "answer", "ice", "bye")) type else return Result.success(Unit)
            val docRef = db.collection("meetings").document(meetingId)
                .collection("signals").document()
            docRef.set(
                mapOf(
                    "meetingId" to meetingId,
                    "senderUid" to uid,
                    "targetUid" to targetUid.take(128),
                    "type" to safeType,
                    "sessionId" to sessionId.ifBlank { "s0" }.take(64),
                    "sdp" to sdp.take(24000),
                    "sdpMid" to sdpMid.take(64),
                    "sdpMLineIndex" to sdpMLineIndex.coerceIn(0, 64).toLong(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSignal(meetingId: String, signalId: String): Result<Unit> {
        if (signalId.isBlank()) return Result.success(Unit)
        val path = "meetings/$meetingId/signals/$signalId"
        return try {
            requireUserId()
            db.collection("meetings").document(meetingId)
                .collection("signals").document(signalId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
