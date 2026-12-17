package com.example.media

import android.content.Context
import android.media.AudioAttributes
import android.util.Log
import com.example.data.Participant
import com.example.data.WebRtcSignal
import com.example.util.LocalSecurityLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Manages real-time WebRTC audio & video PeerConnections using Firestore signaling.
 * Uses Unified Plan transceivers cleanly separated for Offerer vs Answerer, STUN+TURN ICE servers
 * for cellular/NAT traversal, ICE candidate buffering across signal reordering, and hardware AEC/NS.
 */
class WebRtcMeetingManager(
    context: Context,
    private val currentUserId: String,
    private val audioMonitor: AudioLevelMonitor,
    private val scope: CoroutineScope,
    private val onSendSignal: (targetUid: String, type: String, sessionId: String, sdp: String, sdpMid: String, sdpMLineIndex: Int) -> Unit,
    private val onDeleteSignal: (signalId: String) -> Unit,
    private val onPeerAudioConnected: () -> Unit,
    private val onStatusNotice: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ZerekWebRtcThread")
    }
    private val rtcDispatcher = executor.asCoroutineDispatcher()

    private val eglBase: EglBase = EglBase.create()
    val eglBaseContext: EglBase.Context get() = eglBase.eglBaseContext

    private var audioDeviceModule: JavaAudioDeviceModule? = null
    private var factory: PeerConnectionFactory? = null

    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var cameraCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null

    private val _localVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val localVideoTrack: StateFlow<VideoTrack?> = _localVideoTrack.asStateFlow()

    private val _remoteVideoTracks = MutableStateFlow<Map<String, VideoTrack>>(emptyMap())
    val remoteVideoTracks: StateFlow<Map<String, VideoTrack>> = _remoteVideoTracks.asStateFlow()

    private val _connectedPeerCount = MutableStateFlow(0)
    val connectedPeerCount: StateFlow<Int> = _connectedPeerCount.asStateFlow()

    private val _activePeerCount = MutableStateFlow(0)
    val activePeerCount: StateFlow<Int> = _activePeerCount.asStateFlow()

    private val peers = mutableMapOf<String, PeerSession>()
    private val processedSignalIds = mutableSetOf<String>()

    @Volatile
    private var released = false

    @Volatile
    private var micEnabled = true

    @Volatile
    private var hasMicPermission = false

    @Volatile
    private var videoEnabled = false

    @Volatile
    private var hasCameraPermission = false

    @Volatile
    private var useFrontCamera = true

    private data class PeerSession(
        val remoteUid: String,
        val peerConnection: PeerConnection,
        val isOfferer: Boolean,
        var sessionId: String,
        var audioTransceiver: RtpTransceiver? = null,
        var videoTransceiver: RtpTransceiver? = null,
        var remoteDescriptionSet: Boolean = false,
        var iceConnected: Boolean = false,
        var makingOffer: Boolean = false,
        var pendingOffer: Boolean = false,
        var answererFallbackScheduled: Boolean = false,
        val pendingRemoteCandidates: MutableList<IceCandidate> = mutableListOf()
    )

    companion object {
        private const val TAG = "WebRtcMeetingMgr"
        private const val MAX_WEBRTC_PEERS = 16
        private const val LOCAL_STREAM_ID = "zerek_local_stream"
        private const val LOCAL_AUDIO_TRACK_ID = "zerek_audio_0"
        private const val LOCAL_VIDEO_TRACK_ID = "zerek_video_0"
        private const val ANSWERER_FALLBACK_DELAY_MS = 2800L

        @Volatile
        private var factoryInitialized = false

        private val ICE_SERVERS = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer(),
            PeerConnection.IceServer.builder("stun:openrelay.metered.ca:80").createIceServer(),
            PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer(),
            PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer(),
            PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443?transport=tcp")
                .setUsername("openrelayproject")
                .setPassword("openrelayproject")
                .createIceServer()
        )
    }

    init {
        scope.launch(rtcDispatcher) {
            initializeFactoryInternal()
        }
    }

    private fun initializeFactoryInternal() {
        if (released || factory != null) return
        try {
            if (!factoryInitialized) {
                val initOptions = PeerConnectionFactory.InitializationOptions.builder(appContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
                PeerConnectionFactory.initialize(initOptions)
                factoryInitialized = true
            }

            val voiceAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

            val adm = JavaAudioDeviceModule.builder(appContext)
                .setAudioAttributes(voiceAttrs)
                .setUseHardwareAcousticEchoCanceler(true)
                .setUseHardwareNoiseSuppressor(true)
                .setSamplesReadyCallback { audioSamples ->
                    audioMonitor.updateLevelFromPcm(audioSamples.data, micEnabled && hasMicPermission)
                }
                .setAudioRecordErrorCallback(object : JavaAudioDeviceModule.AudioRecordErrorCallback {
                    override fun onWebRtcAudioRecordInitError(errorMessage: String?) {
                        LocalSecurityLogger.w(appContext, TAG, "AudioRecord init error: $errorMessage")
                    }

                    override fun onWebRtcAudioRecordStartError(
                        errorCode: JavaAudioDeviceModule.AudioRecordStartErrorCode?,
                        errorMessage: String?
                    ) {
                        LocalSecurityLogger.w(appContext, TAG, "AudioRecord start error ($errorCode): $errorMessage")
                    }

                    override fun onWebRtcAudioRecordError(errorMessage: String?) {
                        LocalSecurityLogger.w(appContext, TAG, "AudioRecord error: $errorMessage")
                    }
                })
                .setAudioTrackErrorCallback(object : JavaAudioDeviceModule.AudioTrackErrorCallback {
                    override fun onWebRtcAudioTrackInitError(errorMessage: String?) {
                        LocalSecurityLogger.w(appContext, TAG, "AudioTrack init error: $errorMessage")
                    }

                    override fun onWebRtcAudioTrackStartError(
                        errorCode: JavaAudioDeviceModule.AudioTrackStartErrorCode?,
                        errorMessage: String?
                    ) {
                        LocalSecurityLogger.w(appContext, TAG, "AudioTrack start error ($errorCode): $errorMessage")
                    }

                    override fun onWebRtcAudioTrackError(errorMessage: String?) {
                        LocalSecurityLogger.w(appContext, TAG, "AudioTrack error: $errorMessage")
                    }
                })
                .createAudioDeviceModule()

            audioDeviceModule = adm
            runCatching {
                adm.setSpeakerMute(false)
                adm.setMicrophoneMute(!(micEnabled && hasMicPermission))
            }

            val encoderFactory = DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true)
            val decoderFactory = DefaultVideoDecoderFactory(eglBase.eglBaseContext)

            factory = PeerConnectionFactory.builder()
                .setAudioDeviceModule(adm)
                .setVideoEncoderFactory(encoderFactory)
                .setVideoDecoderFactory(decoderFactory)
                .createPeerConnectionFactory()
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to initialize WebRTC factory", e)
            LocalSecurityLogger.e(appContext, TAG, "WebRTC init failed", e)
            onStatusNotice("ئاۋاز سىستېمىسىنى قوزغىتىشتا مەسىلە كۆرۈلدى.")
        }
    }

    fun updateLocalAudioState(enabled: Boolean, micPermissionGranted: Boolean) {
        scope.launch(rtcDispatcher) {
            if (released) return@launch
            initializeFactoryInternal()
            val prevPerm = hasMicPermission
            micEnabled = enabled
            hasMicPermission = micPermissionGranted

            if (micPermissionGranted && localAudioTrack == null) {
                ensureLocalAudioTrackCreated()
                if (!prevPerm) {
                    attachLocalAudioToExistingPeers()
                }
            }

            localAudioTrack?.setEnabled(enabled && micPermissionGranted)
            runCatching {
                audioDeviceModule?.setSpeakerMute(false)
                audioDeviceModule?.setMicrophoneMute(!(enabled && micPermissionGranted))
            }
            if (!enabled || !micPermissionGranted) {
                audioMonitor.resetLevel()
            }
        }
    }

    fun updateLocalVideoState(
        enabled: Boolean,
        cameraPermissionGranted: Boolean,
        frontCamera: Boolean
    ) {
        scope.launch(rtcDispatcher) {
            if (released) return@launch
            initializeFactoryInternal()
            val wantVideo = enabled && cameraPermissionGranted
            val cameraFlipped = useFrontCamera != frontCamera
            videoEnabled = enabled
            hasCameraPermission = cameraPermissionGranted
            useFrontCamera = frontCamera

            if (wantVideo) {
                if (_localVideoTrack.value == null) {
                    startLocalVideoInternal(frontCamera)
                    attachLocalVideoToExistingPeers(sendVideo = true)
                } else if (cameraFlipped) {
                    switchCameraInternal()
                }
            } else {
                if (_localVideoTrack.value != null) {
                    stopLocalVideoInternal()
                    attachLocalVideoToExistingPeers(sendVideo = false)
                }
            }
        }
    }

    fun syncParticipants(participants: List<Participant>) {
        scope.launch(rtcDispatcher) {
            if (released) return@launch
            initializeFactoryInternal()
            if (factory == null) return@launch

            val activeRemotes = participants
                .filter { it.uid.isNotBlank() && it.uid != currentUserId }
                .take(MAX_WEBRTC_PEERS)
            val desiredUids = activeRemotes.map { it.uid }.toSet()

            // Remove peers who left
            val staleUids = peers.keys.filter { it !in desiredUids }
            staleUids.forEach { closePeerInternal(it) }

            // Create connections for new peers
            activeRemotes.forEach { participant ->
                if (!peers.containsKey(participant.uid)) {
                    val isOfferer = currentUserId < participant.uid
                    if (isOfferer) {
                        val session = createPeerSessionInternal(
                            remoteUid = participant.uid,
                            isOfferer = true,
                            addOutboundTransceivers = true
                        )
                        if (session != null) {
                            createAndSendOfferInternal(session, iceRestart = false)
                        }
                    } else {
                        val session = createPeerSessionInternal(
                            remoteUid = participant.uid,
                            isOfferer = false,
                            addOutboundTransceivers = false
                        )
                        if (session != null) {
                            scheduleAnswererFallbackOffer(session)
                        }
                    }
                }
            }
            updatePeerCounters()
        }
    }

    private fun scheduleAnswererFallbackOffer(session: PeerSession) {
        if (session.answererFallbackScheduled) return
        session.answererFallbackScheduled = true
        val targetUid = session.remoteUid
        scope.launch(rtcDispatcher) {
            delay(ANSWERER_FALLBACK_DELAY_MS)
            if (released) return@launch
            val current = peers[targetUid] ?: return@launch
            if (current === session &&
                !current.remoteDescriptionSet &&
                !current.makingOffer &&
                current.peerConnection.signalingState() == PeerConnection.SignalingState.STABLE
            ) {
                ensurePeerTransceiversForOffer(current)
                createAndSendOfferInternal(current, iceRestart = false)
            }
        }
    }

    fun onSignalsReceived(signals: List<WebRtcSignal>) {
        if (signals.isEmpty()) return
        scope.launch(rtcDispatcher) {
            if (released) return@launch
            initializeFactoryInternal()

            for (signal in signals) {
                if (signal.id.isNotBlank()) {
                    if (!processedSignalIds.add(signal.id)) continue
                    onDeleteSignal(signal.id)
                }
                if (signal.senderUid.isBlank() || signal.senderUid == currentUserId) continue

                when (signal.type) {
                    "offer" -> handleOfferInternal(signal)
                    "answer" -> handleAnswerInternal(signal)
                    "ice" -> handleIceCandidateInternal(signal)
                    "bye" -> {
                        val existing = peers[signal.senderUid]
                        if (existing != null &&
                            (existing.sessionId.isEmpty() || existing.sessionId == signal.sessionId)
                        ) {
                            closePeerInternal(signal.senderUid)
                        }
                    }
                }
            }
        }
    }

    private fun ensureLocalAudioTrackCreated() {
        val f = factory ?: return
        if (localAudioTrack != null) return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
        }
        val src = f.createAudioSource(constraints)
        val track = f.createAudioTrack(LOCAL_AUDIO_TRACK_ID, src)
        track.setEnabled(micEnabled && hasMicPermission)
        audioSource = src
        localAudioTrack = track
    }

    private fun startLocalVideoInternal(frontCamera: Boolean) {
        val f = factory ?: return
        try {
            val capturer = createCameraCapturer(frontCamera) ?: return
            val textureHelper = SurfaceTextureHelper.create("ZerekCaptureThread", eglBase.eglBaseContext)
            val vSource = f.createVideoSource(capturer.isScreencast)
            capturer.initialize(textureHelper, appContext, vSource.capturerObserver)
            capturer.startCapture(640, 480, 24)
            val track = f.createVideoTrack(LOCAL_VIDEO_TRACK_ID, vSource)
            track.setEnabled(true)

            cameraCapturer = capturer
            surfaceTextureHelper = textureHelper
            videoSource = vSource
            _localVideoTrack.value = track
        } catch (e: Exception) {
            LocalSecurityLogger.w(appContext, TAG, "Unable to start WebRTC video capturer: ${e.message}")
            stopLocalVideoInternal()
        }
    }

    private fun switchCameraInternal() {
        val capturer = cameraCapturer ?: return
        try {
            capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                override fun onCameraSwitchDone(isFrontCamera: Boolean) {
                    useFrontCamera = isFrontCamera
                }

                override fun onCameraSwitchError(errorDescription: String?) {
                    LocalSecurityLogger.w(appContext, TAG, "Camera switch error: $errorDescription")
                }
            })
        } catch (_: Exception) {
        }
    }

    private fun stopLocalVideoInternal() {
        _localVideoTrack.value?.setEnabled(false)
        _localVideoTrack.value = null
        try {
            cameraCapturer?.stopCapture()
        } catch (_: Exception) {
        }
        try {
            cameraCapturer?.dispose()
        } catch (_: Exception) {
        }
        cameraCapturer = null
        try {
            videoSource?.dispose()
        } catch (_: Exception) {
        }
        videoSource = null
        try {
            surfaceTextureHelper?.dispose()
        } catch (_: Exception) {
        }
        surfaceTextureHelper = null
    }

    private fun createCameraCapturer(front: Boolean): CameraVideoCapturer? {
        val enumerator = Camera2Enumerator(appContext)
        val devices = enumerator.deviceNames
        val preferred = devices.firstOrNull {
            if (front) enumerator.isFrontFacing(it) else enumerator.isBackFacing(it)
        } ?: devices.firstOrNull() ?: return null
        return enumerator.createCapturer(preferred, object : CameraVideoCapturer.CameraEventsHandler {
            override fun onCameraError(errorDescription: String?) {
                LocalSecurityLogger.w(appContext, TAG, "Camera error: $errorDescription")
            }

            override fun onCameraDisconnected() {}
            override fun onCameraFreezed(errorDescription: String?) {}
            override fun onCameraOpening(cameraName: String?) {}
            override fun onFirstFrameAvailable() {}
            override fun onCameraClosed() {}
        })
    }

    private fun attachLocalAudioToExistingPeers() {
        val track = localAudioTrack ?: return
        peers.values.toList().forEach { session ->
            val transceiver = session.audioTransceiver
                ?: session.peerConnection.transceivers.firstOrNull {
                    it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO
                }?.also { session.audioTransceiver = it }
            if (transceiver != null) {
                runCatching {
                    transceiver.sender.setTrack(track, false)
                    transceiver.direction = RtpTransceiver.RtpTransceiverDirection.SEND_RECV
                }
                if (session.isOfferer || session.remoteDescriptionSet) {
                    createAndSendOfferInternal(session, iceRestart = false)
                }
            } else if (session.isOfferer) {
                ensurePeerTransceiversForOffer(session)
                createAndSendOfferInternal(session, iceRestart = false)
            }
        }
    }

    private fun attachLocalVideoToExistingPeers(sendVideo: Boolean) {
        val track = if (sendVideo) _localVideoTrack.value else null
        peers.values.toList().forEach { session ->
            val transceiver = session.videoTransceiver
                ?: session.peerConnection.transceivers.firstOrNull {
                    it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO
                }?.also { session.videoTransceiver = it }
            if (transceiver != null) {
                runCatching {
                    transceiver.sender.setTrack(track, false)
                    transceiver.direction = if (track != null) {
                        RtpTransceiver.RtpTransceiverDirection.SEND_RECV
                    } else {
                        RtpTransceiver.RtpTransceiverDirection.RECV_ONLY
                    }
                }
                if (session.isOfferer || session.remoteDescriptionSet) {
                    createAndSendOfferInternal(session, iceRestart = false)
                }
            } else if (session.isOfferer && track != null) {
                ensurePeerTransceiversForOffer(session)
                createAndSendOfferInternal(session, iceRestart = false)
            }
        }
    }

    private fun ensurePeerTransceiversForOffer(session: PeerSession) {
        val pc = session.peerConnection
        if (session.audioTransceiver == null) {
            session.audioTransceiver = pc.transceivers.firstOrNull {
                it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO
            } ?: if (localAudioTrack != null) {
                pc.addTransceiver(
                    localAudioTrack,
                    RtpTransceiver.RtpTransceiverInit(
                        RtpTransceiver.RtpTransceiverDirection.SEND_RECV,
                        listOf(LOCAL_STREAM_ID)
                    )
                )
            } else {
                pc.addTransceiver(
                    MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO,
                    RtpTransceiver.RtpTransceiverInit(
                        RtpTransceiver.RtpTransceiverDirection.RECV_ONLY,
                        listOf(LOCAL_STREAM_ID)
                    )
                )
            }
        }
        if (session.videoTransceiver == null) {
            val currentVideo = _localVideoTrack.value
            session.videoTransceiver = pc.transceivers.firstOrNull {
                it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO
            } ?: if (currentVideo != null) {
                pc.addTransceiver(
                    currentVideo,
                    RtpTransceiver.RtpTransceiverInit(
                        RtpTransceiver.RtpTransceiverDirection.SEND_RECV,
                        listOf(LOCAL_STREAM_ID)
                    )
                )
            } else {
                pc.addTransceiver(
                    MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO,
                    RtpTransceiver.RtpTransceiverInit(
                        RtpTransceiver.RtpTransceiverDirection.RECV_ONLY,
                        listOf(LOCAL_STREAM_ID)
                    )
                )
            }
        }
        if (session.sessionId.isEmpty()) {
            session.sessionId = UUID.randomUUID().toString().replace("-", "").take(16)
        }
    }

    private fun createPeerSessionInternal(
        remoteUid: String,
        isOfferer: Boolean,
        addOutboundTransceivers: Boolean
    ): PeerSession? {
        val f = factory ?: return null
        if (hasMicPermission && localAudioTrack == null) {
            ensureLocalAudioTrackCreated()
        }

        val rtcConfig = PeerConnection.RTCConfiguration(ICE_SERVERS).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.BALANCED
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.ENABLED
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            iceCandidatePoolSize = 2
        }

        var sessionRef: PeerSession? = null
        val observer = object : PeerConnection.Observer {
            override fun onSignalingChange(newState: PeerConnection.SignalingState?) {}

            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                scope.launch(rtcDispatcher) {
                    val s = sessionRef ?: return@launch
                    val connected = newState == PeerConnection.IceConnectionState.CONNECTED ||
                        newState == PeerConnection.IceConnectionState.COMPLETED
                    val wasConnected = s.iceConnected
                    s.iceConnected = connected
                    updatePeerCounters()

                    if (connected && !wasConnected) {
                        enableRemoteAudioReceivers(s.peerConnection)
                        runCatching { audioDeviceModule?.setSpeakerMute(false) }
                        onPeerAudioConnected()
                    }

                    if (newState == PeerConnection.IceConnectionState.FAILED && s.isOfferer && !released) {
                        LocalSecurityLogger.w(appContext, TAG, "ICE failed for $remoteUid; restarting ICE")
                        ensurePeerTransceiversForOffer(s)
                        createAndSendOfferInternal(s, iceRestart = true)
                    }
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}

            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate == null || released) return
                scope.launch(rtcDispatcher) {
                    val s = sessionRef ?: return@launch
                    if (s.sessionId.isEmpty()) {
                        s.sessionId = UUID.randomUUID().toString().replace("-", "").take(16)
                    }
                    onSendSignal(
                        remoteUid,
                        "ice",
                        s.sessionId,
                        candidate.sdp,
                        candidate.sdpMid ?: "",
                        candidate.sdpMLineIndex
                    )
                }
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}

            override fun onAddStream(stream: MediaStream?) {
                stream?.audioTracks?.forEach { track ->
                    track.setEnabled(true)
                    track.setVolume(1.0)
                }
                val videoTrack = stream?.videoTracks?.firstOrNull()
                if (videoTrack != null) {
                    scope.launch(rtcDispatcher) {
                        _remoteVideoTracks.value = _remoteVideoTracks.value + (remoteUid to videoTrack)
                    }
                }
            }

            override fun onRemoveStream(stream: MediaStream?) {
                scope.launch(rtcDispatcher) {
                    _remoteVideoTracks.value = _remoteVideoTracks.value - remoteUid
                }
            }

            override fun onDataChannel(dataChannel: DataChannel?) {}
            override fun onRenegotiationNeeded() {}

            override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) {
                val track = receiver?.track() ?: return
                if (track is AudioTrack) {
                    track.setEnabled(true)
                    track.setVolume(1.0)
                    runCatching { audioDeviceModule?.setSpeakerMute(false) }
                } else if (track is VideoTrack) {
                    track.setEnabled(true)
                    scope.launch(rtcDispatcher) {
                        _remoteVideoTracks.value = _remoteVideoTracks.value + (remoteUid to track)
                    }
                }
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track() ?: return
                if (track is AudioTrack) {
                    track.setEnabled(true)
                    track.setVolume(1.0)
                    runCatching { audioDeviceModule?.setSpeakerMute(false) }
                } else if (track is VideoTrack) {
                    track.setEnabled(true)
                    scope.launch(rtcDispatcher) {
                        _remoteVideoTracks.value = _remoteVideoTracks.value + (remoteUid to track)
                    }
                }
            }
        }

        val pc = f.createPeerConnection(rtcConfig, observer) ?: return null
        val initialSessionId = if (addOutboundTransceivers) {
            UUID.randomUUID().toString().replace("-", "").take(16)
        } else {
            ""
        }

        val session = PeerSession(
            remoteUid = remoteUid,
            peerConnection = pc,
            isOfferer = isOfferer,
            sessionId = initialSessionId
        )
        sessionRef = session
        if (addOutboundTransceivers) {
            ensurePeerTransceiversForOffer(session)
        }
        peers[remoteUid] = session
        updatePeerCounters()
        return session
    }

    private fun enableRemoteAudioReceivers(pc: PeerConnection) {
        pc.receivers.forEach { receiver ->
            val track = receiver.track()
            if (track is AudioTrack) {
                track.setEnabled(true)
                track.setVolume(1.0)
            }
        }
    }

    private fun createAndSendOfferInternal(session: PeerSession, iceRestart: Boolean) {
        if (released) return
        ensurePeerTransceiversForOffer(session)
        if (session.makingOffer) {
            session.pendingOffer = true
            return
        }
        session.makingOffer = true
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
            if (iceRestart) {
                mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
            }
        }
        session.peerConnection.createOffer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc == null || released) {
                    scope.launch(rtcDispatcher) { finishOfferFlag(session) }
                    return
                }
                session.peerConnection.setLocalDescription(object : SdpObserver {
                    override fun onCreateSuccess(p0: SessionDescription?) {}
                    override fun onSetSuccess() {
                        scope.launch(rtcDispatcher) {
                            onSendSignal(
                                session.remoteUid,
                                "offer",
                                session.sessionId,
                                desc.description,
                                "",
                                0
                            )
                            finishOfferFlag(session)
                        }
                    }

                    override fun onCreateFailure(error: String?) {}
                    override fun onSetFailure(error: String?) {
                        scope.launch(rtcDispatcher) { finishOfferFlag(session) }
                    }
                }, desc)
            }

            override fun onSetSuccess() {}
            override fun onCreateFailure(error: String?) {
                scope.launch(rtcDispatcher) { finishOfferFlag(session) }
            }

            override fun onSetFailure(error: String?) {}
        }, constraints)
    }

    private fun finishOfferFlag(session: PeerSession) {
        session.makingOffer = false
        if (session.pendingOffer && !released) {
            session.pendingOffer = false
            createAndSendOfferInternal(session, iceRestart = false)
        }
    }

    private fun handleOfferInternal(signal: WebRtcSignal) {
        val remoteUid = signal.senderUid
        var session = peers[remoteUid]

        // If the remote peer restarted and started a brand new sessionId while we already had
        // a completed/disconnected session under an old sessionId, recreate cleanly so audio resumes.
        if (session != null &&
            session.remoteDescriptionSet &&
            session.sessionId.isNotEmpty() &&
            session.sessionId != signal.sessionId
        ) {
            val savedCandidates = session.pendingRemoteCandidates.toList()
            closePeerInternal(remoteUid)
            session = createPeerSessionInternal(
                remoteUid = remoteUid,
                isOfferer = currentUserId < remoteUid,
                addOutboundTransceivers = false
            )?.also { fresh ->
                fresh.pendingRemoteCandidates.addAll(savedCandidates)
            }
        } else if (session == null) {
            session = createPeerSessionInternal(
                remoteUid = remoteUid,
                isOfferer = currentUserId < remoteUid,
                addOutboundTransceivers = false
            )
        }
        val activeSession = session ?: return

        val isPolite = currentUserId > remoteUid
        val offerCollision = activeSession.makingOffer ||
            activeSession.peerConnection.signalingState() != PeerConnection.SignalingState.STABLE

        if (offerCollision && !isPolite) {
            return
        }

        if (activeSession.sessionId.isEmpty()) {
            activeSession.sessionId = signal.sessionId
        } else if (activeSession.sessionId != signal.sessionId) {
            activeSession.sessionId = signal.sessionId
            activeSession.remoteDescriptionSet = false
        }

        val applyOffer = {
            val remoteSdp = SessionDescription(SessionDescription.Type.OFFER, signal.sdp)
            activeSession.peerConnection.setRemoteDescription(object : SdpObserver {
                override fun onCreateSuccess(p0: SessionDescription?) {}
                override fun onSetSuccess() {
                    scope.launch(rtcDispatcher) {
                        activeSession.remoteDescriptionSet = true
                        bindAnswerTransceivers(activeSession)
                        flushPendingIceCandidates(activeSession)
                        createAndSendAnswerInternal(activeSession)
                    }
                }

                override fun onCreateFailure(error: String?) {}
                override fun onSetFailure(error: String?) {
                    LocalSecurityLogger.w(appContext, TAG, "setRemoteDescription(offer) failed: $error")
                }
            }, remoteSdp)
        }

        if (offerCollision) {
            val rollback = SessionDescription(SessionDescription.Type.ROLLBACK, "")
            activeSession.peerConnection.setLocalDescription(object : SdpObserver {
                override fun onCreateSuccess(p0: SessionDescription?) {}
                override fun onSetSuccess() {
                    scope.launch(rtcDispatcher) { applyOffer() }
                }

                override fun onCreateFailure(error: String?) {}
                override fun onSetFailure(error: String?) {
                    scope.launch(rtcDispatcher) { applyOffer() }
                }
            }, rollback)
        } else {
            applyOffer()
        }
    }

    /**
     * Binds local audio and video tracks directly onto the Unified Plan transceivers created by
     * setRemoteDescription(offer) so two-way audio works even when the Answerer did not add
     * outbound transceivers beforehand.
     */
    private fun bindAnswerTransceivers(session: PeerSession) {
        if (hasMicPermission && localAudioTrack == null) {
            ensureLocalAudioTrackCreated()
        }
        val pc = session.peerConnection
        val audioT = pc.transceivers.firstOrNull {
            it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO
        }
        val videoT = pc.transceivers.firstOrNull {
            it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO
        }
        session.audioTransceiver = audioT
        session.videoTransceiver = videoT

        if (audioT != null) {
            val track = localAudioTrack
            runCatching {
                if (track != null) {
                    audioT.sender.setTrack(track, false)
                    audioT.direction = RtpTransceiver.RtpTransceiverDirection.SEND_RECV
                } else {
                    audioT.direction = RtpTransceiver.RtpTransceiverDirection.RECV_ONLY
                }
            }
        }
        if (videoT != null) {
            val vTrack = _localVideoTrack.value
            runCatching {
                if (vTrack != null) {
                    videoT.sender.setTrack(vTrack, false)
                    videoT.direction = RtpTransceiver.RtpTransceiverDirection.SEND_RECV
                } else {
                    videoT.direction = RtpTransceiver.RtpTransceiverDirection.RECV_ONLY
                }
            }
        }
        enableRemoteAudioReceivers(pc)
    }

    private fun createAndSendAnswerInternal(session: PeerSession) {
        if (released) return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }
        session.peerConnection.createAnswer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc == null || released) return
                session.peerConnection.setLocalDescription(object : SdpObserver {
                    override fun onCreateSuccess(p0: SessionDescription?) {}
                    override fun onSetSuccess() {
                        scope.launch(rtcDispatcher) {
                            onSendSignal(
                                session.remoteUid,
                                "answer",
                                session.sessionId,
                                desc.description,
                                "",
                                0
                            )
                        }
                    }

                    override fun onCreateFailure(error: String?) {}
                    override fun onSetFailure(error: String?) {
                        LocalSecurityLogger.w(appContext, TAG, "setLocalDescription(answer) failed: $error")
                    }
                }, desc)
            }

            override fun onSetSuccess() {}
            override fun onCreateFailure(error: String?) {
                LocalSecurityLogger.w(appContext, TAG, "createAnswer failed: $error")
            }

            override fun onSetFailure(error: String?) {}
        }, constraints)
    }

    private fun handleAnswerInternal(signal: WebRtcSignal) {
        val session = peers[signal.senderUid] ?: return
        if (session.peerConnection.signalingState() != PeerConnection.SignalingState.HAVE_LOCAL_OFFER) {
            return
        }
        session.sessionId = signal.sessionId
        val remoteSdp = SessionDescription(SessionDescription.Type.ANSWER, signal.sdp)
        session.peerConnection.setRemoteDescription(object : SdpObserver {
            override fun onCreateSuccess(p0: SessionDescription?) {}
            override fun onSetSuccess() {
                scope.launch(rtcDispatcher) {
                    session.remoteDescriptionSet = true
                    enableRemoteAudioReceivers(session.peerConnection)
                    flushPendingIceCandidates(session)
                }
            }

            override fun onCreateFailure(error: String?) {}
            override fun onSetFailure(error: String?) {
                LocalSecurityLogger.w(appContext, TAG, "setRemoteDescription(answer) failed: $error")
            }
        }, remoteSdp)
    }

    private fun handleIceCandidateInternal(signal: WebRtcSignal) {
        val candidate = IceCandidate(
            signal.sdpMid,
            signal.sdpMLineIndex.toInt(),
            signal.sdp
        )
        val session = peers[signal.senderUid]
            ?: createPeerSessionInternal(
                remoteUid = signal.senderUid,
                isOfferer = currentUserId < signal.senderUid,
                addOutboundTransceivers = false
            )
            ?: return

        if (session.remoteDescriptionSet &&
            (session.sessionId.isEmpty() || session.sessionId == signal.sessionId)
        ) {
            session.peerConnection.addIceCandidate(candidate)
        } else {
            session.pendingRemoteCandidates.add(candidate)
        }
    }

    private fun flushPendingIceCandidates(session: PeerSession) {
        if (session.pendingRemoteCandidates.isEmpty()) return
        val copy = session.pendingRemoteCandidates.toList()
        session.pendingRemoteCandidates.clear()
        copy.forEach { session.peerConnection.addIceCandidate(it) }
    }

    private fun closePeerInternal(remoteUid: String) {
        val session = peers.remove(remoteUid) ?: return
        _remoteVideoTracks.value = _remoteVideoTracks.value - remoteUid
        try {
            session.peerConnection.close()
        } catch (_: Exception) {
        }
        try {
            session.peerConnection.dispose()
        } catch (_: Exception) {
        }
        updatePeerCounters()
    }

    private fun updatePeerCounters() {
        _activePeerCount.value = peers.size
        _connectedPeerCount.value = peers.values.count { it.iceConnected }
    }

    fun release() {
        if (released) return
        released = true
        val peerIds = peers.keys.toList()
        executor.execute {
            peerIds.forEach { remoteUid ->
                val session = peers.remove(remoteUid)
                if (session != null) {
                    runCatching {
                        onSendSignal(remoteUid, "bye", session.sessionId, "", "", 0)
                    }
                    runCatching { session.peerConnection.close() }
                    runCatching { session.peerConnection.dispose() }
                }
            }
            _remoteVideoTracks.value = emptyMap()
            _connectedPeerCount.value = 0
            _activePeerCount.value = 0

            stopLocalVideoInternal()
            runCatching { localAudioTrack?.dispose() }
            localAudioTrack = null
            runCatching { audioSource?.dispose() }
            audioSource = null
            runCatching { audioDeviceModule?.release() }
            audioDeviceModule = null
            runCatching { factory?.dispose() }
            factory = null
            runCatching { eglBase.release() }
            executor.shutdown()
        }
    }
}

