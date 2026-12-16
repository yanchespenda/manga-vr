package app.mangavr.core

import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryOptionsTest {
    private fun manga(id: Int, title: String = "Manga $id", unread: Int = 0) =
        LibraryManga(summary(id).copy(title = title, unreadCount = unread), chapterCount = 5)

    private fun List<LibraryManga>.ids(options: LibraryOptions) = arranged(options, seed = 1).map { it.summary.id }

    @Test
    fun `sorts by title without looking at case, also where nothing was chosen`() {
        val manga = listOf(manga(1, "beta"), manga(2, "Alpha"), manga(3, "Gamma"))

        assertEquals(listOf(2, 1, 3), manga.ids(LibraryOptions()))
        assertEquals(listOf(2, 1, 3), manga.ids(LibraryOptions(isDescending = true)))
        assertEquals(listOf(3, 1, 2), manga.ids(LibraryOptions(LibrarySort.Title, isDescending = true)))
    }

    @Test
    fun `sorts by each value, and equal ones by title`() {
        val manga = listOf(
            manga(1, unread = 3).copy(chapterCount = 9, addedAt = 2, lastReadAt = 1, fetchedAt = 3, uploadedAt = 2),
            manga(2, unread = 1).copy(chapterCount = 7, addedAt = 3, lastReadAt = 2, fetchedAt = 1, uploadedAt = 2),
            manga(3, unread = 2).copy(chapterCount = 8, addedAt = 1, lastReadAt = 3, fetchedAt = 2, uploadedAt = 1),
        )

        assertEquals(listOf(2, 3, 1), manga.ids(LibraryOptions(LibrarySort.Unread)))
        assertEquals(listOf(2, 3, 1), manga.ids(LibraryOptions(LibrarySort.Chapters)))
        assertEquals(listOf(2, 1, 3), manga.ids(LibraryOptions(LibrarySort.DateAdded, isDescending = true)))
        assertEquals(listOf(3, 2, 1), manga.ids(LibraryOptions(LibrarySort.LastRead, isDescending = true)))
        assertEquals(listOf(1, 3, 2), manga.ids(LibraryOptions(LibrarySort.LatestFetched, isDescending = true)))
        assertEquals(listOf(1, 2, 3), manga.ids(LibraryOptions(LibrarySort.LatestUploaded, isDescending = true)))
    }

    @Test
    fun `keeps a random order while the app runs`() {
        val manga = List(20) { manga(it) }
        val options = LibraryOptions(LibrarySort.Random)

        assertEquals(manga.ids(options), manga.reversed().ids(options))
        assertEquals(manga.size, manga.ids(options).distinct().size)
    }

    @Test
    fun `keeps or leaves out what a filter describes`() {
        val manga = listOf(
            manga(1, unread = 5),
            manga(2, unread = 2).copy(downloadCount = 1, bookmarkCount = 1),
            manga(3, unread = 0).copy(hasDuplicates = true),
        )

        assertEquals(listOf(1, 2), manga.ids(LibraryOptions(unread = true)))
        assertEquals(listOf(3), manga.ids(LibraryOptions(unread = false)))
        assertEquals(listOf(2, 3), manga.ids(LibraryOptions(started = true)))
        assertEquals(listOf(2), manga.ids(LibraryOptions(unread = true, started = true)))
        assertEquals(listOf(2), manga.ids(LibraryOptions(downloaded = true)))
        assertEquals(listOf(1, 3), manga.ids(LibraryOptions(bookmarked = false)))
        assertEquals(listOf(1, 2), manga.ids(LibraryOptions(duplicates = false)))
    }

    @Test
    fun `follows the filters that only the web interface offers`() {
        val manga = listOf(
            manga(1).copy(status = MangaStatus.Ongoing, sourceId = "a", trackers = setOf(1, 2)),
            manga(2).copy(status = MangaStatus.Completed, sourceId = "b", trackers = setOf(1)),
            manga(3).copy(status = MangaStatus.OnHiatus, sourceId = "b"),
        )
        val either = mapOf(MangaStatus.Ongoing to true, MangaStatus.Completed to true)
        val both = LibraryOptions(trackers = mapOf(1 to true, 2 to true))

        assertEquals(listOf(1, 2), manga.ids(LibraryOptions(statuses = either)))
        assertEquals(listOf(2, 3), manga.ids(LibraryOptions(sources = mapOf("a" to false))))
        assertEquals(listOf(1, 2), manga.ids(both))
        assertEquals(listOf(1), manga.ids(both.copy(needsEveryTracker = true)))
    }
}
