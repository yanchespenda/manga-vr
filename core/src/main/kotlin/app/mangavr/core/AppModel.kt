package app.mangavr.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/** Moving a slider changes the room many times a second, but only where it stops is worth saving. */
private val ROOM_SAVE_PAUSE = 500.milliseconds

/** The menu beside the window. */
enum class Tab { Library, Updates, Browse, History, Settings }

/** [tab] is the menu item to highlight, or null where there is no menu. */
sealed interface Screen {
    val tab: Tab? get() = null

    data object Starting : Screen
    data class Connect(val model: ConnectModel, val canGoBack: Boolean) : Screen

    data class Library(val model: LibraryModel) : Screen {
        override val tab get() = Tab.Library
    }

    data class Updates(val model: UpdatesModel) : Screen {
        override val tab get() = Tab.Updates
    }

    data class Sources(val model: SourcesModel) : Screen {
        override val tab get() = Tab.Browse
    }

    data class SourceManga(val model: SourceModel) : Screen {
        override val tab get() = Tab.Browse
    }

    data class History(val model: ChapterListModel) : Screen {
        override val tab get() = Tab.History
    }

    data class Settings(val serverAddress: String) : Screen {
        override val tab get() = Tab.Settings
    }

    data class Manga(val model: MangaModel, override val tab: Tab?) : Screen
    data class Reader(val model: ReaderModel) : Screen
}

