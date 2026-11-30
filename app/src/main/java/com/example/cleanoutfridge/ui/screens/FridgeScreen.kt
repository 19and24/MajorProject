package com.example.cleanoutfridge.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cleanoutfridge.data.remote.dto.IngredientDto
import com.example.cleanoutfridge.data.repository.IngredientRepository
import com.example.cleanoutfridge.model.FoodItem
import com.example.cleanoutfridge.model.categoryById
import com.example.cleanoutfridge.model.emojiForCategory
import com.example.cleanoutfridge.model.fmtDate
import com.example.cleanoutfridge.model.formatQuantity
import com.example.cleanoutfridge.model.getDays
import com.example.cleanoutfridge.model.isValidIsoDate
import com.example.cleanoutfridge.model.normalizeCategoryForForm
import com.example.cleanoutfridge.model.normalizeIsoDate
import com.example.cleanoutfridge.ui.components.CategoryGrid
import com.example.cleanoutfridge.ui.components.DateField
import com.example.cleanoutfridge.ui.components.EmojiPickerDialog
import com.example.cleanoutfridge.ui.components.EmojiPickerSquareButton
import com.example.cleanoutfridge.ui.components.IngredientSuggestionSection
import com.example.cleanoutfridge.ui.components.QuantityUnitFields
import com.example.cleanoutfridge.ui.theme.AppFonts
import com.example.cleanoutfridge.ui.theme.FoodColors
import kotlinx.coroutines.delay

private const val FILTER_STARRED = "__STARRED__"

