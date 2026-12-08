package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class TodoItem(
    val id: String = "",
    val text: String = "",
    val done: Boolean = false
)

@Keep
@IgnoreExtraProperties
data class CalendarReminder(
    val title: String = "",
    val whenText: String = "",
    val notes: String = ""
)

@Keep
@IgnoreExtraProperties
data class BrainDump(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val transcript: String = "",
    val todos: List<TodoItem> = emptyList(),
    val reminders: List<CalendarReminder> = emptyList(),
    val journalBullets: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RecipeSuggestion(
    val title: String = "",
    val cookTimeMinutes: Int = 0,
    val difficulty: String = "Easy",
    val ingredientsUsed: List<String> = emptyList(),
    val missingSwaps: List<String> = emptyList(),
    val steps: List<String> = emptyList()
)

@Keep
@IgnoreExtraProperties
data class FridgeRecipeSet(
    @DocumentId val id: String = "",
    val userId: String = "",
    val detectedIngredients: List<String> = emptyList(),
    val recipes: List<RecipeSuggestion> = emptyList(),
    val favorite: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Flashcard(
    val front: String = "",
    val back: String = ""
)

@Keep
@IgnoreExtraProperties
data class QuizQuestion(
    val question: String = "",
    val options: List<String> = emptyList(),
    val correctIndex: Int = 0,
    val explanation: String = ""
)

@Keep
@IgnoreExtraProperties
data class StudyDeck(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val sourceSummary: String = "",
    val flashcards: List<Flashcard> = emptyList(),
    val quizQuestions: List<QuizQuestion> = emptyList(),
    val bestScore: Int = 0,
    val attempts: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
