package app.mangavr.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReadingTest {
    private fun numbered(id: Int, number: Double, scanlator: String?) =
        chapter(id).copy(number = number, scanlator = scanlator)

    @Test
    fun `recognizes webtoons by their genre`() {
        assertEquals(PageLayout.Webtoon, guessReading(listOf("Drama", "Long Strip")).settings.layout)
        assertEquals(PageLayout.Webtoon, guessReading(listOf("manhwa")).settings.layout)
        assertEquals(PageLayout.Single, guessReading(listOf("Drama", "Manga")).settings.layout)
    }

    @Test
    fun `goes on to the next number, with the same translators when possible`() {
        val first = numbered(1, 1.0, "B")
        val chapters = listOf(first, numbered(2, 1.0, "A"), numbered(3, 2.0, "A"), numbered(4, 2.0, "B"))

        assertEquals(4, chapters.after(first)?.id)
        assertEquals(3, chapters.after(first.copy(scanlator = "C"))?.id)
        assertNull(chapters.after(chapters.last()))
        assertNull(chapters.after(chapter(99)))
    }

    @Test
    fun `takes chapters without a number one by one`() {
        val chapters = listOf(numbered(1, -1.0, null), numbered(2, -1.0, "A"), numbered(3, -1.0, null))

        assertEquals(2, chapters.after(chapters[0])?.id)
    }
}
