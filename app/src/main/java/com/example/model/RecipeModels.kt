package com.example.model

import androidx.annotation.StringRes
import com.example.R

enum class MealType(
    @param:StringRes val labelRes: Int,
    val promptLabel: String,
) {
    BREAKFAST(R.string.meal_breakfast, "الفطور"),
    LUNCH(R.string.meal_lunch, "الغداء"),
    DINNER(R.string.meal_dinner, "العشاء"),
    SNACK(R.string.meal_snack, "كاسكروط / سناك"),
}

enum class MaxCookingTime(
    val minutes: Int?,
    @param:StringRes val labelRes: Int,
) {
    ANY(null, R.string.time_any),
    MIN_15(15, R.string.time_15),
    MIN_30(30, R.string.time_30),
    MIN_45(45, R.string.time_45),
    MIN_60(60, R.string.time_60),
}

data class RecipeSuggestion(
    val name: String,
    val cookingTimeMinutes: Int,
    val ingredients: List<String>,
    val missingIngredients: List<String>,
    val steps: List<String>,
    val substitutions: List<String>,
)

data class RecipeGenerationResult(
    val note: String,
    val recipes: List<RecipeSuggestion>,
)

sealed interface RecipeUiState {
    data object Idle : RecipeUiState
    data object Loading : RecipeUiState
    data class Success(val result: RecipeGenerationResult) : RecipeUiState
    data class Error(val message: String) : RecipeUiState
}
