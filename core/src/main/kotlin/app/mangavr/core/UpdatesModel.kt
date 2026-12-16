package app.mangavr.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** New chapters, and the button that makes the server look for more. Call it from one thread, the one [scope] runs on. */
class UpdatesModel internal constructor(
    private val server: MangaServer,
    private val scope: CoroutineScope,
    private val checkPause: Duration = 2.seconds,
    private val onNewChapters: () -> Unit,
) {
    val chapters = ChapterListModel(server, scope, isOnePerManga = false, server::updates)

    private val _isUpdating = MutableStateFlow(false)
    val isUpdating: StateFlow<Boolean> = _isUpdating.asStateFlow()

    private val _updateError = MutableStateFlow<ServerException?>(null)
    val updateError: StateFlow<ServerException?> = _updateError.asStateFlow()

    fun updateLibrary() {
        if (isUpdating.value) return
        _isUpdating.value = true
        _updateError.value = null
        scope.launch {
            try {
                server.startLibraryUpdate()
                do delay(checkPause) while (server.isUpdatingLibrary())
            } catch (e: ServerException) {
                _updateError.value = e
            }
            _isUpdating.value = false
            chapters.refresh()
            onNewChapters()
        }
    }
}
