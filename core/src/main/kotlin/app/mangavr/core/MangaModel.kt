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

    /** [next] is the chapter to continue with, or null when everything is read. */
    data class Ready(val details: MangaDetails, val chapters: List<Chapter>, val next: Chapter?) : MangaState
}

/** One manga with its chapters. Call it from one thread, the one [scope] runs on. */
class MangaModel internal constructor(
    val summary: MangaSummary,
    val server: MangaServer,
    private val readingStore: ReadingStore,
    private val serverAddress: String,
    private val scope: CoroutineScope,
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

    internal val unreadCount: Int?
        get() = (state.value as? MangaState.Ready)?.chapters?.count { !it.isRead }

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
        val chapters = server.chapters(summary.id)

        val chosen = readingStore.load(serverAddress, summary.id)
        reading = chosen?.let { Reading(it, isChosen = true) } ?: guessReading(details.await().genres)

        MangaState.Ready(details.await(), chapters, chapters.nextToRead())
    }
}

/**
 * The first unread chapter from the furthest one the reader touched, so that skipped early chapters do not pull
 * them back. Falls back to the first unread chapter, and is null when everything is read.
 */
internal fun List<Chapter>.nextToRead(): Chapter? {
    val furthest = indexOfLast { it.isRead || it.lastPageRead > 0 }.coerceAtLeast(0)

    return drop(furthest).firstOrNull { !it.isRead } ?: firstOrNull { !it.isRead }
}
