package com.example.cleanoutfridge.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleanoutfridge.data.remote.ApiException
import com.example.cleanoutfridge.data.remote.NetworkUnavailableException
import com.example.cleanoutfridge.data.remote.dto.FridgeStockStatus
import com.example.cleanoutfridge.data.remote.dto.RecipeRecommendationDto
import com.example.cleanoutfridge.data.remote.dto.SelectableFridgeItemDto
import com.example.cleanoutfridge.data.repository.RecommendationRepository
import kotlinx.coroutines.launch

sealed interface SelectableItemsState {
    data object Loading : SelectableItemsState
    data class Success(val items: List<SelectableFridgeItemDto>) : SelectableItemsState
    data class Error(val message: String) : SelectableItemsState
}

sealed interface RecommendationState {
    data object Idle : RecommendationState
    data object Loading : RecommendationState
    data class Success(
        val recommendations: List<RecipeRecommendationDto>,
        val emptyReason: String?,
    ) : RecommendationState
    data class Error(val message: String) : RecommendationState
}

/** §8 냉털 레시피 추천 화면 상태. */
class CleanOutViewModel(
    private val recommendationRepository: RecommendationRepository = RecommendationRepository(),
) : ViewModel() {

    var selectableState: SelectableItemsState by mutableStateOf(SelectableItemsState.Loading)
        private set

    var recommendationState: RecommendationState by mutableStateOf(RecommendationState.Idle)
        private set

    var selectedFridgeItemIds: Set<Int> by mutableStateOf(emptySet())
        private set

    private var hasInitializedSelection = false

    init {
        loadSelectableItems(preserveExistingSelection = false)
    }

    fun loadSelectableItems(preserveExistingSelection: Boolean = true) {
        viewModelScope.launch {
            if (selectableState !is SelectableItemsState.Success) {
                selectableState = SelectableItemsState.Loading
            }
            selectableState = try {
                val items = recommendationRepository.getSelectableFridgeItems()
                val selectableIds = items.filter { it.selectable }.map { it.fridgeItemId }.toSet()

                if (!hasInitializedSelection || !preserveExistingSelection) {
                    selectedFridgeItemIds = defaultSelectionFor(items)
                    hasInitializedSelection = true
                } else {
                    val kept = selectedFridgeItemIds.intersect(selectableIds)
                    selectedFridgeItemIds = kept.ifEmpty { defaultSelectionFor(items) }
                }
                SelectableItemsState.Success(items)
            } catch (e: Exception) {
                SelectableItemsState.Error(e.toUserMessage())
            }
        }
    }

    private fun defaultSelectionFor(items: List<SelectableFridgeItemDto>): Set<Int> {
        val selectable = items.filter { it.selectable }
        val expiring = selectable.filter { it.status == FridgeStockStatus.EXPIRING }
        return if (expiring.isNotEmpty()) {
            expiring.map { it.fridgeItemId }.toSet()
        } else {
            selectable.take(5).map { it.fridgeItemId }.toSet()
        }
    }

    fun toggleSelection(fridgeItemId: Int) {
        selectedFridgeItemIds = if (fridgeItemId in selectedFridgeItemIds) {
            selectedFridgeItemIds - fridgeItemId
        } else {
            selectedFridgeItemIds + fridgeItemId
        }
        recommendationState = RecommendationState.Idle
    }

    fun replaceSelection(ids: Set<Int>) {
        selectedFridgeItemIds = ids
        recommendationState = RecommendationState.Idle
    }

    fun clearSelection() {
        selectedFridgeItemIds = emptySet()
        recommendationState = RecommendationState.Idle
    }

    fun requestRecommendations() {
        if (selectedFridgeItemIds.isEmpty()) return
        viewModelScope.launch {
            recommendationState = RecommendationState.Loading
            recommendationState = try {
                val result = recommendationRepository.recommendRecipes(
                    selectedFridgeItemIds = selectedFridgeItemIds.toList(),
                )
                RecommendationState.Success(result.recommendations, result.emptyReason)
            } catch (e: Exception) {
                RecommendationState.Error(e.toUserMessage())
            }
        }
    }
}

private fun Exception.toUserMessage(): String = when (this) {
    is NetworkUnavailableException -> message ?: "네트워크 연결을 확인해주세요."
    is ApiException -> message
    else -> message ?: "알 수 없는 오류가 발생했어요."
}
