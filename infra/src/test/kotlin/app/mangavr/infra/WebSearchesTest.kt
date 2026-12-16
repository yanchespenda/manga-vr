package app.mangavr.infra

import app.mangavr.core.FilterState
import app.mangavr.core.SavedSearch
import app.mangavr.core.ServerException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class WebSearchesTest {
    private fun settings(searches: String) = mapOf("webUI_savedSearches" to searches)

    @Test
    fun `reads what the web interface saved`() {
        val saved = """{"Base":{"filters":[
            {"type":"textState","positions":[2],"state":""},
            {"type":"checkBoxState","positions":[7,69],"state":true},
            {"type":"selectState","positions":[6],"state":2},
            {"type":"triState","position":3,"group":8,"state":"EXCLUDE"},
            {"type":"somethingNew","positions":[1],"state":1}]},
            "Words":{"query":"one"}}"""

        val filters = mapOf(
            listOf(2) to FilterState.Text(""),
            listOf(7, 69) to FilterState.Check(true),
            listOf(6) to FilterState.Select(2),
            listOf(8, 3) to FilterState.ThreeWay(false),
        )
        val expected = listOf(SavedSearch("Base", "", filters), SavedSearch("Words", "one", emptyMap()))
        assertEquals(expected, savedSearches(settings(saved)))
        assertEquals(emptyList(), savedSearches(emptyMap()))
    }

    @Test
    fun `writes every kind of filter the way it reads them`() {
        val filters = mapOf(
            listOf(0) to FilterState.Text("\"one\""),
            listOf(1) to FilterState.Check(true),
            listOf(2, 4) to FilterState.ThreeWay(true),
            listOf(3) to FilterState.Select(5),
            listOf(4) to FilterState.Sort(1, isAscending = false),
        )
        val search = SavedSearch("Mine", "two", filters)

        val written = withSearch(emptyMap(), search)

        assertEquals(listOf(search), savedSearches(settings(written)))
        assertEquals("{}", withoutSearch(settings(written), "Mine"))
    }

    @Test
    fun `leaves other searches as they are, also what it does not understand`() {
        val theirs = """"Base":{"filters":[{"type":"somethingNew","positions":[1],"state":1}]}"""

        val written = withSearch(settings("{$theirs}"), SavedSearch("Mine", "", emptyMap()))

        assertContains(written, theirs)
    }

    @Test
    fun `puts a long setting together, and does not write one that does not fit`() {
        val parts = mapOf(
            "webUI_savedSearches_length" to "2",
            "webUI_savedSearches_0" to """{"Base":{"qu""",
            "webUI_savedSearches_1" to """ery":"one"}}""",
        )
        assertEquals(listOf(SavedSearch("Base", "one", emptyMap())), savedSearches(parts))

        val long = SavedSearch("Mine", "x".repeat(4000), emptyMap())
        assertFailsWith<ServerException.Failed> { withSearch(parts, long) }
    }

    @Test
    fun `never replaces searches it cannot read`() {
        assertFailsWith<ServerException.Failed> { withSearch(settings("{oops"), SavedSearch("Mine", "", emptyMap())) }
    }
}
