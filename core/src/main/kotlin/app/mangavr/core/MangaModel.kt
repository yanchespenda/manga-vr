package app.mangavr.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface MangaState {
    data object Loading : MangaState
    data class Failed(val error: ServerException) : MangaState

    /** The [chapters] are in reading order. [next] is the chapter to continue with, or null when everything is read. */
    data class Ready(
        val details: MangaDetails,
        val chapters: List<Chapter>,
        val next: Chapter?,
        /** Why adding to or removing from the library did not work. */
        val libraryError: ServerException? = null,
    ) : MangaState
}

/** One manga with its chapters. Call it from one thread, the one [scope] runs on. */
class MangaModel internal constructor(
    val summary: MangaSummary,
    val server: MangaServer,
    private val readingStore: ReadingStore,
    private val serverAddress: String,
    private val scope: CoroutineScope,
    private val onLibraryChange: () -> Unit = {},
) {
    /** Known once [state] is ready. */
    internal var reading = Reading()

    private val _state = MutableStateFlow<MangaState>(MangaState.Loading)
    val state: StateFlow<MangaState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        load()
    }

    fun load() {
        job?.cancel()
        _state.value = MangaState.Loading
        job = scope.launch {
            _state.value = try {
                fetch()
            } catch (e: ServerException) {
                MangaState.Failed(e)
            }
        }
    }

    /** Adds the manga to the library, or takes it out. */
    fun toggleInLibrary() {
        val details = (state.value as? MangaState.Ready)?.details ?: return
        val target = !details.isInLibrary
        scope.launch {
            val error = try {
                server.setInLibrary(details.id, target)
                null
            } catch (e: ServerException) {
                e
            }
            val ready = state.value as? MangaState.Ready ?: return@launch
            _state.value = ready.copy(
                details = if (error == null) ready.details.copy(isInLibrary = target) else ready.details,
                libraryError = error,
            )
            if (error == null) onLibraryChange()
        }
    }

    /** [summary] with what is known by now. */
    internal fun latestSummary(): MangaSummary {
        val ready = state.value as? MangaState.Ready ?: return summary

        return summary.copy(
            unreadCount = ready.chapters.count { !it.isRead },
            isInLibrary = ready.details.isInLibrary,
        )
    }

    /** [chapter] with the progress made since it was listed. */
    internal fun latest(chapter: Chapter): Chapter =
        (state.value as? MangaState.Ready)?.chapters?.find { it.id == chapter.id } ?: chapter

    internal fun record(progress: Progress) {
        val ready = state.value as? MangaState.Ready ?: return
        val chapters = ready.chapters.map {
            if (it.id != progress.chapterId) return@map it
            it.copy(isRead = it.isRead || progress.isFinished, lastPageRead = progress.lastPageRead)
        }
        _state.value = ready.copy(chapters = chapters, next = chapters.nextToRead())
    }

    private suspend fun fetch(): MangaState = coroutineScope {
        val details = async { server.manga(summary.id) }
        val chapters = server.chapters(summary.id).inReadingOrder()

        val chosen = readingStore.load(serverAddress, summary.id)
        reading = chosen?.let { Reading(it, isChosen = true) } ?: guessReading(details.await().genres)

        MangaState.Ready(details.await(), chapters, chapters.nextToRead())
    }
}

/**
 * By number, because the order of the source gets mixed up once the source has taken chapters away or put them up
 * again. A chapter without a number, which the server sends as a negative one, stays behind the chapter before it.
 */
internal fun List<Chapter>.inReadingOrder(): List<Chapter> {
    val numbers = runningFold(-1.0) { last, chapter -> if (chapter.number < 0) last else chapter.number }.drop(1)

    return zip(numbers).sortedBy { it.second }.map { it.first }
}

/**
 * The first unread chapter from the furthest one the reader touched, so that skipped early chapters do not pull
 * them back. Falls back to the first unread chapter, and is null when everything is read.
 */
internal fun List<Chapter>.nextToRead(): Chapter? {
    val furthest = indexOfLast { it.isRead || it.lastPageRead > 0 }.coerceAtLeast(0)

    return drop(furthest).firstOrNull { !it.isRead } ?: firstOrNull { !it.isRead }
}
