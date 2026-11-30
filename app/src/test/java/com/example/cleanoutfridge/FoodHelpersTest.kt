package com.example.cleanoutfridge.model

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
        assertFalse(CATEGORIES.any { it.id == "조미료" })
        assertTrue(CATEGORIES.any { it.id == "해산물류" })
        assertEquals("🥛", emojiForCategory("유제품"))
        assertEquals("🥚", emojiForCategory("계란"))
        assertEquals("🦐", emojiForCategory("해산물류"))
        assertEquals("유제품", normalizeCategoryForForm("달걀/유제품")?.id)
        assertEquals("계란", normalizeCategoryForForm("달걀")?.id)
        assertEquals("채소", normalizeCategoryForForm("채소류")?.id)
        assertEquals("해산물류", normalizeCategoryForForm("해산물류")?.id)
        assertEquals("해산물류", normalizeCategoryForForm("해산물")?.id)
        assertEquals("해산물류", normalizeCategoryForForm("해물류")?.id)
        assertEquals("기타", normalizeCategoryForForm("조미료")?.id)
        assertEquals("1", formatQuantity(1.0))
        assertEquals("2.5", formatQuantity(2.5))
    }
}
