package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.rounded.Kitchen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.onGoogleSignInClicked
import com.example.core.signOut
import com.example.ui.viewmodel.DailySparkViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

enum class SparkTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    BRAIN_DUMP("Brain Dump", Icons.Rounded.Mic, Icons.Outlined.Mic, "nav_brain_dump"),
    FRIDGE_CHEF("Fridge Chef", Icons.Rounded.Kitchen, Icons.Outlined.Kitchen, "nav_fridge_chef"),
    STUDY_QUIZ("Study Quiz", Icons.Rounded.School, Icons.Outlined.School, "nav_study_quiz")
}

@Composable
fun MainHubScreen(
    viewModel: DailySparkViewModel,
    onExitGuestMode: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val brainDumpsState by viewModel.brainDumpsState.collectAsStateWithLifecycle()
    val fridgeRecipesState by viewModel.fridgeRecipesState.collectAsStateWithLifecycle()
    val studyDecksState by viewModel.studyDecksState.collectAsStateWithLifecycle()

    val brainDumpAiState by viewModel.brainDumpAiState.collectAsStateWithLifecycle()
    val fridgeAiState by viewModel.fridgeAiState.collectAsStateWithLifecycle()
    val studyAiState by viewModel.studyAiState.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    var activeTab by rememberSaveable { mutableStateOf(SparkTab.BRAIN_DUMP) }
    var showAccountMenu by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    val isGuestMode = viewModel.isGuestMode
    val userEmail = if (isGuestMode) "Guest session (not synced)" else (Firebase.auth.currentUser?.email ?: "Signed in")
    val userInitial = if (isGuestMode) "G" else (userEmail.firstOrNull()?.uppercaseChar()?.toString() ?: "D")

    fun triggerGoogleSignIn() {
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                viewModel.showBanner("Signed in with Google!")
            },
            onAuthError = { msg ->
                viewModel.showBanner(msg)
            },
            scope = scope,
            onAuthCancelled = {}
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .windowInsetsPadding(WindowInsets.statusBars)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_brand_logo),
                                contentDescription = "App brand logo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Column {
                                Text(
                                    text = "DailySpark",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = activeTab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { showAccountMenu = true },
                                modifier = Modifier.testTag("account_menu_button")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = userInitial,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showAccountMenu,
                                onDismissRequest = { showAccountMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(userEmail, style = MaterialTheme.typography.bodyMedium) },
                                    onClick = {},
                                    enabled = false
                                )
                                if (isGuestMode) {
                                    DropdownMenuItem(
                                        text = { Text("Sign in with Google") },
                                        leadingIcon = {
                                            Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null)
                                        },
                                        onClick = {
                                            showAccountMenu = false
                                            triggerGoogleSignIn()
                                        },
                                        modifier = Modifier.testTag("menu_sign_in_item")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Exit Guest Mode") },
                                        leadingIcon = {
                                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                                        },
                                        onClick = {
                                            showAccountMenu = false
                                            onExitGuestMode()
                                        },
                                        modifier = Modifier.testTag("exit_guest_menu_item")
                                    )
                                } else {
                                    DropdownMenuItem(
                                        text = { Text("Sign out") },
                                        leadingIcon = {
                                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                                        },
                                        onClick = {
                                            showAccountMenu = false
                                            signOut(credentialManager, scope)
                                        },
                                        modifier = Modifier.testTag("sign_out_menu_item")
                                    )
                                }
                            }
                        }
                    }

                    if (isGuestMode) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .testTag("active_guest_mode_bar")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PersonOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Guest Mode • Local testing only",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                FilledTonalButton(
                                    onClick = { triggerGoogleSignIn() },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier
                                        .height(36.dp)
                                        .testTag("guest_bar_sign_in_button")
                                ) {
                                    Text("Sign in", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        SparkTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        SparkTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 840.dp)
                    ) {
                        when (activeTab) {
                            SparkTab.BRAIN_DUMP -> VoiceBrainDumpScreen(
                                dumpsState = brainDumpsState,
                                aiState = brainDumpAiState,
                                onProcessBrainDump = viewModel::processBrainDump,
                                onToggleTodo = viewModel::toggleTodo,
                                onDeleteDump = viewModel::deleteBrainDump,
                                onDismissError = viewModel::clearBrainDumpError
                            )
                            SparkTab.FRIDGE_CHEF -> FridgeRecipeScreen(
                                recipesState = fridgeRecipesState,
                                aiState = fridgeAiState,
                                onGenerateRecipes = viewModel::processFridgePhoto,
                                onToggleFavorite = viewModel::toggleRecipeFavorite,
                                onDeleteRecipeSet = viewModel::deleteRecipeSet,
                                onDismissError = viewModel::clearFridgeError
                            )
                            SparkTab.STUDY_QUIZ -> StudyQuizScreen(
                                decksState = studyDecksState,
                                aiState = studyAiState,
                                onGenerateDeck = viewModel::processStudyMaterial,
                                onRecordQuizScore = viewModel::recordQuizScore,
                                onDeleteDeck = viewModel::deleteStudyDeck,
                                onDismissError = viewModel::clearStudyError
                            )
                        }
                    }
                }
            }
        }
    }
}
