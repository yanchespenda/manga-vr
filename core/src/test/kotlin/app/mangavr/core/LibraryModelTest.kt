package app.mangavr.core

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class LibraryModelTest {
    private val server = FakeMangaServer(librarySize = 130)
    private val model by lazy { LibraryModel(server, testScope()) }
    private val state get() = model.state.value
    private val ids get() = state.manga.map { it.id }

    private fun awaitLoaded() = runBlocking {
        withTimeout(5.seconds) { model.state.first { !it.isLoading } }
    }

    private fun search(text: String) {
        model.search(text)
        awaitLoaded()
    }

    @Test
    fun `opens the first category, all of it`() {
        assertEquals(server.default, state.selected)
        assertEquals(130, state.manga.size)
        assertEquals(130, state.totalCount)

        model.loadMore()
        assertEquals(listOf("categories", "Default"), server.requests - "recent")
    }

    @Test
    fun `starts over in another category`() {
        model.select(server.action)

        assertEquals(130, state.manga.size)
        assertEquals("Action", server.requests.last())
    }

    @Test
    fun `sorts and filters as the server says`() {
        server.library = listOf(3 to 10L, 1 to 30L, 2 to 20L).map { (id, time) -> LibraryManga(summary(id), addedAt = time) }
        server.options = LibraryOptions(LibrarySort.DateAdded, isDescending = true)

        assertEquals(listOf(1, 2, 3), ids)
    }

    @Test
    fun `changes the sorting at once, and for every device`() {
        server.library = listOf(1, 2).map { LibraryManga(summary(it).copy(unreadCount = it - 1)) }
        assertEquals(listOf(1, 2), ids)
        val options = LibraryOptions(LibrarySort.Title, isDescending = true)

        model.changeOptions(options)
        assertEquals(listOf(2, 1), ids)
        assertEquals(options, server.options)
        assertEquals(options, state.categories.first().options)

        model.changeOptions(options.copy(unread = true))
        assertEquals(listOf(2), ids)
        assertEquals("options of Default", server.requests.last())
    }

    @Test
    fun `keeps a change the server did not take, and says why`() {
        assertEquals(130, state.manga.size)
        server.failure = unreachable()

        model.changeOptions(LibraryOptions(LibrarySort.Title, isDescending = true))

        assertIs<ServerException.Unreachable>(state.optionsError)
        assertEquals(129, ids.max())
        assertEquals(0, ids.last())

        server.failure = null
        model.changeOptions(state.selected!!.options)
        assertNull(state.optionsError)
        assertEquals(LibraryOptions(), server.optionsBefore)
        assertEquals(state.selected?.options, server.options)
    }

    @Test
    fun `loads search results in parts and then stops`() {
        search("manga")
        repeat(5) { model.loadMore() }

        assertEquals((0 until 130).toList(), ids)
        val parts = listOf(0, 60, 120).map { "search 'manga' from $it" }
        assertEquals(parts, server.requests.filter { "search" in it })
    }

    @Test
    fun `searches only for the last text typed`() {
        model.search("o")
        search("one ")

        assertEquals(listOf("search 'one' from 0"), server.requests.filter { "search" in it })
    }

    @Test
    fun `returns to the category when the search is cleared`() {
        search("one")
        search("")

        assertEquals("Default", server.requests.last())
    }

    @Test
    fun `keeps what is loaded when a later part fails, and retries only on request`() {
        search("manga")
        assertEquals(60, state.manga.size)
        server.failure = unreachable()
        model.loadMore()
        assertIs<ServerException.Unreachable>(state.error)
        assertEquals(60, state.manga.size)

        server.failure = null
        model.loadMore()
        assertEquals(60, state.manga.size)

        model.retry()
        awaitLoaded()
        assertNull(state.error)
        assertEquals(120, state.manga.size)
    }

    @Test
    fun `recovers from a server that was offline at the start`() {
        server.failure = unreachable()
        assertIs<ServerException.Unreachable>(state.error)
        assertTrue(state.categories.isEmpty())

        server.failure = null
        model.retry()

        assertEquals(server.default, state.selected)
        assertEquals(130, state.manga.size)
    }
}
