package app.mangavr.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Badge
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mangavr.core.LibraryModel
import app.mangavr.core.LibraryState
import app.mangavr.core.MangaServer
import app.mangavr.core.MangaSummary

@Composable
internal fun LibraryScreen(
    model: LibraryModel,
    onOpen: (MangaSummary) -> Unit,
    onContinue: (MangaSummary) -> Unit,
    onChangeServer: () -> Unit,
) {
    val state by model.state.collectAsState()

    Column {
        TopBar(model, state, onChangeServer)
        val recent = if (state.query.isEmpty()) state.recent else emptyList()
        // Otherwise it scrolls away together with the grid.
        if (state.manga.isEmpty()) ContinueReading(model.server, recent, onContinue, Modifier.padding(horizontal = 24.dp))
        val error = state.error
        when {
            state.manga.isNotEmpty() ->
                // A new category or search starts at the top.
                key(state.selected, state.query) { MangaGrid(model, state, recent, onOpen, onContinue) }

            error != null -> ErrorMessage(error, model::retry, onChangeServer)
            state.isLoading -> Loading()
            state.query.isNotEmpty() -> Message(stringResource(R.string.library_no_match, state.query))
            else -> Message(stringResource(R.string.library_empty_category))
        }
    }
}

@Composable
private fun TopBar(model: LibraryModel, state: LibraryState, onChangeServer: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(state.query) }

    fun search(value: String) {
        text = value
        model.search(value)
    }

    Row(
        modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = ::search,
            placeholder = { Text(stringResource(R.string.library_search)) },
            trailingIcon = {
                if (text.isNotEmpty()) {
                    TextButton(onClick = { search("") }) { Text(stringResource(R.string.library_clear_search)) }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.weight(1f),
        )
        SideButton(stringResource(R.string.change_server), onChangeServer)
    }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(state.categories) { category ->
            FilterChip(
                selected = state.query.isEmpty() && category == state.selected,
                onClick = {
                    text = ""
                    model.select(category)
                },
                label = { Text(category.name, style = MaterialTheme.typography.titleMedium) },
                modifier = Modifier.height(TargetHeight),
            )
        }
    }
}

@Composable
private fun MangaGrid(
    model: LibraryModel,
    state: LibraryState,
    recent: List<MangaSummary>,
    onOpen: (MangaSummary) -> Unit,
    onContinue: (MangaSummary) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        contentPadding = PaddingValues(24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { ContinueReading(model.server, recent, onContinue) }
        items(state.manga) { manga -> MangaCell(model.server, manga, onClick = { onOpen(manga) }) }

        // Composed only once the end comes near, which is when the next part is needed.
        item(span = { GridItemSpan(maxLineSpan) }) {
            LaunchedEffect(state.manga.size) { model.loadMore() }
            GridEnd(state, onRetry = model::retry)
        }
    }
}

/** Opens the next chapter of a manga straight away. Takes no space when there is nothing to continue. */
@Composable
private fun ContinueReading(
    server: MangaServer,
    recent: List<MangaSummary>,
    onContinue: (MangaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (recent.isEmpty()) return

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.library_continue), style = MaterialTheme.typography.titleLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(recent) { manga ->
                MangaCell(server, manga, onClick = { onContinue(manga) }, Modifier.width(120.dp))
            }
        }
    }
}

@Composable
private fun GridEnd(state: LibraryState, onRetry: () -> Unit) {
    val error = state.error
    Box(Modifier.fillMaxWidth().height(if (error != null || state.isLoading) 160.dp else 0.dp)) {
        when {
            error != null -> Message(error.describe()) { MainButton(stringResource(R.string.try_again), onRetry) }
            state.isLoading -> Loading()
        }
    }
}

@Composable
private fun MangaCell(
    server: MangaServer,
    manga: MangaSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box {
            CoverImage(server, manga.thumbnailPath, Modifier.fillMaxWidth())
            if (manga.unreadCount > 0) {
                Badge(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                ) {
                    Text(manga.unreadCount.toString(), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        Text(
            manga.title,
            style = MaterialTheme.typography.titleMedium,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}
