package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.authStateFlow
import com.example.core.configureAppCheck
import com.example.data.ai.DailySparkAiService
import com.example.data.repository.ProductivityRepository
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.MainHubScreen
import com.example.ui.theme.DailySparkTheme
import com.example.ui.viewmodel.DailySparkViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Required before setContent, ViewModels, or any Firebase call
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            DailySparkTheme {
                DailySparkApp()
            }
        }
    }
}

@Composable
fun DailySparkApp(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)

    var isGuestMode by rememberSaveable { mutableStateOf(false) }

    val user = currentUser
    LaunchedEffect(user?.uid) {
        if (user != null && isGuestMode) {
            isGuestMode = false
        }
    }

    if (user == null && !isGuestMode) {
        AuthScreen(
            onAuthSuccess = {},
            onContinueAsGuest = { isGuestMode = true }
        )
    } else if (user == null) {
        key("guest") {
            val viewModel: DailySparkViewModel = viewModel(
                key = "guest",
                factory = viewModelFactory {
                    initializer {
                        DailySparkViewModel(
                            repository = null,
                            aiService = DailySparkAiService(),
                            currentUserId = null
                        )
                    }
                }
            )
            MainHubScreen(
                viewModel = viewModel,
                onExitGuestMode = { isGuestMode = false }
            )
        }
    } else {
        key(user.uid) {
            val viewModel: DailySparkViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        DailySparkViewModel(
                            repository = ProductivityRepository(db, auth),
                            aiService = DailySparkAiService(),
                            currentUserId = user.uid
                        )
                    }
                }
            )
            MainHubScreen(viewModel = viewModel)
        }
    }
}
