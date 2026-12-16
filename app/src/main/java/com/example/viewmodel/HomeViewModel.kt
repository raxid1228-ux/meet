package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LocalRecording
import com.example.data.MeetingRepository
import com.example.data.RecentMeeting
import com.example.data.UiState
import com.example.data.toUyghurErrorMessage
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(
    private val repository: MeetingRepository,
    private val currentUserId: String,
    private val displayName: String,
    private val email: String,
    private val photoUrl: String?
) : ViewModel() {

    private companion object {
        const val TAG = "HomeVM"
        const val STOP_TIMEOUT_MS = 5000L
    }

    init {
        viewModelScope.launch {
            repository.syncUserProfile(displayName, email, photoUrl)
        }
    }

    val recentMeetings: StateFlow<UiState<List<RecentMeeting>>> =
        repository.observeRecentMeetings(currentUserId)
            .map<List<RecentMeeting>, UiState<List<RecentMeeting>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Failed to observe recent meetings", root)
                emit(UiState.Error(root.toUyghurErrorMessage()))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val recordings: StateFlow<UiState<List<LocalRecording>>> =
        repository.observeRecordings(currentUserId)
            .map<List<LocalRecording>, UiState<List<LocalRecording>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Failed to observe recordings", root)
                emit(UiState.Error(root.toUyghurErrorMessage()))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _errorBanner = MutableStateFlow<String?>(null)
    val errorBanner: StateFlow<String?> = _errorBanner.asStateFlow()

    fun clearError() {
        _errorBanner.value = null
    }

    fun showError(message: String) {
        _errorBanner.value = message
    }

    fun createMeeting(
        title: String,
        audioEnabled: Boolean,
        videoEnabled: Boolean,
        onJoined: (String) -> Unit
    ) {
        if (_isBusy.value) return
        _isBusy.value = true
        _errorBanner.value = null
        viewModelScope.launch {
            val result = repository.createMeeting(
                title = title,
                hostName = displayName,
                photoUrl = photoUrl,
                audioEnabled = audioEnabled,
                videoEnabled = videoEnabled
            )
            _isBusy.value = false
            result.onSuccess { code ->
                onJoined(code)
            }.onFailure { err ->
                _errorBanner.value = err.toUyghurErrorMessage()
            }
        }
    }

    fun joinMeeting(
        code: String,
        audioEnabled: Boolean,
        videoEnabled: Boolean,
        onJoined: (String) -> Unit
    ) {
        if (_isBusy.value) return
        _isBusy.value = true
        _errorBanner.value = null
        viewModelScope.launch {
            val result = repository.joinMeetingByCode(
                rawCode = code,
                displayName = displayName,
                photoUrl = photoUrl,
                audioEnabled = audioEnabled,
                videoEnabled = videoEnabled
            )
            _isBusy.value = false
            result.onSuccess { normalized ->
                onJoined(normalized)
            }.onFailure { err ->
                _errorBanner.value = err.toUyghurErrorMessage()
            }
        }
    }

    fun deleteRecording(recordingId: String, onDeleteLocalFile: () -> Unit) {
        viewModelScope.launch {
            onDeleteLocalFile()
            val result = repository.deleteRecordingMetadata(recordingId)
            result.onFailure { err ->
                _errorBanner.value = err.toUyghurErrorMessage()
            }
        }
    }
}
