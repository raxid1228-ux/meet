package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FrontHand
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ChatMessage
import com.example.data.Meeting
import com.example.data.Participant
import com.example.data.UiState
import com.example.media.AudioLevelMonitor
import com.example.media.LocalRecordingManager
import com.example.media.WebRtcMeetingManager
import com.example.service.MeetingForegroundService
import com.example.ui.components.ChatBottomSheet
import com.example.ui.components.ChatPanelContent
import com.example.ui.components.ParticipantsBottomSheet
import com.example.ui.components.UyghurAtlasBorderStrip
import com.example.ui.components.WebRtcVideoSurface
import com.example.ui.components.uyghurGirihBackdrop
import com.example.ui.theme.AmberHand
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldLive
import com.example.viewmodel.ActiveMeetingViewModel
import kotlinx.coroutines.launch
import org.webrtc.EglBase
import org.webrtc.VideoTrack

@Composable
fun MeetingRoomScreen(
    viewModel: ActiveMeetingViewModel,
    recordingManager: LocalRecordingManager,
    meetingId: String,
    currentUserId: String,
    isDarkMode: Boolean,
    onToggleTheme: () -> Unit,
    onExitMeeting: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val meetingState by viewModel.meetingState.collectAsStateWithLifecycle()
    val participantsState by viewModel.participantsState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val signals by viewModel.signalsState.collectAsStateWithLifecycle()
    val mediaState by viewModel.mediaState.collectAsStateWithLifecycle()
    val noticeMessage by viewModel.noticeMessage.collectAsStateWithLifecycle()

    val audioMonitor = remember(context) { AudioLevelMonitor(context) }
    val audioLevel by audioMonitor.level.collectAsStateWithLifecycle()
    val latestSpeakerEnabled by rememberUpdatedState(mediaState.speakerphoneEnabled)

    val webRtcManager = remember(context, meetingId, currentUserId, audioMonitor) {
        WebRtcMeetingManager(
            context = context,
            currentUserId = currentUserId,
            audioMonitor = audioMonitor,
            scope = scope,
            onSendSignal = { targetUid, type, sessionId, sdp, sdpMid, sdpMLineIndex ->
                viewModel.sendWebRtcSignal(targetUid, type, sessionId, sdp, sdpMid, sdpMLineIndex)
            },
            onDeleteSignal = { signalId ->
                viewModel.deleteWebRtcSignal(signalId)
            },
            onPeerAudioConnected = {
                scope.launch {
                    audioMonitor.configureForMeeting(latestSpeakerEnabled)
                }
            },
            onStatusNotice = { msg ->
                viewModel.showNotice(msg)
            }
        )
    }
    val localVideoTrack by webRtcManager.localVideoTrack.collectAsStateWithLifecycle()
    val remoteVideoTracks by webRtcManager.remoteVideoTracks.collectAsStateWithLifecycle()
    val connectedPeerCount by webRtcManager.connectedPeerCount.collectAsStateWithLifecycle()
    val activePeerCount by webRtcManager.activePeerCount.collectAsStateWithLifecycle()

    var showParticipantsSheet by remember { mutableStateOf(false) }
    var showChatSheet by remember { mutableStateOf(false) }
    var showSideChat by remember { mutableStateOf(false) }
    var showLeaveDialog by remember { mutableStateOf(false) }

    val meeting = (meetingState as? UiState.Success<Meeting?>)?.data
    val participants = (participantsState as? UiState.Success<List<Participant>>)?.data ?: emptyList()
    val messages = (messagesState as? UiState.Success<List<ChatMessage>>)?.data ?: emptyList()
    val isHost = meeting?.hostUid == currentUserId
    val hostUid = meeting?.hostUid.orEmpty()
    val meetingTitle = meeting?.title?.ifBlank { "زېرەك يىغىن" } ?: "زېرەك يىغىن"

    // Permissions state
    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasMicPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPerm = granted
        if (granted) {
            viewModel.setVideoEnabled(true)
        } else {
            viewModel.setVideoEnabled(false)
            viewModel.showNotice("سىن ئۈچۈن كامېرا رۇخسىتى بېرىلمىدى.")
        }
    }

    var pendingActionAfterMic by remember { mutableStateOf<(() -> Unit)?>(null) }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPerm = granted
        if (granted) {
            pendingActionAfterMic?.invoke()
            pendingActionAfterMic = null
        } else {
            viewModel.setAudioEnabled(false)
            viewModel.showNotice("ئاۋاز ياكى خاتىرىلەش ئۈچۈن مىكروفون رۇخسىتى زۆرۈر.")
            pendingActionAfterMic = null
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            try {
                MeetingForegroundService.startForMeeting(context, meetingTitle, screenShare = true)
            } catch (_: Exception) {
            }
            viewModel.updateScreenSharing(true)
            viewModel.showNotice("ئېكران ئورتاقلىشىش باشلاندى.")
        } else {
            viewModel.showNotice("ئېكران ئورتاقلىشىش رۇخسىتى بېكار قىلىندى.")
        }
    }

    LaunchedEffect(Unit) {
        audioMonitor.configureForMeeting(mediaState.speakerphoneEnabled)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (mediaState.audioEnabled && !hasMicPerm) {
            pendingActionAfterMic = { viewModel.setAudioEnabled(true) }
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        if (mediaState.videoEnabled && !hasCameraPerm) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(hasMicPerm, mediaState.screenSharing, meetingTitle) {
        if (hasMicPerm && !mediaState.screenSharing) {
            MeetingForegroundService.startForMeeting(context, meetingTitle, screenShare = false)
        }
    }

    LaunchedEffect(participants, mediaState.audioEnabled, hasMicPerm) {
        webRtcManager.updateLocalAudioState(
            enabled = mediaState.audioEnabled,
            micPermissionGranted = hasMicPerm
        )
        viewModel.syncRemoteHostMute(participants)
        webRtcManager.syncParticipants(participants)
    }

    LaunchedEffect(mediaState.videoEnabled, hasCameraPerm, mediaState.useFrontCamera) {
        webRtcManager.updateLocalVideoState(
            enabled = mediaState.videoEnabled,
            cameraPermissionGranted = hasCameraPerm,
            frontCamera = mediaState.useFrontCamera
        )
    }

    LaunchedEffect(signals) {
        webRtcManager.onSignalsReceived(signals)
    }

    LaunchedEffect(audioLevel) {
        viewModel.onAudioLevelSampled(audioLevel)
    }

    LaunchedEffect(noticeMessage) {
        noticeMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearNotice()
        }
    }

    LaunchedEffect(meeting?.status) {
        if (meeting?.status == "ended") {
            if (mediaState.recordingActive) {
                val res = recordingManager.stopRecording()
                viewModel.onRecordingStopped(
                    isHost = isHost,
                    meetingTitle = meetingTitle,
                    fileName = res?.fileName,
                    durationSeconds = res?.durationSeconds,
                    fileSizeBytes = res?.fileSizeBytes
                )
            }
            webRtcManager.release()
            audioMonitor.release()
            MeetingForegroundService.stop(context)
            onExitMeeting()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webRtcManager.release()
            audioMonitor.release()
            if (mediaState.recordingActive) {
                recordingManager.stopRecording()
            }
            MeetingForegroundService.stop(context)
        }
    }

    BackHandler {
        showLeaveDialog = true
    }

    fun startLocalRecordingFlow() {
        val startRes = recordingManager.startRecording(meetingId)
        startRes.onSuccess {
            viewModel.onRecordingStarted(isHost)
            viewModel.showNotice("يىغىن خاتىرىلەش باشلاندى.")
        }.onFailure { err ->
            viewModel.showNotice(
                err.message?.substringAfter("UYGHUR_MSG:") ?: "خاتىرىلەشنى باشلىغىلى بولمىدى."
            )
        }
    }

    fun stopLocalRecordingFlow() {
        val result = recordingManager.stopRecording()
        viewModel.onRecordingStopped(
            isHost = isHost,
            meetingTitle = meetingTitle,
            fileName = result?.fileName,
            durationSeconds = result?.durationSeconds,
            fileSizeBytes = result?.fileSizeBytes
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideStage = maxWidth >= 840.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                MeetingTopBar(
                    title = meetingTitle,
                    meetingCode = meetingId,
                    elapsedSeconds = mediaState.elapsedMeetingSeconds,
                    participantCount = (meeting?.participantCount ?: participants.size.toLong()),
                    maxParticipants = meeting?.maxParticipants ?: 500L,
                    connectedPeerCount = connectedPeerCount,
                    activePeerCount = activePeerCount,
                    isRecording = mediaState.recordingActive || (meeting?.recordingActive == true),
                    recordingSeconds = mediaState.recordingSeconds,
                    isDarkMode = isDarkMode,
                    onToggleTheme = onToggleTheme,
                    onCopyCode = {
                        clipboard.setText(AnnotatedString(meetingId))
                        scope.launch {
                            snackbarHostState.showSnackbar("يىغىن كودى ($meetingId) كۆچۈرۈلدى")
                        }
                    }
                )
            },
            bottomBar = {
                MeetingControlsDock(
                    audioEnabled = mediaState.audioEnabled,
                    videoEnabled = mediaState.videoEnabled,
                    screenSharing = mediaState.screenSharing,
                    recordingActive = mediaState.recordingActive,
                    handRaised = mediaState.handRaised,
                    speakerphoneEnabled = mediaState.speakerphoneEnabled,
                    participantCount = participants.size,
                    messageCount = messages.size,
                    onToggleMic = {
                        if (mediaState.audioEnabled) {
                            viewModel.setAudioEnabled(false)
                        } else if (hasMicPerm) {
                            viewModel.setAudioEnabled(true)
                        } else {
                            pendingActionAfterMic = { viewModel.setAudioEnabled(true) }
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onToggleCamera = {
                        if (mediaState.videoEnabled) {
                            viewModel.setVideoEnabled(false)
                        } else if (hasCameraPerm) {
                            viewModel.setVideoEnabled(true)
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    onFlipCamera = { viewModel.flipCamera() },
                    onToggleScreenShare = {
                        if (mediaState.screenSharing) {
                            MeetingForegroundService.stop(context)
                            viewModel.updateScreenSharing(false)
                            viewModel.showNotice("ئېكران ئورتاقلىشىش توختىتىلدى.")
                        } else {
                            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE)
                                as? MediaProjectionManager
                            if (mgr != null) {
                                screenCaptureLauncher.launch(mgr.createScreenCaptureIntent())
                            } else {
                                viewModel.showNotice("ئېكران ئورتاقلىشىش بۇ ئۈسكۈنىدە قوللانمايدۇ.")
                            }
                        }
                    },
                    onToggleRecord = {
                        if (mediaState.recordingActive) {
                            stopLocalRecordingFlow()
                        } else if (hasMicPerm) {
                            startLocalRecordingFlow()
                        } else {
                            pendingActionAfterMic = { startLocalRecordingFlow() }
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onToggleHand = { viewModel.toggleHandRaised() },
                    onToggleSpeaker = {
                        val next = !mediaState.speakerphoneEnabled
                        audioMonitor.setSpeakerphone(next)
                        viewModel.toggleSpeakerphone(next)
                    },
                    onOpenChat = {
                        if (isWideStage) {
                            showSideChat = !showSideChat
                        } else {
                            showChatSheet = true
                        }
                    },
                    onOpenParticipants = { showParticipantsSheet = true },
                    onLeave = { showLeaveDialog = true }
                )
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .uyghurGirihBackdrop(
                        primaryAccent = MaterialTheme.colorScheme.primary,
                        goldAccent = MaterialTheme.colorScheme.secondary,
                        alphaFactor = if (isDarkMode) 0.06f else 0.08f
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    val activeSharerName = meeting?.screenSharingName.orEmpty()
                    AnimatedVisibility(visible = activeSharerName.isNotBlank() || mediaState.screenSharing) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .border(
                                    1.dp,
                                    EmeraldLive.copy(alpha = 0.65f),
                                    RoundedCornerShape(16.dp)
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ScreenShare,
                                    contentDescription = null,
                                    tint = EmeraldLive
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = if (mediaState.screenSharing) {
                                        "سىز ھازىر ئېكرانىڭىزنى ئورتاقلىشىۋاتىسىز"
                                    } else {
                                        "$activeSharerName ئېكران ئورتاقلىشىۋاتىدۇ"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        when (participantsState) {
                            is UiState.Loading -> {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            is UiState.Error -> {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = (participantsState as UiState.Error).message,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            is UiState.Success -> {
                                val gridColumns = if (participants.size <= 1) 1 else 2
                                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                    val columns = if (maxWidth >= 700.dp && participants.size > 2) 3 else gridColumns
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(columns),
                                        contentPadding = PaddingValues(bottom = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        items(participants.take(12), key = { it.uid }) { participant ->
                                            val isSelf = participant.uid == currentUserId
                                            val tileVideoTrack = if (isSelf) {
                                                if (mediaState.videoEnabled && hasCameraPerm) localVideoTrack else null
                                            } else {
                                                if (participant.videoEnabled) remoteVideoTracks[participant.uid] else null
                                            }
                                            ParticipantVideoTile(
                                                participant = participant,
                                                isSelf = isSelf,
                                                videoTrack = tileVideoTrack,
                                                eglContext = webRtcManager.eglBaseContext,
                                                mirrorVideo = isSelf && mediaState.useFrontCamera,
                                                liveAudioLevel = if (isSelf) audioLevel else participant.audioLevel.toInt()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // Live floating Uyghur Chat Preview Bar
                    LiveChatPreviewBanner(
                        latestMessage = messages.lastOrNull(),
                        messageCount = messages.size,
                        onOpenChat = {
                            if (isWideStage) {
                                showSideChat = !showSideChat
                            } else {
                                showChatSheet = true
                            }
                        }
                    )
                }

                // Wide-screen side Uyghur Chat Panel
                AnimatedVisibility(visible = isWideStage && showSideChat) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .width(340.dp)
                            .fillMaxHeight()
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f),
                                RoundedCornerShape(22.dp)
                            )
                    ) {
                        ChatPanelContent(
                            messages = messages,
                            currentUserId = currentUserId,
                            hostUid = hostUid,
                            onSendMessage = { viewModel.sendMessage(it) },
                            onClose = { showSideChat = false },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 12.dp)
                        )
                    }
                }
            }
        }
    }

    if (showParticipantsSheet) {
        ParticipantsBottomSheet(
            participants = participants,
            maxParticipants = meeting?.maxParticipants ?: 500L,
            currentUserId = currentUserId,
            isHost = isHost,
            onMuteParticipant = { viewModel.muteParticipant(it) },
            onMuteAll = { viewModel.muteAllParticipants(participants.map { it.uid }) },
            onRemoveParticipant = { viewModel.removeParticipant(it) },
            onDismiss = { showParticipantsSheet = false }
        )
    }

    if (showChatSheet) {
        ChatBottomSheet(
            messages = messages,
            currentUserId = currentUserId,
            hostUid = hostUid,
            onSendMessage = { viewModel.sendMessage(it) },
            onDismiss = { showChatSheet = false }
        )
    }

    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text(if (isHost) "يىغىندىن چىقامسىز؟" else "يىغىندىن چىقىش") },
            text = {
                Text(
                    if (isHost) {
                        "سىز رىياسەتچى. پەقەت ئۆزىڭىز چىقىپ كېتىشىڭىز ياكى يىغىننى بارلىق قاتناشقۇچىلار ئۈچۈن ئاخىرلاشتۇرۇشىڭىز مۇمكىن."
                    } else {
                        "بۇ يىغىندىن چىقىپ كېتىشنى جەزملەشتۈرەمسىز؟"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLeaveDialog = false
                        if (mediaState.recordingActive) stopLocalRecordingFlow()
                        MeetingForegroundService.stop(context)
                        viewModel.leaveMeeting(onExitMeeting)
                    }
                ) {
                    Text("ئۆزۈم چىقىمەن")
                }
            },
            dismissButton = {
                Row {
                    if (isHost) {
                        TextButton(
                            onClick = {
                                showLeaveDialog = false
                                if (mediaState.recordingActive) stopLocalRecordingFlow()
                                MeetingForegroundService.stop(context)
                                viewModel.endMeetingForAll(onExitMeeting)
                            }
                        ) {
                            Text("ھەممەيلەن ئۈچۈن ئاخىرلاشتۇرۇش", color = CoralDanger)
                        }
                    }
                    TextButton(onClick = { showLeaveDialog = false }) {
                        Text("قالىمەن")
                    }
                }
            }
        )
    }
}

@Composable
private fun LiveChatPreviewBanner(
    latestMessage: ChatMessage?,
    messageCount: Int,
    onOpenChat: () -> Unit
) {
    Surface(
        onClick = onOpenChat,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f),
                RoundedCornerShape(16.dp)
            )
            .testTag("live_chat_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Chat,
                contentDescription = "ئۇيغۇرچە چات",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = if (latestMessage != null) {
                    "${latestMessage.senderName}: ${latestMessage.text}"
                } else {
                    "ئۇيغۇرچە چات — قاتناشقۇچىلار بىلەن پىكىر يېزىش ئۈچۈن بېسىڭ"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(50)
            ) {
                Text(
                    text = if (messageCount > 0) "$messageCount خەت" else "يېزىش",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun MeetingTopBar(
    title: String,
    meetingCode: String,
    elapsedSeconds: Long,
    participantCount: Long,
    maxParticipants: Long,
    connectedPeerCount: Int,
    activePeerCount: Int,
    isRecording: Boolean,
    recordingSeconds: Long,
    isDarkMode: Boolean,
    onToggleTheme: () -> Unit,
    onCopyCode: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
        ) {
            UyghurAtlasBorderStrip()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val audioStatusSuffix = when {
                        activePeerCount <= 0 -> ""
                        connectedPeerCount > 0 -> " · ئاۋاز ئۇلاندى ($connectedPeerCount)"
                        else -> " · ئاۋاز ئۇلىنىۋاتىدۇ…"
                    }
                    Text(
                        text = "${formatTimer(elapsedSeconds)} · $participantCount / $maxParticipants كىشى$audioStatusSuffix",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (connectedPeerCount > 0) EmeraldLive else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isRecording) {
                    Surface(
                        color = CoralDanger.copy(alpha = 0.20f),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FiberManualRecord,
                                contentDescription = "خاتىرىلىنىۋاتىدۇ",
                                tint = CoralDanger,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "REC ${formatTimer(recordingSeconds)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onToggleTheme,
                    modifier = Modifier.testTag("theme_toggle_button")
                ) {
                    Icon(
                        imageVector = if (isDarkMode) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                        contentDescription = if (isDarkMode) "كۈندۈزلۈك ھالەتكە ئالماشتۇرۇش" else "كېچىلىك ھالەتكە ئالماشتۇرۇش",
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }

                OutlinedButton(
                    onClick = onCopyCode,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("copy_meeting_code_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "يىغىن كودىنى كۆچۈرۈش",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = meetingCode,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun ParticipantVideoTile(
    participant: Participant,
    isSelf: Boolean,
    videoTrack: VideoTrack?,
    eglContext: EglBase.Context,
    mirrorVideo: Boolean,
    liveAudioLevel: Int
) {
    val isSpeaking = participant.audioEnabled && liveAudioLevel > 15
    val borderColor = when {
        participant.screenSharing -> EmeraldLive
        isSpeaking -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.85f)
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surface,
                        MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            )
            .border(
                width = if (isSpeaking || participant.screenSharing) 2.5.dp else 1.2.dp,
                color = borderColor,
                shape = RoundedCornerShape(22.dp)
            )
    ) {
        if (videoTrack != null) {
            WebRtcVideoSurface(
                videoTrack = videoTrack,
                eglContext = eglContext,
                mirror = mirrorVideo,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSpeaking) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                            else MaterialTheme.colorScheme.primaryContainer
                        )
                        .border(2.dp, borderColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = participant.displayName.firstOrNull()?.toString() ?: "ز",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (participant.videoEnabled && !isSelf) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "سىن ئوچۇق",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (participant.handRaised) {
            Surface(
                color = AmberHand,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.FrontHand,
                        contentDescription = "قول كۆتۈردى",
                        tint = Color.Black,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Bottom Name + Mic Pill adhering to Day/Night primary text contrast
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
                .border(
                    0.8.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    RoundedCornerShape(12.dp)
                )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (participant.audioEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                    contentDescription = null,
                    tint = if (participant.audioEnabled) EmeraldLive else CoralDanger,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isSelf) "${participant.displayName} (سىز)" else participant.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MeetingControlsDock(
    audioEnabled: Boolean,
    videoEnabled: Boolean,
    screenSharing: Boolean,
    recordingActive: Boolean,
    handRaised: Boolean,
    speakerphoneEnabled: Boolean,
    participantCount: Int,
    messageCount: Int,
    onToggleMic: () -> Unit,
    onToggleCamera: () -> Unit,
    onFlipCamera: () -> Unit,
    onToggleScreenShare: () -> Unit,
    onToggleRecord: () -> Unit,
    onToggleHand: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenParticipants: () -> Unit,
    onLeave: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        tonalElevation = 6.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            UyghurAtlasBorderStrip()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DockControlButton(
                    icon = if (audioEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                    label = if (audioEnabled) "ئاۋاز" else "ئۈنسىز",
                    active = audioEnabled,
                    dangerWhenInactive = true,
                    activeColor = MaterialTheme.colorScheme.primary,
                    activeTint = MaterialTheme.colorScheme.onPrimary,
                    tag = "toggle_mic_button",
                    onClick = onToggleMic
                )

                DockControlButton(
                    icon = if (videoEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                    label = if (videoEnabled) "سىن" else "سىنسىز",
                    active = videoEnabled,
                    dangerWhenInactive = true,
                    activeColor = MaterialTheme.colorScheme.primary,
                    activeTint = MaterialTheme.colorScheme.onPrimary,
                    tag = "toggle_camera_button",
                    onClick = onToggleCamera
                )

                if (videoEnabled) {
                    DockControlButton(
                        icon = Icons.Filled.Cameraswitch,
                        label = "ئالماشتۇرۇش",
                        active = false,
                        tag = "flip_camera_button",
                        onClick = onFlipCamera
                    )
                }

                DockControlButton(
                    icon = if (screenSharing) Icons.Filled.StopScreenShare else Icons.Filled.ScreenShare,
                    label = if (screenSharing) "توختىتىش" else "ئېكران",
                    active = screenSharing,
                    activeColor = EmeraldLive,
                    activeTint = Color.White,
                    tag = "toggle_screenshare_button",
                    onClick = onToggleScreenShare
                )

                DockControlButton(
                    icon = Icons.Filled.FiberManualRecord,
                    label = if (recordingActive) "ساقلاش" else "خاتىرە",
                    active = recordingActive,
                    activeColor = CoralDanger,
                    activeTint = Color.White,
                    tag = "toggle_record_button",
                    onClick = onToggleRecord
                )

                DockControlButton(
                    icon = Icons.Filled.FrontHand,
                    label = "قول",
                    active = handRaised,
                    activeColor = AmberHand,
                    activeTint = Color.Black,
                    tag = "toggle_hand_button",
                    onClick = onToggleHand
                )

                DockControlButton(
                    icon = Icons.Filled.VolumeUp,
                    label = if (speakerphoneEnabled) "ياڭراتقۇ" else "قۇلاق",
                    active = speakerphoneEnabled,
                    activeColor = MaterialTheme.colorScheme.primary,
                    activeTint = MaterialTheme.colorScheme.onPrimary,
                    tag = "toggle_speaker_button",
                    onClick = onToggleSpeaker
                )

                // Chat button with count badge
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        onClick = onOpenChat,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .size(50.dp)
                            .testTag("open_chat_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            BadgedBox(
                                badge = {
                                    if (messageCount > 0) {
                                        Badge { Text(messageCount.coerceAtMost(99).toString()) }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Chat,
                                    contentDescription = "پاراڭلىشىش",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "پاراڭ",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Participants button with count badge
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        onClick = onOpenParticipants,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .size(50.dp)
                            .testTag("open_participants_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            BadgedBox(
                                badge = {
                                    Badge { Text(participantCount.toString()) }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Groups,
                                    contentDescription = "قاتناشقۇچىلار",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "كىشىلەر",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Leave Call
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Button(
                        onClick = onLeave,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = CoralDanger),
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("leave_meeting_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CallEnd,
                            contentDescription = "يىغىندىن چىقىش",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("چىقىش", style = MaterialTheme.typography.labelSmall, color = CoralDanger)
                }
            }
        }
    }
}

@Composable
private fun DockControlButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    dangerWhenInactive: Boolean = false,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    activeTint: Color = MaterialTheme.colorScheme.onPrimary,
    tag: String,
    onClick: () -> Unit
) {
    val bgColor = when {
        active -> activeColor
        dangerWhenInactive -> CoralDanger.copy(alpha = 0.22f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fgColor = when {
        active -> activeTint
        dangerWhenInactive -> CoralDanger
        else -> MaterialTheme.colorScheme.onSurface
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = bgColor,
            modifier = Modifier
                .size(50.dp)
                .testTag(tag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = fgColor,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatTimer(seconds: Long): String {
    val m = seconds / 60
    val s = seconds % 60
    return "%02d:%02d".format(m, s)
}
