package com.example.cleanoutfridge.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleanoutfridge.data.remote.ApiException
import com.example.cleanoutfridge.data.remote.NetworkUnavailableException
import com.example.cleanoutfridge.data.remote.dto.CreateFridgeItemRequest
import com.example.cleanoutfridge.data.remote.dto.UpdateFridgeItemRequest
import com.example.cleanoutfridge.data.repository.FridgeItemRepository
import com.example.cleanoutfridge.model.FoodItem
import kotlinx.coroutines.launch

sealed interface FoodUiState {
    data object Loading : FoodUiState
    data class Success(val items: List<FoodItem>) : FoodUiState
    data class Error(val message: String) : FoodUiState
}

class FoodViewModel(
    private val fridgeItemRepository: FridgeItemRepository = FridgeItemRepository(),
) : ViewModel() {

    var uiState: FoodUiState by mutableStateOf(FoodUiState.Loading)
        private set

    /** Convenience accessor for screens that only need the list (empty while loading/error). */
    val items: List<FoodItem>
        get() = (uiState as? FoodUiState.Success)?.items ?: emptyList()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            uiState = FoodUiState.Loading
            uiState = try {
                val page = fridgeItemRepository.getFridgeItems(size = 200)
                FoodUiState.Success(page.items.map { it.toFoodItem() })
            } catch (e: Exception) {
                FoodUiState.Error(e.toUserMessage())
            }
        }
    }

    /** Creates a fridge item, linking [FoodItem.ingredientId] if chosen or letting the backend resolve/leave optional. */
    fun addItem(item: FoodItem, notifyHour: Int = 9) {
        viewModelScope.launch {
            try {
                val trimmedName = item.name.trim()
                val created = fridgeItemRepository.createFridgeItem(
                    CreateFridgeItemRequest(
                        ingredientId = item.ingredientId.takeIf { it > 0 },
                        name = trimmedName,
                        category = item.category,
                        emoji = item.emoji,
                        quantity = item.quantity,
                        unit = item.unit,
                        deadline = item.expiryDate,
                    ),
                )
                // Best-effort: a missing deadline (DEADLINE_REQUIRED) or a duplicate default
                // notification is not fatal to adding the item itself.
                if (created.deadline != null) {
                    runCatching {
                        fridgeItemRepository.createDefaultNotifications(
                            fridgeItemId = created.id,
                            daysBefore = listOf(3, 1),
                            notifyHour = notifyHour.coerceIn(0, 23),
                        )
                    }
                }
                refresh()
            } catch (e: Exception) {
                uiState = FoodUiState.Error(e.toUserMessage())
            }
        }
    }

    fun updateItem(item: FoodItem, clearIngredientLink: Boolean = false) {
        val fridgeItemId = item.id.toIntOrNull() ?: return
        viewModelScope.launch {
            try {
                fridgeItemRepository.updateFridgeItem(
                    fridgeItemId = fridgeItemId,
                    request = UpdateFridgeItemRequest(
                        ingredientId = item.ingredientId.takeIf { it > 0 && !clearIngredientLink },
                        clearIngredient = clearIngredientLink,
                        name = item.name.trim(),
                        category = item.category,
                        emoji = item.emoji,
                        quantity = item.quantity,
                        unit = item.unit?.trim()?.ifBlank { "개" } ?: "개",
                        deadline = item.expiryDate,
                        starred = item.starred,
                    ),
                )
                refresh()
            } catch (e: Exception) {
                uiState = FoodUiState.Error(e.toUserMessage())
            }
        }
    }

    fun deleteItem(id: String) {
        val fridgeItemId = id.toIntOrNull() ?: return
        viewModelScope.launch {
            try {
                fridgeItemRepository.deleteFridgeItem(fridgeItemId)
                refresh()
            } catch (e: Exception) {
                uiState = FoodUiState.Error(e.toUserMessage())
            }
        }
    }

    fun setStarred(id: String, starred: Boolean) {
        val fridgeItemId = id.toIntOrNull() ?: return
        val previous = uiState as? FoodUiState.Success
        if (previous != null) {
            uiState = previous.copy(
                items = previous.items.map { if (it.id == id) it.copy(starred = starred) else it },
            )
        }
        viewModelScope.launch {
            try {
                fridgeItemRepository.setStarred(fridgeItemId, starred)
            } catch (e: Exception) {
                if (previous != null) {
                    uiState = previous
                } else {
                    uiState = FoodUiState.Error(e.toUserMessage())
                }
            }
        }
    }
}

private fun Exception.toUserMessage(): String = when (this) {
    is NetworkUnavailableException -> message ?: "네트워크 연결을 확인해주세요."
    is ApiException -> message
    else -> message ?: "알 수 없는 오류가 발생했어요."
}
