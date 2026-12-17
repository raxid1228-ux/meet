package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ChatMessage
import com.example.data.Meeting
import com.example.data.MeetingRepository
import com.example.data.Participant
import com.example.data.UiState
import com.example.data.WebRtcSignal
import com.example.data.toUyghurErrorMessage
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class LocalMediaUiState(
    val audioEnabled: Boolean = true,
    val videoEnabled: Boolean = false,
    val useFrontCamera: Boolean = true,
    val screenSharing: Boolean = false,
    val recordingActive: Boolean = false,
    val recordingSeconds: Long = 0L,
    val handRaised: Boolean = false,
    val speakerphoneEnabled: Boolean = true,
    val elapsedMeetingSeconds: Long = 0L
)

class ActiveMeetingViewModel(
    private val repository: MeetingRepository,
    private val meetingId: String,
    private val currentUserId: String,
    private val displayName: String,
    initialAudioEnabled: Boolean,
    initialVideoEnabled: Boolean
) : ViewModel() {

    private companion object {
        const val TAG = "ActiveMeetingVM"
        const val STOP_TIMEOUT_MS = 5000L
    }

    val meetingState: StateFlow<UiState<Meeting?>> =
        repository.observeMeeting(meetingId)
            .map<Meeting?, UiState<Meeting?>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Error observing meeting", root)
                emit(UiState.Error(root.toUyghurErrorMessage()))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val participantsState: StateFlow<UiState<List<Participant>>> =
        repository.observeParticipants(meetingId)
            .map<List<Participant>, UiState<List<Participant>>> { list ->
                val sorted = list.sortedWith(
                    compareByDescending<Participant> { it.uid == currentUserId }
                        .thenByDescending { it.screenSharing }
                        .thenByDescending { it.audioEnabled && it.audioLevel > 5L }
                        .thenByDescending { it.handRaised }
                        .thenByDescending { it.role == "host" }
                        .thenByDescending { it.audioEnabled }
                        .thenBy { it.displayName }
                )
                UiState.Success(sorted)
            }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Error observing participants", root)
                emit(UiState.Error(root.toUyghurErrorMessage()))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val messagesState: StateFlow<UiState<List<ChatMessage>>> =
        repository.observeMessages(meetingId)
            .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Error observing chat messages", root)
                emit(UiState.Error(root.toUyghurErrorMessage()))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val signalsState: StateFlow<List<WebRtcSignal>> =
        repository.observeIncomingSignals(meetingId)
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Error observing WebRTC signals", root)
                if (fsError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    _noticeMessage.value = "ئاۋاز سىگنال رۇخسىتى (firestore.rules signals) يېتەرلىك ئەمەس."
                }
                emit(emptyList())
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = emptyList()
            )

    private val _mediaState = MutableStateFlow(
        LocalMediaUiState(
            audioEnabled = initialAudioEnabled,
            videoEnabled = initialVideoEnabled
        )
    )
    val mediaState: StateFlow<LocalMediaUiState> = _mediaState.asStateFlow()

    private val _noticeMessage = MutableStateFlow<String?>(null)
    val noticeMessage: StateFlow<String?> = _noticeMessage.asStateFlow()

    private var recordingTimerJob: Job? = null
    private var lastSyncedAudioLevel = -1
    private var lastObservedSelfAudioEnabled: Boolean? = null

    init {
        viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                _mediaState.value = _mediaState.value.copy(
                    elapsedMeetingSeconds = _mediaState.value.elapsedMeetingSeconds + 1L
                )
            }
        }
    }

    fun clearNotice() {
        _noticeMessage.value = null
    }

    fun showNotice(message: String) {
        _noticeMessage.value = message
    }

    fun setAudioEnabled(enabled: Boolean) {
        lastObservedSelfAudioEnabled = enabled
        val updated = _mediaState.value.copy(audioEnabled = enabled)
        _mediaState.value = updated
        syncSelfMedia(updated, audioLevel = if (enabled) 12 else 0)
    }

    fun syncRemoteHostMute(participants: List<Participant>) {
        val self = participants.firstOrNull { it.uid == currentUserId } ?: return
        val prev = lastObservedSelfAudioEnabled
        lastObservedSelfAudioEnabled = self.audioEnabled
        if (prev == true && !self.audioEnabled && _mediaState.value.audioEnabled) {
            _mediaState.value = _mediaState.value.copy(audioEnabled = false)
            _noticeMessage.value = "رىياسەتچى سىزنىڭ مىكروفونىڭىزنى ئۆچۈردى."
        }
    }

    fun sendWebRtcSignal(
        targetUid: String,
        type: String,
        sessionId: String,
        sdp: String,
        sdpMid: String,
        sdpMLineIndex: Int
    ) {
        viewModelScope.launch {
            val res = repository.sendSignal(
                meetingId = meetingId,
                targetUid = targetUid,
                type = type,
                sessionId = sessionId,
                sdp = sdp,
                sdpMid = sdpMid,
                sdpMLineIndex = sdpMLineIndex
            )
            res.onFailure { err ->
                val fsErr = generateSequence(err) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    _noticeMessage.value = "ئاۋاز سىگنال رۇخسىتى (firestore.rules signals) يېتەرلىك ئەمەس."
                }
            }
        }
    }

    fun deleteWebRtcSignal(signalId: String) {
        viewModelScope.launch {
            repository.deleteSignal(meetingId, signalId)
        }
    }

    fun setVideoEnabled(enabled: Boolean) {
        val updated = _mediaState.value.copy(videoEnabled = enabled)
        _mediaState.value = updated
        syncSelfMedia(updated)
    }

    fun flipCamera() {
        _mediaState.value = _mediaState.value.copy(
            useFrontCamera = !_mediaState.value.useFrontCamera
        )
    }

    fun toggleHandRaised() {
        val updated = _mediaState.value.copy(handRaised = !_mediaState.value.handRaised)
        _mediaState.value = updated
        syncSelfMedia(updated)
    }

    fun toggleSpeakerphone(enabled: Boolean) {
        _mediaState.value = _mediaState.value.copy(speakerphoneEnabled = enabled)
    }

    fun onAudioLevelSampled(level: Int) {
        if (!_mediaState.value.audioEnabled) return
        val diff = kotlin.math.abs(level - lastSyncedAudioLevel)
        if (diff >= 18) {
            lastSyncedAudioLevel = level
            syncSelfMedia(_mediaState.value, audioLevel = level)
        }
    }

    fun updateScreenSharing(sharing: Boolean) {
        val updated = _mediaState.value.copy(screenSharing = sharing)
        _mediaState.value = updated
        viewModelScope.launch {
            val result = repository.setScreenSharingState(meetingId, sharing, displayName)
            result.onFailure { err ->
                _mediaState.value = _mediaState.value.copy(screenSharing = !sharing)
                _noticeMessage.value = err.toUyghurErrorMessage()
            }
        }
    }

    fun onRecordingStarted(isHost: Boolean) {
        _mediaState.value = _mediaState.value.copy(recordingActive = true, recordingSeconds = 0L)
        recordingTimerJob?.cancel()
        recordingTimerJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                _mediaState.value = _mediaState.value.copy(
                    recordingSeconds = _mediaState.value.recordingSeconds + 1L
                )
            }
        }
        if (isHost) {
            viewModelScope.launch {
                repository.setRecordingIndicator(meetingId, true)
            }
        }
    }

    fun onRecordingStopped(
        isHost: Boolean,
        meetingTitle: String,
        fileName: String?,
        durationSeconds: Long?,
        fileSizeBytes: Long?
    ) {
        recordingTimerJob?.cancel()
        recordingTimerJob = null
        _mediaState.value = _mediaState.value.copy(recordingActive = false, recordingSeconds = 0L)
        viewModelScope.launch {
            if (isHost) {
                repository.setRecordingIndicator(meetingId, false)
            }
            if (fileName != null && durationSeconds != null && fileSizeBytes != null) {
                val res = repository.saveRecordingMetadata(
                    meetingId = meetingId,
                    meetingTitle = meetingTitle,
                    fileName = fileName,
                    durationSeconds = durationSeconds,
                    fileSizeBytes = fileSizeBytes
                )
                res.onSuccess {
                    _noticeMessage.value = "يىغىن خاتىرىسى ساقلاندى: $fileName"
                }.onFailure { err ->
                    _noticeMessage.value = err.toUyghurErrorMessage()
                }
            }
        }
    }

    fun sendMessage(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val res = repository.sendMessage(meetingId, displayName, text)
            res.onFailure { err ->
                _noticeMessage.value = err.toUyghurErrorMessage()
            }
        }
    }

    fun muteParticipant(targetUid: String) {
        viewModelScope.launch {
            repository.hostMuteParticipant(meetingId, targetUid).onFailure { err ->
                _noticeMessage.value = err.toUyghurErrorMessage()
            }
        }
    }

    fun muteAllParticipants(participantUids: List<String>) {
        viewModelScope.launch {
            participantUids.filter { it != currentUserId }.forEach { uid ->
                repository.hostMuteParticipant(meetingId, uid)
            }
            _noticeMessage.value = "بارلىق قاتناشقۇچىلارنىڭ ئاۋازى ئۆچۈرۈلدى."
        }
    }

    fun removeParticipant(targetUid: String) {
        viewModelScope.launch {
            repository.hostRemoveParticipant(meetingId, targetUid).onFailure { err ->
                _noticeMessage.value = err.toUyghurErrorMessage()
            }
        }
    }

    fun leaveMeeting(onLeft: () -> Unit) {
        viewModelScope.launch {
            repository.leaveMeeting(meetingId)
            onLeft()
        }
    }

    fun endMeetingForAll(onEnded: () -> Unit) {
        viewModelScope.launch {
            repository.endMeeting(meetingId).onFailure { err ->
                _noticeMessage.value = err.toUyghurErrorMessage()
            }
            repository.leaveMeeting(meetingId)
            onEnded()
        }
    }

    private fun syncSelfMedia(state: LocalMediaUiState, audioLevel: Int = 0) {
        viewModelScope.launch {
            repository.updateSelfMedia(
                meetingId = meetingId,
                audioEnabled = state.audioEnabled,
                videoEnabled = state.videoEnabled,
                screenSharing = state.screenSharing,
                handRaised = state.handRaised,
                audioLevel = audioLevel
            )
        }
    }
}
