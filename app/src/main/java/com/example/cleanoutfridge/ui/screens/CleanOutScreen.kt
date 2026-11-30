package com.example.cleanoutfridge.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cleanoutfridge.data.CleanOutViewModel
import com.example.cleanoutfridge.data.RecommendationState
import com.example.cleanoutfridge.data.SelectableItemsState
import com.example.cleanoutfridge.data.remote.dto.FridgeStockStatus
import com.example.cleanoutfridge.data.remote.dto.OwnershipStatus
import com.example.cleanoutfridge.data.remote.dto.RecipeRecommendationDto
import com.example.cleanoutfridge.data.remote.dto.SelectableFridgeItemDto
import com.example.cleanoutfridge.model.FoodItem
import com.example.cleanoutfridge.model.emojiForCategory
import com.example.cleanoutfridge.model.formatQuantity
import com.example.cleanoutfridge.model.normalizeCategoryForForm
import com.example.cleanoutfridge.ui.theme.AppFonts
import com.example.cleanoutfridge.ui.theme.FoodColors

private const val PICKER_ALL = "__ALL__"
private const val PICKER_EXPIRING = "__EXPIRING__"
private const val PICKER_STARRED = "__STARRED__"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CleanOutScreen(
    fridgeItems: List<FoodItem> = emptyList(),
    viewModel: CleanOutViewModel = viewModel(),
    modifier: Modifier = Modifier,
) {
    val selectableState = viewModel.selectableState
    val recommendationState = viewModel.recommendationState
    val selectedIds = viewModel.selectedFridgeItemIds
    var pickerInitialFilter by remember { mutableStateOf<String?>(null) }

    val refreshSignature = remember(fridgeItems) {
        fridgeItems.map { Triple(it.id, it.ingredientId, it.expiryDate) }
    }
    LaunchedEffect(refreshSignature) {
        viewModel.loadSelectableItems(preserveExistingSelection = true)
    }

    val starredIds = remember(fridgeItems) {
        fridgeItems.filter { it.starred }.mapNotNull { it.id.toIntOrNull() }.toSet()
    }

    Box(modifier = modifier.fillMaxSize().background(FoodColors.background)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            item {
                Column {
                    Text("냉털", color = FoodColors.foreground, fontFamily = AppFonts.fraunces, fontSize = 26.sp, fontWeight = FontWeight(700))
                    Text(
                        "가진 재료로 만들 수 있는 요리를 추천해 드려요",
                        color = FoodColors.mutedForeground,
                        fontFamily = AppFonts.inter,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            item {
                Column(modifier = Modifier.padding(top = 24.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("재료 선택", color = FoodColors.foreground, fontFamily = AppFonts.fraunces, fontSize = 18.sp, fontWeight = FontWeight(700))
                            Text(
                                "  ${selectedIds.size}개 선택",
                                color = FoodColors.mutedForeground,
                                fontFamily = AppFonts.mono,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
                            )
                        }
                        if (selectableState is SelectableItemsState.Success && selectableState.items.isNotEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(FoodColors.primarySoft)
                                        .border(1.dp, FoodColors.primary.copy(alpha = 0.4f), CircleShape)
                                        .clickable { pickerInitialFilter = PICKER_ALL }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, tint = FoodColors.primary, modifier = Modifier.size(14.dp))
                                    Text("재료 고르기", color = FoodColors.primary, fontFamily = AppFonts.inter, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                val hasSelected = selectedIds.isNotEmpty()
                                Row(
                                    modifier = Modifier
                                        .alpha(if (hasSelected) 1f else 0.45f)
                                        .clip(CircleShape)
                                        .background(FoodColors.expiredSoft)
                                        .border(1.dp, FoodColors.expired.copy(alpha = 0.45f), CircleShape)
                                        .clickable(enabled = hasSelected) { viewModel.clearSelection() }
                                        .padding(horizontal = 11.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("선택 해제", color = FoodColors.expired, fontFamily = AppFonts.inter, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))

                    when (selectableState) {
                        is SelectableItemsState.Loading -> {
                            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = FoodColors.primary)
                            }
                        }
                        is SelectableItemsState.Error -> {
                            Text(selectableState.message, color = FoodColors.urgent, fontFamily = AppFonts.inter, fontSize = 13.sp)
                        }
                        is SelectableItemsState.Success -> {
                            val allItems = selectableState.items
                            val selectableItems = allItems.filter { it.selectable }
                            if (allItems.isEmpty()) {
                                Text("냉장고에 등록된 재료가 없어요", color = FoodColors.mutedForeground, fontFamily = AppFonts.inter, fontSize = 13.sp)
                            } else {
                                val expiringIds = selectableItems
                                    .filter { it.status == FridgeStockStatus.EXPIRING }
                                    .map { it.fridgeItemId }
                                    .toSet()
                                val favSelectableIds = selectableItems
                                    .filter { it.fridgeItemId in starredIds }
                                    .map { it.fridgeItemId }
                                    .toSet()
                                val allSelectableIds = selectableItems.map { it.fridgeItemId }.toSet()

                                QuickFilterRow(
                                    selectedIds = selectedIds,
                                    expiringIds = expiringIds,
                                    favoriteIds = favSelectableIds,
                                    allSelectableIds = allSelectableIds,
                                    onApplyPreset = viewModel::replaceSelection,
                                    onOpenFavorites = { pickerInitialFilter = PICKER_STARRED },
                                )

                                Spacer(Modifier.height(12.dp))

                                val selectedRows = selectableItems.filter { it.fridgeItemId in selectedIds }
                                if (selectedRows.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(FoodColors.card)
                                            .border(1.dp, FoodColors.border, RoundedCornerShape(14.dp))
                                            .clickable { pickerInitialFilter = PICKER_ALL }
                                            .padding(16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            "재료를 선택해 레시피를 추천받아보세요 · 눌러서 재료 고르기",
                                            color = FoodColors.mutedForeground,
                                            fontFamily = AppFonts.inter,
                                            fontSize = 12.sp,
                                        )
                                    }
                                } else {
                                    val visibleRows = selectedRows.take(6)
                                    val hiddenCount = (selectedRows.size - visibleRows.size).coerceAtLeast(0)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        visibleRows.forEach { row ->
                                            SelectedSummaryChip(
                                                row = row,
                                                onRemove = { viewModel.toggleSelection(row.fridgeItemId) },
                                            )
                                        }
                                        if (hiddenCount > 0) {
                                            ActionChip(
                                                label = "+${hiddenCount}개 더보기",
                                                onClick = { pickerInitialFilter = PICKER_ALL },
                                            )
                                        }
                                        ActionChip(
                                            label = "+ 재료 추가/변경",
                                            onClick = { pickerInitialFilter = PICKER_ALL },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = { viewModel.requestRecommendations() },
                        enabled = selectedIds.isNotEmpty() && recommendationState !is RecommendationState.Loading,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FoodColors.primary,
                            disabledContainerColor = FoodColors.primary.copy(alpha = 0.4f),
                        ),
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        Text("레시피 추천 받기", color = Color.White, fontFamily = AppFonts.fraunces, fontSize = 15.sp, fontWeight = FontWeight(700))
                    }
                }
            }

            item {
                Text(
                    "이런 요리는 어때요?",
                    color = FoodColors.foreground,
                    fontFamily = AppFonts.fraunces,
                    fontSize = 16.sp,
                    fontWeight = FontWeight(700),
                    modifier = Modifier.padding(top = 24.dp),
                )
            }

            when (recommendationState) {
                is RecommendationState.Idle -> {
                    item { InfoCard("재료를 선택하고 레시피 추천을 받아보세요") }
                }
                is RecommendationState.Loading -> {
                    item {
                        Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = FoodColors.primary)
                        }
                    }
                }
                is RecommendationState.Error -> {
                    item { InfoCard(recommendationState.message) }
                }
                is RecommendationState.Success -> {
                    if (recommendationState.recommendations.isEmpty()) {
                        item {
                            InfoCard(recommendationState.emptyReason ?: "선택한 재료로 만들 수 있는 레시피가 없어요")
                        }
                    } else {
                        recommendationState.recommendations.forEach { recommendation ->
                            item { RecipeCard(recommendation, modifier = Modifier.padding(top = 12.dp)) }
                        }
                    }
                }
            }
        }

        val initialFilter = pickerInitialFilter
        if (initialFilter != null && selectableState is SelectableItemsState.Success) {
            CleanOutIngredientPickerSheet(
                items = selectableState.items,
                selectedIds = selectedIds,
                starredIds = starredIds,
                initialFilter = initialFilter,
                onToggleItem = viewModel::toggleSelection,
                onReplaceSelection = viewModel::replaceSelection,
                onDismiss = { pickerInitialFilter = null },
            )
        }
    }
}

@Composable
private fun QuickFilterRow(
    selectedIds: Set<Int>,
    expiringIds: Set<Int>,
    favoriteIds: Set<Int>,
    allSelectableIds: Set<Int>,
    onApplyPreset: (Set<Int>) -> Unit,
    onOpenFavorites: () -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            val active = expiringIds.isNotEmpty() && selectedIds == expiringIds
            QuickPresetChip(
                label = "⏰ 임박만 (${expiringIds.size})",
                selected = active,
                enabled = expiringIds.isNotEmpty(),
                onClick = { onApplyPreset(expiringIds) },
            )
        }
        item {
            val active = favoriteIds.isNotEmpty() && selectedIds == favoriteIds
            QuickPresetChip(
                label = "⭐ 즐겨찾기 (${favoriteIds.size})",
                selected = active,
                onClick = {
                    if (favoriteIds.isNotEmpty()) {
                        onApplyPreset(favoriteIds)
                    } else {
                        onOpenFavorites()
                    }
                },
            )
        }
        if (allSelectableIds.isNotEmpty()) {
            item {
                val active = selectedIds == allSelectableIds
                QuickPresetChip(
                    label = "전체 선택 (${allSelectableIds.size})",
                    selected = active,
                    onClick = { onApplyPreset(allSelectableIds) },
                )
            }
        }
    }
}

