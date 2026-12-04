package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.NetworkMonitor
import com.example.core.NotificationHelper
import com.example.core.PreferencesRepository
import com.example.core.authStateFlow
import com.example.core.configureAppCheck
import com.example.data.repository.AiAssistantRepository
import com.example.data.repository.CloudBackupRepository
import com.example.data.repository.CommsApiRepository
import com.example.data.repository.DeviceHubRepository
import com.example.data.repository.NewsRepository
import com.example.data.repository.OfflineCommandEngine
import com.example.media.MediaPlaybackController
import com.example.media.VoiceController
import com.example.ui.AuthScreen
import com.example.ui.MainAppScaffold
import com.example.ui.MainViewModel
import com.example.ui.theme.KhuKitTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        val sharedText = if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)
        } else null

        setContent {
            val prefsRepo = remember { PreferencesRepository(applicationContext) }
            val prefs by prefsRepo.preferencesFlow.collectAsStateWithLifecycle(
                initialValue = com.example.core.LocalAppPreferences()
            )
            KhuKitTheme(darkTheme = prefs.darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppContent(
                        prefsRepo = prefsRepo,
                        initialSharedText = sharedText
                    )
                }
            }
        }
    }
}

@Composable
fun AppContent(
    prefsRepo: PreferencesRepository,
    initialSharedText: String?,
    auth: FirebaseAuth = Firebase.auth
) {
    var currentUser by remember { mutableStateOf(auth.currentUser) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = auth.currentUser }
        )
    } else {
        val uid = user.uid
        val displayName = user.displayName ?: user.email ?: "ผู้ใช้ส่วนตัว"
        key(uid) {
            val mainViewModel: MainViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        MainViewModel(
                            currentUserId = uid,
                            userDisplayName = displayName,
                            cloudRepo = CloudBackupRepository(db),
                            aiRepo = AiAssistantRepository(),
                            offlineEngine = OfflineCommandEngine(),
                            newsRepo = NewsRepository(),
                            commsRepo = CommsApiRepository(),
                            deviceRepo = DeviceHubRepository(app),
                            prefsRepo = prefsRepo,
                            networkMonitor = NetworkMonitor(app),
                            notificationHelper = NotificationHelper(app),
                            mediaController = MediaPlaybackController(app),
                            voiceController = VoiceController(app),
                            initialSharedText = initialSharedText
                        )
                    }
                }
            )
            MainAppScaffold(viewModel = mainViewModel)
        }
    }
}
