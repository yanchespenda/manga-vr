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

    private fun awaitLoaded() = runBlocking {
        withTimeout(5.seconds) { model.state.first { !it.isLoading } }
    }

    @Test
    fun `opens the first category`() {
        assertEquals(server.default, state.selected)
        assertEquals(60, state.manga.size)
        assertEquals(130, state.totalCount)
    }

    @Test
    fun `loads the rest in parts and then stops`() {
        repeat(5) { model.loadMore() }

        assertEquals((0 until 130).toList(), state.manga.map { it.id })
        val parts = listOf("Default from 0", "Default from 60", "Default from 120")
        assertEquals(listOf("categories") + parts, server.requests - "recent")
    }

    @Test
    fun `starts over in another category`() {
        model.loadMore()

        model.select(server.action)

        assertEquals(60, state.manga.size)
        assertEquals("Action from 0", server.requests.last())
    }

    @Test
    fun `searches only for the last text typed`() {
        model.search("o")
        model.search("one ")
        awaitLoaded()

        assertEquals(listOf("search 'one' from 0"), server.requests.filter { "search" in it })
    }

    @Test
    fun `returns to the category when the search is cleared`() {
        model.search("one")
        awaitLoaded()
        model.search("")
        awaitLoaded()

        assertEquals("Default from 0", server.requests.last())
    }

    @Test
    fun `keeps what is loaded when a later part fails, and retries only on request`() {
        assertEquals(60, state.manga.size)
        server.failure = unreachable()
        model.loadMore()
        assertIs<ServerException.Unreachable>(state.error)
        assertEquals(60, state.manga.size)

        server.failure = null
        model.loadMore()
        assertEquals(60, state.manga.size)

        model.retry()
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
        assertEquals(60, state.manga.size)
    }
}
