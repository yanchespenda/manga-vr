package app.mangavr.core

import java.text.Collator
import kotlin.random.Random

enum class LibrarySort { Title, DateAdded, LastRead, Unread, Chapters, LatestFetched, LatestUploaded, Random }

/**
 * How a category is sorted and filtered. It belongs to the server, which shares it with the web interface and other
 * devices. In a filter true keeps only the manga it describes, false leaves those out, and null does neither.
 */
data class LibraryOptions(
    /** By title when null, whatever [isDescending] says. */
    val sort: LibrarySort? = null,
    val isDescending: Boolean = false,
    val unread: Boolean? = null,
    val started: Boolean? = null,
    val downloaded: Boolean? = null,
    val bookmarked: Boolean? = null,
    val duplicates: Boolean? = null,
    val statuses: Map<MangaStatus, Boolean> = emptyMap(),
    val sources: Map<String, Boolean> = emptyMap(),
    val trackers: Map<Int, Boolean> = emptyMap(),
    val needsEveryTracker: Boolean = false,
) {
    /** Filters that can only be chosen in the web interface. */
    val hasMoreFilters: Boolean get() = statuses.isNotEmpty() || sources.isNotEmpty() || trackers.isNotEmpty()

    val isFiltering: Boolean
        get() = hasMoreFilters || listOf(unread, started, downloaded, bookmarked, duplicates).any { it != null }

    fun withoutFilters() = LibraryOptions(sort, isDescending)
}

/** A manga in the library, with what it can be sorted and filtered by. The times only compare with their own kind. */
data class LibraryManga(
    val summary: MangaSummary,
    val chapterCount: Int = 0,
    val downloadCount: Int = 0,
    val bookmarkCount: Int = 0,
    val hasDuplicates: Boolean = false,
    val status: MangaStatus = MangaStatus.Unknown,
    val sourceId: String = "",
    val trackers: Set<Int> = emptySet(),
    val addedAt: Long = 0,
    val lastReadAt: Long = 0,
    val fetchedAt: Long = 0,
    val uploadedAt: Long = 0,
)

/** The same order and choice as in the web interface. A random order is the same for the same [seed]. */
internal fun List<LibraryManga>.arranged(options: LibraryOptions, seed: Int): List<LibraryManga> {
    val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
    val titles = associate { it.summary.id to collator.getCollationKey(it.summary.title) }
    val byTitle = compareBy<LibraryManga> { titles.getValue(it.summary.id) }
    val chosen: Comparator<LibraryManga> = when (options.sort) {
        null -> return filter(options::accepts).sortedWith(byTitle)
        LibrarySort.Title -> byTitle
        LibrarySort.DateAdded -> compareBy { it.addedAt }
        LibrarySort.LastRead -> compareBy { it.lastReadAt }
        LibrarySort.Unread -> compareBy { it.summary.unreadCount }
        LibrarySort.Chapters -> compareBy { it.chapterCount }
        LibrarySort.LatestFetched -> compareBy { it.fetchedAt }
        LibrarySort.LatestUploaded -> compareBy { it.uploadedAt }
        LibrarySort.Random -> compareBy { Random(seed + it.summary.id).nextInt() }
    }

    return filter(options::accepts).sortedWith((if (options.isDescending) chosen.reversed() else chosen).then(byTitle))
}

private fun LibraryOptions.accepts(manga: LibraryManga): Boolean =
    unread.accepts(manga.summary.unreadCount > 0) &&
        started.accepts(manga.chapterCount > manga.summary.unreadCount) &&
        downloaded.accepts(manga.downloadCount > 0) &&
        bookmarked.accepts(manga.bookmarkCount > 0) &&
        duplicates.accepts(manga.hasDuplicates) &&
        statuses.accept { it == manga.status } &&
        sources.accept { it == manga.sourceId } &&
        trackers.accept(needsEveryTracker) { it in manga.trackers }

private fun Boolean?.accepts(isSo: Boolean) = this == null || this == isSo

private fun <K> Map<K, Boolean>.accept(needsEvery: Boolean = false, isSo: (K) -> Boolean): Boolean {
    val (wanted, unwanted) = keys.partition { getValue(it) }
    val hasWanted = wanted.isEmpty() || if (needsEvery) wanted.all(isSo) else wanted.any(isSo)

    return hasWanted && unwanted.none(isSo)
}
