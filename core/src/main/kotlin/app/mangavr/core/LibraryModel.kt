package app.mangavr.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private const val PART_SIZE = 60
private val TYPING_PAUSE = 300.milliseconds

data class LibraryState(
    val categories: List<Category> = emptyList(),
    val selected: Category? = null,
    /** When not empty, [manga] holds matches from every category instead of the [selected] one. */
    val query: String = "",
    val manga: List<MangaSummary> = emptyList(),
    /** To continue reading, the latest first. */
    val recent: List<MangaSummary> = emptyList(),
    /** Null until the first part has arrived. */
    val totalCount: Int? = null,
    val isLoading: Boolean = true,
    val error: ServerException? = null,
)

/** The library grid, loaded in parts. Call it from one thread, the one [scope] runs on. */
class LibraryModel internal constructor(val server: MangaServer, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        load()
    }

    fun select(category: Category) {
        if (category == state.value.selected && state.value.query.isEmpty()) return
        _state.update { it.copy(selected = category, query = "") }
        startOver()
    }

    fun search(text: String) {
        val query = text.trim()
        if (query == state.value.query) return
        _state.update { it.copy(query = query) }
        startOver(after = TYPING_PAUSE)
    }

    fun retry() = load()

    /** Does nothing while a part is loading, after an error, or when everything is loaded. */
    fun loadMore() {
        val current = state.value
        val hasMore = current.totalCount != null && current.manga.size < current.totalCount
        if (hasMore && !current.isLoading && current.error == null) load()
    }

    /** Keeps the grid and the recent manga right without loading them again. */
    internal fun wasRead(manga: MangaSummary, unreadCount: Int?) = _state.update { current ->
        val updated = manga.copy(unreadCount = unreadCount ?: manga.unreadCount)
        val others = current.recent.filter { it.id != manga.id }

        current.copy(
            manga = current.manga.map { if (it.id == manga.id) updated else it },
            recent = if (updated.unreadCount > 0) listOf(updated) + others else others,
        )
    }

    private fun startOver(after: Duration = Duration.ZERO) {
        _state.update { it.copy(manga = emptyList(), totalCount = null) }
        load(after)
    }

    private fun load(after: Duration = Duration.ZERO) {
        job?.cancel()
        _state.update { it.copy(isLoading = true, error = null) }
        job = scope.launch {
            delay(after)
            try {
                if (state.value.categories.isEmpty()) loadCategories()
                loadPart()
            } catch (e: ServerException) {
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    private suspend fun loadCategories() {
        val categories = server.categories()
        _state.update { it.copy(categories = categories, selected = categories.firstOrNull()) }
        scope.launch { loadRecent() }
    }

    private suspend fun loadRecent() {
        val recent = try {
            server.recentlyRead()
        } catch (_: ServerException) {
            // Only a shortcut: the library works without it.
            return
        }
        // Anything read while this was loading is newer than the answer.
        _state.update { current -> current.copy(recent = (current.recent + recent).distinctBy { it.id }) }
    }

    private suspend fun loadPart() {
        val current = state.value
        val offset = current.manga.size
        val page = when {
            current.query.isNotEmpty() -> server.search(current.query, offset, PART_SIZE)
            current.selected != null -> server.library(current.selected, offset, PART_SIZE)
            else -> LibraryPage(emptyList(), totalCount = 0)
        }

        // An empty part means the library shrank while scrolling, so this is the end.
        val totalCount = if (page.items.isEmpty()) offset else page.totalCount
        _state.update { it.copy(manga = it.manga + page.items, totalCount = totalCount, isLoading = false) }
    }
}
