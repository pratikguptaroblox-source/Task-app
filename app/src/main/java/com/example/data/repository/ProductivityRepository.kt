package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.ai.BrainDumpAiResult
import com.example.data.ai.FridgeRecipesAiResult
import com.example.data.ai.StudyDeckAiResult
import com.example.data.model.BrainDump
import com.example.data.model.FridgeRecipeSet
import com.example.data.model.StudyDeck
import com.example.data.model.TodoItem
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ProductivityRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun handleStreamError(error: Throwable, uid: String, path: String): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
        }
        throw error
    }

    // --- BRAIN DUMPS ---

    fun observeBrainDumps(userId: String): Flow<List<BrainDump>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/brainDumps"
        emitAll(
            db.collection("users").document(uid).collection("brainDumps")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        BrainDump::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> handleStreamError(error, uid, path) }
        )
    }

    suspend fun saveBrainDump(result: BrainDumpAiResult): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/brainDumps"
        return try {
            val uid = requireUserId()
            val safeTitle = result.title.trim().take(160).ifBlank { "Daily Brain Dump" }
            val safeTranscript = result.transcript.trim().take(6000)
            val safeTodos = result.todos.take(20).map { todo ->
                mapOf(
                    "id" to todo.id,
                    "text" to todo.text.trim(),
                    "done" to todo.done
                )
            }
            val safeReminders = result.reminders.take(15).map { rem ->
                mapOf(
                    "title" to rem.title.trim(),
                    "whenText" to rem.whenText.trim(),
                    "notes" to rem.notes.trim()
                )
            }
            val safeBullets = result.journalBullets.take(5).map { it.trim() }.filter { it.isNotBlank() }

            val docRef = db.collection("users").document(uid).collection("brainDumps").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "transcript" to safeTranscript,
                "todos" to safeTodos,
                "reminders" to safeReminders,
                "journalBullets" to safeBullets,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBrainDumpTodos(dumpId: String, todos: List<TodoItem>): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/brainDumps/$dumpId"
        return try {
            val uid = requireUserId()
            require(dumpId.isNotBlank()) { "BrainDump ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("brainDumps").document(dumpId)
            docPath = docRef.path
            val todoMaps = todos.take(20).map { todo ->
                mapOf(
                    "id" to todo.id,
                    "text" to todo.text,
                    "done" to todo.done
                )
            }
            docRef.update(
                mapOf(
                    "todos" to todoMaps,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBrainDump(dumpId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/brainDumps/$dumpId"
        return try {
            val uid = requireUserId()
            require(dumpId.isNotBlank()) { "BrainDump ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("brainDumps").document(dumpId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- FRIDGE RECIPES ---

    fun observeFridgeRecipes(userId: String): Flow<List<FridgeRecipeSet>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/fridgeRecipes"
        emitAll(
            db.collection("users").document(uid).collection("fridgeRecipes")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FridgeRecipeSet::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> handleStreamError(error, uid, path) }
        )
    }

    suspend fun saveFridgeRecipes(result: FridgeRecipesAiResult): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/fridgeRecipes"
        return try {
            val uid = requireUserId()
            require(result.recipes.isNotEmpty()) { "At least one recipe is required." }
            val safeIngredients = result.detectedIngredients.take(40).map { it.trim() }.filter { it.isNotBlank() }
            val safeRecipes = result.recipes.take(5).map { rec ->
                mapOf(
                    "title" to rec.title.trim(),
                    "cookTimeMinutes" to rec.cookTimeMinutes,
                    "difficulty" to rec.difficulty.trim(),
                    "ingredientsUsed" to rec.ingredientsUsed,
                    "missingSwaps" to rec.missingSwaps,
                    "steps" to rec.steps
                )
            }

            val docRef = db.collection("users").document(uid).collection("fridgeRecipes").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "detectedIngredients" to safeIngredients,
                "recipes" to safeRecipes,
                "favorite" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleRecipeFavorite(recipeSetId: String, favorite: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/fridgeRecipes/$recipeSetId"
        return try {
            val uid = requireUserId()
            require(recipeSetId.isNotBlank()) { "RecipeSet ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("fridgeRecipes").document(recipeSetId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "favorite" to favorite,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteFridgeRecipeSet(recipeSetId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/fridgeRecipes/$recipeSetId"
        return try {
            val uid = requireUserId()
            require(recipeSetId.isNotBlank()) { "RecipeSet ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("fridgeRecipes").document(recipeSetId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- STUDY DECKS ---

    fun observeStudyDecks(userId: String): Flow<List<StudyDeck>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/studyDecks"
        emitAll(
            db.collection("users").document(uid).collection("studyDecks")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        StudyDeck::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> handleStreamError(error, uid, path) }
        )
    }

    suspend fun saveStudyDeck(result: StudyDeckAiResult): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/studyDecks"
        return try {
            val uid = requireUserId()
            require(result.quizQuestions.isNotEmpty()) { "At least one quiz question is required." }
            val safeTitle = result.title.trim().take(160).ifBlank { "Study Deck" }
            val safeSummary = result.sourceSummary.trim().take(1000)
            val safeCards = result.flashcards.take(25).map { card ->
                mapOf(
                    "front" to card.front.trim(),
                    "back" to card.back.trim()
                )
            }
            val safeQuestions = result.quizQuestions.take(10).map { q ->
                mapOf(
                    "question" to q.question.trim(),
                    "options" to q.options,
                    "correctIndex" to q.correctIndex,
                    "explanation" to q.explanation.trim()
                )
            }

            val docRef = db.collection("users").document(uid).collection("studyDecks").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "sourceSummary" to safeSummary,
                "flashcards" to safeCards,
                "quizQuestions" to safeQuestions,
                "bestScore" to 0,
                "attempts" to 0,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordQuizAttempt(
        deckId: String,
        newBestScore: Int,
        newAttempts: Int
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/studyDecks/$deckId"
        return try {
            val uid = requireUserId()
            require(deckId.isNotBlank()) { "Deck ID must not be blank." }
            val clampedScore = newBestScore.coerceIn(0, 10)
            val clampedAttempts = newAttempts.coerceIn(0, 100000)
            val docRef = db.collection("users").document(uid).collection("studyDecks").document(deckId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "bestScore" to clampedScore,
                    "attempts" to clampedAttempts,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteStudyDeck(deckId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/studyDecks/$deckId"
        return try {
            val uid = requireUserId()
            require(deckId.isNotBlank()) { "Deck ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("studyDecks").document(deckId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
