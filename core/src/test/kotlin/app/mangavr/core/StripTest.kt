package app.mangavr.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StripTest {
    private val strip = Strip(listOf(2f, 4f, 1f), viewHeight = 1.5f)

    @Test
    fun `scrolls across pages and stops at both ends`() {
        assertEquals(StripPosition(0, 1.5f), strip.move(StripPosition(), 1.5f))
        assertEquals(StripPosition(1, 0.5f), strip.move(StripPosition(0, 1.5f), 1f))
        assertEquals(StripPosition(0, 1.5f), strip.move(StripPosition(1, 0.5f), -1f))
        assertEquals(StripPosition(), strip.move(StripPosition(1, 0f), -50f))
        assertEquals(StripPosition(1, 3.5f), strip.move(StripPosition(), 50f))
    }

    @Test
    fun `lists what is in view`() {
        assertEquals(mapOf(0 to -1.5f, 1 to 0.5f), strip.visible(StripPosition(0, 1.5f)))
        assertEquals(mapOf(1 to -3.5f, 2 to 0.5f), strip.visible(StripPosition(1, 3.5f)))
    }

    @Test
    fun `knows its end`() {
        assertFalse(strip.isAtEnd(StripPosition(1, 3f)))
        assertTrue(strip.isAtEnd(StripPosition(1, 3.5f)))
    }

    @Test
    fun `copes with a strip shorter than the view`() {
        val short = Strip(listOf(1f), viewHeight = 1.5f)

        assertEquals(StripPosition(), short.move(StripPosition(), 1f))
        assertTrue(short.isAtEnd(StripPosition()))
    }
}
