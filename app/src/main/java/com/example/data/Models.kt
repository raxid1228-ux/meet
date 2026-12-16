package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RecentMeeting(
    @DocumentId val id: String = "",
    val userId: String = "",
    val meetingId: String = "",
    val meetingCode: String = "",
    val title: String = "",
    val hostName: String = "",
    val role: String = "participant",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LocalRecording(
    @DocumentId val id: String = "",
    val userId: String = "",
    val meetingId: String = "",
    val meetingTitle: String = "",
    val fileName: String = "",
    val durationSeconds: Long = 0L,
    val fileSizeBytes: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Meeting(
    @DocumentId val id: String = "",
    val hostUid: String = "",
    val hostName: String = "",
    val title: String = "",
    val meetingCode: String = "",
    val status: String = "active",
    val maxParticipants: Long = 500L,
    val participantCount: Long = 0L,
    val screenSharingUid: String = "",
    val screenSharingName: String = "",
    val recordingActive: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Participant(
    @DocumentId val id: String = "",
    val uid: String = "",
    val meetingId: String = "",
    val displayName: String = "",
    val photoUrl: String? = null,
    val role: String = "participant",
    val audioEnabled: Boolean = true,
    val videoEnabled: Boolean = false,
    val screenSharing: Boolean = false,
    val handRaised: Boolean = false,
    val audioLevel: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val meetingId: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val text: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WebRtcSignal(
    @DocumentId val id: String = "",
    val meetingId: String = "",
    val senderUid: String = "",
    val targetUid: String = "",
    val type: String = "",
    val sessionId: String = "",
    val sdp: String = "",
    val sdpMid: String = "",
    val sdpMLineIndex: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
