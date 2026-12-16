package app.mangavr.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SourcesState(
    val sources: List<Source> = emptyList(),
    val isLoading: Boolean = false,
    val error: ServerException? = null,
)

/** The sources of the server. Call it from one thread, the one [scope] runs on. */
class SourcesModel internal constructor(val server: MangaServer, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(SourcesState())
    val state: StateFlow<SourcesState> = _state.asStateFlow()

    private var job: Job? = null

    fun refresh() {
        job?.cancel()
        _state.update { it.copy(isLoading = true, error = null) }
        job = scope.launch {
            try {
                _state.value = SourcesState(server.sources())
            } catch (e: ServerException) {
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }
}

data class SourceState(
    val listing: SourceListing,
    val manga: List<MangaSummary> = emptyList(),
    val hasNext: Boolean = false,
    val isLoading: Boolean = true,
    val error: ServerException? = null,
)

data class FiltersState(
    /** Null until they have arrived. */
    val content: SourceFilters? = null,
    val error: ServerException? = null,
)

/** The manga of one [source]. Call it from one thread, the one [scope] runs on. */
class SourceModel internal constructor(
    val source: Source,
    val server: MangaServer,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(SourceState(SourceListing.Popular))
    val state: StateFlow<SourceState> = _state.asStateFlow()

    private val _filters = MutableStateFlow(FiltersState())
    val filters: StateFlow<FiltersState> = _filters.asStateFlow()

    private var nextPage = 1
    private var job: Job? = null

    init {
        load()
    }

    fun show(listing: SourceListing) {
        if (listing == state.value.listing) return
        nextPage = 1
        _state.value = SourceState(listing)
        load()
    }

    /** Sources are websites, so they are only asked once the user is done typing. The filters stay as they are. */
    fun search(text: String) = search(text, (state.value.listing as? SourceListing.Search)?.filters.orEmpty())

    fun search(text: String, filters: FilterChanges) {
        val query = text.trim()
        val isEmpty = query.isEmpty() && filters.isEmpty()
        show(if (isEmpty) SourceListing.Popular else SourceListing.Search(query, filters))
    }

    /** Asks for the filters, unless they are there already. */
    fun loadFilters() {
        if (filters.value.content != null) return
        _filters.value = FiltersState()
        changeFilters { server.sourceFilters(source) }
    }

    fun saveSearch(search: SavedSearch) = changeFilters { it?.copy(saved = server.saveSearch(source, search)) }

    fun deleteSearch(name: String) = changeFilters { it?.copy(saved = server.deleteSearch(source, name)) }

    private fun changeFilters(change: suspend (SourceFilters?) -> SourceFilters?) {
        scope.launch {
            try {
                _filters.value = FiltersState(change(filters.value.content))
            } catch (e: ServerException) {
                _filters.update { it.copy(error = e) }
            }
        }
    }

    fun retry() = load()

    /** Does nothing while a page is loading, after an error, or on the last page. */
    fun loadMore() {
        if (state.value.run { hasNext && !isLoading && error == null }) load()
    }

    /** Keeps the list right without asking the website again. */
    internal fun libraryChanged(manga: MangaSummary) = _state.update { current ->
        current.copy(manga = current.manga.map { if (it.id == manga.id) it.copy(isInLibrary = manga.isInLibrary) else it })
    }

    private fun load() {
        job?.cancel()
        _state.update { it.copy(isLoading = true, error = null) }
        job = scope.launch {
            try {
                val page = server.sourceManga(source, state.value.listing, nextPage)
                nextPage++
                _state.update {
                    // Websites move manga between pages while the user scrolls.
                    val manga = (it.manga + page.items).distinctBy { manga -> manga.id }
                    it.copy(manga = manga, hasNext = page.hasNext, isLoading = false)
                }
            } catch (e: ServerException) {
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }
}
