package app.mangavr.core

/** What the user can choose for one filter of a source. */
sealed interface FilterState {
    data class Text(val text: String) : FilterState
    data class Check(val isOn: Boolean) : FilterState

    /** True asks for it, false rules it out, and null does neither. */
    data class ThreeWay(val isWanted: Boolean?) : FilterState
    data class Select(val index: Int) : FilterState

    /** [index] is null until the user picks something to sort by. */
    data class Sort(val index: Int?, val isAscending: Boolean) : FilterState
}

/** The filters that a source offers. Each source has its own, so they come from the server. */
sealed interface SourceFilter {
    data class Note(val text: String) : SourceFilter
    data class Group(val name: String, val filters: List<SourceFilter>) : SourceFilter

    /** [options] are only there for [FilterState.Select] and [FilterState.Sort]. */
    data class Field(val name: String, val initial: FilterState, val options: List<String> = emptyList()) : SourceFilter
}

/** The place of a filter: its index in the list, or that of its group followed by the index in there. */
typealias FilterPath = List<Int>

/** The filters that the user has set. */
typealias FilterChanges = Map<FilterPath, FilterState>

/** A search of one source that is kept on the server, where the web interface shows it too. */
data class SavedSearch(val name: String, val text: String, val filters: FilterChanges)

data class SourceFilters(val filters: List<SourceFilter>, val saved: List<SavedSearch>)
