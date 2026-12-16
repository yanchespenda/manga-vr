package app.mangavr.infra

import app.mangavr.core.FilterPath
import app.mangavr.core.FilterState
import app.mangavr.core.SavedSearch
import app.mangavr.core.ServerException
import app.mangavr.core.SourceFilter
import app.mangavr.infra.fragment.FilterFields
import app.mangavr.infra.type.FilterChangeInput
import app.mangavr.infra.type.SortSelectionInput
import app.mangavr.infra.type.TriState
import com.apollographql.apollo.api.AnyAdapter
import com.apollographql.apollo.api.CustomScalarAdapters
import com.apollographql.apollo.api.Optional
import com.apollographql.apollo.api.json.buildJsonString

/** The searches of one source, kept on the server in the format of the web interface. */
internal const val SAVED_SEARCHES = "webUI_savedSearches"

/** What the server has room for in one setting. The web interface splits longer ones, with their number under _length. */
private const val MAX_LENGTH = 4000

internal fun savedSearches(settings: Map<String, String>): List<SavedSearch> =
    searches(settings).map { (name, search) ->
        val content = search as? Map<*, *>
        val filters = (content?.get("filters") as? List<*>).orEmpty()

        SavedSearch(name.toString(), content?.get("query")?.toString().orEmpty(), filters.mapNotNull(::change).toMap())
    }

/** The setting with [search] in it. Every other search stays as it is, also what this app does not understand of it. */
internal fun withSearch(settings: Map<String, String>, search: SavedSearch): String {
    val content = buildMap {
        if (search.text.isNotEmpty()) put("query", search.text)
        put("filters", search.filters.map { (path, state) -> state.forWeb(path) })
    }

    return (searches(settings) + (search.name to content)).toJson()
}

internal fun withoutSearch(settings: Map<String, String>, name: String): String =
    searches(settings).filterKeys { it != name }.toJson()

private fun searches(settings: Map<String, String>): Map<*, *> {
    val text = settings[SAVED_SEARCHES] ?: settings["${SAVED_SEARCHES}_length"]?.toIntOrNull()?.let { parts ->
        (0 until parts).joinToString("") { settings["${SAVED_SEARCHES}_$it"].orEmpty() }
    }
    if (text == null || text == "undefined") return emptyMap<String, Any?>()

    // Going on without them would delete them with the next change.
    return text.parsed() as? Map<*, *> ?: throw ServerException.Failed("The saved searches cannot be read")
}

private fun Map<*, *>.toJson(): String {
    val text = buildJsonString { AnyAdapter.toJson(this, CustomScalarAdapters.Empty, this@toJson) }
    if (text.length > MAX_LENGTH) throw ServerException.Failed("There is no room for more saved searches of this source")

    return text
}

private fun change(saved: Any?): Pair<FilterPath, FilterState>? {
    val filter = saved as? Map<*, *> ?: return null
    // Older versions of the web interface stored the group and the position in it.
    val places = filter["positions"] as? List<*> ?: listOfNotNull(filter["group"], filter["position"])
    val path = places.mapNotNull { it.toString().toIntOrNull() }
    val value = filter["state"]
    val state = when (filter["type"]) {
        "textState" -> FilterState.Text(value.toString())
        "checkBoxState" -> FilterState.Check(value == true)
        "triState" -> TriState.safeValueOf(value.toString()).toCore()
        "selectState" -> value.toString().toIntOrNull()?.let(FilterState::Select)
        "sortState" -> (value as? Map<*, *>)?.let {
            FilterState.Sort(it["index"].toString().toIntOrNull(), it["ascending"] == true)
        }

        else -> null
    }

    return if (state == null || path.isEmpty()) null else path to state
}

private fun FilterState.forWeb(path: FilterPath): Map<String, Any?> {
    val (type, value) = when (this) {
        is FilterState.Text -> "textState" to text
        is FilterState.Check -> "checkBoxState" to isOn
        is FilterState.ThreeWay -> "triState" to toApi().rawValue
        is FilterState.Select -> "selectState" to index
        is FilterState.Sort -> "sortState" to mapOf("index" to (index ?: 0), "ascending" to isAscending)
    }

    return mapOf("type" to type, "positions" to path, "state" to value)
}

/** A filter in a group is a change of that group. */
internal fun FilterState.toInput(path: FilterPath): FilterChangeInput {
    val position = path.last()
    val change = when (this) {
        is FilterState.Text -> FilterChangeInput(position = position, textState = Optional.present(text))
        is FilterState.Check -> FilterChangeInput(position = position, checkBoxState = Optional.present(isOn))
        is FilterState.ThreeWay -> FilterChangeInput(position = position, triState = Optional.present(toApi()))
        is FilterState.Select -> FilterChangeInput(position = position, selectState = Optional.present(index))
        is FilterState.Sort -> {
            val selection = SortSelectionInput(ascending = isAscending, index = index ?: 0)
            FilterChangeInput(position = position, sortState = Optional.present(selection))
        }
    }

    return path.dropLast(1).foldRight(change) { group, inner ->
        FilterChangeInput(position = group, groupChange = Optional.present(inner))
    }
}

/** The same number of filters as the source has, because a filter is known by its position. */
internal fun SourceFiltersQuery.Source.toCore(): List<SourceFilter> = filters.map { outer ->
    outer.filterFields.toCore(
        outer.onGroupFilter?.filters.orEmpty().map { middle ->
            middle.filterFields.toCore(
                middle.onGroupFilter?.filters.orEmpty().map { it.filterFields.toCore(emptyList()) },
            )
        },
    )
}

private fun FilterFields.toCore(inGroup: List<SourceFilter>): SourceFilter {
    onGroupFilter?.let { return SourceFilter.Group(it.name, inGroup) }
    onTextFilter?.let { return SourceFilter.Field(it.name, FilterState.Text(it.text)) }
    onCheckBoxFilter?.let { return SourceFilter.Field(it.name, FilterState.Check(it.isOn)) }
    onTriStateFilter?.let { return SourceFilter.Field(it.name, it.state.toCore()) }
    onSelectFilter?.let { return SourceFilter.Field(it.name, FilterState.Select(it.selected), it.values) }
    onSortFilter?.let {
        val initial = FilterState.Sort(it.sorted?.index, it.sorted?.ascending ?: false)
        return SourceFilter.Field(it.name, initial, it.values)
    }

    return SourceFilter.Note(onHeaderFilter?.name.orEmpty())
}

private fun TriState.toCore() = FilterState.ThreeWay(
    when (this) {
        TriState.INCLUDE -> true
        TriState.EXCLUDE -> false
        TriState.IGNORE, TriState.UNKNOWN__ -> null
    },
)

private fun FilterState.ThreeWay.toApi() = when (isWanted) {
    true -> TriState.INCLUDE
    false -> TriState.EXCLUDE
    null -> TriState.IGNORE
}
