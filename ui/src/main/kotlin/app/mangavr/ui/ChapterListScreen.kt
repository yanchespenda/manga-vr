package app.mangavr.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mangavr.core.ChapterEntry
import app.mangavr.core.ChapterListModel
import app.mangavr.core.MangaServer
import app.mangavr.core.ServerException
import app.mangavr.core.UpdatesModel
import com.meta.spatial.uiset.theme.icons.SpatialIcons
import com.meta.spatial.uiset.theme.icons.regular.Refresh
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun UpdatesScreen(model: UpdatesModel, onOpen: (ChapterEntry) -> Unit, onChangeServer: () -> Unit) {
    val isUpdating by model.isUpdating.collectAsState()
    val updateError by model.updateError.collectAsState()

    ChapterListScreen(
        model = model.chapters,
        title = stringResource(R.string.tab_updates),
        emptyText = stringResource(R.string.updates_empty),
        onOpen = onOpen,
        onChangeServer = onChangeServer,
        otherError = updateError,
    ) {
        if (isUpdating) {
            Spinner()
            Text(stringResource(R.string.updates_running), color = Palette.Dim)
        } else {
            IconAction(SpatialIcons.Regular.Refresh, stringResource(R.string.updates_check), model::updateLibrary)
        }
    }
}

@Composable
internal fun HistoryScreen(model: ChapterListModel, onOpen: (ChapterEntry) -> Unit, onChangeServer: () -> Unit) =
    ChapterListScreen(
        model = model,
        title = stringResource(R.string.tab_history),
        emptyText = stringResource(R.string.history_empty),
        onOpen = onOpen,
        onChangeServer = onChangeServer,
        showsTime = true,
    )

@Composable
private fun ChapterListScreen(
    model: ChapterListModel,
    title: String,
    emptyText: String,
    onOpen: (ChapterEntry) -> Unit,
    onChangeServer: () -> Unit,
    showsTime: Boolean = false,
    otherError: ServerException? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val state by model.state.collectAsState()
    val error = state.error

    Column {
        ScreenHeader(title, actions = actions)
        if (otherError != null) ErrorLine(otherError, Modifier.padding(horizontal = Space.Edge))
        when {
            state.entries.isNotEmpty() -> {
                val days = remember(state.entries) { state.entries.groupBy { it.day() } }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().fadingTop(),
                    contentPadding = PaddingValues(start = Space.Large, top = Space.Medium, end = Space.Large, bottom = Space.Edge),
                ) {
                    days.forEach { (day, entries) ->
                        item(key = "day $day") {
                            GroupTitle(day.name(), Modifier.padding(start = Space.Small, top = Space.Medium, bottom = Space.Small))
                        }
                        items(entries, key = { it.chapter.id }) { entry ->
                            EntryRow(model.server, entry, showsTime, onClick = { onOpen(entry) })
                        }
                    }
                    item(key = "end") {
                        LaunchedEffect(state.entries.size, state.hasMore) { model.loadMore() }
                        when {
                            error != null -> ErrorLine(error, Modifier.padding(Space.Small), model::retry)
                            state.hasMore -> Box(Modifier.fillMaxWidth().height(96.dp)) { Loading() }
                        }
                    }
                }
            }

            error != null -> ErrorMessage(error, model::refresh, onChangeServer)
            state.isLoading -> Loading()
            else -> Message(emptyText)
        }
    }
}

@Composable
private fun EntryRow(server: MangaServer, entry: ChapterEntry, showsTime: Boolean, onClick: () -> Unit) {
    val chapter = entry.chapter
    val color = if (chapter.isRead) Palette.Dim else Palette.Text
    Row(
        modifier = Modifier.fillMaxWidth().clip(Corners.Group).clickable(onClick = onClick).padding(Space.Small),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(server, entry.manga.thumbnailPath, Modifier.width(52.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                entry.manga.title,
                color = color,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(chapter.name, color = Palette.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            if (showsTime) Text(entry.time(), color = Palette.Dim)
            chapter.progress()?.let { Text(it, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

private fun ChapterEntry.localTime() = Instant.ofEpochSecond(epochSeconds).atZone(ZoneId.systemDefault())

private fun ChapterEntry.day(): LocalDate = localTime().toLocalDate()

private fun ChapterEntry.time(): String = localTime().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

@Composable
private fun LocalDate.name(): String {
    val today = LocalDate.now()

    return when (this) {
        today -> stringResource(R.string.today)
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
    }
}
