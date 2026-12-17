package com.example

import com.example.data.ChatMessage
import com.example.data.LocalRecording
import com.example.data.Meeting
import com.example.data.MeetingRepository
import com.example.data.Participant
import com.example.data.RecentMeeting
import com.example.data.UserProfile
import com.example.data.WebRtcSignal
import com.example.data.toUyghurErrorMessage
import com.example.media.LocalRecordingManager
import com.example.util.LocalSecurityLogger
import com.google.firebase.firestore.FirebaseFirestoreException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ZerekMeetingUnitTest {

    @Test
    fun meeting_code_generation_and_normalization_work() {
        val code = MeetingRepository.generateMeetingCode()
        assertTrue(code.startsWith("ZRK"))
        assertEquals(8, code.length)
        assertEquals("ZRK48AB", MeetingRepository.normalizeCode("  zrk-48ab  "))
    }

    @Test
    fun recording_filename_validation_blocks_path_traversal() {
        assertFalse(LocalRecordingManager.isValidFileName("../../etc/passwd.m4a"))
        assertFalse(LocalRecordingManager.isValidFileName("bad/file.m4a"))
        assertFalse(LocalRecordingManager.isValidFileName("script.sh"))
        assertTrue(LocalRecordingManager.isValidFileName("rec_ZRK123_20261216.m4a"))
        assertTrue(LocalRecordingManager.isValidFileName("rec_ZRK123_20261216.mp4"))
    }

    @Test
    fun local_security_logger_scrubs_emails_and_secrets_on_disk() {
        val tempDir = Files.createTempDirectory("zerek_logs_test").toFile()
        try {
            LocalSecurityLogger.writeSanitizedEntry(
                dir = tempDir,
                level = "WARN",
                tag = "AuthTest",
                message = "User test.user@gmail.com failed with token=secret_abc_999"
            )
            val logFile = File(tempDir, "zerek_yighin.log")
            assertTrue(logFile.exists())
            val content = logFile.readText()
            assertFalse(content.contains("test.user@gmail.com"))
            assertFalse(content.contains("secret_abc_999"))
            assertTrue(content.contains("[EMAIL_REDACTED]"))
            assertTrue(content.contains("token=[REDACTED]"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun firestore_errors_map_to_pure_uyghur_messages() {
        val permMsg = com.example.data.mapFirestoreCodeNameToUyghur("PERMISSION_DENIED")!!
        assertTrue(permMsg.contains("رۇخسەت"))
        assertFalse(permMsg.contains("Exception"))

        val notFoundMsg = com.example.data.mapFirestoreCodeNameToUyghur("NOT_FOUND")!!
        assertTrue(notFoundMsg.contains("تېپىلمىدى"))

        val custom = IllegalStateException("UYGHUR_MSG:بۇ يىغىن ئاخىرلاشقان.")
        assertEquals("بۇ يىغىن ئاخىرلاشقان.", custom.toUyghurErrorMessage())

        val fallback = RuntimeException("raw internal stack detail").toUyghurErrorMessage()
        assertFalse(fallback.contains("raw internal stack detail"))
        assertTrue(fallback.contains("مەشغۇلاتنى"))
    }

    @Test
    fun firestore_data_models_have_500_capacity_and_safe_defaults() {
        val meeting = Meeting()
        assertEquals(500L, meeting.maxParticipants)
        assertEquals("active", meeting.status)
        assertEquals("", UserProfile().userId)
        assertEquals("participant", RecentMeeting().role)
        assertEquals(0L, LocalRecording().durationSeconds)
        assertEquals(0L, Participant().audioLevel)
        assertEquals("", ChatMessage().text)
    }

    @Test
    fun uyghur_strings_and_rtl_theme_resources_exist() {
        val stringsXml = File("src/main/res/values/strings.xml").let {
            if (it.exists()) it else File("app/src/main/res/values/strings.xml")
        }
        val content = stringsXml.readText()
        assertTrue(content.contains("زېرەك يىغىن"))
        assertTrue(content.contains("زېرەك يۇمشاق دېتال گۇرۇپپىسى"))

        val themeKt = File("src/main/java/com/example/ui/theme/Theme.kt").let {
            if (it.exists()) it else File("app/src/main/java/com/example/ui/theme/Theme.kt")
        }
        assertTrue(themeKt.readText().contains("LayoutDirection.Rtl"))
    }

    @Test
    fun day_and_night_modes_enforce_black_and_white_text_contrast() {
        assertEquals(androidx.compose.ui.graphics.Color.White, com.example.ui.theme.TextOnDark)
        assertEquals(androidx.compose.ui.graphics.Color.Black, com.example.ui.theme.TextOnLight)
        assertEquals(2, com.example.ui.theme.ThemeMode.entries.size)
        assertTrue(com.example.ui.theme.ThemeMode.entries.contains(com.example.ui.theme.ThemeMode.NIGHT))
        assertTrue(com.example.ui.theme.ThemeMode.entries.contains(com.example.ui.theme.ThemeMode.DAY))
    }

    @Test
    fun uyghur_national_ornaments_and_enhanced_chat_exist() {
        val ornamentsKt = File("src/main/java/com/example/ui/components/UyghurOrnaments.kt").let {
            if (it.exists()) it else File("app/src/main/java/com/example/ui/components/UyghurOrnaments.kt")
        }
        assertTrue(ornamentsKt.exists())
        val ornamentSource = ornamentsKt.readText()
        assertTrue(ornamentSource.contains("uyghurGirihBackdrop"))
        assertTrue(ornamentSource.contains("UyghurAtlasBorderStrip"))
        assertTrue(ornamentSource.contains("UyghurOrnamentDivider"))

        val chatKt = File("src/main/java/com/example/ui/components/ParticipantsAndChatSheets.kt").let {
            if (it.exists()) it else File("app/src/main/java/com/example/ui/components/ParticipantsAndChatSheets.kt")
        }
        val chatSource = chatKt.readText()
        assertTrue(chatSource.contains("ChatPanelContent"))
        assertTrue(chatSource.contains("ئۇيغۇرچە يىغىن پاراڭلىشىشى"))
        assertTrue(chatSource.contains("ئەسسالامۇ ئەلەيكۇم"))
    }

    @Test
    fun welcome_screen_wisdom_quotes_and_custom_assets_are_present() {
        val quotes = com.example.ui.screens.UyghurWisdomCatalog.quotes
        assertTrue(quotes.size >= 5)
        quotes.forEach { quote ->
            assertTrue(quote.text.isNotBlank())
            assertTrue(quote.source.isNotBlank())
        }

        val resBase = File("src/main/res").let { if (it.exists()) it else File("app/src/main/res") }
        assertTrue(File(resBase, "drawable/ic_zerek_app_logo.png").exists())
        assertTrue(File(resBase, "drawable/img_east_turkestan_hero.png").exists())
        assertTrue(File(resBase, "mipmap-xxxhdpi/ic_launcher.png").exists())
        assertTrue(File(resBase, "mipmap-xxxhdpi/ic_launcher_round.png").exists())
    }

    @Test
    fun launch_guards_prevent_uninitialized_firebase_crash() {
        val mainActivity = File("src/main/java/com/example/MainActivity.kt").let {
            if (it.exists()) it else File("app/src/main/java/com/example/MainActivity.kt")
        }.readText()
        assertTrue(mainActivity.contains("LaunchedEffect(isDarkMode)"))
        assertTrue(mainActivity.contains("isFirebaseConfigured(context)"))
        assertTrue(mainActivity.contains("firebaseConfigured = false"))

        val authHelper = File("src/main/java/com/example/auth/GoogleAuthHelper.kt").let {
            if (it.exists()) it else File("app/src/main/java/com/example/auth/GoogleAuthHelper.kt")
        }.readText()
        assertTrue(authHelper.contains("fun isFirebaseConfigured("))
        assertTrue(authHelper.contains("FirebaseApp.getApps"))

        val authScreen = File("src/main/java/com/example/ui/screens/AuthScreen.kt").let {
            if (it.exists()) it else File("app/src/main/java/com/example/ui/screens/AuthScreen.kt")
        }.readText()
        assertTrue(authScreen.contains("firebase_unconfigured_banner"))
        assertTrue(authScreen.contains("browser_google_sign_in_button"))
        assertTrue(authScreen.contains("checkPendingBrowserSignIn"))

        assertTrue(authHelper.contains("OAuthProvider"))
        assertTrue(authHelper.contains("onGoogleBrowserSignInClicked"))
    }

    @Test
    fun webrtc_real_time_audio_transport_and_signal_model_are_configured() {
        val signal = WebRtcSignal()
        assertEquals("", signal.senderUid)
        assertEquals("", signal.targetUid)
        assertEquals(0L, signal.sdpMLineIndex)

        val webrtcMgr = File("src/main/java/com/example/media/WebRtcMeetingManager.kt").let {
            if (it.exists()) it else File("app/src/main/java/com/example/media/WebRtcMeetingManager.kt")
        }.readText()
        assertTrue(webrtcMgr.contains("JavaAudioDeviceModule"))
        assertTrue(webrtcMgr.contains("setSamplesReadyCallback"))
        assertTrue(webrtcMgr.contains("pendingRemoteCandidates"))
        assertTrue(webrtcMgr.contains("track.setVolume(1.0)"))
        assertTrue(webrtcMgr.contains("bindAnswerTransceivers"))
        assertTrue(webrtcMgr.contains("turn:openrelay.metered.ca"))
        assertTrue(webrtcMgr.contains("setSpeakerMute(false)"))

        val audioMonitor = File("src/main/java/com/example/media/AudioLevelMonitor.kt").let {
            if (it.exists()) it else File("app/src/main/java/com/example/media/AudioLevelMonitor.kt")
        }.readText()
        assertTrue(audioMonitor.contains("setCommunicationDevice"))
        assertTrue(audioMonitor.contains("isSpeakerphoneOn = enabled"))

        val roomScreen = File("src/main/java/com/example/ui/screens/MeetingRoomScreen.kt").let {
            if (it.exists()) it else File("app/src/main/java/com/example/ui/screens/MeetingRoomScreen.kt")
        }.readText()
        assertTrue(roomScreen.contains("WebRtcMeetingManager"))
        assertTrue(roomScreen.contains("audioMonitor.configureForMeeting"))
        assertTrue(roomScreen.contains("WebRtcVideoSurface"))
        assertTrue(roomScreen.contains("onPeerAudioConnected"))
    }

    @Test
    fun app_update_checker_semver_comparison_works() {
        assertEquals("1.4.1", com.example.update.AppUpdateChecker.normalizeVersion("v1.4.1"))
        assertEquals("1.4.1", com.example.update.AppUpdateChecker.normalizeVersion("V1.4.1-beta"))
        assertTrue(com.example.update.AppUpdateChecker.isNewerVersion("1.4.2", "1.4.1"))
        assertTrue(com.example.update.AppUpdateChecker.isNewerVersion("v1.5.0", "1.4.9"))
        assertTrue(com.example.update.AppUpdateChecker.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(com.example.update.AppUpdateChecker.isNewerVersion("1.4.1", "1.4.1"))
        assertFalse(com.example.update.AppUpdateChecker.isNewerVersion("1.4.0", "1.4.1"))
    }
}

