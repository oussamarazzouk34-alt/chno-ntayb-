package com.example.ai

import android.util.Log
import com.example.model.MaxCookingTime
import com.example.model.MealType
import com.example.model.RecipeGenerationResult
import com.example.model.RecipeSuggestion
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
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
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "RecipeAiRepository"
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

class RecipeAiRepository {

    private val recipeItemSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "اسم الوصفة بالدارجة المغربية"),
            "cookingTimeMinutes" to Schema.integer(description = "الوقت التقديري للتحضير والطياب بالدقائق"),
            "ingredients" to Schema.array(
                items = Schema.string(),
                description = "لائحة المكونات مع المقادير العملية المناسبة للوصفة",
            ),
            "missingIngredients" to Schema.array(
                items = Schema.string(),
                description = "المكونات الإضافية اللي خاص المستخدم يزيدها حيث ما دخلهاش فلائحة المكونات ديالو. خاصها تكون خاوية إلا كان كلشي متوفر",
            ),
            "steps" to Schema.array(
                items = Schema.string(),
                description = "خطوات التحضير مرتبة وواضحة بالدارجة المغربية",
            ),
            "substitutions" to Schema.array(
                items = Schema.string(),
                description = "بدائل اختيارية سهلة ومغربية إلا ما كانش شي مكون أو للتنويع",
            ),
        ),
    )

    private val responseSchema = Schema.obj(
        properties = mapOf(
            "note" to Schema.string(
                description = "ملاحظة قصيرة ومفيدة بالدارجة حول المكونات المدخلة وهل كافية أو ناقصها شي حاجة أساسية",
            ),
            "recipes" to Schema.array(
                items = recipeItemSchema,
                description = "3 اقتراحات وصفات عملية بالدارجة المغربية",
            ),
        ),
    )

    private val systemPrompt = content {
        text(
            """
            أنت طباخ مغربي خبير وودود كيجاوب ديما بالدارجة المغربية الواضحة والمفهومة (بحروف عربية).
            المهمة ديالك هي تقترح بالضبط 3 وصفات عملية ولذيذة على حساب المكونات اللي دخل المستخدم، نوع الوجبة، والوقت الأقصى إلى تحدد.
            قواعد صارمة خاصك تحترمها ديما:
            1. استعمل فقط المكونات اللي عطاك المستخدم فين ما أمكن.
            2. ممنوع تماماً تدّعي أو تفترض باللي المستخدم عندو مكونات ما كتبهاش (بحال البيض، الزيت، الدقيق، البصلة، العطرية، الزبدة، الفرماج، أو الحليب إلا ما كانوش فالمكونات ديالو). إلا كانت الوصفة محتاجة مكون ما دخلوش المستخدم (غير الماء العادي بوحدو مسموح يتفترض)، ضروري تذكرو بوضوح فخانة missingIngredients وما تظاهرش باللي راه عندو.
            3. إلا كانو المكونات قلال بزاف ومحتاجين مكوّن إضافي باش الوصفة تصدق، قولها بصراحة فخانة note وفخانة missingIngredients.
            4. التزم بالوقت الأقصى للطياب إلى اختارو المستخدم.
            5. خلي خطوات التحضير عملية، مرتبة، ومباشرة وساهلة للتطبيق فالدار.
            6. اقترح بدائل اختيارية (substitutions) مفيدة ومن المطبخ المغربي فين ما كان ممكن.
            """.trimIndent(),
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = this@RecipeAiRepository.responseSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt,
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt,
        )
    }

    suspend fun suggestRecipes(
        ingredients: List<String>,
        mealType: MealType,
        maxCookingTime: MaxCookingTime,
    ): RecipeGenerationResult {
        val timeInstruction = maxCookingTime.minutes?.let {
            "الوقت الأقصى للتحضير والطياب: $it دقيقة أو أقل."
        } ?: "الوقت الأقصى: بلا تحديد (اقترح أوقات واقعية)."

        val prompt = """
            المكونات اللي متوفرة عند المستخدم حالياً: ${ingredients.joinToString("، ")}
            نوع الوجبة: ${mealType.promptLabel}
            $timeInstruction
            
            عافاك عطيني بالضبط 3 وصفات مناسبة بالدارجة المغربية، وكون صريح بخصوص أي مكون إضافي ناقص فـ missingIngredients.
        """.trimIndent()

        val rawJson = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val text = chunk.text
                if (!text.isNullOrEmpty()) {
                    buffer.append(text)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw EmptyAiResponseException()
        }

        return parseRecipesJson(rawJson)
    }

    private fun parseRecipesJson(rawJson: String): RecipeGenerationResult {
        val root = JSONObject(rawJson)
        val note = root.optString("note", "").trim()
        val recipesArray = root.optJSONArray("recipes") ?: JSONArray()
        val recipes = buildList {
            for (i in 0 until recipesArray.length()) {
                val obj = recipesArray.optJSONObject(i) ?: continue
                val name = obj.optString("name", "").trim()
                if (name.isEmpty()) continue
                add(
                    RecipeSuggestion(
                        name = name,
                        cookingTimeMinutes = obj.optInt("cookingTimeMinutes", 20).coerceAtLeast(1),
                        ingredients = obj.optJSONArray("ingredients").toStringList(),
                        missingIngredients = obj.optJSONArray("missingIngredients").toStringList(),
                        steps = obj.optJSONArray("steps").toStringList(),
                        substitutions = obj.optJSONArray("substitutions").toStringList(),
                    ),
                )
            }
        }
        if (recipes.isEmpty()) {
            throw EmptyAiResponseException()
        }
        return RecipeGenerationResult(
            note = note,
            recipes = recipes,
        )
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                val item = optString(i, "").trim()
                if (item.isNotEmpty()) add(item)
            }
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }
}

class EmptyAiResponseException : IllegalStateException("Model returned empty response")
