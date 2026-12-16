package app.mangavr.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.mangavr.core.FilterChanges
import app.mangavr.core.FilterPath
import app.mangavr.core.FilterState
import app.mangavr.core.SavedSearch
import app.mangavr.core.SourceFilter
import app.mangavr.core.SourceFilters
import app.mangavr.core.SourceModel
import com.meta.spatial.uiset.theme.icons.SpatialIcons
import com.meta.spatial.uiset.theme.icons.regular.CheckAlt
import com.meta.spatial.uiset.theme.icons.regular.ChevronDown
import com.meta.spatial.uiset.theme.icons.regular.ChevronUp
import com.meta.spatial.uiset.theme.icons.regular.Close

/** The filters of a source. They only count once the user asks for the results, because that asks a website. */
@Composable
internal fun SourceFilterPanel(
    model: SourceModel,
    text: String,
    applied: FilterChanges,
    onShow: (text: String, filters: FilterChanges) -> Unit,
) {
    val state by model.filters.collectAsState()
    var draft by remember { mutableStateOf(applied) }
    var resets by remember { mutableIntStateOf(0) }
    val content = state.content
    val error = state.error
    LaunchedEffect(model) { model.loadFilters() }

    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(Space.Small),
            horizontalArrangement = Arrangement.spacedBy(Space.Small, Alignment.End),
        ) {
            SideButton(
                stringResource(R.string.filter_reset),
                onClick = {
                    draft = emptyMap()
                    resets++
                },
            )
            MainButton(stringResource(R.string.filter_show), onClick = { onShow(text, draft) })
        }
        if (error != null) {
            val retry = if (content == null) model::loadFilters else null
            ErrorLine(error, Modifier.padding(Space.Medium), onRetry = retry)
        }
        when {
            // The text fields start again with what the source says.
            content != null -> key(resets) {
                Filters(model, content, text, draft, onChange = { draft = it }, onShow)
            }

            error == null -> Loading()
        }
    }
}

@Composable
private fun Filters(
    model: SourceModel,
    content: SourceFilters,
    text: String,
    draft: FilterChanges,
    onChange: (FilterChanges) -> Unit,
    onShow: (text: String, filters: FilterChanges) -> Unit,
) {
    var opened by remember { mutableStateOf(emptySet<FilterPath>()) }
    val lines = remember(content.filters, opened) { content.filters.lines(opened) }

    LazyColumn(Modifier.fillMaxSize()) {
        item("saved title") { OptionsTitle(stringResource(R.string.filter_saved)) }
        items(content.saved, key = { "saved ${it.name}" }) { search ->
            SavedRow(search, onShow = { onShow(search.text, search.filters) }, onDelete = { model.deleteSearch(search.name) })
        }
        item("save") {
            SaveRow(isEnabled = text.isNotBlank() || draft.isNotEmpty()) { model.saveSearch(SavedSearch(it, text, draft)) }
        }
        item("title") {
            OptionsTitle(stringResource(if (lines.isEmpty()) R.string.filter_none else R.string.options_filter))
        }
        items(lines, key = { "${it.path} ${it.option}" }) { line ->
            FilterRow(
                line = line,
                draft = draft,
                isOpen = line.path in opened,
                onOpen = { opened = if (line.path in opened) opened - setOf(line.path) else opened + setOf(line.path) },
                onChange = { new ->
                    val initial = (line.filter as SourceFilter.Field).initial
                    onChange(if (new == initial) draft - setOf(line.path) else draft + (line.path to new))
                },
            )
        }
    }
}

/** A filter, or with [option] one of the options to pick for it. */
private data class Line(val path: FilterPath, val filter: SourceFilter, val option: Int? = null)

/** Groups and lists of options only show what is in them once they are [opened]: there can be hundreds. */
private fun List<SourceFilter>.lines(opened: Set<FilterPath>, group: FilterPath = emptyList()): List<Line> =
    flatMapIndexed { index, filter ->
        val path = group + index
        val inside = when {
            path !in opened -> emptyList()
            filter is SourceFilter.Group -> filter.filters.lines(opened, path)
            filter is SourceFilter.Field -> filter.options.indices.map { Line(path, filter, it) }
            else -> emptyList()
        }
        val isGap = filter is SourceFilter.Note && filter.text.isBlank()

        if (isGap) emptyList() else listOf(Line(path, filter)) + inside
    }

