package com.example.cleanoutfridge.model

import com.example.cleanoutfridge.data.remote.dto.FridgeItemDto
import com.example.cleanoutfridge.data.toFoodItem
import com.example.cleanoutfridge.notifications.ExpiryNotificationScheduler
import com.example.cleanoutfridge.notifications.NotificationSettings
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodHelpersTest {
    @Test
    fun fmtDateHandlesIncompleteOrHyphenDeletedInputsWithoutCrashing() {
        assertEquals("날짜 미입력", fmtDate(""))
        assertEquals("2026", fmtDate("2026"))
        assertEquals("2026-12", fmtDate("2026-12"))
        assertEquals("202612", fmtDate("202612"))
        assertEquals("2026-12-", fmtDate("2026-12-"))
        assertEquals("2026-99-99", fmtDate("2026-99-99"))
    }

    @Test
    fun fmtDateFormatsValidIsoAndCompactDates() {
        assertEquals("12월 7일", fmtDate("2026-12-07"))
        assertEquals("12월 7일", fmtDate("20261207"))
    }

    @Test
    fun normalizeIsoDateValidatesAndNormalizes() {
        assertEquals("2026-12-07", normalizeIsoDate("20261207"))
        assertEquals("2026-12-07", normalizeIsoDate("2026-12-07T23:59:59"))
        assertNull(normalizeIsoDate("2026-02-30"))
        assertNull(normalizeIsoDate("2026-12"))
        assertTrue(isValidIsoDate("20261207"))
        assertFalse(isValidIsoDate("2026-02-30"))
    }

    @Test
    fun getDaysDoesNotThrowOnIncompleteDate() {
        assertEquals(0, getDays(""))
        assertEquals(0, getDays("2026-12"))
    }

    @Test
    fun categoryAndEmojiMappingsAreSeparatedAndConsistent() {
        assertEquals(12, CATEGORIES.size)
        assertFalse(CATEGORIES.any { it.id == "조미료" || it.id == "냉동식품" || it.id == "해산물류" || it.id == "두부/콩류" })
        assertTrue(CATEGORIES.any { it.id == "해산물" })
        assertTrue(CATEGORIES.any { it.id == "두부/콩" })
        assertTrue(CATEGORIES.any { it.id == "곡물/면" })
        assertTrue(CATEGORIES.any { it.id == "김치/반찬" })
        assertTrue(CATEGORIES.any { it.id == "음료" })
        assertEquals("🥛", emojiForCategory("유제품"))
        assertEquals("🥚", emojiForCategory("계란"))
        assertEquals("🦐", emojiForCategory("해산물류"))
        assertEquals("🍲", emojiForCategory("김치/반찬"))
        assertEquals("유제품", normalizeCategoryForForm("달걀/유제품")?.id)
        assertEquals("계란", normalizeCategoryForForm("달걀")?.id)
        assertEquals("채소", normalizeCategoryForForm("채소류")?.id)
        assertEquals("해산물", normalizeCategoryForForm("해산물류")?.id)
        assertEquals("해산물", normalizeCategoryForForm("해물류")?.id)
        assertEquals("두부/콩", normalizeCategoryForForm("콩/견과류")?.id)
        assertEquals("곡물/면", normalizeCategoryForForm("곡류/면/가루")?.id)
        assertEquals("김치/반찬", normalizeCategoryForForm("김치/절임류")?.id)
        assertEquals("음료", normalizeCategoryForForm("음료/주류")?.id)
        assertEquals("가공식품", normalizeCategoryForForm("냉동식품")?.id)
        assertEquals("기타", normalizeCategoryForForm("조미료")?.id)
        assertFalse(UNIT_PRESETS.contains("봉"))
        assertTrue(UNIT_PRESETS.containsAll(listOf("팩", "L", "마리")))
        assertEquals("1", formatQuantity(1.0))
        assertEquals("2.5", formatQuantity(2.5))
    }

    @Test
    fun mapperOmitsTimeFromDeadline() {
        val food = FridgeItemDto(
            id = 1,
            name = "참치캔",
            category = "해산물류",
            quantity = 2.0,
            unit = "팩",
            deadline = "2026-12-07T00:00:00",
        ).toFoodItem()
        assertEquals("해산물", food.category)
        assertEquals("2026-12-07", food.expiryDate)
    }

    @Test
    fun notificationHourFormattingAndTriggerComputationWork() {
        assertEquals("오전 12시", NotificationSettings.formatNotifyHour(0))
        assertEquals("오전 8시", NotificationSettings.formatNotifyHour(8))
        assertEquals("오전 9시", NotificationSettings.formatNotifyHour(9))
        assertEquals("오후 12시", NotificationSettings.formatNotifyHour(12))
        assertEquals("오후 6시", NotificationSettings.formatNotifyHour(18))
        assertEquals("오후 9시", NotificationSettings.formatNotifyHour(21))

        val zone = ZoneId.of("Asia/Seoul")
        // Reference time: 2026-12-05 10:00 (after D-3 2026-12-04 09:00, before D-1 2026-12-06 09:00)
        val nowMillis = LocalDate.of(2026, 12, 5).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val triggers = ExpiryNotificationScheduler.computeItemTriggers(
            itemId = "42",
            itemName = "우유",
            expiryIso = "2026-12-07",
            notifyHour = 9,
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertEquals(2, triggers.size)
        val d1Expected = LocalDate.of(2026, 12, 6).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val d0Expected = LocalDate.of(2026, 12, 7).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(d1Expected, triggers[0].triggerAtMillis)
        assertEquals(d0Expected, triggers[1].triggerAtMillis)
    }
}
