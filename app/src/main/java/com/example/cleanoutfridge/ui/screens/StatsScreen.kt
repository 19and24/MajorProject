package com.example.cleanoutfridge.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cleanoutfridge.model.FoodItem
import com.example.cleanoutfridge.model.emojiForCategory
import com.example.cleanoutfridge.model.fmtDate
import com.example.cleanoutfridge.model.formatQuantity
import com.example.cleanoutfridge.model.getDays
import com.example.cleanoutfridge.ui.theme.AppFonts
import com.example.cleanoutfridge.ui.theme.FoodColors

private enum class StatsBucket(val label: String) {
    FRESH("신선"),
    URGENT("만료 임박"),
    EXPIRED("만료됨"),
    THIS_WEEK("이번 주"),
}

@Composable
fun StatsScreen(items: List<FoodItem>, modifier: Modifier = Modifier) {
    var selectedBucket by remember { mutableStateOf<StatsBucket?>(null) }

    val expired = remember(items) { items.filter { getDays(it.expiryDate) < 0 }.sortedBy { getDays(it.expiryDate) } }
    val urgent = remember(items) { items.filter { getDays(it.expiryDate) in 0..2 }.sortedBy { getDays(it.expiryDate) } }
    val thisWeek = remember(items) { items.filter { getDays(it.expiryDate) in 0..7 }.sortedBy { getDays(it.expiryDate) } }
    val fresh = remember(items) { items.filter { getDays(it.expiryDate) > 7 }.sortedBy { getDays(it.expiryDate) } }

    val bucketItems = remember(selectedBucket, fresh, urgent, expired, thisWeek) {
        when (selectedBucket) {
            StatsBucket.FRESH -> fresh
            StatsBucket.URGENT -> urgent
            StatsBucket.EXPIRED -> expired
            StatsBucket.THIS_WEEK -> thisWeek
            null -> emptyList()
        }
    }

    val catCounts = remember(items) {
        items.groupingBy { it.category }.eachCount().entries.sortedByDescending { it.value }
    }

    val statusData = remember(items) {
        listOf(
            Triple("신선", fresh.size, FoodColors.fresh),
            Triple("이번 주", thisWeek.size - urgent.size, FoodColors.warn),
            Triple("임박", urgent.size, FoodColors.urgent),
            Triple("만료", expired.size, FoodColors.expired),
        ).filter { it.second > 0 }
    }

    LazyColumn(modifier = modifier.fillMaxSize()) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 20.dp, bottom = 20.dp)) {
                Text("소비 통계", fontFamily = AppFonts.fraunces, fontWeight = FontWeight(700), fontSize = 26.sp, color = FoodColors.foreground)
                Text("총 ${items.size}개 식재료 관리 중", fontFamily = AppFonts.mono, fontSize = 12.sp, color = FoodColors.mutedForeground)
            }
        }

        item {
            SummaryGrid(
                fresh = fresh.size,
                urgent = urgent.size,
                expired = expired.size,
                thisWeek = thisWeek.size,
                selected = selectedBucket,
                onSelect = { bucket ->
                    selectedBucket = if (selectedBucket == bucket) null else bucket
                },
            )
        }

        selectedBucket?.let { bucket ->
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${bucket.label} 식재료 (${bucketItems.size}개)",
                        fontFamily = AppFonts.fraunces,
                        fontWeight = FontWeight(700),
                        fontSize = 15.sp,
                        color = FoodColors.foreground,
                    )
                    Text(
                        "닫기",
                        fontFamily = AppFonts.inter,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = FoodColors.primary,
                        modifier = Modifier.clickable { selectedBucket = null },
                    )
                }
            }
            if (bucketItems.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .fillMaxWidth()
                            .height(72.dp)
                            .background(FoodColors.card, RoundedCornerShape(14.dp))
                            .border(1.dp, FoodColors.border, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${bucket.label}에 해당하는 식재료가 없어요",
                            color = FoodColors.mutedForeground,
                            fontFamily = AppFonts.inter,
                            fontSize = 13.sp,
                        )
                    }
                }
            } else {
                items(bucketItems, key = { "stats-${bucket.name}-${it.id}" }) { food ->
                    StatsFoodRow(
                        food = food,
                        days = getDays(food.expiryDate),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp),
                    )
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }

        if (statusData.isNotEmpty()) {
            item {
                StatsCard(title = "상태별 분포") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        statusData.forEach { (label, value, color) ->
                            Column {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(label, fontFamily = AppFonts.inter, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = FoodColors.foreground)
                                    Text("${value}개", fontFamily = AppFonts.mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = color)
                                }
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(FoodColors.muted),
                                ) {
                                    val fraction = if (items.isEmpty()) 0f else value.toFloat() / items.size
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(fraction.coerceIn(0f, 1f))
                                            .height(10.dp)
                                            .background(color),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            StatsCard(title = "카테고리별 현황") {
                if (catCounts.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        CategoryDonut(catCounts = catCounts)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            catCounts.take(6).forEachIndexed { i, entry ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(modifier = Modifier.size(10.dp).background(FoodColors.pieColors[i % FoodColors.pieColors.size], RoundedCornerShape(50)))
                                    Text(
                                        "${emojiForCategory(entry.key)} ${entry.key}",
                                        fontFamily = AppFonts.inter, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = FoodColors.foreground,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text("${entry.value}", fontFamily = AppFonts.mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = FoodColors.mutedForeground)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(FoodColors.primarySoft)
                    .border(1.dp, FoodColors.primarySoftBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp),
            ) {
                Text("절약 팁", fontFamily = AppFonts.fraunces, fontWeight = FontWeight(700), fontSize = 14.sp, color = FoodColors.primaryDark)
                Spacer(Modifier.height(4.dp))
                val tip = "임박한 식재료 ${urgent.size}개를 먼저 소비하면 낭비를 줄일 수 있어요." +
                    if (expired.isNotEmpty()) " 만료된 ${expired.size}개는 바로 확인해 주세요." else " 지금 상태를 잘 유지하고 있어요."
                Text(tip, fontFamily = AppFonts.inter, fontSize = 12.sp, color = FoodColors.primaryDark, lineHeight = 18.sp)
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun StatsFoodRow(
    food: FoodItem,
    days: Int,
    modifier: Modifier = Modifier,
) {
    val accent = when {
        days < 0 -> FoodColors.expired
        days <= 3 -> FoodColors.urgent
        else -> FoodColors.primary
    }
    val quantityDisplay = "${formatQuantity(food.quantity)}${food.unit?.ifBlank { "개" } ?: "개"}"
    val dLabel = when {
        days < 0 -> "${-days}일 지남"
        days == 0 -> "오늘 만료"
        else -> "D-$days"
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(FoodColors.card)
            .border(1.dp, FoodColors.border, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(40.dp).background(accent.copy(alpha = .1f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) { Text(food.emoji, fontSize = 20.sp) }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    food.name,
                    color = FoodColors.foreground,
                    fontFamily = AppFonts.inter,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (food.starred) {
                    Text("★", color = FoodColors.warn, fontSize = 12.sp)
                }
            }
            Text(
                "${food.category} · $quantityDisplay · ${fmtDate(food.expiryDate)}",
                color = FoodColors.mutedForeground,
                fontFamily = AppFonts.mono,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(dLabel, color = accent, fontFamily = AppFonts.mono, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StatsCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(FoodColors.card)
            .border(1.dp, FoodColors.border, RoundedCornerShape(16.dp))
            .padding(16.dp),
    ) {
        Text(title, fontFamily = AppFonts.fraunces, fontWeight = FontWeight(700), fontSize = 14.sp, color = FoodColors.foreground)
        Spacer(Modifier.height(16.dp))
        content()
    }
}

@Composable
private fun SummaryGrid(
    fresh: Int,
    urgent: Int,
    expired: Int,
    thisWeek: Int,
    selected: StatsBucket?,
    onSelect: (StatsBucket) -> Unit,
) {
    val cards = listOf(
        SummaryCardSpec(StatsBucket.FRESH, fresh, FoodColors.fresh, FoodColors.freshSoft, FoodColors.freshSoftBorder),
        SummaryCardSpec(StatsBucket.URGENT, urgent, FoodColors.urgent, FoodColors.urgentSoft, FoodColors.urgentSoftBorder),
        SummaryCardSpec(StatsBucket.EXPIRED, expired, FoodColors.expired, FoodColors.expiredSoft, FoodColors.expiredSoftBorder),
        SummaryCardSpec(StatsBucket.THIS_WEEK, thisWeek, FoodColors.warn, FoodColors.warnSoft, FoodColors.warnSoftBorder),
    )
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        cards.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { card ->
                    val isSelected = selected == card.bucket
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(card.bg)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) card.color else card.ring,
                                shape = RoundedCornerShape(16.dp),
                            )
                            .clickable { onSelect(card.bucket) }
                            .padding(16.dp),
                    ) {
                        Box(modifier = Modifier.width(16.dp).height(3.dp).background(card.color))
                        Spacer(Modifier.height(10.dp))
                        Text("${card.count}", fontFamily = AppFonts.mono, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = card.color)
                        Spacer(Modifier.height(4.dp))
                        Text(card.bucket.label, fontFamily = AppFonts.inter, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = card.color)
                    }
                }
            }
        }
    }
}

private data class SummaryCardSpec(
    val bucket: StatsBucket,
    val count: Int,
    val color: Color,
    val bg: Color,
    val ring: Color,
)

@Composable
private fun CategoryDonut(catCounts: List<Map.Entry<String, Int>>, modifier: Modifier = Modifier) {
    val total = catCounts.sumOf { it.value }
    Box(modifier = modifier.size(112.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(112.dp)) {
            val strokeWidth = 18.dp.toPx()
            val diameter = size.minDimension - strokeWidth
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)
            drawArc(
                color = FoodColors.muted,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth),
            )
            var startAngle = -90f
            catCounts.forEachIndexed { i, entry ->
                val sweep = if (total == 0) 0f else 360f * entry.value / total
                drawArc(
                    color = FoodColors.pieColors[i % FoodColors.pieColors.size],
                    startAngle = startAngle,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
                startAngle += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$total", fontFamily = AppFonts.mono, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = FoodColors.foreground)
            Text("전체", fontFamily = AppFonts.inter, fontSize = 9.sp, color = FoodColors.mutedForeground)
        }
    }
}
