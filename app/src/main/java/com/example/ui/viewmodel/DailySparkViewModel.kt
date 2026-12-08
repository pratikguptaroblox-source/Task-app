package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.DailySparkAiService
import com.example.data.model.BrainDump
import com.example.data.model.FridgeRecipeSet
import com.example.data.model.StudyDeck
import com.example.data.repository.ProductivityRepository
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "DailySparkVM"
private const val STOP_TIMEOUT_MILLIS = 5000L

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AiTaskState {
    data object Idle : AiTaskState
    data class Processing(val statusMessage: String) : AiTaskState
    data class Error(val message: String) : AiTaskState
}

class DailySparkViewModel(
    private val repository: ProductivityRepository?,
    private val aiService: DailySparkAiService,
    private val currentUserId: String?
) : ViewModel() {

    val isGuestMode: Boolean = currentUserId.isNullOrBlank() || repository == null

    private val guestBrainDumps = MutableStateFlow<List<BrainDump>>(emptyList())
    private val guestFridgeRecipes = MutableStateFlow<List<FridgeRecipeSet>>(emptyList())
    private val guestStudyDecks = MutableStateFlow<List<StudyDeck>>(emptyList())

    val brainDumpsState: StateFlow<UiState<List<BrainDump>>> =
        if (isGuestMode) {
            guestBrainDumps
                .map<List<BrainDump>, UiState<List<BrainDump>>> { UiState.Success(it) }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Success(emptyList())
                )
        } else {
            repository!!.observeBrainDumps(currentUserId!!)
                .map<List<BrainDump>, UiState<List<BrainDump>>> { UiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing brain dumps", rootError)
                    emit(UiState.Error(rootError.localizedMessage ?: "Failed to load brain dumps."))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Loading
                )
        }

    val fridgeRecipesState: StateFlow<UiState<List<FridgeRecipeSet>>> =
        if (isGuestMode) {
            guestFridgeRecipes
                .map<List<FridgeRecipeSet>, UiState<List<FridgeRecipeSet>>> { UiState.Success(it) }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Success(emptyList())
                )
        } else {
            repository!!.observeFridgeRecipes(currentUserId!!)
                .map<List<FridgeRecipeSet>, UiState<List<FridgeRecipeSet>>> { UiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing fridge recipes", rootError)
                    emit(UiState.Error(rootError.localizedMessage ?: "Failed to load fridge recipes."))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Loading
                )
        }

    val studyDecksState: StateFlow<UiState<List<StudyDeck>>> =
        if (isGuestMode) {
            guestStudyDecks
                .map<List<StudyDeck>, UiState<List<StudyDeck>>> { UiState.Success(it) }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Success(emptyList())
                )
        } else {
            repository!!.observeStudyDecks(currentUserId!!)
                .map<List<StudyDeck>, UiState<List<StudyDeck>>> { UiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing study decks", rootError)
                    emit(UiState.Error(rootError.localizedMessage ?: "Failed to load study decks."))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Loading
                )
        }

    private val _brainDumpAiState = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val brainDumpAiState: StateFlow<AiTaskState> = _brainDumpAiState.asStateFlow()

    private val _fridgeAiState = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val fridgeAiState: StateFlow<AiTaskState> = _fridgeAiState.asStateFlow()

    private val _studyAiState = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val studyAiState: StateFlow<AiTaskState> = _studyAiState.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun showBanner(message: String) {
        _statusBanner.value = message
    }

    fun clearBrainDumpError() {
        if (_brainDumpAiState.value is AiTaskState.Error) _brainDumpAiState.value = AiTaskState.Idle
    }

    fun clearFridgeError() {
        if (_fridgeAiState.value is AiTaskState.Error) _fridgeAiState.value = AiTaskState.Idle
    }

    fun clearStudyError() {
        if (_studyAiState.value is AiTaskState.Error) _studyAiState.value = AiTaskState.Idle
    }

    fun processBrainDump(audioBytes: ByteArray?, textRant: String?) {
        if ((audioBytes == null || audioBytes.isEmpty()) && textRant.isNullOrBlank()) {
            _brainDumpAiState.value = AiTaskState.Error("Record a voice note or type your thoughts first.")
            return
        }
        viewModelScope.launch {
            _brainDumpAiState.value = AiTaskState.Processing("Turning your brain dump into tasks, reminders & journal bullets...")
            try {
                val aiResult = aiService.analyzeBrainDump(
                    audioBytes = audioBytes,
                    audioMimeType = "audio/mp4",
                    textRant = textRant
                )
                if (isGuestMode) {
                    val now = Timestamp.now()
                    val guestItem = BrainDump(
                        id = "guest_${UUID.randomUUID().toString().take(8)}",
                        userId = "guest",
                        title = aiResult.title,
                        transcript = aiResult.transcript,
                        todos = aiResult.todos,
                        reminders = aiResult.reminders,
                        journalBullets = aiResult.journalBullets,
                        createdAt = now,
                        updatedAt = now
                    )
                    guestBrainDumps.update { listOf(guestItem) + it }
                    _brainDumpAiState.value = AiTaskState.Idle
                    _statusBanner.value = "Brain dump organized (Guest session)!"
                } else {
                    val saveResult = repository!!.saveBrainDump(aiResult)
                    saveResult.fold(
                        onSuccess = {
                            _brainDumpAiState.value = AiTaskState.Idle
                            _statusBanner.value = "Brain dump organized & saved!"
                        },
                        onFailure = { err ->
                            _brainDumpAiState.value = AiTaskState.Error(
                                err.localizedMessage ?: "Failed to save brain dump."
                            )
                        }
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Brain dump AI timed out", e)
                _brainDumpAiState.value = AiTaskState.Error("Analysis timed out. Please try a shorter recording or retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Brain dump AI failed", e)
                _brainDumpAiState.value = AiTaskState.Error(e.localizedMessage ?: "Could not analyze brain dump.")
            }
        }
    }

    fun toggleTodo(dump: BrainDump, todoId: String) {
        viewModelScope.launch {
            val updatedTodos = dump.todos.map { item ->
                if (item.id == todoId) item.copy(done = !item.done) else item
            }
            if (isGuestMode) {
                guestBrainDumps.update { list ->
                    list.map { if (it.id == dump.id) it.copy(todos = updatedTodos) else it }
                }
            } else {
                repository!!.updateBrainDumpTodos(dump.id, updatedTodos).onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to update task."
                }
            }
        }
    }

    fun deleteBrainDump(dumpId: String) {
        viewModelScope.launch {
            if (isGuestMode) {
                guestBrainDumps.update { list -> list.filterNot { it.id == dumpId } }
            } else {
                repository!!.deleteBrainDump(dumpId).onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to delete brain dump."
                }
            }
        }
    }

    fun processFridgePhoto(bitmap: Bitmap, dietaryNote: String) {
        viewModelScope.launch {
            _fridgeAiState.value = AiTaskState.Processing("Scanning your fridge & crafting 3 realistic recipes...")
            try {
                val aiResult = aiService.generateFridgeRecipes(bitmap, dietaryNote.trim())
                if (isGuestMode) {
                    val now = Timestamp.now()
                    val guestSet = FridgeRecipeSet(
                        id = "guest_${UUID.randomUUID().toString().take(8)}",
                        userId = "guest",
                        detectedIngredients = aiResult.detectedIngredients,
                        recipes = aiResult.recipes,
                        favorite = false,
                        createdAt = now,
                        updatedAt = now
                    )
                    guestFridgeRecipes.update { listOf(guestSet) + it }
                    _fridgeAiState.value = AiTaskState.Idle
                    _statusBanner.value = "Found ${aiResult.detectedIngredients.size} ingredients & 3 recipes!"
                } else {
                    val saveResult = repository!!.saveFridgeRecipes(aiResult)
                    saveResult.fold(
                        onSuccess = {
                            _fridgeAiState.value = AiTaskState.Idle
                            _statusBanner.value = "Found ${aiResult.detectedIngredients.size} ingredients & 3 recipes!"
                        },
                        onFailure = { err ->
                            _fridgeAiState.value = AiTaskState.Error(
                                err.localizedMessage ?: "Failed to save recipes."
                            )
                        }
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Fridge recipe AI timed out", e)
                _fridgeAiState.value = AiTaskState.Error("Recipe scan timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Fridge recipe AI failed", e)
                _fridgeAiState.value = AiTaskState.Error(e.localizedMessage ?: "Could not generate recipes.")
            }
        }
    }

    fun toggleRecipeFavorite(recipeSet: FridgeRecipeSet) {
        viewModelScope.launch {
            if (isGuestMode) {
                guestFridgeRecipes.update { list ->
                    list.map { if (it.id == recipeSet.id) it.copy(favorite = !it.favorite) else it }
                }
            } else {
                repository!!.toggleRecipeFavorite(recipeSet.id, !recipeSet.favorite).onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to update bookmark."
                }
            }
        }
    }

    fun deleteRecipeSet(recipeSetId: String) {
        viewModelScope.launch {
            if (isGuestMode) {
                guestFridgeRecipes.update { list -> list.filterNot { it.id == recipeSetId } }
            } else {
                repository!!.deleteFridgeRecipeSet(recipeSetId).onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to delete recipe batch."
                }
            }
        }
    }

    fun processStudyMaterial(notesText: String, textbookBitmap: Bitmap?, onDeckCreated: (String) -> Unit = {}) {
        if (notesText.isBlank() && textbookBitmap == null) {
            _studyAiState.value = AiTaskState.Error("Paste class notes or snap a textbook page first.")
            return
        }
        viewModelScope.launch {
            _studyAiState.value = AiTaskState.Processing("Building flashcards & a 5-question multiple-choice quiz...")
            try {
                val aiResult = aiService.generateStudyDeck(notesText.trim(), textbookBitmap)
                if (isGuestMode) {
                    val now = Timestamp.now()
                    val guestId = "guest_${UUID.randomUUID().toString().take(8)}"
                    val guestDeck = StudyDeck(
                        id = guestId,
                        userId = "guest",
                        title = aiResult.title,
                        sourceSummary = aiResult.sourceSummary,
                        flashcards = aiResult.flashcards,
                        quizQuestions = aiResult.quizQuestions,
                        bestScore = 0,
                        attempts = 0,
                        createdAt = now,
                        updatedAt = now
                    )
                    guestStudyDecks.update { listOf(guestDeck) + it }
                    _studyAiState.value = AiTaskState.Idle
                    _statusBanner.value = "Study deck ready (Guest session)!"
                    onDeckCreated(guestId)
                } else {
                    val saveResult = repository!!.saveStudyDeck(aiResult)
                    saveResult.fold(
                        onSuccess = { newDeckId ->
                            _studyAiState.value = AiTaskState.Idle
                            _statusBanner.value = "Study deck ready!"
                            onDeckCreated(newDeckId)
                        },
                        onFailure = { err ->
                            _studyAiState.value = AiTaskState.Error(
                                err.localizedMessage ?: "Failed to save study deck."
                            )
                        }
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Study deck AI timed out", e)
                _studyAiState.value = AiTaskState.Error("Study deck generation timed out. Please retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Study deck AI failed", e)
                _studyAiState.value = AiTaskState.Error(e.localizedMessage ?: "Could not generate study deck.")
            }
        }
    }

    fun recordQuizScore(deck: StudyDeck, score: Int) {
        viewModelScope.launch {
            val best = maxOf(deck.bestScore, score)
            val attempts = deck.attempts + 1
            if (isGuestMode) {
                guestStudyDecks.update { list ->
                    list.map { if (it.id == deck.id) it.copy(bestScore = best, attempts = attempts) else it }
                }
                _statusBanner.value = "Score: $score/${deck.quizQuestions.size} (Guest session)"
            } else {
                repository!!.recordQuizAttempt(deck.id, best, attempts).onSuccess {
                    _statusBanner.value = "Score saved: $score/${deck.quizQuestions.size}"
                }.onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to save score."
                }
            }
        }
    }

    fun deleteStudyDeck(deckId: String) {
        viewModelScope.launch {
            if (isGuestMode) {
                guestStudyDecks.update { list -> list.filterNot { it.id == deckId } }
            } else {
                repository!!.deleteStudyDeck(deckId).onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Failed to delete study deck."
                }
            }
        }
    }
}
