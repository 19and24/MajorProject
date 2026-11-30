package com.example.cleanoutfridge.data

import com.example.cleanoutfridge.data.remote.dto.FridgeItemDto
import com.example.cleanoutfridge.model.FoodItem
import com.example.cleanoutfridge.model.emojiForCategory

/** deadline/createdAt are already yyyy-MM-dd (deadline) or ISO instant (createdAt) per §5; fall back to today for missing ones. */
fun FridgeItemDto.toFoodItem(): FoodItem {
    val resolvedCategory = category ?: ingredient?.category ?: "기타"
    val resolvedName = name ?: ingredient?.name ?: ""
    val rawEmoji = emoji?.takeIf { it.isNotBlank() } ?: ingredient?.emoji?.takeIf { it.isNotBlank() }
    val resolvedEmoji = if (resolvedCategory == "유제품" && rawEmoji == "🥚") {
        emojiForCategory(resolvedCategory)
    } else {
        rawEmoji ?: emojiForCategory(resolvedCategory)
    }
    return FoodItem(
        id = id.toString(),
        ingredientId = ingredient?.id ?: 0,
        name = resolvedName,
        category = resolvedCategory,
        expiryDate = deadline ?: com.example.cleanoutfridge.model.today(),
        emoji = resolvedEmoji,
        addedDate = createdAt?.take(10) ?: com.example.cleanoutfridge.model.today(),
        quantity = quantity,
        unit = unit,
        starred = starred,
    )
}