@Composable
private fun FilterRow(
    line: Line,
    draft: FilterChanges,
    isOpen: Boolean,
    onOpen: () -> Unit,
    onChange: (FilterState) -> Unit,
) {
    val indent = Space.Medium * (line.path.size - 1)
    when (val filter = line.filter) {
        is SourceFilter.Note -> Text(
            filter.text,
            color = Palette.Dim,
            modifier = Modifier.padding(start = Space.Medium + indent, top = Space.Small, end = Space.Medium),
        )

        is SourceFilter.Group -> OptionRow(filter.name, onOpen, indent = indent) {
            val count = draft.keys.count { it.size > line.path.size && it.take(line.path.size) == line.path }
            if (count > 0) Text("$count", color = Palette.Accent)
            OpenMark(isOpen)
        }

        is SourceFilter.Field -> {
            val state = draft[line.path] ?: filter.initial
            if (line.option == null) {
                FieldRow(filter, state, isOpen, onOpen, onChange, indent)
            } else {
                ChoiceRow(filter.options[line.option], line.option, state, onOpen, onChange, indent + Space.Medium)
            }
        }
    }
}

@Composable
private fun FieldRow(
    field: SourceFilter.Field,
    state: FilterState,
    isOpen: Boolean,
    onOpen: () -> Unit,
    onChange: (FilterState) -> Unit,
    indent: Dp,
) {
    when (state) {
        is FilterState.Text -> SearchField(
            state = rememberTextFieldState(state.text),
            hint = field.name,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.Small, vertical = 4.dp).padding(start = indent),
            icon = null,
            onChange = { onChange(FilterState.Text(it)) },
        )

        is FilterState.Check -> OptionRow(
            text = field.name,
            onClick = { onChange(FilterState.Check(!state.isOn)) },
            indent = indent,
            isDim = !state.isOn,
        ) { if (state.isOn) ChosenMark() }

        is FilterState.ThreeWay -> OptionRow(
            text = field.name,
            onClick = { onChange(FilterState.ThreeWay(state.isWanted.nextState())) },
            indent = indent,
            isDim = state.isWanted == null,
        ) {
            when (state.isWanted) {
                true -> Text(stringResource(R.string.filter_with), color = Palette.Accent)
                false -> Text(stringResource(R.string.filter_without), color = Palette.Danger)
                null -> Unit
            }
        }

        is FilterState.Select, is FilterState.Sort -> OptionRow(field.name, onOpen, indent = indent) {
            val chosen = field.options.getOrNull(state.chosenIndex() ?: -1).orEmpty()
            Text(
                chosen,
                color = if (state == field.initial) Palette.Dim else Palette.Accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 180.dp),
            )
            OpenMark(isOpen)
        }
    }
}

/** One of the options of a list. Picking the one that is already sorted by turns the order around. */
@Composable
private fun ChoiceRow(
    name: String,
    index: Int,
    state: FilterState,
    onClose: () -> Unit,
    onChange: (FilterState) -> Unit,
    indent: Dp,
) {
    val isChosen = index == state.chosenIndex()
    OptionRow(
        text = name,
        onClick = {
            if (state is FilterState.Sort) {
                onChange(FilterState.Sort(index, isAscending = isChosen && !state.isAscending))
            } else {
                onChange(FilterState.Select(index))
                onClose()
            }
        },
        indent = indent,
        isDim = !isChosen,
    ) {
        when {
            !isChosen -> Unit
            state is FilterState.Sort -> Direction(isUp = state.isAscending)
            else -> ChosenMark()
        }
    }
}

private fun FilterState.chosenIndex(): Int? = when (this) {
    is FilterState.Select -> index
    is FilterState.Sort -> index
    else -> null
}

@Composable
private fun ChosenMark() = Icon(SpatialIcons.Regular.CheckAlt, null, Modifier.size(20.dp), tint = Palette.Accent)

@Composable
private fun OpenMark(isOpen: Boolean) = Icon(
    if (isOpen) SpatialIcons.Regular.ChevronUp else SpatialIcons.Regular.ChevronDown,
    null,
    Modifier.size(20.dp),
    tint = Palette.Dim,
)

/** Deleting takes a second click, because the search is then gone on every device. */
@Composable
private fun SavedRow(search: SavedSearch, onShow: () -> Unit, onDelete: () -> Unit) {
    var isAsking by remember { mutableStateOf(false) }
    OptionRow(search.name, onShow) {
        if (isAsking) {
            SideButton(stringResource(R.string.filter_keep), { isAsking = false })
            SideButton(stringResource(R.string.filter_delete), onDelete)
        } else {
            Box(Modifier.size(40.dp).clip(Corners.Pill).clickable { isAsking = true }, Alignment.Center) {
                Icon(SpatialIcons.Regular.Close, stringResource(R.string.filter_delete), Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun SaveRow(isEnabled: Boolean, onSave: (name: String) -> Unit) {
    val name = rememberTextFieldState()
    Row(
        modifier = Modifier.padding(horizontal = Space.Small, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(Space.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchField(name, stringResource(R.string.filter_name), Modifier.weight(1f), icon = null)
        SideButton(
            stringResource(R.string.filter_save),
            onClick = {
                onSave(name.text.trim().toString())
                name.clearText()
            },
            enabled = isEnabled && name.text.isNotBlank(),
        )
    }
}
