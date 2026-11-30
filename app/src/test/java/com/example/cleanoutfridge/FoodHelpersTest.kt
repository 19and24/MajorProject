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
}
