package com.example.cleanoutfridge.data

import com.example.cleanoutfridge.data.remote.dto.FridgeItemDto
import com.example.cleanoutfridge.model.FoodItem
import com.example.cleanoutfridge.model.emojiForCategory
import com.example.cleanoutfridge.model.normalizeCategoryForForm
import com.example.cleanoutfridge.model.normalizeIsoDate
import com.example.cleanoutfridge.model.today

/**
 * Normalizes [FridgeItemDto.deadline] (either `yyyy-MM-dd` or ISO datetime `yyyy-MM-ddTHH:mm:ss`)
 * to a date-only `yyyy-MM-dd` string, falling back to [today] when missing.
 */
fun FridgeItemDto.toFoodItem(): FoodItem {
    val rawCategory = category ?: ingredient?.category ?: "기타"
    val resolvedCategory = normalizeCategoryForForm(rawCategory)?.id ?: rawCategory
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
        expiryDate = deadline?.let { normalizeIsoDate(it) ?: it.take(10) } ?: today(),
        emoji = resolvedEmoji,
        addedDate = createdAt?.take(10) ?: today(),
        quantity = quantity,
        unit = unit,
        starred = starred,
    )
}
