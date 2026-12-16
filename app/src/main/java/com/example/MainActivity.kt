package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.authStateFlow
import com.example.auth.isFirebaseConfigured
import com.example.auth.signOut
import com.example.data.MeetingRepository
import com.example.media.LocalRecordingManager
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MeetingRoomScreen
import com.example.ui.screens.WelcomeScreen
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.ThemePreferenceManager
import com.example.ui.theme.ZerekYighinTheme
import com.example.viewmodel.ActiveMeetingViewModel
import com.example.viewmodel.HomeViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val themeManager = remember(context) { ThemePreferenceManager(context) }
            val themeMode by themeManager.themeMode.collectAsStateWithLifecycle()
            val isDarkMode = themeMode == ThemeMode.NIGHT
            var showWelcome by rememberSaveable { mutableStateOf(true) }

            LaunchedEffect(isDarkMode) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDarkMode) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (isDarkMode) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
            }

            ZerekYighinTheme(darkTheme = isDarkMode) {
                Crossfade(
                    targetState = showWelcome,
                    animationSpec = tween(durationMillis = 450),
                    label = "welcome_transition"
                ) { inWelcome ->
                    if (inWelcome) {
                        WelcomeScreen(
                            isDarkMode = isDarkMode,
                            onToggleTheme = { themeManager.toggleTheme() },
                            onContinue = { showWelcome = false }
                        )
                    } else {
                        AppNavigation(
                            isDarkMode = isDarkMode,
                            onToggleTheme = { themeManager.toggleTheme() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AppNavigation(
    isDarkMode: Boolean,
    onToggleTheme: () -> Unit
) {
    val context = LocalContext.current
    val firebaseReady = remember(context) { isFirebaseConfigured(context) }

    if (!firebaseReady) {
        AuthScreen(
            isDarkMode = isDarkMode,
            onToggleTheme = onToggleTheme,
            firebaseConfigured = false,
            onAuthSuccess = {}
        )
        return
    }

    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(
            isDarkMode = isDarkMode,
            onToggleTheme = onToggleTheme,
            firebaseConfigured = true,
            onAuthSuccess = {}
        )
    } else {
        key(user.uid) {
            AuthenticatedRoot(
                currentUserId = user.uid,
                displayName = user.displayName ?: "ئىشلەتكۈچى",
                email = user.email ?: "",
                photoUrl = user.photoUrl?.toString(),
                isDarkMode = isDarkMode,
                onToggleTheme = onToggleTheme
            )
        }
    }
}

@Composable
private fun AuthenticatedRoot(
    currentUserId: String,
    displayName: String,
    email: String,
    photoUrl: String?,
    isDarkMode: Boolean,
    onToggleTheme: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val recordingManager = remember(context) { LocalRecordingManager(context) }

    DisposableEffect(recordingManager) {
        onDispose {
            recordingManager.release()
        }
    }

    var activeMeetingId by rememberSaveable { mutableStateOf<String?>(null) }
    var joinAudioEnabled by rememberSaveable { mutableStateOf(true) }
    var joinVideoEnabled by rememberSaveable { mutableStateOf(false) }

    val activeId = activeMeetingId
    if (activeId == null) {
        val homeViewModel: HomeViewModel = viewModel(
            key = currentUserId,
            factory = viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY])
                    val dbId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(dbId)
                    HomeViewModel(
                        repository = MeetingRepository(db),
                        currentUserId = currentUserId,
                        displayName = displayName,
                        email = email,
                        photoUrl = photoUrl
                    )
                }
            }
        )

        HomeScreen(
            viewModel = homeViewModel,
            recordingManager = recordingManager,
            displayName = displayName,
            email = email,
            photoUrl = photoUrl,
            isDarkMode = isDarkMode,
            onToggleTheme = onToggleTheme,
            onEnterMeeting = { meetingId, audio, video ->
                joinAudioEnabled = audio
                joinVideoEnabled = video
                activeMeetingId = meetingId
            },
            onSignOut = {
                recordingManager.stopPlayback()
                signOut(credentialManager, scope)
            }
        )
    } else {
        val meetingViewModel: ActiveMeetingViewModel = viewModel(
            key = "${currentUserId}_$activeId",
            factory = viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY])
                    val dbId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(dbId)
                    ActiveMeetingViewModel(
                        repository = MeetingRepository(db),
                        meetingId = activeId,
                        currentUserId = currentUserId,
                        displayName = displayName,
                        initialAudioEnabled = joinAudioEnabled,
                        initialVideoEnabled = joinVideoEnabled
                    )
                }
            }
        )

        MeetingRoomScreen(
            viewModel = meetingViewModel,
            recordingManager = recordingManager,
            meetingId = activeId,
            currentUserId = currentUserId,
            isDarkMode = isDarkMode,
            onToggleTheme = onToggleTheme,
            onExitMeeting = {
                activeMeetingId = null
            }
        )
    }
}
