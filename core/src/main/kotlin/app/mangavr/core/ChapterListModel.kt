package app.mangavr.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val PART_SIZE = 50

data class ChapterListState(
    val entries: List<ChapterEntry> = emptyList(),
    val hasMore: Boolean = false,
    val isLoading: Boolean = false,
    val error: ServerException? = null,
)

/** The updates or the history, loaded in parts by [fetch]. Call it from one thread, the one [scope] runs on. */
class ChapterListModel internal constructor(
    val server: MangaServer,
    private val scope: CoroutineScope,
    /** Shows only the latest chapter of each manga. */
    private val isOnePerManga: Boolean,
    private val fetch: suspend (offset: Int, limit: Int) -> ChapterPage,
) {
    private val _state = MutableStateFlow(ChapterListState())
    val state: StateFlow<ChapterListState> = _state.asStateFlow()

    private var loaded = emptyList<ChapterEntry>()
    private var job: Job? = null

    /** Loads from the start again. The old content stays until the new has arrived. */
    fun refresh() = load(offset = 0)

    /** Does nothing while a part is loading, after an error, or when everything is loaded. */
    fun loadMore() {
        if (state.value.run { hasMore && !isLoading && error == null }) load(loaded.size)
    }

    fun retry() = load(loaded.size)

    private fun load(offset: Int) {
        job?.cancel()
        _state.update { it.copy(isLoading = true, error = null) }
        job = scope.launch {
            try {
                val page = fetch(offset, PART_SIZE)
                // New chapters on the server push the others down, so a part can repeat some.
                loaded = (loaded.take(offset) + page.items).distinctBy { it.chapter.id }
                val entries = if (isOnePerManga) loaded.distinctBy { it.manga.id } else loaded
                val hasMore = page.items.isNotEmpty() && loaded.size < page.totalCount
                _state.value = ChapterListState(entries, hasMore)
            } catch (e: ServerException) {
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }
}
