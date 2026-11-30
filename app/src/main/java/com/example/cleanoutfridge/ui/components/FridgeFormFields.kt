package com.example.cleanoutfridge.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cleanoutfridge.data.remote.dto.IngredientDto
import com.example.cleanoutfridge.model.CATEGORIES
import com.example.cleanoutfridge.model.UNIT_PRESETS
import com.example.cleanoutfridge.model.emojiForCategory
import com.example.cleanoutfridge.model.isValidIsoDate
import com.example.cleanoutfridge.ui.theme.AppFonts
import com.example.cleanoutfridge.ui.theme.FoodColors

@Composable
fun CategoryGrid(selectedId: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CATEGORIES.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { cat ->
                    val selected = selectedId == cat.id
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) FoodColors.primarySoft else FoodColors.muted)
                            .border(2.dp, if (selected) FoodColors.primary else Color.Transparent, RoundedCornerShape(16.dp))
                            .clickable { onSelect(cat.id) }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(cat.emoji, fontSize = 20.sp)
                        Text(
                            cat.label,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) FoodColors.primary else FoodColors.mutedForeground,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IngredientSuggestionSection(
    linkedName: String?,
    suggestions: List<IngredientDto>,
    onSelect: (IngredientDto) -> Unit,
    onClearLink: () -> Unit,
) {
    if (linkedName != null) {
        Row(
            modifier = Modifier
                .padding(top = 8.dp)
                .clip(CircleShape)
                .background(FoodColors.primarySoft)
                .border(1.dp, FoodColors.primary, CircleShape)
                .clickable { onClearLink() }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "연결된 표준 식재료: $linkedName",
                fontFamily = AppFonts.dmSans,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = FoodColors.primary,
            )
            Icon(
                Icons.Filled.Close,
                contentDescription = "연결 해제",
                tint = FoodColors.primary,
                modifier = Modifier.size(14.dp),
            )
        }
    } else if (suggestions.isNotEmpty()) {
        Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "연결할 표준 식재료 추천 (선택)",
                fontFamily = AppFonts.dmSans,
                fontSize = 11.sp,
                color = FoodColors.mutedForeground,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                suggestions.forEach { dto ->
                    val chipEmoji = dto.emoji?.takeIf { it.isNotBlank() } ?: emojiForCategory(dto.category)
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(FoodColors.card)
                            .border(1.dp, FoodColors.border, CircleShape)
                            .clickable { onSelect(dto) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(chipEmoji, fontSize = 13.sp)
                        Text(
                            dto.name,
                            fontFamily = AppFonts.dmSans,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = FoodColors.foreground,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuantityUnitFields(
    quantityText: String,
    unit: String,
    onQuantityChange: (String) -> Unit,
    onUnitChange: (String) -> Unit,
    containerColor: Color = FoodColors.muted,
    modifier: Modifier = Modifier,
) {
    val parsedQuantity = quantityText.trim().toDoubleOrNull()
    val quantityInvalid = quantityText.isNotEmpty() && (parsedQuantity == null || parsedQuantity <= 0.0)
    val unitInvalid = unit.isEmpty()

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = quantityText,
                onValueChange = { raw ->
                    val filtered = raw.filter { it.isDigit() || it == '.' }
                    if (filtered.count { it == '.' } <= 1) {
                        onQuantityChange(filtered)
                    }
                },
                label = { Text("수량", fontSize = 11.sp) },
                placeholder = { Text("1") },
                isError = quantityInvalid,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(16.dp),
                textStyle = LocalTextStyle.current.copy(fontFamily = AppFonts.dmMono),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = FoodColors.primary,
                    unfocusedBorderColor = FoodColors.border,
                    focusedContainerColor = containerColor,
                    unfocusedContainerColor = containerColor,
                ),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = unit,
                onValueChange = onUnitChange,
                label = { Text("단위", fontSize = 11.sp) },
                placeholder = { Text("개") },
                isError = unitInvalid,
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                textStyle = LocalTextStyle.current.copy(fontFamily = AppFonts.dmSans),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = FoodColors.primary,
                    unfocusedBorderColor = FoodColors.border,
                    focusedContainerColor = containerColor,
                    unfocusedContainerColor = containerColor,
                ),
                modifier = Modifier.weight(1f),
            )
        }
        if (quantityInvalid) {
            Text(
                "0보다 큰 숫자를 입력해주세요",
                fontFamily = AppFonts.dmSans,
                fontSize = 11.sp,
                color = FoodColors.urgent,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            UNIT_PRESETS.forEach { preset ->
                val selected = unit.trim() == preset
                Text(
                    preset,
                    fontFamily = AppFonts.dmSans,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) FoodColors.primary else FoodColors.mutedForeground,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) FoodColors.primarySoft else FoodColors.muted)
                        .border(
                            1.dp,
                            if (selected) FoodColors.primary else FoodColors.border,
                            CircleShape,
                        )
                        .clickable { onUnitChange(preset) }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
fun DateField(
    value: String,
    onValueChange: (String) -> Unit,
    containerColor: Color = FoodColors.muted,
    modifier: Modifier = Modifier,
) {
    val isInvalid = value.isNotEmpty() && !isValidIsoDate(value)
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text("YYYY-MM-DD") },
        isError = isInvalid,
        supportingText = if (isInvalid) {
            { Text("YYYY-MM-DD 또는 8자리 숫자(예: 20261207)로 입력해주세요", fontSize = 11.sp) }
        } else {
            null
        },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        textStyle = LocalTextStyle.current.copy(fontFamily = AppFonts.dmMono),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = FoodColors.primary,
            unfocusedBorderColor = FoodColors.border,
            focusedContainerColor = containerColor,
            unfocusedContainerColor = containerColor,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}
