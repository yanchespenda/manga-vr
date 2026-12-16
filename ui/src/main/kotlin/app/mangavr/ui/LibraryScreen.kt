package app.mangavr.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.mangavr.core.LibraryModel
import app.mangavr.core.LibraryState
import app.mangavr.core.MangaServer
import app.mangavr.core.MangaSummary
import com.meta.spatial.uiset.theme.icons.SpatialIcons
import com.meta.spatial.uiset.theme.icons.regular.Filter
import com.meta.spatial.uiset.theme.icons.regular.Play

internal val GridGap = Space.Medium
internal val FULL_WIDTH: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
internal val COVERS = GridCells.Adaptive(minSize = 150.dp)

@Composable
internal fun LibraryScreen(
    model: LibraryModel,
    onOpen: (MangaSummary) -> Unit,
    onContinue: (MangaSummary) -> Unit,
    onChangeServer: () -> Unit,
) {
    val state by model.state.collectAsState()
    val query = rememberTextFieldState(state.query)
    val error = state.error
    val options = state.selected?.options.takeIf { state.query.isEmpty() }
    var showsOptions by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        when {
            error != null && state.categories.isEmpty() -> ErrorMessage(error, model::retry, onChangeServer)
            // A search starts at the top, and leaving it returns there.
            else -> key(state.query) { LibraryGrid(model, state, onOpen, onContinue) }
        }
        OptionPanel(isOpen = showsOptions && options != null) {
            if (options != null) LibraryOptionsPanel(options, state.optionsError, model::changeOptions)
        }
        Row(
            modifier = Modifier.align(Alignment.TopEnd).padding(top = Space.Medium, end = Space.Large),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (options != null) {
                IconAction(
                    SpatialIcons.Regular.Filter,
                    stringResource(R.string.library_options),
                    onClick = { showsOptions = !showsOptions },
                    isOn = showsOptions || options.isFiltering,
                )
            }
            SearchField(query, stringResource(R.string.library_search), Modifier.width(260.dp), onChange = model::search)
        }
    }
}

@Composable
private fun LibraryGrid(
    model: LibraryModel,
    state: LibraryState,
    onOpen: (MangaSummary) -> Unit,
    onContinue: (MangaSummary) -> Unit,
) {
    val isSearch = state.query.isNotEmpty()
    val latest = state.recent.firstOrNull().takeIf { !isSearch }
    val others = if (isSearch) emptyList() else state.recent.drop(1)

    LazyVerticalGrid(
        columns = COVERS,
        contentPadding = PaddingValues(start = Space.Edge, end = Space.Edge, bottom = Space.Edge),
        horizontalArrangement = Arrangement.spacedBy(GridGap),
        verticalArrangement = Arrangement.spacedBy(Space.Large),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (latest == null) {
            item("title", FULL_WIDTH) {
                val title = if (isSearch) R.string.library_results else R.string.tab_library
                Text(
                    stringResource(title),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(top = Space.Large),
                )
            }
        } else {
            item("latest", FULL_WIDTH) { Latest(model.server, latest, onOpen, onContinue) }
        }
        if (others.isNotEmpty()) item("recent", FULL_WIDTH) { ContinueReading(model.server, others, onContinue) }
        if (!isSearch && state.categories.size > 1) {
            item("categories", FULL_WIDTH) {
                Chips(
                    options = state.categories.map { it to it.name },
                    selected = state.selected,
                    onSelect = model::select,
                    modifier = Modifier.bleed(Space.Edge),
                    contentPadding = PaddingValues(horizontal = Space.Edge),
                )
            }
        }

        items(state.manga, key = { it.id }) { manga ->
            MangaCard(model.server, manga, onClick = { onOpen(manga) }, Modifier.animateItem())
        }

        // Composed only once the end comes near, which is when the next part is needed.
        item("end", FULL_WIDTH) {
            LaunchedEffect(state.manga.size) { model.loadMore() }
            GridEnd(state, onRetry = model::retry)
        }
    }
}

/** What was read last, large, at the top of the window. */
@Composable
private fun Latest(
    server: MangaServer,
    manga: MangaSummary,
    onOpen: (MangaSummary) -> Unit,
    onContinue: (MangaSummary) -> Unit,
) {
    Box(Modifier.bleed(Space.Edge).fillMaxWidth().heightIn(min = 340.dp)) {
        Backdrop(server, manga.thumbnailPath, Modifier.matchParentSize())
        Row(
            modifier = Modifier.align(Alignment.BottomStart).padding(Space.Edge),
            horizontalArrangement = Arrangement.spacedBy(Space.Edge),
            verticalAlignment = Alignment.Bottom,
        ) {
            CoverImage(server, manga.thumbnailPath, Modifier.width(160.dp).clip(Corners.Card))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    manga.title,
                    style = MaterialTheme.typography.displaySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    pluralStringResource(R.plurals.library_unread, manga.unreadCount, manga.unreadCount),
                    color = Palette.Dim,
                )
                Row(Modifier.padding(top = Space.Small), Arrangement.spacedBy(Space.Medium)) {
                    MainButton(stringResource(R.string.library_resume), { onContinue(manga) }, icon = SpatialIcons.Regular.Play)
                    SideButton(stringResource(R.string.library_details), { onOpen(manga) })
                }
            }
        }
    }
}

/** Opens the next chapter of a manga straight away. */
@Composable
private fun ContinueReading(server: MangaServer, recent: List<MangaSummary>, onContinue: (MangaSummary) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.Medium)) {
        Text(stringResource(R.string.library_continue), style = MaterialTheme.typography.titleLarge)
        LazyRow(
            modifier = Modifier.bleed(Space.Edge),
            contentPadding = PaddingValues(horizontal = Space.Edge),
            horizontalArrangement = Arrangement.spacedBy(GridGap),
        ) {
            items(recent, key = { it.id }) { manga ->
                MangaCard(server, manga, onClick = { onContinue(manga) }, Modifier.width(140.dp).animateItem())
            }
        }
    }
}

@Composable
private fun GridEnd(state: LibraryState, onRetry: () -> Unit) {
    val error = state.error
    when {
        error != null -> ErrorLine(error, onRetry = onRetry)
        state.manga.isNotEmpty() && !state.isLoading -> Unit
        else -> Box(Modifier.fillMaxWidth().height(160.dp)) {
            when {
                state.isLoading -> Loading()
                state.query.isNotEmpty() -> Message(stringResource(R.string.library_no_match, state.query))
                state.selected?.options?.isFiltering == true -> Message(stringResource(R.string.library_all_hidden))
                else -> Message(stringResource(R.string.library_empty_category))
            }
        }
    }
}

/** Runs over the side padding of a list, up to the edges of the window. */
internal fun Modifier.bleed(padding: Dp): Modifier = layout { measurable, constraints ->
    val extra = padding.roundToPx() * 2
    val width = constraints.maxWidth + extra
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}
