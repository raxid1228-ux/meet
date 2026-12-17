package com.example.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

/**
 * Manages AudioManager voice-communication routing (AudioFocus, speakerphone / earpiece / Bluetooth
 * on Android 12+ and legacy devices) and computes live microphone RMS levels from WebRTC PCM samples
 * without opening a competing AudioRecord instance.
 */
class AudioLevelMonitor(context: Context) {
    private val audioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _level = MutableStateFlow(0)
    val level: StateFlow<Int> = _level.asStateFlow()

    private val _speakerphoneEnabled = MutableStateFlow(true)
    val speakerphoneEnabled: StateFlow<Boolean> = _speakerphoneEnabled.asStateFlow()

    private var audioFocusRequest: AudioFocusRequest? = null
    private var lastSampleEmitMs = 0L

    @Suppress("DEPRECATION")
    private val legacyFocusListener = AudioManager.OnAudioFocusChangeListener { }

    fun configureForMeeting(speakerphone: Boolean) {
        requestVoiceAudioFocus()
        setSpeakerphone(speakerphone)
    }

    fun setSpeakerphone(enabled: Boolean) {
        _speakerphoneEnabled.value = enabled
        val manager = audioManager ?: return
        try {
            manager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = manager.availableCommunicationDevices
                if (enabled) {
                    val speaker = devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    if (speaker != null) {
                        val routed = manager.setCommunicationDevice(speaker)
                        if (!routed) {
                            @Suppress("DEPRECATION")
                            manager.isSpeakerphoneOn = true
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        manager.isSpeakerphoneOn = true
                    }
                } else {
                    val preferredNonSpeaker = devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                    if (preferredNonSpeaker != null) {
                        manager.setCommunicationDevice(preferredNonSpeaker)
                    } else {
                        manager.clearCommunicationDevice()
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                manager.isSpeakerphoneOn = enabled
            }
        } catch (_: Exception) {
        }
    }

    /**
     * Computes normalized RMS audio level (0..100) from WebRTC 16-bit little-endian PCM bytes.
     */
    fun updateLevelFromPcm(pcmBytes: ByteArray, micEnabled: Boolean) {
        if (!micEnabled) {
            if (_level.value != 0) _level.value = 0
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastSampleEmitMs < 150L) return
        lastSampleEmitMs = now

        val sampleCount = pcmBytes.size / 2
        if (sampleCount <= 0) return

        var sum = 0.0
        var i = 0
        while (i + 1 < pcmBytes.size) {
            val low = pcmBytes[i].toInt() and 0xFF
            val high = pcmBytes[i + 1].toInt()
            val sample = ((high shl 8) or low).toShort().toDouble()
            sum += sample * sample
            i += 2
        }
        val rms = sqrt(sum / sampleCount)
        val normalized = ((rms / 2800.0) * 100.0).toInt().coerceIn(0, 100)
        _level.value = normalized
    }

    fun resetLevel() {
        _level.value = 0
    }

    private fun requestVoiceAudioFocus() {
        val manager = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener(legacyFocusListener)
                    .build()
                audioFocusRequest = req
                manager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                manager.requestAudioFocus(
                    legacyFocusListener,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN
                )
            }
        } catch (_: Exception) {
        }
    }

    fun release() {
        _level.value = 0
        val manager = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                manager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                manager.isSpeakerphoneOn = false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { manager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                manager.abandonAudioFocus(legacyFocusListener)
            }
            manager.mode = AudioManager.MODE_NORMAL
        } catch (_: Exception) {
        }
    }
}
