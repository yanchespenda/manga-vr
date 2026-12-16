package app.mangavr.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SpreadsTest {
    @Test
    fun `shows every page alone in single layout`() {
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), spreads(3, PageLayout.Single, widePages = setOf(1)))
    }

    @Test
    fun `pairs pages after the cover`() {
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3, 4)), spreads(5, PageLayout.Double, emptySet()))
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3)), spreads(4, PageLayout.Double, emptySet()))
    }

    @Test
    fun `leaves wide pages alone`() {
        val expected = listOf(listOf(0), listOf(1), listOf(2), listOf(3, 4), listOf(5))

        assertEquals(expected, spreads(6, PageLayout.Double, widePages = setOf(2, 5)))
    }

    @Test
    fun `has nothing to show for an empty chapter`() {
        PageLayout.entries.forEach { assertEquals(emptyList(), spreads(0, it, emptySet())) }
    }
}
