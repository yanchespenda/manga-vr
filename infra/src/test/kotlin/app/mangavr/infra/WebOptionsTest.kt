package app.mangavr.infra

import app.mangavr.core.LibraryOptions
import app.mangavr.core.LibrarySort
import app.mangavr.core.MangaStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebOptionsTest {
    private val filtered = mapOf(
        "webUI_sortBy" to "unreadChapters",
        "webUI_hasUnreadChapters" to "true",
        "webUI_hasDownloadedChapters" to "undefined",
        "webUI_hasReadChapters" to "null",
        "webUI_hasBookmarkedChapters" to "false",
        "webUI_hasStatus" to """{"COMPLETED":true,"ONGOING":null,"CANCELLED":false}""",
        "webUI_hasSource" to """{"2499283573021220255":true}""",
        "webUI_hasTrackerBinding" to """{"filters":{"4":true},"mode":"AND"}""",
    )

    @Test
    fun `reads the options of a category`() {
        val expected = LibraryOptions(
            sort = LibrarySort.Unread,
            unread = true,
            bookmarked = false,
            statuses = mapOf(MangaStatus.Completed to true, MangaStatus.Cancelled to false),
            sources = mapOf("2499283573021220255" to true),
            trackers = mapOf(4 to true),
            needsEveryTracker = true,
        )

        assertEquals(expected, libraryOptions(filtered))
        assertEquals(LibraryOptions(), libraryOptions(emptyMap()))
    }

    @Test
    fun `ignores what it does not understand`() {
        val broken = mapOf("webUI_sortBy" to "newest", "webUI_hasStatus" to "{oops", "webUI_hasSource" to "[1]")

        assertEquals(LibraryOptions(), libraryOptions(broken))
    }

    @Test
    fun `writes changes the way it reads them`() {
        val before = libraryOptions(filtered)
        val sorted = before.copy(sort = LibrarySort.LastRead, isDescending = true, unread = null)
        val cleared = before.withoutFilters()

        assertEquals(setOf("webUI_sortBy", "webUI_sortDesc", "webUI_hasUnreadChapters"), sorted.changesSince(before).keys)
        assertEquals(sorted, libraryOptions(filtered + sorted.changesSince(before)))
        assertEquals(cleared, libraryOptions(filtered + cleared.changesSince(before)))
    }

    @Test
    fun `shows the sources in the chosen languages, and the local one`() {
        val choice = SourceChoice(mapOf("webUI_browseLanguages" to """["en","pt-BR"]"""))

        assertTrue(choice.includes("en", isAdult = true, emptyMap()))
        assertTrue(choice.includes("pt-br", isAdult = false, emptyMap()))
        assertTrue(choice.includes("localsourcelang", isAdult = false, emptyMap()))
        assertFalse(choice.includes("af", isAdult = false, emptyMap()))
        assertFalse(choice.includes("en", isAdult = false, mapOf("webUI_isEnabled" to "false")))
    }

    @Test
    fun `shows every language until some are chosen, and adult sources unless they are off`() {
        assertTrue(SourceChoice(emptyMap()).includes("af", isAdult = true, emptyMap()))
        assertFalse(SourceChoice(mapOf("webUI_showNsfw" to "false")).includes("af", isAdult = true, emptyMap()))
    }
}