@Composable
private fun QuickPresetChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.45f)
            .clip(CircleShape)
            .background(if (selected) FoodColors.primarySoft else FoodColors.card)
            .border(1.dp, if (selected) FoodColors.primary else FoodColors.border, CircleShape)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = if (selected) FoodColors.primary else FoodColors.foreground,
            fontFamily = AppFonts.inter,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun SelectedSummaryChip(row: SelectableFridgeItemDto, onRemove: () -> Unit) {
    val emoji = row.ingredient.emoji?.takeIf { it.isNotBlank() } ?: emojiForCategory(row.ingredient.category)
    val suffix = if (row.status == FridgeStockStatus.EXPIRING) " ⏰" else ""
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(FoodColors.primarySoft)
            .border(1.dp, FoodColors.primary, CircleShape)
            .clickable { onRemove() }
            .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(emoji, fontSize = 13.sp)
        Text(
            "${row.ingredient.name}$suffix",
            color = FoodColors.primary,
            fontFamily = AppFonts.inter,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(Icons.Filled.Close, contentDescription = "선택 해제", tint = FoodColors.primary, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun ActionChip(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(FoodColors.muted)
            .border(1.dp, FoodColors.border, CircleShape)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = FoodColors.mutedForeground,
            fontFamily = AppFonts.inter,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun CleanOutIngredientPickerSheet(
    items: List<SelectableFridgeItemDto>,
    selectedIds: Set<Int>,
    starredIds: Set<Int>,
    initialFilter: String = PICKER_ALL,
    onToggleItem: (Int) -> Unit,
    onReplaceSelection: (Set<Int>) -> Unit,
    onDismiss: () -> Unit,
) {
    var search by remember { mutableStateOf("") }
    var activeFilter by remember(initialFilter) { mutableStateOf(initialFilter) }
    var showUnlinked by remember { mutableStateOf(false) }

    val selectableItems = remember(items) { items.filter { it.selectable } }
    val unlinkedItems = remember(items) { items.filter { !it.selectable } }

    val categoryOptions = remember(selectableItems) {
        selectableItems
            .map { normalizeCategoryForForm(it.ingredient.category)?.id ?: it.ingredient.category.orEmpty() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    val filteredSelectable = remember(selectableItems, search, activeFilter, starredIds) {
        val keyword = search.trim()
        selectableItems.filter { row ->
            val matchesKeyword = keyword.isEmpty() || row.ingredient.name.contains(keyword, ignoreCase = true)
            val normalizedCat = normalizeCategoryForForm(row.ingredient.category)?.id ?: row.ingredient.category.orEmpty()
            val matchesFilter = when (activeFilter) {
                PICKER_ALL -> true
                PICKER_EXPIRING -> row.status == FridgeStockStatus.EXPIRING
                PICKER_STARRED -> row.fridgeItemId in starredIds
                else -> normalizedCat == activeFilter
            }
            matchesKeyword && matchesFilter
        }
    }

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
                .fillMaxHeight(0.84f)
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(FoodColors.card)
                .clickable(enabled = false) {}
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        "냉털 재료 고르기",
                        fontFamily = AppFonts.fraunces,
                        fontWeight = FontWeight(700),
                        fontSize = 18.sp,
                        color = FoodColors.foreground,
                    )
                    Text(
                        "추천에 사용할 재료를 선택하세요 (${selectedIds.size}개 선택됨)",
                        fontFamily = AppFonts.inter,
                        fontSize = 12.sp,
                        color = FoodColors.mutedForeground,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(34.dp).clip(CircleShape).background(FoodColors.muted),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "닫기", tint = FoodColors.mutedForeground, modifier = Modifier.size(16.dp))
                }
            }

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("재료 이름으로 검색", fontFamily = AppFonts.inter, fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = FoodColors.mutedForeground, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = FoodColors.primary,
                    unfocusedBorderColor = FoodColors.border,
                    focusedContainerColor = FoodColors.muted,
                    unfocusedContainerColor = FoodColors.muted,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(10.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    QuickPresetChip(
                        label = "전체 (${selectableItems.size})",
                        selected = activeFilter == PICKER_ALL,
                        onClick = { activeFilter = PICKER_ALL },
                    )
                }
                val expiringCount = selectableItems.count { it.status == FridgeStockStatus.EXPIRING }
                item {
                    QuickPresetChip(
                        label = "⏰ 임박 ($expiringCount)",
                        selected = activeFilter == PICKER_EXPIRING,
                        onClick = { activeFilter = PICKER_EXPIRING },
                    )
                }
                val favCount = selectableItems.count { it.fridgeItemId in starredIds }
                item {
                    QuickPresetChip(
                        label = "⭐ 즐겨찾기 ($favCount)",
                        selected = activeFilter == PICKER_STARRED,
                        onClick = { activeFilter = PICKER_STARRED },
                    )
                }
                items(categoryOptions) { cat ->
                    QuickPresetChip(
                        label = "${emojiForCategory(cat)} $cat",
                        selected = activeFilter == cat,
                        onClick = { activeFilter = cat },
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            val filteredIds = filteredSelectable.map { it.fridgeItemId }.toSet()
            val allFilteredSelected = filteredIds.isNotEmpty() && filteredIds.all { it in selectedIds }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "표시된 재료 ${filteredSelectable.size}개",
                    color = FoodColors.mutedForeground,
                    fontFamily = AppFonts.mono,
                    fontSize = 11.sp,
                )
                if (filteredIds.isNotEmpty()) {
                    Text(
                        if (allFilteredSelected) "현재 목록 선택 해제" else "현재 목록 전체 선택",
                        color = FoodColors.primary,
                        fontFamily = AppFonts.inter,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            val updated = if (allFilteredSelected) {
                                selectedIds - filteredIds
                            } else {
                                selectedIds + filteredIds
                            }
                            onReplaceSelection(updated)
                        },
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                if (filteredSelectable.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (activeFilter == PICKER_STARRED && search.isBlank()) {
                                    "즐겨찾기한 재료가 없어요\n냉장고에서 별 아이콘을 눌러 등록해보세요"
                                } else {
                                    "조건에 맞는 재료가 없어요"
                                },
                                color = FoodColors.mutedForeground,
                                fontFamily = AppFonts.inter,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    items(filteredSelectable, key = { it.fridgeItemId }) { row ->
                        PickerIngredientRow(
                            row = row,
                            selected = row.fridgeItemId in selectedIds,
                            starred = row.fridgeItemId in starredIds,
                            onClick = { onToggleItem(row.fridgeItemId) },
                        )
                    }
                }

                if (unlinkedItems.isNotEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(FoodColors.muted)
                                .clickable { showUnlinked = !showUnlinked }
                                .padding(12.dp),
                        ) {
                            Text(
                                "표준 식재료 미연결 (${unlinkedItems.size}개) · ${if (showUnlinked) "접기" else "보기"}",
                                color = FoodColors.mutedForeground,
                                fontFamily = AppFonts.inter,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "냉장고 탭에서 표준 식재료를 연결하면 레시피 추천에 사용할 수 있어요.",
                                color = FoodColors.mutedForeground,
                                fontFamily = AppFonts.inter,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                            if (showUnlinked) {
                                Spacer(Modifier.height(8.dp))
                                unlinkedItems.forEach { row ->
                                    Text(
                                        "· ${row.ingredient.name}",
                                        color = FoodColors.mutedForeground,
                                        fontFamily = AppFonts.inter,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = FoodColors.primary),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Text(
                    "${selectedIds.size}개 선택 완료",
                    color = Color.White,
                    fontFamily = AppFonts.fraunces,
                    fontSize = 15.sp,
                    fontWeight = FontWeight(700),
                )
            }
        }
    }
}

@Composable
private fun PickerIngredientRow(
    row: SelectableFridgeItemDto,
    selected: Boolean,
    starred: Boolean,
    onClick: () -> Unit,
) {
    val emoji = row.ingredient.emoji?.takeIf { it.isNotBlank() } ?: emojiForCategory(row.ingredient.category)
    val categoryLabel = normalizeCategoryForForm(row.ingredient.category)?.id ?: row.ingredient.category.orEmpty()
    val quantityDisplay = "${formatQuantity(row.quantity)}${row.unit?.ifBlank { "개" } ?: "개"}"
    val dDay = row.daysUntilDeadline?.let { if (it == 0) "D-day" else "D-$it" }
    val meta = listOfNotNull(
        categoryLabel.takeIf { it.isNotBlank() },
        quantityDisplay,
        dDay,
    ).joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) FoodColors.primarySoft else FoodColors.background)
            .border(1.5.dp, if (selected) FoodColors.primary else FoodColors.border, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (selected) FoodColors.primary else Color.Transparent)
                .border(1.5.dp, if (selected) FoodColors.primary else FoodColors.mutedForeground, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
            }
        }
        Text(emoji, fontSize = 18.sp)
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    row.ingredient.name,
                    color = FoodColors.foreground,
                    fontFamily = AppFonts.inter,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (starred) {
                    Text("★", color = FoodColors.warn, fontSize = 12.sp)
                }
            }
            if (meta.isNotEmpty()) {
                Text(meta, color = FoodColors.mutedForeground, fontFamily = AppFonts.mono, fontSize = 11.sp)
            }
        }
        if (row.status == FridgeStockStatus.EXPIRING) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(FoodColors.urgentSoft)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text("임박", color = FoodColors.urgent, fontFamily = AppFonts.inter, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun InfoCard(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .background(FoodColors.card, RoundedCornerShape(14.dp))
            .border(1.dp, FoodColors.border, RoundedCornerShape(14.dp))
            .padding(20.dp),
    ) {
        Text(message, color = FoodColors.mutedForeground, fontFamily = AppFonts.inter, fontSize = 13.sp)
    }
}

@Composable
private fun RecipeCard(recommendation: RecipeRecommendationDto, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val recipe = recommendation.recipe

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(FoodColors.card, RoundedCornerShape(14.dp))
            .border(1.dp, FoodColors.border, RoundedCornerShape(14.dp))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                recipe.title,
                color = FoodColors.foreground,
                fontFamily = AppFonts.fraunces,
                fontSize = 16.sp,
                fontWeight = FontWeight(700),
                modifier = Modifier.weight(1f),
            )
            if (recommendation.expiringTargeted) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(FoodColors.urgentSoft)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text("임박재료 활용", color = FoodColors.urgent, fontFamily = AppFonts.inter, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        recommendation.recommendationReason?.let {
            Text(it, color = FoodColors.mutedForeground, fontFamily = AppFonts.inter, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 6.dp))
        }

        Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            recipe.method?.let { Text(it, color = FoodColors.mutedForeground, fontFamily = AppFonts.mono, fontSize = 11.sp) }
            recipe.cooktime?.let { Text(it, color = FoodColors.mutedForeground, fontFamily = AppFonts.mono, fontSize = 11.sp) }
            recipe.portion?.let { Text(it, color = FoodColors.mutedForeground, fontFamily = AppFonts.mono, fontSize = 11.sp) }
        }

        if (recommendation.ingredients.isNotEmpty()) {
            Row(
                modifier = Modifier.padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                recommendation.ingredients.take(5).forEach { ingredient ->
                    val (bg, fg) = when (ingredient.ownershipStatus) {
                        OwnershipStatus.AVAILABLE -> FoodColors.primarySoft to FoodColors.primary
                        OwnershipStatus.EXPIRING -> FoodColors.urgentSoft to FoodColors.urgent
                        OwnershipStatus.MISSING -> FoodColors.muted to FoodColors.mutedForeground
                    }
                    Row(modifier = Modifier.clip(CircleShape).background(bg).padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Text(ingredient.name, color = fg, fontFamily = AppFonts.inter, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        recommendation.externalSearch?.let { external ->
            Text(
                "만개의레시피에서 보기 ↗",
                color = FoodColors.primary,
                fontFamily = AppFonts.inter,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .padding(top = 14.dp)
                    .clickable {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(external.url)))
                    },
            )
        }
    }
}
