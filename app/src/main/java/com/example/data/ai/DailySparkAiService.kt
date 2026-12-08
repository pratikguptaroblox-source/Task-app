package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.CalendarReminder
import com.example.data.model.Flashcard
import com.example.data.model.QuizQuestion
import com.example.data.model.RecipeSuggestion
import com.example.data.model.TodoItem
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

private const val TAG = "DailySparkAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class BrainDumpAiResult(
    val title: String,
    val transcript: String,
    val todos: List<TodoItem>,
    val reminders: List<CalendarReminder>,
    val journalBullets: List<String>
)

data class FridgeRecipesAiResult(
    val detectedIngredients: List<String>,
    val recipes: List<RecipeSuggestion>
)

data class StudyDeckAiResult(
    val title: String,
    val sourceSummary: String,
    val flashcards: List<Flashcard>,
    val quizQuestions: List<QuizQuestion>
)

class DailySparkAiService {

    private val brainDumpSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "A concise 3-6 word title for this brain dump."),
            "transcript" to Schema.string(description = "Clean readable transcript or faithful summary of the user's voice rant."),
            "todos" to Schema.array(
                items = Schema.string(description = "A single concrete actionable to-do item."),
                description = "Clean list of actionable to-dos extracted from the rant."
            ),
            "reminders" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Short calendar event title."),
                        "whenText" to Schema.string(description = "Natural time/date mentioned, e.g. 'Tomorrow 3:00 PM' or 'Friday morning'."),
                        "notes" to Schema.string(description = "Brief context note for the calendar event.")
                    )
                ),
                description = "Time-bound appointments, deadlines, or reminders extracted from the rant."
            ),
            "journalBullets" to Schema.array(
                items = Schema.string(description = "One reflective bullet point summarizing feelings, priorities, or wins."),
                description = "Exactly 3 concise reflective journal bullets."
            )
        )
    )

    private val fridgeRecipesSchema = Schema.obj(
        properties = mapOf(
            "detectedIngredients" to Schema.array(
                items = Schema.string(description = "Specific ingredient visible in the photo."),
                description = "List of ingredients spotted in the fridge or pantry photo."
            ),
            "recipes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Realistic recipe title."),
                        "cookTimeMinutes" to Schema.integer(description = "Total cooking + prep time in minutes."),
                        "difficulty" to Schema.enumeration(
                            values = listOf("Easy", "Medium", "Quick"),
                            description = "Difficulty level."
                        ),
                        "ingredientsUsed" to Schema.array(
                            items = Schema.string(),
                            description = "Ingredients from the photo used in this dish."
                        ),
                        "missingSwaps" to Schema.array(
                            items = Schema.string(),
                            description = "Practical swaps if a minor pantry staple (like butter, garlic, or broth) is missing."
                        ),
                        "steps" to Schema.array(
                            items = Schema.string(),
                            description = "Clear sequential cooking steps."
                        )
                    )
                ),
                description = "Exactly 3 realistic recipes using only what is visible plus basic pantry staples."
            )
        )
    )

    private val studyDeckSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Topic title for this study deck."),
            "sourceSummary" to Schema.string(description = "2-sentence summary of the key concepts in the notes."),
            "flashcards" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "front" to Schema.string(description = "Clear prompt, term, or concept question."),
                        "back" to Schema.string(description = "Concise, accurate answer or definition.")
                    )
                ),
                description = "6 to 8 quick-review flashcards covering the core material."
            ),
            "quizQuestions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "question" to Schema.string(description = "Multiple-choice question testing understanding."),
                        "options" to Schema.array(
                            items = Schema.string(),
                            description = "Exactly 4 distinct answer choices."
                        ),
                        "correctIndex" to Schema.integer(description = "0-based index (0 to 3) of the correct option."),
                        "explanation" to Schema.string(description = "Brief explanation of why the correct option is right.")
                    )
                ),
                description = "Exactly 5 multiple-choice questions."
            )
        )
    )

    private fun buildStructuredModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema,
        maxTokens: Int
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = maxTokens
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
    )

    private val primaryBrainDumpModel by lazy {
        buildStructuredModel(PRIMARY_MODEL, ThinkingLevel.LOW, brainDumpSchema, 4096)
    }
    private val fallbackBrainDumpModel by lazy {
        buildStructuredModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, brainDumpSchema, 4096)
    }

    private val primaryRecipeModel by lazy {
        buildStructuredModel(PRIMARY_MODEL, ThinkingLevel.LOW, fridgeRecipesSchema, 8192)
    }
    private val fallbackRecipeModel by lazy {
        buildStructuredModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, fridgeRecipesSchema, 8192)
    }

    private val primaryStudyModel by lazy {
        buildStructuredModel(PRIMARY_MODEL, ThinkingLevel.LOW, studyDeckSchema, 8192)
    }
    private val fallbackStudyModel by lazy {
        buildStructuredModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, studyDeckSchema, 8192)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun streamWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        prompt: Content
    ): String {
        suspend fun collectStream(model: GenerativeModel): String {
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            return buffer.toString()
        }

        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { collectStream(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { collectStream(fallback) }
    }

    suspend fun analyzeBrainDump(
        audioBytes: ByteArray? = null,
        audioMimeType: String = "audio/mp4",
        textRant: String? = null
    ): BrainDumpAiResult {
        val prompt = content {
            if (audioBytes != null && audioBytes.isNotEmpty()) {
                inlineData(audioBytes, audioMimeType)
            }
            val extraNote = textRant?.takeIf { it.isNotBlank() }?.let {
                "\nAdditional typed note from the user:\n\"\"\"$it\"\"\""
            } ?: ""
            text(
                "You are an empathetic executive productivity assistant. Listen to or read this unstructured brain dump about the user's day. " +
                    "Split it cleanly into: (1) a concise title, (2) a clean transcript/summary, (3) actionable to-do tasks, " +
                    "(4) calendar reminders for anything with a time/day/appointment, and (5) an insightful 3-bullet reflective journal entry." +
                    extraNote
            )
        }

        val rawJson = streamWithFallback(primaryBrainDumpModel, fallbackBrainDumpModel, prompt)
        if (rawJson.isBlank()) error("AI returned an empty brain dump response.")

        val json = JSONObject(rawJson)
        val title = json.optString("title", "Daily Brain Dump").take(150).ifBlank { "Daily Brain Dump" }
        val transcript = json.optString("transcript", textRant.orEmpty()).take(5500)

        val todosArray = json.optJSONArray("todos")
        val todos = buildList {
            if (todosArray != null) {
                for (i in 0 until minOf(todosArray.length(), 20)) {
                    val todoText = todosArray.optString(i).trim()
                    if (todoText.isNotBlank()) {
                        add(TodoItem(id = UUID.randomUUID().toString().take(8), text = todoText, done = false))
                    }
                }
            }
        }

        val remindersArray = json.optJSONArray("reminders")
        val reminders = buildList {
            if (remindersArray != null) {
                for (i in 0 until minOf(remindersArray.length(), 15)) {
                    val obj = remindersArray.optJSONObject(i) ?: continue
                    val remTitle = obj.optString("title").trim()
                    if (remTitle.isNotBlank()) {
                        add(
                            CalendarReminder(
                                title = remTitle,
                                whenText = obj.optString("whenText", "Soon").trim(),
                                notes = obj.optString("notes", "").trim()
                            )
                        )
                    }
                }
            }
        }

        val bulletsArray = json.optJSONArray("journalBullets")
        val bullets = buildList {
            if (bulletsArray != null) {
                for (i in 0 until minOf(bulletsArray.length(), 5)) {
                    val bullet = bulletsArray.optString(i).trim()
                    if (bullet.isNotBlank()) add(bullet)
                }
            }
        }.ifEmpty { listOf("Captured thoughts and priorities for today.") }

        return BrainDumpAiResult(
            title = title,
            transcript = transcript,
            todos = todos,
            reminders = reminders,
            journalBullets = bullets
        )
    }

    suspend fun generateFridgeRecipes(
        bitmap: Bitmap,
        dietaryPreference: String = ""
    ): FridgeRecipesAiResult {
        val prefClause = if (dietaryPreference.isNotBlank()) {
            " User dietary preference/note: $dietaryPreference."
        } else ""
        val prompt = content {
            image(bitmap)
            text(
                "Inspect this photo of open fridge shelves or pantry items carefully. " +
                    "List the realistic ingredients you can identify, then suggest exactly 3 delicious, practical recipes using ONLY those visible ingredients " +
                    "(assuming basic salt/pepper/water/oil). For each recipe provide realistic cooking time in minutes, difficulty, ingredients used, " +
                    "helpful missing-item swaps in case they lack a secondary item, and clear step-by-step cooking instructions.$prefClause"
            )
        }

        val rawJson = streamWithFallback(primaryRecipeModel, fallbackRecipeModel, prompt)
        if (rawJson.isBlank()) error("AI returned an empty recipe response.")

        val json = JSONObject(rawJson)
        val ingredientsArray = json.optJSONArray("detectedIngredients")
        val detectedIngredients = buildList {
            if (ingredientsArray != null) {
                for (i in 0 until minOf(ingredientsArray.length(), 40)) {
                    val item = ingredientsArray.optString(i).trim()
                    if (item.isNotBlank()) add(item)
                }
            }
        }

        val recipesArray = json.optJSONArray("recipes")
        val recipes = buildList {
            if (recipesArray != null) {
                for (i in 0 until minOf(recipesArray.length(), 5)) {
                    val obj = recipesArray.optJSONObject(i) ?: continue
                    val title = obj.optString("title").trim()
                    if (title.isBlank()) continue
                    val usedArr = obj.optJSONArray("ingredientsUsed")
                    val swapsArr = obj.optJSONArray("missingSwaps")
                    val stepsArr = obj.optJSONArray("steps")
                    add(
                        RecipeSuggestion(
                            title = title,
                            cookTimeMinutes = obj.optInt("cookTimeMinutes", 15).coerceIn(1, 360),
                            difficulty = obj.optString("difficulty", "Easy").ifBlank { "Easy" },
                            ingredientsUsed = buildList {
                                if (usedArr != null) {
                                    for (j in 0 until usedArr.length()) {
                                        usedArr.optString(j).trim().takeIf { it.isNotBlank() }?.let(::add)
                                    }
                                }
                            },
                            missingSwaps = buildList {
                                if (swapsArr != null) {
                                    for (j in 0 until swapsArr.length()) {
                                        swapsArr.optString(j).trim().takeIf { it.isNotBlank() }?.let(::add)
                                    }
                                }
                            },
                            steps = buildList {
                                if (stepsArr != null) {
                                    for (j in 0 until stepsArr.length()) {
                                        stepsArr.optString(j).trim().takeIf { it.isNotBlank() }?.let(::add)
                                    }
                                }
                            }
                        )
                    )
                }
            }
        }
        require(recipes.isNotEmpty()) { "Could not generate recipes from the image. Try a clearer photo." }

        return FridgeRecipesAiResult(
            detectedIngredients = detectedIngredients,
            recipes = recipes
        )
    }

    suspend fun generateStudyDeck(
        notesText: String? = null,
        textbookBitmap: Bitmap? = null
    ): StudyDeckAiResult {
        val prompt = content {
            if (textbookBitmap != null) {
                image(textbookBitmap)
            }
            val notesBlock = notesText?.takeIf { it.isNotBlank() }?.let {
                "\nClass notes:\n\"\"\"$it\"\"\""
            } ?: ""
            text(
                "You are an expert study tutor. Analyze the provided class notes and/or textbook page photo. " +
                    "Create a study deck with: a clear topic title, a concise 2-sentence summary, 6 to 8 high-yield flashcards (front & back), " +
                    "and exactly 5 multiple-choice quiz questions (each with 4 options, 0-based correctIndex, and a short explanation).$notesBlock"
            )
        }

        val rawJson = streamWithFallback(primaryStudyModel, fallbackStudyModel, prompt)
        if (rawJson.isBlank()) error("AI returned an empty study deck response.")

        val json = JSONObject(rawJson)
        val title = json.optString("title", "Study Deck").take(150).ifBlank { "Study Deck" }
        val summary = json.optString("sourceSummary", "").take(950)

        val cardsArray = json.optJSONArray("flashcards")
        val flashcards = buildList {
            if (cardsArray != null) {
                for (i in 0 until minOf(cardsArray.length(), 25)) {
                    val obj = cardsArray.optJSONObject(i) ?: continue
                    val front = obj.optString("front").trim()
                    val back = obj.optString("back").trim()
                    if (front.isNotBlank() && back.isNotBlank()) {
                        add(Flashcard(front = front, back = back))
                    }
                }
            }
        }

        val quizArray = json.optJSONArray("quizQuestions")
        val questions = buildList {
            if (quizArray != null) {
                for (i in 0 until minOf(quizArray.length(), 10)) {
                    val obj = quizArray.optJSONObject(i) ?: continue
                    val qText = obj.optString("question").trim()
                    val optsArr = obj.optJSONArray("options")
                    val options = buildList {
                        if (optsArr != null) {
                            for (j in 0 until minOf(optsArr.length(), 4)) {
                                optsArr.optString(j).trim().takeIf { it.isNotBlank() }?.let(::add)
                            }
                        }
                    }
                    if (qText.isNotBlank() && options.size >= 2) {
                        val correctIdx = obj.optInt("correctIndex", 0).coerceIn(0, options.lastIndex)
                        add(
                            QuizQuestion(
                                question = qText,
                                options = options,
                                correctIndex = correctIdx,
                                explanation = obj.optString("explanation", "").trim()
                            )
                        )
                    }
                }
            }
        }
        require(questions.isNotEmpty()) { "Could not extract quiz questions. Please add clearer notes or photo." }

        return StudyDeckAiResult(
            title = title,
            sourceSummary = summary,
            flashcards = flashcards,
            quizQuestions = questions
        )
    }
}
