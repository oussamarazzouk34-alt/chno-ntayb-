package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.EmptyAiResponseException
import com.example.ai.RecipeAiRepository
import com.example.model.MaxCookingTime
import com.example.model.MealType
import com.example.model.RecipeSuggestion
import com.example.model.RecipeUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "RecipeViewModel"

class RecipeViewModel(
    private val repository: RecipeAiRepository = RecipeAiRepository(),
) : ViewModel() {

    private val _ingredientsText = MutableStateFlow("")
    val ingredientsText: StateFlow<String> = _ingredientsText.asStateFlow()

    private val _selectedMeal = MutableStateFlow(MealType.LUNCH)
    val selectedMeal: StateFlow<MealType> = _selectedMeal.asStateFlow()

    private val _selectedMaxTime = MutableStateFlow(MaxCookingTime.ANY)
    val selectedMaxTime: StateFlow<MaxCookingTime> = _selectedMaxTime.asStateFlow()

    private val _validationError = MutableStateFlow<String?>(null)
    val validationError: StateFlow<String?> = _validationError.asStateFlow()

    private val _uiState = MutableStateFlow<RecipeUiState>(RecipeUiState.Idle)
    val uiState: StateFlow<RecipeUiState> = _uiState.asStateFlow()

    private var activeGenerationJob: Job? = null

    fun onIngredientsChange(value: String) {
        _ingredientsText.value = value
        if (_validationError.value != null && parseIngredients(value).isNotEmpty()) {
            _validationError.value = null
        }
    }

    fun appendQuickIngredient(ingredient: String) {
        val current = _ingredientsText.value.trim()
        val existing = parseIngredients(current)
        if (existing.any { it.equals(ingredient, ignoreCase = true) }) {
            return
        }
        val updated = if (current.isEmpty()) {
            ingredient
        } else {
            val cleaned = current.trimEnd(',', '،', ' ')
            "$cleaned، $ingredient"
        }
        _ingredientsText.value = updated
        _validationError.value = null
    }

    fun onMealSelected(mealType: MealType) {
        _selectedMeal.value = mealType
    }

    fun onMaxTimeSelected(maxTime: MaxCookingTime) {
        _selectedMaxTime.value = maxTime
    }

    fun clearForm() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _ingredientsText.value = ""
        _selectedMeal.value = MealType.LUNCH
        _selectedMaxTime.value = MaxCookingTime.ANY
        _validationError.value = null
        _uiState.value = RecipeUiState.Idle
    }

    fun generateRecipes(
        emptyInputMessage: String,
        timeoutMessage: String,
        emptyResponseMessage: String,
        genericErrorFormat: String,
    ) {
        val parsed = parseIngredients(_ingredientsText.value)
        if (parsed.isEmpty()) {
            _validationError.value = emptyInputMessage
            return
        }
        _validationError.value = null
        activeGenerationJob?.cancel()

        val meal = _selectedMeal.value
        val maxTime = _selectedMaxTime.value

        activeGenerationJob = viewModelScope.launch {
            _uiState.value = RecipeUiState.Loading
            try {
                val result = repository.suggestRecipes(
                    ingredients = parsed,
                    mealType = meal,
                    maxCookingTime = maxTime,
                )
                _uiState.value = RecipeUiState.Success(result)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Recipe generation timed out after fallback attempt", e)
                _uiState.value = RecipeUiState.Error(timeoutMessage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: EmptyAiResponseException) {
                Log.e(TAG, "Empty AI response", e)
                _uiState.value = RecipeUiState.Error(emptyResponseMessage)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to generate recipes", e)
                val detail = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "خطأ غير معروف"
                _uiState.value = RecipeUiState.Error(genericErrorFormat.format(detail))
            }
        }
    }

    fun parseIngredients(raw: String): List<String> =
        raw.split(',', '،', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    fun formatRecipeForCopy(recipe: RecipeSuggestion): String = buildString {
        appendLine("🍽️ ${recipe.name}")
        appendLine("⏱️ وقت التحضير والطياب: ${recipe.cookingTimeMinutes} دقيقة")
        appendLine()
        appendLine("📝 المكونات:")
        recipe.ingredients.forEach { appendLine("• $it") }
        if (recipe.missingIngredients.isNotEmpty()) {
            appendLine()
            appendLine("🛒 مكونات خاصك تزيدها:")
            recipe.missingIngredients.forEach { appendLine("• $it") }
        }
        appendLine()
        appendLine("👩‍🍳 طريقة التحضير:")
        recipe.steps.forEachIndexed { index, step ->
            appendLine("${index + 1}. $step")
        }
        if (recipe.substitutions.isNotEmpty()) {
            appendLine()
            appendLine("💡 بدائل اختيارية:")
            recipe.substitutions.forEach { appendLine("• $it") }
        }
    }.trim()
}
