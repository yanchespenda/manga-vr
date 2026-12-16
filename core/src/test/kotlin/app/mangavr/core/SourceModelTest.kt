package app.mangavr.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class SourceModelTest {
    private val server = FakeMangaServer()
    private val model = SourceModel(server.source, server, testScope())
    private val state get() = model.state.value

    @Test
    fun `loads popular manga until the last page`() {
        repeat(3) { model.loadMore() }

        assertEquals(listOf(10, 20), state.manga.map { it.id })
        assertEquals(listOf("Popular page 1", "Popular page 2"), server.requests)
    }

    @Test
    fun `starts over for a search, and returns to popular without one`() {
        model.loadMore()
        model.search(" one ")
        assertEquals(listOf(10), state.manga.map { it.id })
        model.search("")

        assertEquals(listOf("Search(text=one, filters={}) page 1", "Popular page 1"), server.requests.takeLast(2))
    }

    @Test
    fun `keeps the filters for another search, and returns to popular without any`() {
        val filters = mapOf(listOf(0) to FilterState.Check(true))
        model.search("", filters)
        model.search("one")
        assertEquals(SourceListing.Search("one", filters), state.listing)

        model.search("", emptyMap())
        assertEquals(SourceListing.Popular, state.listing)
    }

    @Test
    fun `asks for the filters once, and again after an error`() {
        server.failure = unreachable()
        model.loadFilters()
        assertIs<ServerException.Unreachable>(model.filters.value.error)

        server.failure = null
        repeat(2) { model.loadFilters() }

        assertEquals(1, model.filters.value.content?.filters?.size)
        assertEquals(2, server.requests.count { it == "filters" })
    }

    @Test
    fun `saves and deletes a search`() {
        val search = SavedSearch("Done", "one", mapOf(listOf(0) to FilterState.Check(true)))
        model.loadFilters()

        model.saveSearch(search)
        assertEquals(listOf(search), model.filters.value.content?.saved)

        server.failure = unreachable()
        model.deleteSearch("Done")
        assertEquals(listOf(search), model.filters.value.content?.saved)
        assertIs<ServerException.Unreachable>(model.filters.value.error)

        server.failure = null
        model.deleteSearch("Done")
        assertEquals(emptyList(), model.filters.value.content?.saved)
    }

    @Test
    fun `tries the same page again after an error`() {
        server.failure = unreachable()
        model.loadMore()
        assertIs<ServerException.Unreachable>(state.error)

        server.failure = null
        model.retry()

        assertEquals(listOf(10, 20), state.manga.map { it.id })
    }
}
