package app.mangavr.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random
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
    /** Why the server did not take the last change of the sorting and filters. */
    val optionsError: ServerException? = null,
)

/**
 * The library grid: a whole category, because the server cannot sort by everything the user can, or search results in
 * parts. Call it from one thread, the one [scope] runs on.
 */
class LibraryModel internal constructor(val server: MangaServer, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(LibraryState())
    val state: StateFlow<LibraryState> = _state.asStateFlow()

    /** Everything in the selected category, also what the filters hide. */
    private var content = emptyList<LibraryManga>()
    private val seed = Random.nextInt()
    private var job: Job? = null
    private var saving: Job? = null

    /** The options on the server, for the categories where it did not take a change. */
    private val unsaved = mutableMapOf<Int, LibraryOptions>()

    init {
        load()
    }

    fun select(category: Category) {
        if (category.id == state.value.selected?.id && state.value.query.isEmpty()) return
        _state.update { it.copy(selected = category, query = "") }
        startOver()
    }

    fun search(text: String) {
        val query = text.trim()
        if (query == state.value.query) return
        _state.update { it.copy(query = query) }
        startOver(after = TYPING_PAUSE)
    }

    /** Sorts and filters the selected category, here at once and then on the server. */
    fun changeOptions(options: LibraryOptions) {
        val before = state.value.selected ?: return
        val after = before.copy(options = options)
        _state.update { current ->
            current.copy(
                selected = after,
                categories = current.categories.map { if (it.id == after.id) after else it },
                optionsError = null,
            )
        }
        if (state.value.query.isEmpty() && state.value.totalCount != null) arrange()

        val earlier = saving
        saving = scope.launch {
            earlier?.join()
            val stored = unsaved.remove(before.id) ?: before.options
            try {
                server.saveOptions(before.copy(options = stored), options)
            } catch (e: ServerException) {
                unsaved[before.id] = stored
                _state.update { it.copy(optionsError = e) }
            }
        }
    }

    fun retry() = load()

    /** Does nothing while a part is loading, after an error, or when everything is loaded. */
    fun loadMore() {
        val current = state.value
        val hasMore = current.query.isNotEmpty() && current.totalCount != null && current.manga.size < current.totalCount
        if (hasMore && !current.isLoading && current.error == null) load()
    }

    /** Takes in what other devices changed, unless it is loading already. */
    internal fun refresh() {
        if (!state.value.isLoading) reload()
    }

    /** Takes in what changed on the server. The old content stays until the new has arrived. */
    internal fun reload() {
        if (state.value.categories.isEmpty()) return load()
        scope.launch { loadRecent(keepsOthers = false) }
        load(replaces = true)
    }

    /** Keeps the grid and the recent manga right without loading them again. */
    internal fun wasRead(updated: MangaSummary) {
        content = content.map { if (it.summary.id == updated.id) it.copy(summary = updated) else it }
        _state.update { current ->
            val others = current.recent.filter { it.id != updated.id }

            current.copy(
                manga = current.manga.map { if (it.id == updated.id) updated else it },
                recent = if (updated.unreadCount > 0 && updated.isInLibrary) listOf(updated) + others else others,
            )
        }
    }

    private fun startOver(after: Duration = Duration.ZERO) {
        _state.update { it.copy(manga = emptyList(), totalCount = null) }
        load(after)
    }

    private fun load(after: Duration = Duration.ZERO, replaces: Boolean = false) {
        job?.cancel()
        _state.update { it.copy(isLoading = true, error = null) }
        job = scope.launch {
            delay(after)
            try {
                if (replaces || state.value.categories.isEmpty()) loadCategories()
                if (state.value.query.isEmpty()) loadCategory() else loadMatches(replaces)
            } catch (e: ServerException) {
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    private suspend fun loadCategories() {
        val isFirst = state.value.categories.isEmpty()
        var categories: List<Category>
        do {
            // Otherwise the answer could bring back the options from before the last change.
            val lastSaving = saving?.also { it.join() }
            categories = server.categories()
        } while (saving !== lastSaving)
        unsaved.clear()
        _state.update { current ->
            val selected = categories.find { it.id == current.selected?.id } ?: categories.firstOrNull()
            current.copy(categories = categories, selected = selected)
        }
        if (isFirst) scope.launch { loadRecent() }
    }

    private suspend fun loadRecent(keepsOthers: Boolean = true) {
        val recent = try {
            server.recentlyRead()
        } catch (_: ServerException) {
            // Only a shortcut: the library works without it.
            return
        }
        // Anything read while this was loading is newer than the answer.
        _state.update { current ->
            current.copy(recent = if (keepsOthers) (current.recent + recent).distinctBy { it.id } else recent)
        }
    }

    private suspend fun loadCategory() {
        content = state.value.selected?.let { server.library(it) }.orEmpty()
        arrange()
        _state.update { it.copy(isLoading = false) }
    }

    private fun arrange() {
        val options = state.value.selected?.options ?: LibraryOptions()
        val manga = content.arranged(options, seed).map { it.summary }
        _state.update { it.copy(manga = manga, totalCount = manga.size) }
    }

    private suspend fun loadMatches(replaces: Boolean) {
        val current = state.value
        val offset = if (replaces) 0 else current.manga.size
        val page = server.search(current.query, offset, PART_SIZE)

        // An empty part means the library shrank while scrolling, so this is the end.
        val totalCount = if (page.items.isEmpty()) offset else page.totalCount
        _state.update { it.copy(manga = it.manga.take(offset) + page.items, totalCount = totalCount, isLoading = false) }
    }
}
