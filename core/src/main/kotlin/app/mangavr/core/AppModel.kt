package app.mangavr.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Starting : Screen
    data class Connect(val model: ConnectModel, val canGoBack: Boolean) : Screen
    data class Library(val model: LibraryModel) : Screen
    data class Manga(val model: MangaModel) : Screen
    data class Reader(val model: ReaderModel) : Screen
}

/**
 * What the app shows. It belongs to the process, not to a window, so it survives the window closing.
 * Call it from one thread, the one [scope] runs on.
 */
class AppModel(
    private val finder: ServerFinder,
    private val connector: ServerConnector,
    private val store: ServerStore,
    private val readingStore: ReadingStore,
    private val scope: CoroutineScope,
    private val openServer: (Server) -> MangaServer,
) {
    private val _screen = MutableStateFlow<Screen>(Screen.Starting)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    /** Kept while the app runs, so the room looks the same the next time it opens. */
    val room = MutableStateFlow(RoomSettings())

    private var address = ""
    private var library: LibraryModel? = null
    private var saver: ProgressSaver? = null
    private var manga: MangaModel? = null
    private var libraryScope: CoroutineScope? = null

    /** Work that stops when the user leaves the connect dialog or a manga. */
    private var screenScope: CoroutineScope? = null
    private var readerScope: CoroutineScope? = null

    init {
        scope.launch {
            val saved = store.server.first()
            if (saved == null) changeServer() else openLibrary(saved)
        }
    }

    fun changeServer() {
        val model = ConnectModel(address, finder, connector, newScreenScope()) { server ->
            store.save(server)
            openLibrary(server)
        }
        _screen.value = Screen.Connect(model, canGoBack = library != null)
    }

    fun openManga(summary: MangaSummary) {
        val server = library?.server ?: return
        val model = MangaModel(summary, server, readingStore, address, newScreenScope()).also { manga = it }
        _screen.value = Screen.Manga(model)
    }

    /** Goes through the manga, which shows the loading and any error, to the chapter to read next. */
    fun continueReading(summary: MangaSummary) {
        openManga(summary)
        val manga = manga ?: return
        screenScope?.launch {
            val ready = manga.state.first { it is MangaState.Ready } as MangaState.Ready
            if (screen.value is Screen.Manga) ready.next?.let(::openChapter)
        }
    }

    fun openChapter(chapter: Chapter) {
        val library = library ?: return
        val manga = manga ?: return
        val saver = saver ?: return
        readerScope?.cancel()
        val newScope = scope.child().also { readerScope = it }

        val chapters = (manga.state.value as? MangaState.Ready)?.chapters.orEmpty()
        val next = chapters.after(chapter)
        val serverAddress = address
        val model = ReaderModel(
            mangaTitle = manga.summary.title,
            chapter = chapter,
            server = manga.server,
            isSaveFailing = saver.isFailing,
            reading = manga.reading,
            nextChapter = next,
            scope = newScope,
            onReading = { reading ->
                manga.reading = reading
                if (reading.isChosen) {
                    scope.launch { readingStore.save(serverAddress, manga.summary.id, reading.settings) }
                }
            },
            onNextChapter = { next?.let { openChapter(manga.latest(it)) } },
        ) { progress ->
            saver.save(progress)
            manga.record(progress)
            library.wasRead(manga.summary, manga.unreadCount)
        }
        _screen.value = Screen.Reader(model)
    }

    /** From a chapter to its manga, and from anything else to the library. */
    fun back() {
        val library = library ?: return
        val manga = manga
        if (screen.value is Screen.Reader && manga != null) {
            _screen.value = Screen.Manga(manga)
            readerScope?.cancel()
            return
        }

        _screen.value = Screen.Library(library)
        screenScope?.cancel()
    }

    private fun openLibrary(server: Server) {
        libraryScope?.cancel()
        val newScope = scope.child().also { libraryScope = it }
        address = server.address
        val mangaServer = openServer(server)
        library = LibraryModel(mangaServer, newScope)
        saver = ProgressSaver(mangaServer, newScope)
        back()
    }

    private fun newScreenScope(): CoroutineScope {
        screenScope?.cancel()
        readerScope?.cancel()
        manga = null

        return scope.child().also { screenScope = it }
    }
}

private fun CoroutineScope.child() = CoroutineScope(coroutineContext + SupervisorJob(coroutineContext.job))
