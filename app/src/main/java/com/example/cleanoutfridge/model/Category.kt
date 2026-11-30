package com.example.cleanoutfridge.model

import kotlin.math.abs

data class Category(
    val id: String,
    val label: String,
    val emoji: String,
    val defaultDays: Int,
)

val CATEGORIES = listOf(
    Category(id = "유제품", label = "유제품", emoji = "🥛", defaultDays = 7),
    Category(id = "계란", label = "계란", emoji = "🥚", defaultDays = 21),
    Category(id = "육류", label = "육류", emoji = "🥩", defaultDays = 3),
    Category(id = "해산물", label = "해산물", emoji = "🦐", defaultDays = 3),
    Category(id = "채소", label = "채소", emoji = "🥬", defaultDays = 7),
    Category(id = "과일", label = "과일", emoji = "🍎", defaultDays = 5),
    Category(id = "두부/콩", label = "두부/콩", emoji = "🫘", defaultDays = 5),
    Category(id = "곡물/면", label = "곡물/면", emoji = "🌾", defaultDays = 30),
    Category(id = "가공식품", label = "가공식품", emoji = "🥫", defaultDays = 14),
    Category(id = "김치/반찬", label = "김치/반찬", emoji = "🍲", defaultDays = 14),
    Category(id = "음료", label = "음료", emoji = "🥤", defaultDays = 30),
    Category(id = "기타", label = "기타", emoji = "🍱", defaultDays = 7),
)

val UNIT_PRESETS = listOf("개", "g", "ml", "L", "팩", "병", "단", "모", "마리")

fun categoryById(id: String): Category? = CATEGORIES.find { it.id == id }

fun emojiForCategory(category: String?): String = when (category?.trim()) {
    "유제품", "달걀/유제품" -> "🥛"
    "계란", "달걀" -> "🥚"
    "육류", "돼지고기", "소고기", "닭고기" -> "🥩"
    "채소", "채소류" -> "🥬"
    "김치/반찬", "김치/절임류" -> "🍲"
    "버섯류" -> "🍄"
    "향신료/허브" -> "🌿"
    "과일", "과일류" -> "🍎"
    "해산물", "해산물류", "해물류", "건어물류" -> "🦐"
    "냉동식품" -> "🧊"
    "두부/콩", "두부/콩류", "콩/견과류" -> "🫘"
    "조미료", "조미료/양념" -> "🫙"
    "유지류" -> "🫒"
    "곡물/면", "곡류", "곡류/면", "곡류/면/가루", "밀가루", "쌀" -> "🌾"
    "물/육수", "기본재료" -> "💧"
    "음료", "음료/주류" -> "🥤"
    "가공식품", "가공식품류" -> "🥫"
    else -> "🍱"
}

/** Maps backend/ingredient category strings onto the 12-card UI category grid when possible. */
fun normalizeCategoryForForm(raw: String?): Category? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    categoryById(trimmed)?.let { return it }
    val mappedId = when (trimmed) {
        "달걀" -> "계란"
        "달걀/유제품" -> "유제품"
        "돼지고기", "소고기", "닭고기" -> "육류"
        "채소류", "버섯류", "향신료/허브" -> "채소"
        "과일류" -> "과일"
        "해산물류", "해물류", "건어물류" -> "해산물"
        "두부/콩류", "콩/견과류" -> "두부/콩"
        "곡류", "곡류/면", "곡류/면/가루", "밀가루", "쌀" -> "곡물/면"
        "가공식품류", "냉동식품" -> "가공식품"
        "김치/절임류" -> "김치/반찬"
        "음료/주류" -> "음료"
        else -> "기타"
    }
    return categoryById(mappedId)
}

fun formatQuantity(quantity: Double): String {
    val rounded = quantity.toLong()
    return if (abs(quantity - rounded) < 1e-6) {
        rounded.toString()
    } else {
        quantity.toString().trimEnd('0').trimEnd('.')
    }
}