val Screen.canGoBack: Boolean
    get() = when (this) {
        Screen.Starting, is Screen.Library -> false
        is Screen.Connect -> canGoBack
        else -> true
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
    private val roomStore: RoomStore,
    private val scope: CoroutineScope,
    private val openServer: (Server) -> MangaServer,
) {
    private val _screen = MutableStateFlow<Screen>(Screen.Starting)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    val room = MutableStateFlow(RoomSettings())

    private var session: Session? = null

    /** Where a manga and the connect dialog go back to. */
    private var home: Screen = Screen.Starting
    private var manga: MangaModel? = null

    /** Work that stops when the user leaves the source, the connect dialog or manga, and the chapter. */
    private var sourceScope: CoroutineScope? = null
    private var screenScope: CoroutineScope? = null
    private var readerScope: CoroutineScope? = null

    init {
        scope.launch {
            roomStore.load()?.let { room.value = it }
            room.drop(1).collectLatest {
                delay(ROOM_SAVE_PAUSE)
                roomStore.save(it)
            }
        }
        scope.launch {
            val saved = store.server.first()
            if (saved == null) changeServer() else openSession(saved)
        }
    }

    fun changeServer() {
        val model = ConnectModel(session?.address.orEmpty(), finder, connector, newScreenScope()) { server ->
            store.save(server)
            openSession(server)
        }
        _screen.value = Screen.Connect(model, canGoBack = session != null)
    }

    /** The content of a tab stays while the app runs, and is brought up to date each time it opens. */
    fun openTab(tab: Tab) {
        val session = session ?: return
        sourceScope?.cancel()
        goHome(
            when (tab) {
                Tab.Library -> Screen.Library(session.library.also { it.refresh() })
                Tab.Updates -> Screen.Updates(session.updates)
                Tab.Browse -> Screen.Sources(session.sources.also { it.refresh() })
                Tab.History -> Screen.History(session.history)
                Tab.Settings -> Screen.Settings(session.address)
            },
        )
        refreshChapters(home)
    }

    fun openSource(source: Source) {
        val session = session ?: return
        sourceScope?.cancel()
        val newScope = scope.child().also { sourceScope = it }
        goHome(Screen.SourceManga(SourceModel(source, session.server, newScope)))
    }

    fun openManga(summary: MangaSummary) {
        val session = session ?: return
        val scope = newScreenScope()
        lateinit var model: MangaModel
        model = MangaModel(summary, session.server, readingStore, session.address, scope) {
            session.library.reload()
            (home as? Screen.SourceManga)?.model?.libraryChanged(model.latestSummary())
        }
        manga = model
        _screen.value = Screen.Manga(model, home.tab)
    }

    fun continueReading(summary: MangaSummary) = openManga(summary) { it.next }

    /** Opens a chapter from the updates. From the history it goes on, to the next chapter when this one is finished. */
    fun openEntry(entry: ChapterEntry) {
        val goesOn = screen.value is Screen.History
        openManga(entry.manga) { ready ->
            val chapter = ready.chapters.find { it.id == entry.chapter.id }
            val next = chapter?.takeIf { goesOn && it.isRead }?.let(ready.chapters::after)
            next?.takeIf { !it.isRead } ?: chapter
        }
    }

    /** Goes through the manga, which shows the loading and any error, to one of its chapters. */
    private fun openManga(summary: MangaSummary, pick: (MangaState.Ready) -> Chapter?) {
        openManga(summary)
        val manga = manga ?: return
        screenScope?.launch {
            val ready = manga.state.first { it is MangaState.Ready } as MangaState.Ready
            if (screen.value is Screen.Manga) pick(ready)?.let(::openChapter)
        }
    }

    fun openChapter(chapter: Chapter) {
        val session = session ?: return
        val manga = manga ?: return
        readerScope?.cancel()
        val newScope = scope.child().also { readerScope = it }

        val chapters = (manga.state.value as? MangaState.Ready)?.chapters.orEmpty()
        val next = chapters.after(chapter)
        val model = ReaderModel(
            mangaTitle = manga.summary.title,
            chapter = chapter,
            server = manga.server,
            isSaveFailing = session.saver.isFailing,
            reading = manga.reading,
            nextChapter = next,
            scope = newScope,
            onReading = { reading ->
                manga.reading = reading
                if (reading.isChosen) {
                    scope.launch { readingStore.save(session.address, manga.summary.id, reading.settings) }
                }
            },
            onNextChapter = { next?.let { openChapter(manga.latest(it)) } },
        ) { progress ->
            session.saver.save(progress)
            manga.record(progress)
            session.library.wasRead(manga.latestSummary())
        }
        _screen.value = Screen.Reader(model)
    }

    /** From a chapter to its manga, from there to where it was opened, and from any other tab to the library. */
    fun back() {
        val manga = manga
        when (val current = screen.value) {
            is Screen.Reader -> {
                if (manga == null) return
                _screen.value = Screen.Manga(manga, home.tab)
                readerScope?.cancel()
            }

            is Screen.Manga, is Screen.Connect -> if (session != null) {
                goHome(home)
                refreshChapters(home)
            }

            is Screen.SourceManga -> openTab(Tab.Browse)
            else -> if (current.canGoBack) openTab(Tab.Library)
        }
    }

    /** Reading changes what the updates and the history show. */
    private fun refreshChapters(screen: Screen) {
        when (screen) {
            is Screen.Updates -> screen.model.chapters.refresh()
            is Screen.History -> screen.model.refresh()
            else -> Unit
        }
    }

    private fun goHome(target: Screen) {
        home = target
        _screen.value = target
        screenScope?.cancel()
        readerScope?.cancel()
        manga = null
    }

    private fun openSession(server: Server) {
        session?.scope?.cancel()
        session = Session(openServer(server), server.address, scope.child())
        openTab(Tab.Library)
    }

    private fun newScreenScope(): CoroutineScope {
        screenScope?.cancel()
        readerScope?.cancel()
        manga = null

        return scope.child().also { screenScope = it }
    }
}

/** Everything that belongs to one server. */
private class Session(val server: MangaServer, val address: String, val scope: CoroutineScope) {
    val library = LibraryModel(server, scope)
    val updates = UpdatesModel(server, scope, onNewChapters = library::reload)
    val sources = SourcesModel(server, scope)
    val history = ChapterListModel(server, scope, isOnePerManga = true, server::history)
    val saver = ProgressSaver(server, scope)
}

private fun CoroutineScope.child() = CoroutineScope(coroutineContext + SupervisorJob(coroutineContext.job))
