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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mangavr.core.MangaServer
import app.mangavr.core.MangaSummary
import app.mangavr.core.Source
import app.mangavr.core.SourceListing
import app.mangavr.core.SourceModel
import app.mangavr.core.SourceState
import app.mangavr.core.SourcesModel
import coil3.compose.AsyncImage
import com.meta.spatial.uiset.theme.icons.SpatialIcons
import com.meta.spatial.uiset.theme.icons.regular.Filter
import java.util.Locale

/** The sources on the server, by language. */
@Composable
internal fun SourcesScreen(model: SourcesModel, onOpen: (Source) -> Unit, onChangeServer: () -> Unit) {
    val state by model.state.collectAsState()
    val filter = rememberTextFieldState()
    val error = state.error

    Column {
        ScreenHeader(stringResource(R.string.tab_browse)) {
            SearchField(filter, stringResource(R.string.browse_filter), Modifier.width(260.dp))
        }
        when {
            state.sources.isNotEmpty() -> {
                val names = languageNames(state.sources)
                val languages = state.sources
                    .filter { it.name.contains(filter.text.trim(), ignoreCase = true) }
                    .groupBy { names.getValue(it.language) }
                    .toSortedMap(String.CASE_INSENSITIVE_ORDER)
                LazyColumn(
                    modifier = Modifier.fillMaxSize().fadingTop(),
                    contentPadding = PaddingValues(start = Space.Large, top = Space.Medium, end = Space.Large, bottom = Space.Edge),
                ) {
                    languages.forEach { (language, sources) ->
                        item(key = "language $language") {
                            GroupTitle(language, Modifier.padding(start = Space.Small, top = Space.Medium, bottom = Space.Small))
                        }
                        items(sources, key = { it.id }) { SourceRow(model.server, it, onClick = { onOpen(it) }) }
                    }
                }
            }

            error != null -> ErrorMessage(error, model::refresh, onChangeServer)
            state.isLoading -> Loading()
            else -> Message(stringResource(R.string.browse_empty))
        }
    }
}

@Composable
private fun SourceRow(server: MangaServer, source: Source, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(Corners.Group).clickable(onClick = onClick).padding(Space.Small),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = ServerImage(server, source.iconPath, ImageKind.Cover),
            contentDescription = null,
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)),
        )
        Text(source.name, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun languageNames(sources: List<Source>): Map<String, String> {
    val several = stringResource(R.string.browse_all_languages)
    val local = stringResource(R.string.browse_local)

    return remember(sources) {
        sources.map { it.language }.distinct().associateWith { code ->
            when (code) {
                "all" -> several
                "localsourcelang" -> local
                else -> Locale.forLanguageTag(code).run { getDisplayName(Locale.ENGLISH) }.ifEmpty { code }
            }
        }
    }
}

@Composable
internal fun SourceScreen(
    model: SourceModel,
    onOpen: (MangaSummary) -> Unit,
    onBack: () -> Unit,
    onChangeServer: () -> Unit,
) {
    val state by model.state.collectAsState()
    val search = state.listing as? SourceListing.Search
    val query = rememberTextFieldState(search?.text.orEmpty())
    val filters = search?.filters.orEmpty()
    var showsFilters by remember { mutableStateOf(false) }
    val error = state.error

    Box {
        Column {
            ScreenHeader(model.source.name, onBack) {
                IconAction(
                    SpatialIcons.Regular.Filter,
                    stringResource(R.string.options_filter),
                    onClick = { showsFilters = !showsFilters },
                    isOn = showsFilters || filters.isNotEmpty(),
                )
                SearchField(
                    state = query,
                    hint = stringResource(R.string.browse_search),
                    modifier = Modifier.width(260.dp),
                    onChange = { if (it.isEmpty() && search != null) model.search("") },
                    onSubmit = { model.search(query.text.toString()) },
                )
            }
            if (model.source.supportsLatest) {
                Chips(
                    options = listOf(
                        SourceListing.Popular to stringResource(R.string.browse_popular),
                        SourceListing.Latest to stringResource(R.string.browse_latest),
                    ),
                    selected = state.listing,
                    onSelect = {
                        model.show(it)
                        query.clearText()
                    },
                    contentPadding = PaddingValues(start = Space.Edge, end = Space.Edge, bottom = Space.Small),
                )
            }
            when {
                state.manga.isNotEmpty() -> key(state.listing) { SourceGrid(model, state, onOpen) }
                error != null -> ErrorMessage(error, model::retry, onChangeServer)
                state.isLoading -> Loading()
                else -> Message(stringResource(R.string.browse_nothing))
            }
        }
        OptionPanel(showsFilters) {
            SourceFilterPanel(
                model = model,
                text = query.text.toString(),
                applied = filters,
                onShow = { text, chosen ->
                    model.search(text, chosen)
                    query.setTextAndPlaceCursorAtEnd(text)
                    showsFilters = false
                },
            )
        }
    }
}

@Composable
private fun SourceGrid(model: SourceModel, state: SourceState, onOpen: (MangaSummary) -> Unit) {
    val inLibrary = stringResource(R.string.browse_in_library)
    val error = state.error

    LazyVerticalGrid(
        columns = COVERS,
        modifier = Modifier.fillMaxSize().fadingTop(),
        contentPadding = PaddingValues(start = Space.Edge, top = Space.Medium, end = Space.Edge, bottom = Space.Edge),
        horizontalArrangement = Arrangement.spacedBy(GridGap),
        verticalArrangement = Arrangement.spacedBy(Space.Large),
    ) {
        items(state.manga, key = { it.id }) { manga ->
            MangaCard(model.server, manga, onClick = { onOpen(manga) }, badge = inLibrary.takeIf { manga.isInLibrary })
        }
        item("end", FULL_WIDTH) {
            LaunchedEffect(state.manga.size, state.hasNext) { model.loadMore() }
            when {
                error != null -> ErrorLine(error, onRetry = model::retry)
                state.hasNext -> Box(Modifier.fillMaxWidth().height(120.dp)) { Loading() }
            }
        }
    }
}