@Composable
fun FridgeScreen(
    items: List<FoodItem>,
    onUpdate: (FoodItem, Boolean) -> Unit,
    onToggleStar: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedFilter by remember { mutableStateOf<String?>(null) }
    var editingItem by remember { mutableStateOf<FoodItem?>(null) }
    val ingredientRepository = remember { IngredientRepository() }

    val starredCount = remember(items) { items.count { it.starred } }
    val categoryCounts = remember(items) {
        items.groupingBy { it.category }.eachCount().entries.sortedByDescending { it.value }
    }
    val filtered = remember(items, selectedFilter) {
        items.filter {
            when (selectedFilter) {
                null -> true
                FILTER_STARRED -> it.starred
                else -> it.category == selectedFilter
            }
        }.sortedBy { getDays(it.expiryDate) }
    }

    Box(modifier = modifier.fillMaxSize().background(FoodColors.background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("냉장고", color = FoodColors.foreground, fontFamily = AppFonts.fraunces, fontSize = 26.sp, fontWeight = FontWeight(700))
                    Box(
                        modifier = Modifier.background(FoodColors.primary, RoundedCornerShape(5.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text("${items.size}개", color = FoodColors.primaryForeground, fontFamily = AppFonts.mono, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (items.isNotEmpty()) {
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            CategoryCard(
                                emoji = "🥗",
                                label = "전체",
                                count = items.size,
                                selected = selectedFilter == null,
                                onClick = { selectedFilter = null },
                            )
                        }
                        item {
                            CategoryCard(
                                emoji = "⭐",
                                label = "즐겨찾기",
                                count = starredCount,
                                selected = selectedFilter == FILTER_STARRED,
                                onClick = {
                                    selectedFilter = if (selectedFilter == FILTER_STARRED) null else FILTER_STARRED
                                },
                            )
                        }
                        items(categoryCounts, key = { it.key }) { entry ->
                            CategoryCard(
                                emoji = emojiForCategory(entry.key),
                                label = entry.key,
                                count = entry.value,
                                selected = selectedFilter == entry.key,
                                onClick = { selectedFilter = if (selectedFilter == entry.key) null else entry.key },
                            )
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .fillMaxWidth()
                            .height(96.dp)
                            .background(FoodColors.card, RoundedCornerShape(14.dp))
                            .border(1.dp, FoodColors.border, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            when (selectedFilter) {
                                null -> "냉장고가 비어있어요"
                                FILTER_STARRED -> "즐겨찾기한 재료가 없어요"
                                else -> "${selectedFilter} 카테고리에 재료가 없어요"
                            },
                            color = FoodColors.mutedForeground,
                            fontFamily = AppFonts.inter,
                            fontSize = 13.sp,
                        )
                    }
                }
            } else {
                items(filtered, key = { it.id }) { food ->
                    FridgeFoodRow(
                        food = food,
                        days = getDays(food.expiryDate),
                        onClick = { editingItem = food },
                        onToggleStar = { onToggleStar(food.id, !food.starred) },
                        onDelete = { onDelete(food.id) },
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
        }

        editingItem?.let { current ->
            FridgeItemDetailEditSheet(
                item = current,
                ingredientRepository = ingredientRepository,
                onDismiss = { editingItem = null },
                onToggleStar = { starred ->
                    onToggleStar(current.id, starred)
                    editingItem = current.copy(starred = starred)
                },
                onSave = { updated, clearLink ->
                    onUpdate(updated, clearLink)
                    editingItem = null
                },
                onDelete = {
                    onDelete(current.id)
                    editingItem = null
                },
            )
        }
    }
}

@Composable
private fun CategoryCard(
    emoji: String,
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(76.dp)
            .background(if (selected) FoodColors.primarySoft else FoodColors.card, RoundedCornerShape(14.dp))
            .border(1.dp, if (selected) FoodColors.primary else FoodColors.border, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(emoji, fontSize = 20.sp)
        Text(
            label,
            color = if (selected) FoodColors.primary else FoodColors.foreground,
            fontFamily = AppFonts.inter,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(top = 5.dp),
        )
        Text(
            "${count}개",
            color = if (selected) FoodColors.primary else FoodColors.mutedForeground,
            fontFamily = AppFonts.mono,
            fontSize = 10.sp,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun FridgeFoodRow(
    food: FoodItem,
    days: Int,
    onClick: () -> Unit,
    onToggleStar: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = when {
        days < 0 -> FoodColors.expired
        days <= 3 -> FoodColors.urgent
        else -> FoodColors.primary
    }
    val quantityDisplay = "${formatQuantity(food.quantity)}${food.unit?.ifBlank { "개" } ?: "개"}"
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(FoodColors.card)
            .border(1.dp, FoodColors.border, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(40.dp).background(accent.copy(alpha = .1f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) { Text(food.emoji, fontSize = 20.sp) }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                food.name,
                color = FoodColors.foreground,
                fontFamily = AppFonts.inter,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${food.category} · $quantityDisplay · ${fmtDate(food.expiryDate)}",
                color = FoodColors.mutedForeground,
                fontFamily = AppFonts.mono,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(daysLabel(days), color = accent, fontFamily = AppFonts.mono, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        IconButton(onClick = onToggleStar) {
            Icon(
                imageVector = if (food.starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                contentDescription = if (food.starred) "즐겨찾기 해제" else "즐겨찾기 등록",
                tint = if (food.starred) FoodColors.warn else FoodColors.mutedForeground,
                modifier = Modifier.size(19.dp),
            )
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Filled.Delete, contentDescription = "삭제", tint = FoodColors.mutedForeground, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun FridgeItemDetailEditSheet(
    item: FoodItem,
    ingredientRepository: IngredientRepository,
    onDismiss: () -> Unit,
    onToggleStar: (Boolean) -> Unit,
    onSave: (FoodItem, Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val initialCatId = normalizeCategoryForForm(item.category)?.id ?: item.category
    var name by remember(item.id) { mutableStateOf(item.name) }
    var category by remember(item.id) { mutableStateOf(initialCatId) }
    var emoji by remember(item.id) { mutableStateOf(item.emoji.ifBlank { emojiForCategory(initialCatId) }) }
    var emojiCustomized by remember(item.id) { mutableStateOf(emoji != emojiForCategory(initialCatId)) }
    var showEmojiPicker by remember(item.id) { mutableStateOf(false) }
    var quantityText by remember(item.id) { mutableStateOf(formatQuantity(item.quantity)) }
    var unit by remember(item.id) { mutableStateOf(item.unit?.ifBlank { "개" } ?: "개") }
    var expiryDate by remember(item.id) { mutableStateOf(normalizeIsoDate(item.expiryDate) ?: item.expiryDate.take(10)) }
    var starred by remember(item.id) { mutableStateOf(item.starred) }

    var linkedIngredientId by remember(item.id) { mutableStateOf(item.ingredientId) }
    var linkedIngredientName by remember(item.id) {
        mutableStateOf(if (item.ingredientId > 0) item.name else null)
    }
    var suggestions by remember { mutableStateOf<List<IngredientDto>>(emptyList()) }

    LaunchedEffect(name, linkedIngredientId) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || linkedIngredientId > 0) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        suggestions = runCatching {
            ingredientRepository.getIngredients(keyword = trimmed, size = 6).items
        }.getOrDefault(emptyList())
    }

    val days = getDays(expiryDate)
    val parsedQuantity = quantityText.trim().toDoubleOrNull()
    val canSave = name.isNotBlank() &&
        parsedQuantity != null &&
        parsedQuantity > 0.0 &&
        unit.isNotBlank() &&
        isValidIsoDate(expiryDate)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(onClick = onDismiss),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(FoodColors.card)
                .clickable(enabled = false) {}
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(FoodColors.primarySoft)
                        .clickable { showEmojiPicker = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(emoji, fontSize = 22.sp)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "식재료 상세 · 수정",
                        fontFamily = AppFonts.fraunces,
                        fontWeight = FontWeight(700),
                        fontSize = 18.sp,
                        color = FoodColors.foreground,
                    )
                    Text(
                        "등록일 ${item.addedDate} · ${daysLabel(days)} · ${if (linkedIngredientId > 0) "레시피 연결됨" else "단독 항목"}",
                        fontFamily = AppFonts.mono,
                        fontSize = 11.sp,
                        color = FoodColors.mutedForeground,
                    )
                }
                IconButton(onClick = {
                    starred = !starred
                    onToggleStar(starred)
                }) {
                    Icon(
                        if (starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = "즐겨찾기",
                        tint = if (starred) FoodColors.warn else FoodColors.mutedForeground,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "닫기", tint = FoodColors.mutedForeground)
                }
            }

            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column {
                    Text("식품명", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = FoodColors.foreground)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = {
                                name = it
                                if (linkedIngredientName != it.trim()) {
                                    linkedIngredientId = 0
                                    linkedIngredientName = null
                                }
                            },
                            placeholder = { Text("예: 계란, 우유, 닭가슴살...") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = FoodColors.primary,
                                unfocusedBorderColor = FoodColors.border,
                                focusedContainerColor = FoodColors.muted,
                                unfocusedContainerColor = FoodColors.muted,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        EmojiPickerSquareButton(
                            emoji = emoji,
                            onClick = { showEmojiPicker = true },
                            containerColor = FoodColors.muted,
                        )
                    }
                    IngredientSuggestionSection(
                        linkedName = linkedIngredientName,
                        suggestions = suggestions,
                        onSelect = { dto ->
                            linkedIngredientId = dto.id
                            linkedIngredientName = dto.name
                            name = dto.name
                            normalizeCategoryForForm(dto.category)?.let { cat ->
                                category = cat.id
                                if (!emojiCustomized) emoji = cat.emoji
                            } ?: run {
                                if (!emojiCustomized) {
                                    emoji = dto.emoji?.takeIf { it.isNotBlank() } ?: emojiForCategory(dto.category)
                                }
                            }
                        },
                        onClearLink = {
                            linkedIngredientId = 0
                            linkedIngredientName = null
                        },
                    )
                }

                Column {
                    Text("카테고리", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = FoodColors.foreground)
                    Spacer(Modifier.height(6.dp))
                    CategoryGrid(
                        selectedId = category,
                        onSelect = { catId ->
                            val cat = categoryById(catId)
                            category = catId
                            if (!emojiCustomized) {
                                emoji = cat?.emoji ?: emojiForCategory(catId)
                            }
                        },
                    )
                }

                Column {
                    Text("수량 · 단위", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = FoodColors.foreground)
                    Spacer(Modifier.height(6.dp))
                    QuantityUnitFields(
                        quantityText = quantityText,
                        unit = unit,
                        onQuantityChange = { quantityText = it },
                        onUnitChange = { unit = it },
                    )
                }

                Column {
                    Text("유통기한", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = FoodColors.foreground)
                    Spacer(Modifier.height(6.dp))
                    DateField(value = expiryDate, onValueChange = { expiryDate = it })
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onDelete,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(50.dp),
                ) {
                    Text("삭제", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, color = FoodColors.expired)
                }
                Button(
                    onClick = {
                        val normalizedDate = normalizeIsoDate(expiryDate) ?: return@Button
                        val qty = parsedQuantity ?: return@Button
                        val updated = item.copy(
                            ingredientId = linkedIngredientId,
                            name = name.trim(),
                            category = category,
                            emoji = emoji,
                            quantity = qty,
                            unit = unit.trim().ifBlank { "개" },
                            expiryDate = normalizedDate,
                            starred = starred,
                        )
                        val clearLink = item.ingredientId > 0 && linkedIngredientId == 0
                        onSave(updated, clearLink)
                    },
                    enabled = canSave,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FoodColors.primary,
                        disabledContainerColor = FoodColors.primary.copy(alpha = 0.4f),
                    ),
                    modifier = Modifier.weight(2f).height(50.dp),
                ) {
                    Text("저장하기", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Black, color = Color.White)
                }
            }
        }

        if (showEmojiPicker) {
            EmojiPickerDialog(
                currentEmoji = emoji,
                defaultEmoji = emojiForCategory(category),
                onSelect = { chosen ->
                    emoji = chosen
                    emojiCustomized = true
                    showEmojiPicker = false
                },
                onResetDefault = {
                    emoji = emojiForCategory(category)
                    emojiCustomized = false
                    showEmojiPicker = false
                },
                onDismiss = { showEmojiPicker = false },
            )
        }
    }
}

private fun daysLabel(days: Int): String = when {
    days < 0 -> "${-days}일 지남"
    days == 0 -> "오늘 만료"
    else -> "D-$days"
}
