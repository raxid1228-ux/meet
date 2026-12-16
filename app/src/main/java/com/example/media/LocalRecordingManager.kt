package com.example.media

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import com.example.util.LocalSecurityLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RecordingResult(
    val fileName: String,
    val durationSeconds: Long,
    val fileSizeBytes: Long
)

/**
 * Manages on-device meeting recordings strictly within app-private filesDir/recordings/
 * with path-traversal validation and zero broad storage permissions.
 */
class LocalRecordingManager(private val context: Context) {
    companion object {
        private const val RECORDINGS_DIR = "recordings"
        private const val TAG = "RecordingManager"
        private val SAFE_FILENAME = Regex("^[a-zA-Z0-9_\\-]+\\.(m4a|mp4)$")

        fun isValidFileName(name: String): Boolean = SAFE_FILENAME.matches(name)
    }

    private var recorder: MediaRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activeFile: File? = null
    private var startEpochMs: Long = 0L

    private val _playingFileName = MutableStateFlow<String?>(null)
    val playingFileName: StateFlow<String?> = _playingFileName.asStateFlow()

    private fun recordingsDir(): File {
        val dir = File(context.applicationContext.filesDir, RECORDINGS_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun resolveSafeFile(fileName: String): File? {
        if (!isValidFileName(fileName)) return null
        val dir = recordingsDir()
        val candidate = File(dir, fileName)
        return try {
            val dirCanon = dir.canonicalPath
            val fileCanon = candidate.canonicalPath
            if (fileCanon.startsWith("$dirCanon${File.separator}")) candidate else null
        } catch (_: Exception) {
            null
        }
    }

    fun startRecording(meetingCode: String): Result<String> {
        stopRecordingInternal()
        val sanitizedCode = meetingCode.replace(Regex("[^a-zA-Z0-9_\\-]"), "").take(16).ifBlank { "meet" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "rec_${sanitizedCode}_$stamp.m4a"
        val outFile = resolveSafeFile(fileName)
            ?: return Result.failure(IllegalArgumentException("UYGHUR_MSG:خاتىرە ھۆججەت نامى ئىناۋەتسىز."))

        return try {
            val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context.applicationContext)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(96000)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            activeFile = outFile
            startEpochMs = System.currentTimeMillis()
            LocalSecurityLogger.logEvent(context, "INFO", TAG, "Started local recording: $fileName")
            Result.success(fileName)
        } catch (e: Exception) {
            LocalSecurityLogger.logEvent(context, "ERROR", TAG, "Failed to start recording: ${e.javaClass.simpleName}")
            try {
                outFile.delete()
            } catch (_: Exception) {
            }
            stopRecordingInternal()
            Result.failure(IllegalStateException("UYGHUR_MSG:ئاۋاز خاتىرىلەشنى باشلىغىلى بولمىدى. مىكروفون رۇخسىتىنى تەكشۈرۈڭ.", e))
        }
    }

    fun stopRecording(): RecordingResult? {
        val file = activeFile ?: return null
        val durationSec = ((System.currentTimeMillis() - startEpochMs) / 1000L).coerceAtLeast(1L)
        stopRecordingInternal()
        if (!file.exists()) return null
        val sizeBytes = file.length().coerceAtLeast(0L)
        LocalSecurityLogger.logEvent(context, "INFO", TAG, "Stopped local recording: ${file.name} (${durationSec}s)")
        return RecordingResult(
            fileName = file.name,
            durationSeconds = durationSec,
            fileSizeBytes = sizeBytes
        )
    }

    private fun stopRecordingInternal() {
        try {
            recorder?.stop()
        } catch (_: Exception) {
        }
        try {
            recorder?.reset()
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        activeFile = null
    }

    fun togglePlayback(fileName: String): Result<Boolean> {
        if (_playingFileName.value == fileName) {
            stopPlayback()
            return Result.success(false)
        }
        stopPlayback()
        val file = resolveSafeFile(fileName)
        if (file == null || !file.exists() || file.length() == 0L) {
            return Result.failure(IllegalStateException("UYGHUR_MSG:خاتىرە ھۆججىتى بۇ ئۈسكۈنىدە تېپىلمىدى."))
        }
        return try {
            val player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    stopPlayback()
                }
                prepare()
                start()
            }
            mediaPlayer = player
            _playingFileName.value = fileName
            Result.success(true)
        } catch (e: Exception) {
            stopPlayback()
            Result.failure(IllegalStateException("UYGHUR_MSG:خاتىرىنى قويغىلى بولمىدى.", e))
        }
    }

    fun stopPlayback() {
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        _playingFileName.value = null
    }

    fun deleteFile(fileName: String): Boolean {
        if (_playingFileName.value == fileName) {
            stopPlayback()
        }
        val file = resolveSafeFile(fileName) ?: return false
        return if (file.exists()) file.delete() else true
    }

    fun fileExists(fileName: String): Boolean {
        val file = resolveSafeFile(fileName) ?: return false
        return file.exists() && file.length() > 0L
    }

    fun release() {
        stopRecordingInternal()
        stopPlayback()
    }
}
