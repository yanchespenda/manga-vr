package app.mangavr.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val DOUBLE = ReadingSettings(PageLayout.Double)

class ReaderModelTest {
    private val server = FakeMangaServer()
    private val progress = mutableListOf<Progress>()

    private fun reader(chapter: Chapter = chapter(1), settings: ReadingSettings = ReadingSettings(), isChosen: Boolean = false) =
        ReaderModel(
            "Manga",
            chapter,
            server,
            MutableStateFlow(false),
            Reading(settings, isChosen),
            nextChapter = null,
            testScope(),
        ) { progress += it }

    @Test
    fun `opens where the reader stopped, without saving anything`() {
        assertEquals(listOf(3), reader(chapter(1, lastPageRead = 3)).state.value.visible)
        assertEquals(emptyList(), progress)
    }

    @Test
    fun `opens a finished chapter at the start`() {
        assertEquals(0, reader(chapter(1, isRead = true, lastPageRead = 4)).state.value.page)
        assertEquals(emptyList(), progress)
    }

    @Test
    fun `survives a saved page that no longer exists`() {
        assertEquals(4, reader(chapter(1, lastPageRead = 40)).state.value.page)
    }

    @Test
    fun `turns pages to the end and stops there`() {
        val reader = reader()
        assertFalse(reader.previous())

        repeat(4) { assertTrue(reader.next()) }
        assertFalse(reader.next())

        assertEquals(listOf(1, 2, 3, 4), progress.map { it.lastPageRead })
        assertEquals(listOf(false, false, false, true), progress.map { it.isFinished })
    }

    @Test
    fun `turns forward to the left in manga, and to the right in comics`() {
        val reader = reader()
        reader.turnTowards(Side.Left)
        assertEquals(1, reader.state.value.page)

        reader.changeSettings(ReadingSettings(direction = ReadingDirection.LeftToRight))
        reader.turnTowards(Side.Right)
        assertEquals(2, reader.state.value.page)
        reader.turnTowards(Side.Left)
        assertEquals(1, reader.state.value.page)
    }

    @Test
    fun `counts the second page of a pair as read`() {
        val reader = reader(settings = DOUBLE)

        reader.next()

        assertEquals(listOf(Progress(1, 2, isFinished = false)), progress)
    }

    @Test
    fun `stays on the same page when the pairs change`() {
        val reader = reader(settings = DOUBLE)
        reader.next()
        assertEquals(listOf(1, 2), reader.state.value.visible)

        reader.measured(2, width = 1600, height = 1200)
        assertEquals(listOf(1), reader.state.value.visible)

        reader.changeSettings(ReadingSettings(PageLayout.Single))
        assertEquals(listOf(1), reader.state.value.visible)
    }

    @Test
    fun `finishes a chapter of one page by opening it`() {
        server.pageCount = 1

        reader()

        assertEquals(listOf(Progress(1, 0, isFinished = true)), progress)
    }

    @Test
    fun `does not finish a webtoon of one long page before its end`() {
        server.pageCount = 1
        val reader = reader(settings = ReadingSettings(PageLayout.Webtoon))

        reader.scrolledTo(StripPosition(0, 3f), isAtEnd = false)
        assertEquals(emptyList(), progress)
        reader.scrolledTo(StripPosition(0, 9f), isAtEnd = true)

        assertEquals(listOf(Progress(1, 0, isFinished = true)), progress)
    }

    @Test
    fun `can try again when the chapter does not open`() {
        server.failure = ServerException.Failed("source is down")
        val reader = reader()
        assertIs<ServerException.Failed>(reader.state.value.error)
        assertFalse(reader.next())

        server.failure = null
        reader.load()

        assertEquals(5, reader.state.value.pages.size)
    }

    @Test
    fun `shows an empty chapter without failing`() {
        server.pageCount = 0

        val reader = reader()

        assertEquals(emptyList(), reader.state.value.visible)
        assertFalse(reader.next())
        assertEquals(emptyList(), progress)
    }

    @Test
    fun `switches to a strip when a page is far too tall, unless the user chose`() {
        val reader = reader(chapter(1, lastPageRead = 2))
        reader.measured(2, width = 800, height = 1280)
        assertFalse(reader.state.value.isWebtoon)

        reader.measured(2, width = 800, height = 9000)
        assertTrue(reader.state.value.isWebtoon)
        assertEquals(2, reader.state.value.page)
        assertEquals(emptyList(), progress)

        val chosen = reader(isChosen = true)
        chosen.measured(0, width = 800, height = 9000)
        assertFalse(chosen.state.value.isWebtoon)
    }

    @Test
    fun `saves the pages of a strip as they scroll by`() {
        val reader = reader(settings = ReadingSettings(PageLayout.Webtoon))

        reader.scrolledTo(StripPosition(0, 0.4f), isAtEnd = false)
        reader.scrolledTo(StripPosition(1, 0.2f), isAtEnd = false)
        assertEquals(0.2f, reader.pageOffset)
        reader.scrolledTo(StripPosition(3, 0.5f), isAtEnd = true)

        assertEquals(listOf(Progress(1, 1, isFinished = false), Progress(1, 4, isFinished = true)), progress)
        assertEquals(0f, reader.pageOffset)
    }

    @Test
    fun `jumps to a page and saves it`() {
        val reader = reader(settings = DOUBLE)

        reader.goTo(3)
        assertEquals(listOf(3, 4), reader.state.value.visible)
        // Its neighbour is already in view.
        reader.goTo(4)
        reader.goTo(99)

        assertEquals(1, reader.state.value.jumps)
        assertEquals(listOf(4), progress.map { it.lastPageRead })
    }
}
