package app.mangavr.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mangavr.core.Chapter
import app.mangavr.core.MangaDetails
import app.mangavr.core.MangaModel
import app.mangavr.core.MangaState
import app.mangavr.core.MangaStatus
import com.meta.spatial.uiset.theme.icons.SpatialIcons
import com.meta.spatial.uiset.theme.icons.regular.HeartOff
import com.meta.spatial.uiset.theme.icons.regular.HeartOn
import com.meta.spatial.uiset.theme.icons.regular.Play

private const val SHORT_DESCRIPTION_LINES = 3

@Composable
internal fun MangaScreen(
    model: MangaModel,
    onRead: (Chapter) -> Unit,
    onBack: () -> Unit,
    onChangeServer: () -> Unit,
) {
    val state by model.state.collectAsState()

    Box(Modifier.fillMaxSize()) {
        when (val current = state) {
            MangaState.Loading -> Loading()
            is MangaState.Failed -> ErrorMessage(current.error, model::load, onChangeServer)
            is MangaState.Ready -> LazyColumn(contentPadding = PaddingValues(bottom = Space.Edge)) {
                item(key = "header") { Header(model, current, onRead) }
                item(key = "count") {
                    val text = if (current.chapters.isEmpty()) {
                        stringResource(R.string.manga_no_chapters)
                    } else {
                        stringResource(R.string.manga_chapters, current.chapters.size)
                    }
                    Text(
                        text,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(start = Space.Edge, bottom = Space.Small),
                    )
                }
                // The newest on top, as in other readers.
                items(current.chapters.asReversed(), key = { it.id }) { chapter ->
                    ChapterRow(chapter, onClick = { onRead(chapter) })
                }
            }
        }
        Box(Modifier.padding(Space.Medium)) { BackButton(onBack) }
    }
}

@Composable
private fun Header(model: MangaModel, state: MangaState.Ready, onRead: (Chapter) -> Unit) {
    val details = state.details
    Box(Modifier.fillMaxWidth().heightIn(min = 340.dp)) {
        Backdrop(model.server, details.thumbnailPath, Modifier.matchParentSize())
        Row(
            modifier = Modifier.padding(start = Space.Edge, top = 80.dp, end = Space.Edge, bottom = Space.Edge),
            horizontalArrangement = Arrangement.spacedBy(Space.Edge),
        ) {
            CoverImage(model.server, details.thumbnailPath, Modifier.width(190.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.Medium)) {
                Text(
                    details.title,
                    style = MaterialTheme.typography.displaySmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Facts(details)
                Buttons(model, state, onRead)
                state.libraryError?.let { ErrorLine(it) }
                details.description?.takeIf { it.isNotBlank() }?.let { Description(it) }
            }
        }
    }
}

@Composable
private fun Facts(details: MangaDetails) {
    val people = listOfNotNull(details.author, details.artist).filter { it.isNotBlank() }.distinct()
    val status = details.status.text()?.let { stringResource(it) }
    val first = listOfNotNull(people.joinToString().ifEmpty { null }, status).joinToString(" · ")

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(first, details.genres.joinToString(" · "))
            .filter { it.isNotEmpty() }
            .forEach { Text(it, color = Palette.Dim, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun Buttons(model: MangaModel, state: MangaState.Ready, onRead: (Chapter) -> Unit) {
    val next = state.next
    val isInLibrary = state.details.isInLibrary
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalArrangement = Arrangement.spacedBy(Space.Small),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (next != null) {
            val hasStarted = state.chapters.any { it.isRead || it.lastPageRead > 0 }
            val label = if (hasStarted) R.string.manga_continue else R.string.manga_start
            MainButton(stringResource(label, next.name), { onRead(next) }, icon = SpatialIcons.Regular.Play)
        } else if (state.chapters.isNotEmpty()) {
            Text(stringResource(R.string.manga_all_read), color = Palette.Dim)
        }
        SideButton(
            stringResource(if (isInLibrary) R.string.manga_in_library else R.string.manga_add),
            onClick = model::toggleInLibrary,
            icon = if (isInLibrary) SpatialIcons.Regular.HeartOn else SpatialIcons.Regular.HeartOff,
        )
    }
}

/** A few lines, and everything after a click. */
@Composable
private fun Description(text: String) {
    var isOpen by remember { mutableStateOf(false) }
    Text(
        text,
        maxLines = if (isOpen) Int.MAX_VALUE else SHORT_DESCRIPTION_LINES,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .widthIn(max = 720.dp)
            .clickable(interactionSource = null, indication = null) { isOpen = !isOpen },
    )
}

@Composable
private fun ChapterRow(chapter: Chapter, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(horizontal = Space.Medium)
            .fillMaxWidth()
            .clip(Corners.Group)
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = Space.Medium, vertical = Space.Small),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                chapter.name,
                color = if (chapter.isRead) Palette.Dim else Palette.Text,
                style = MaterialTheme.typography.titleMedium,
            )
            chapter.scanlator?.takeIf { it.isNotBlank() }?.let {
                Text(it, color = Palette.Dim, style = MaterialTheme.typography.bodyMedium)
            }
        }
        chapter.progress()?.let { Text(it, color = Palette.Dim) }
    }
}

@Composable
internal fun Chapter.progress(): String? {
    val pages = pageCount

    return when {
        isRead -> stringResource(R.string.chapter_read)
        lastPageRead == 0 -> null
        pages == null -> stringResource(R.string.chapter_page, lastPageRead + 1)
        else -> stringResource(R.string.chapter_page_of, lastPageRead + 1, pages)
    }
}

private fun MangaStatus.text(): Int? = when (this) {
    MangaStatus.Unknown -> null
    MangaStatus.Ongoing -> R.string.status_ongoing
    MangaStatus.Completed -> R.string.status_completed
    MangaStatus.Licensed -> R.string.status_licensed
    MangaStatus.PublishingFinished -> R.string.status_publishing_finished
    MangaStatus.Cancelled -> R.string.status_cancelled
    MangaStatus.OnHiatus -> R.string.status_on_hiatus
}
