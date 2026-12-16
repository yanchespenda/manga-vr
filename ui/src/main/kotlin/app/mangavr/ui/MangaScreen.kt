package app.mangavr.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mangavr.core.Chapter
import app.mangavr.core.MangaDetails
import app.mangavr.core.MangaModel
import app.mangavr.core.MangaState
import app.mangavr.core.MangaStatus

@Composable
internal fun MangaScreen(
    model: MangaModel,
    onRead: (Chapter) -> Unit,
    onBack: () -> Unit,
    onChangeServer: () -> Unit,
) {
    val state by model.state.collectAsState()

    Column(Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SideButton(stringResource(R.string.back), onBack)
            Text(
                model.summary.title,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when (val current = state) {
            MangaState.Loading -> Loading()
            is MangaState.Failed -> ErrorMessage(current.error, model::load, onChangeServer)
            is MangaState.Ready -> Row(
                modifier = Modifier.fillMaxSize().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(32.dp),
            ) {
                Details(model, current.details, Modifier.weight(2f))
                Chapters(current, onRead, Modifier.weight(3f))
            }
        }
    }
}

@Composable
private fun Details(model: MangaModel, details: MangaDetails, modifier: Modifier) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverImage(model.server, details.thumbnailPath, Modifier.width(200.dp))

        val people = listOfNotNull(details.author, details.artist).filter { it.isNotBlank() }.distinct()
        val facts = listOfNotNull(
            people.joinToString(),
            details.status.text()?.let { stringResource(it) },
            details.genres.joinToString(),
        )
        facts.filter { it.isNotBlank() }.forEach { Text(it, style = MaterialTheme.typography.titleMedium) }
        details.description?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
    }
}

@Composable
private fun Chapters(state: MangaState.Ready, onRead: (Chapter) -> Unit, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.chapters.isEmpty()) {
            Message(stringResource(R.string.manga_no_chapters))
            return@Column
        }

        ContinueButton(state, onRead)
        Text(
            stringResource(R.string.manga_chapters, state.chapters.size),
            style = MaterialTheme.typography.titleLarge,
        )
        LazyColumn {
            items(state.chapters) { chapter ->
                ChapterRow(chapter, onClick = { onRead(chapter) })
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun ContinueButton(state: MangaState.Ready, onRead: (Chapter) -> Unit) {
    val next = state.next
    if (next == null) {
        Text(stringResource(R.string.manga_all_read), style = MaterialTheme.typography.titleMedium)
        return
    }

    val hasStarted = state.chapters.any { it.isRead || it.lastPageRead > 0 }
    val label = if (hasStarted) R.string.manga_continue else R.string.manga_start
    MainButton(stringResource(label, next.name), onClick = { onRead(next) }, Modifier.fillMaxWidth())
}

@Composable
private fun ChapterRow(chapter: Chapter, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.run { if (chapter.isRead) onSurfaceVariant else onSurface }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = TargetHeight)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(chapter.name, style = MaterialTheme.typography.titleMedium, color = color)
            chapter.scanlator?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        chapter.progress()?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = color) }
    }
}

@Composable
private fun Chapter.progress(): String? {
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
