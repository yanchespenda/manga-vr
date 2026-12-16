package app.mangavr.infra

import app.mangavr.core.LibraryOptions
import app.mangavr.core.LibrarySort
import app.mangavr.core.MangaStatus
import com.apollographql.apollo.api.AnyAdapter
import com.apollographql.apollo.api.CustomScalarAdapters
import com.apollographql.apollo.api.json.jsonReader
import com.apollographql.apollo.exception.JsonDataException
import com.apollographql.apollo.exception.JsonEncodingException
import okio.Buffer
import java.io.IOException
import app.mangavr.infra.type.MangaStatus as ApiMangaStatus

/*
 * The web interface of Suwayomi keeps its settings on the server, as texts under these keys. Reading and writing them
 * the same way makes this app follow it, and the other way round.
 */

private const val LANGUAGES = "webUI_browseLanguages"
private const val SHOWS_ADULT = "webUI_showNsfw"
private const val IS_ENABLED = "webUI_isEnabled"
private const val LOCAL_LANGUAGE = "localsourcelang"

private const val SORT = "webUI_sortBy"
private const val IS_DESCENDING = "webUI_sortDesc"
private const val UNREAD = "webUI_hasUnreadChapters"
private const val STARTED = "webUI_hasReadChapters"
private const val DOWNLOADED = "webUI_hasDownloadedChapters"
private const val BOOKMARKED = "webUI_hasBookmarkedChapters"
private const val DUPLICATES = "webUI_hasDuplicateChapters"
private const val STATUSES = "webUI_hasStatus"
private const val SOURCES = "webUI_hasSource"
private const val TRACKERS = "webUI_hasTrackerBinding"
private const val NO_TRACKERS = """{"filters":{},"mode":"OR"}"""
private const val NOT_SET = "undefined"

private val SORTS = mapOf(
    LibrarySort.Title to "alphabetically",
    LibrarySort.DateAdded to "dateAdded",
    LibrarySort.LastRead to "lastRead",
    LibrarySort.Unread to "unreadChapters",
    LibrarySort.Chapters to "totalChapters",
    LibrarySort.LatestFetched to "latestFetchedChapter",
    LibrarySort.LatestUploaded to "latestUploadedChapter",
    LibrarySort.Random to "random",
)

/** Which sources to show. Without a choice of [languages] that is every language. */
internal class SourceChoice(settings: Map<String, String>) {
    private val languages = (settings[LANGUAGES]?.parsed() as? List<*>)?.map { it.toString().lowercase() }
    private val showsAdult = settings[SHOWS_ADULT] != "false"

    fun includes(language: String, isAdult: Boolean, settings: Map<String, String>): Boolean {
        if (language == LOCAL_LANGUAGE) return true
        val isChosen = languages == null || language.lowercase() in languages

        return isChosen && (showsAdult || !isAdult) && settings[IS_ENABLED] != "false"
    }
}

internal fun libraryOptions(settings: Map<String, String>): LibraryOptions {
    val trackers = settings[TRACKERS]?.parsed() as? Map<*, *>

    return LibraryOptions(
        sort = SORTS.entries.find { it.value == settings[SORT] }?.key,
        isDescending = settings[IS_DESCENDING] == "true",
        unread = settings[UNREAD]?.toBooleanStrictOrNull(),
        started = settings[STARTED]?.toBooleanStrictOrNull(),
        downloaded = settings[DOWNLOADED]?.toBooleanStrictOrNull(),
        bookmarked = settings[BOOKMARKED]?.toBooleanStrictOrNull(),
        duplicates = settings[DUPLICATES]?.toBooleanStrictOrNull(),
        statuses = settings[STATUSES]?.parsed().filters { ApiMangaStatus.safeValueOf(it).toCore() },
        sources = settings[SOURCES]?.parsed().filters { it },
        trackers = trackers?.get("filters").filters { it.toIntOrNull() },
        needsEveryTracker = trackers?.get("mode") == "AND",
    )
}

/** What to store so that [before] becomes these options. It leaves everything else as another device may have set it. */
internal fun LibraryOptions.changesSince(before: LibraryOptions): Map<String, String> =
    (settings().entries - before.settings().entries).associate { it.key to it.value }

private fun LibraryOptions.settings(): Map<String, String> = buildMap {
    put(SORT, sort?.let(SORTS::getValue) ?: NOT_SET)
    put(IS_DESCENDING, isDescending.toString())
    put(UNREAD, unread?.toString() ?: NOT_SET)
    put(STARTED, started?.toString() ?: NOT_SET)
    put(DOWNLOADED, downloaded?.toString() ?: NOT_SET)
    put(BOOKMARKED, bookmarked?.toString() ?: NOT_SET)
    put(DUPLICATES, duplicates?.toString() ?: NOT_SET)
    // The app can only take these away.
    if (statuses.isEmpty()) put(STATUSES, "{}")
    if (sources.isEmpty()) put(SOURCES, "{}")
    if (trackers.isEmpty()) put(TRACKERS, NO_TRACKERS)
}

private fun <K : Any> Any?.filters(key: (String) -> K?): Map<K, Boolean> = buildMap {
    (this@filters as? Map<*, *>)?.forEach { (name, isWanted) ->
        val known = key(name.toString())
        if (known != null && isWanted is Boolean) put(known, isWanted)
    }
}

/** Null for a text that is not JSON. */
internal fun String.parsed(): Any? = try {
    AnyAdapter.fromJson(Buffer().writeUtf8(this).jsonReader(), CustomScalarAdapters.Empty)
} catch (_: IOException) {
    null
} catch (_: JsonEncodingException) {
    null
} catch (_: JsonDataException) {
    null
}
