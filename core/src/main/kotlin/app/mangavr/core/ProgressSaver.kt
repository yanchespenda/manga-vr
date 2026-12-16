package app.mangavr.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** [lastPageRead] counts from 0. */
data class Progress(val chapterId: Int, val lastPageRead: Int, val isFinished: Boolean)

/**
 * Sends progress one request at a time, skipping positions that are already out of date. It keeps trying while the
 * server is away, so [scope] must outlive the reader. Call it from one thread, the one [scope] runs on.
 */
internal class ProgressSaver(
    private val server: MangaServer,
    private val scope: CoroutineScope,
    private val retryPause: Duration = 5.seconds,
) {
    private val _isFailing = MutableStateFlow(false)
    val isFailing: StateFlow<Boolean> = _isFailing.asStateFlow()

    private val waiting = LinkedHashMap<Int, Progress>()
    private var job: Job? = null

    fun save(progress: Progress) {
        // Turning back after the last page must not lose that the chapter was finished.
        val wasFinished = waiting[progress.chapterId]?.isFinished == true
        waiting[progress.chapterId] = progress.copy(isFinished = progress.isFinished || wasFinished)
        if (job?.isActive != true) job = scope.launch { sendAll() }
    }

    private suspend fun sendAll() {
        while (waiting.isNotEmpty()) {
            val progress = waiting.values.first()
            try {
                server.saveProgress(progress.chapterId, progress.lastPageRead, progress.isFinished)
                waiting.remove(progress.chapterId, progress)
                _isFailing.value = false
            } catch (_: ServerException.Unreachable) {
                _isFailing.value = true
                delay(retryPause)
            } catch (_: ServerException) {
                // The server refused it, so sending the same again would not help.
                waiting.remove(progress.chapterId, progress)
                _isFailing.value = true
            }
        }
    }
}
