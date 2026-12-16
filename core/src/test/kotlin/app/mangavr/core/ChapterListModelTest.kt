package app.mangavr.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration

class ChapterListModelTest {
    private val server = FakeMangaServer()

    private fun entry(manga: Int, chapter: Int) = ChapterEntry(summary(manga), chapter(chapter), chapter.toLong())

    @Test
    fun `loads every part once`() {
        server.entries = List(70) { entry(manga = it, chapter = it) }
        val model = ChapterListModel(server, testScope(), isOnePerManga = false, server::updates)

        model.refresh()
        assertEquals(50, model.state.value.entries.size)
        repeat(3) { model.loadMore() }

        assertEquals(server.entries, model.state.value.entries)
        assertEquals(listOf("updates from 0", "updates from 50"), server.requests)
    }

    @Test
    fun `lists each manga once in the history, and still loads the rest`() {
        server.entries = List(50) { entry(manga = 1, chapter = it) } + entry(manga = 2, chapter = 99)
        val model = ChapterListModel(server, testScope(), isOnePerManga = true, server::history)

        model.refresh()
        model.loadMore()

        assertEquals(listOf(0, 99), model.state.value.entries.map { it.chapter.id })
    }

    @Test
    fun `keeps the old content when a refresh fails`() {
        server.entries = listOf(entry(1, 1))
        val model = ChapterListModel(server, testScope(), isOnePerManga = false, server::updates)
        model.refresh()

        server.failure = unreachable()
        model.refresh()

        assertEquals(server.entries, model.state.value.entries)
        assertIs<ServerException.Unreachable>(model.state.value.error)
    }

    @Test
    fun `shows what the server found once the library update is done`() {
        server.updateChecks = 2
        var changes = 0
        val model = UpdatesModel(server, testScope(), checkPause = Duration.ZERO) { changes++ }

        server.entries = listOf(entry(1, 1))
        model.updateLibrary()

        assertFalse(model.isUpdating.value)
        assertEquals(server.entries, model.chapters.state.value.entries)
        assertEquals(1, changes)
        assertEquals(listOf("update library") + List(3) { "is updating" } + "updates from 0", server.requests)
    }

    @Test
    fun `says why the library update did not start`() {
        server.failure = unreachable()
        val model = UpdatesModel(server, testScope(), checkPause = Duration.ZERO) {}

        model.updateLibrary()

        assertFalse(model.isUpdating.value)
        assertTrue(model.updateError.value is ServerException.Unreachable)
    }
}
