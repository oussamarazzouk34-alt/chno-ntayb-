package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SoupKitchen
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.model.RecipeGenerationResult
import com.example.model.RecipeSuggestion
import com.example.model.RecipeUiState
import com.example.ui.components.HeroHeader
import com.example.ui.components.RecipeCard
import com.example.ui.components.RecipeFormCard
import kotlinx.coroutines.launch

@Composable
fun ShnoNtayebScreen(
    modifier: Modifier = Modifier,
    viewModel: RecipeViewModel = viewModel(),
) {
    val ingredientsText by viewModel.ingredientsText.collectAsStateWithLifecycle()
    val selectedMeal by viewModel.selectedMeal.collectAsStateWithLifecycle()
    val selectedMaxTime by viewModel.selectedMaxTime.collectAsStateWithLifecycle()
    val validationError by viewModel.validationError.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val emptyInputMsg = stringResource(R.string.validation_empty_ingredients)
    val timeoutMsg = stringResource(R.string.error_timeout)
    val emptyRespMsg = stringResource(R.string.error_empty_response)
    val genericErrorFmt = stringResource(R.string.error_generic)
    val copiedMsg = stringResource(R.string.copied_snackbar)

    val triggerGeneration: () -> Unit = {
        keyboardController?.hide()
        viewModel.generateRecipes(
            emptyInputMessage = emptyInputMsg,
            timeoutMessage = timeoutMsg,
            emptyResponseMessage = emptyRespMsg,
            genericErrorFormat = genericErrorFmt,
        )
    }

    val copyRecipe: (RecipeSuggestion) -> Unit = { recipe ->
        val formatted = viewModel.formatRecipeForCopy(recipe)
        val clipboardManager =
            context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboardManager?.setPrimaryClip(ClipData.newPlainText(recipe.name, formatted))
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(copiedMsg)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
            )
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val isExpandedLayout = maxWidth >= 900.dp

            if (isExpandedLayout) {
                // Two-pane layout for tablets & foldables
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.46f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        HeroHeader()
                        RecipeFormCard(
                            ingredientsText = ingredientsText,
                            selectedMeal = selectedMeal,
                            selectedMaxTime = selectedMaxTime,
                            validationError = validationError,
                            isLoading = uiState is RecipeUiState.Loading,
                            onIngredientsChange = viewModel::onIngredientsChange,
                            onQuickIngredientClick = viewModel::appendQuickIngredient,
                            onMealSelected = viewModel::onMealSelected,
                            onMaxTimeSelected = viewModel::onMaxTimeSelected,
                            onSubmit = triggerGeneration,
                            onClear = viewModel::clearForm,
                        )
                    }

                    LazyColumn(
                        modifier = Modifier.weight(0.54f),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        item {
                            ResultsHeaderOrStatus(
                                uiState = uiState,
                                onRetry = triggerGeneration,
                            )
                        }
                        if (uiState is RecipeUiState.Success) {
                            val result = (uiState as RecipeUiState.Success).result
                            itemsIndexed(result.recipes) { index, recipe ->
                                RecipeCard(
                                    index = index,
                                    recipe = recipe,
                                    onCopyClick = { copyRecipe(recipe) },
                                )
                            }
                        }
                    }
                }
            } else {
                // Mobile / Medium responsive centered column
                val listState = rememberLazyListState()
                LaunchedEffect(uiState) {
                    if (uiState is RecipeUiState.Success) {
                        listState.animateScrollToItem(2)
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 680.dp),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 16.dp,
                            bottom = 32.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        item {
                            HeroHeader()
                        }

                        item {
                            RecipeFormCard(
                                ingredientsText = ingredientsText,
                                selectedMeal = selectedMeal,
                                selectedMaxTime = selectedMaxTime,
                                validationError = validationError,
                                isLoading = uiState is RecipeUiState.Loading,
                                onIngredientsChange = viewModel::onIngredientsChange,
                                onQuickIngredientClick = viewModel::appendQuickIngredient,
                                onMealSelected = viewModel::onMealSelected,
                                onMaxTimeSelected = viewModel::onMaxTimeSelected,
                                onSubmit = triggerGeneration,
                                onClear = viewModel::clearForm,
                            )
                        }

                        item {
                            ResultsHeaderOrStatus(
                                uiState = uiState,
                                onRetry = triggerGeneration,
                            )
                        }

                        if (uiState is RecipeUiState.Success) {
                            val result = (uiState as RecipeUiState.Success).result
                            itemsIndexed(result.recipes) { index, recipe ->
                                RecipeCard(
                                    index = index,
                                    recipe = recipe,
                                    onCopyClick = { copyRecipe(recipe) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultsHeaderOrStatus(
    uiState: RecipeUiState,
    onRetry: () -> Unit,
) {
    when (uiState) {
        RecipeUiState.Idle -> EmptyKitchenStateCard()
        RecipeUiState.Loading -> LoadingRecipesCard()
        is RecipeUiState.Error -> ErrorRecipesCard(
            message = uiState.message,
            onRetry = onRetry,
        )
        is RecipeUiState.Success -> SuccessHeaderBanner(result = uiState.result)
    }
}

@Composable
private fun EmptyKitchenStateCard() {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SoupKitchen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp),
            )
            Text(
                text = stringResource(R.string.empty_state_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.empty_state_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun LoadingRecipesCard() {
    AnimatedVisibility(
        visible = true,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("loading_card"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(40.dp),
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.loading_title),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.loading_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ErrorRecipesCard(
    message: String,
    onRetry: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("error_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
            }
            Button(
                onClick = onRetry,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("retry_button"),
                shape = MaterialTheme.shapes.medium,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.retry_button),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun SuccessHeaderBanner(result: RecipeGenerationResult) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.results_section_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (result.note.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = result.note,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
    }
}
