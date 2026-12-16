package app.mangavr.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AppModelTest {
    private val saved = Server("http://saved", login = null)
    private val opened = mutableListOf<String>()
    private val server = FakeMangaServer(librarySize = 3)
    private val readings = FakeReadingStore()
    private val roomStore = FakeRoomStore()
    private val connector = FakeConnector { address, login ->
        ConnectResult.Connected(Server(address, login), ServerInfo("Suwayomi-Server", "v2"))
    }

    private fun app(store: ServerStore) =
        AppModel(FakeFinder(), connector, store, readings, roomStore, testScope()) {
            opened += it.address
            server
        }

    private inline fun <reified T : Screen> AppModel.shows(): T = assertIs<T>(screen.value)

    @Test
    fun `asks for a server on the first launch, saves it and opens the library`() {
        val store = FakeStore()
        val app = app(store)
        val connect = app.shows<Screen.Connect>()
        assertFalse(connect.canGoBack)

        connect.model.connect("http://new")

        app.shows<Screen.Library>()
        assertEquals("http://new", store.server.value?.address)
    }

    @Test
    fun `opens the library straight away on later launches`() {
        app(FakeStore(saved)).shows<Screen.Library>()

        assertEquals(listOf("http://saved"), opened)
    }

    @Test
    fun `returns from a manga to the same library`() {
        val app = app(FakeStore(saved))
        val library = app.shows<Screen.Library>().model

        app.openManga(summary(1))
        app.shows<Screen.Manga>()
        app.back()

        assertSame(library, app.shows<Screen.Library>().model)
    }

    @Test
    fun `reads a chapter, saves it, and shows the progress on the way back`() {
        val app = app(FakeStore(saved))
        val library = app.shows<Screen.Library>().model
        app.openManga(library.state.value.manga[1])
        val manga = app.shows<Screen.Manga>().model
        val unread = assertIs<MangaState.Ready>(manga.state.value).next!!
        app.openChapter(unread)
        val reader = app.shows<Screen.Reader>().model

        repeat(4) { reader.next() }
        reader.previous()
        app.back()

        assertEquals(listOf(1, 2, 3, 4, 3), server.saved.map { it.lastPageRead })
        assertSame(manga, app.shows<Screen.Manga>().model)
        val ready = assertIs<MangaState.Ready>(manga.state.value)
        assertTrue(ready.chapters.single { it.id == unread.id }.isRead)
        assertNull(ready.next)
        app.back()
        app.shows<Screen.Library>()
        assertEquals(listOf(4, 0, 4), library.state.value.manga.map { it.unreadCount })
    }

    @Test
    fun `remembers how each manga is read`() {
        val app = app(FakeStore(saved))
        val settings = ReadingSettings(PageLayout.Double, ReadingDirection.LeftToRight)
        app.openManga(summary(1))
        app.openChapter(chapter(1))
        app.shows<Screen.Reader>().model.changeSettings(settings)
        app.back()

        app.openChapter(chapter(2))
        assertEquals(settings, app.shows<Screen.Reader>().model.state.value.settings)

        app.openManga(summary(2))
        app.openChapter(chapter(1))
        assertEquals(ReadingSettings(), app.shows<Screen.Reader>().model.state.value.settings)

        val restarted = app(FakeStore(saved))
        restarted.openManga(summary(1))
        restarted.openChapter(chapter(1))
        assertEquals(settings, restarted.shows<Screen.Reader>().model.state.value.settings)
    }

    @Test
    fun `reads a webtoon as a strip, until the user wants pages`() {
        server.genres = listOf("Action", "Webtoons")
        val app = app(FakeStore(saved))
        app.openManga(summary(1))
        app.openChapter(chapter(1))
        val reader = app.shows<Screen.Reader>().model
        assertTrue(reader.state.value.isWebtoon)
        assertTrue(readings.saved.isEmpty())

        reader.changeSettings(ReadingSettings(PageLayout.Single))
        app.back()
        app.openChapter(chapter(2))

        assertFalse(app.shows<Screen.Reader>().model.state.value.isWebtoon)
    }

    @Test
    fun `turning past the last page opens the next chapter where it was left`() {
        server.chapters = listOf(chapter(1), chapter(2, lastPageRead = 2))
        val app = app(FakeStore(saved))
        app.openManga(summary(1))
        app.openChapter(server.chapters[0])

        repeat(5) { assertTrue(app.shows<Screen.Reader>().model.next()) }

        val second = app.shows<Screen.Reader>().model
        assertEquals(2, second.chapter.id)
        assertEquals(2, second.state.value.page)
        repeat(2) { assertTrue(second.next()) }
        assertFalse(second.next())
    }

    @Test
    fun `goes from a chapter straight to the library`() {
        server.chapters = listOf(chapter(1))
        val app = app(FakeStore(saved))
        app.openManga(summary(1))
        app.openChapter(server.chapters[0])

        app.openTab(Tab.Library)

        app.shows<Screen.Library>()
        app.back()
        app.shows<Screen.Library>()
    }

    @Test
    fun `continues a recent manga in its next chapter`() {
        server.recent = listOf(summary(2), summary(1))
        val app = app(FakeStore(saved))
        val library = app.shows<Screen.Library>().model
        assertEquals(listOf(2, 1), library.state.value.recent.map { it.id })

        app.continueReading(summary(1))
        val reader = app.shows<Screen.Reader>().model
        assertEquals(2, reader.chapter.id)
        reader.next()
        assertEquals(listOf(1, 2), library.state.value.recent.map { it.id })

        repeat(3) { reader.next() }
        assertEquals(listOf(2), library.state.value.recent.map { it.id })
        app.back()
        app.shows<Screen.Manga>()
    }

    @Test
    fun `moves between the tabs, and back to the library`() {
        val app = app(FakeStore(saved))

        Tab.entries.forEach {
            app.openTab(it)
            assertEquals(it, app.screen.value.tab)
        }
        app.back()

        app.shows<Screen.Library>()
        assertFalse(app.screen.value.canGoBack)
    }

    @Test
    fun `takes in what another device changed when the library opens again`() {
        val app = app(FakeStore(saved))
        val library = app.shows<Screen.Library>().model
        app.openTab(Tab.History)
        server.options = LibraryOptions(LibrarySort.Title, isDescending = true)

        app.openTab(Tab.Library)

        assertEquals(server.options, library.state.value.selected?.options)
        assertEquals(listOf(2, 1, 0), library.state.value.manga.map { it.id })
    }

    @Test
    fun `returns from a chapter in the updates to fresh updates`() {
        server.entries = listOf(ChapterEntry(summary(1), chapter(1, isRead = true), 100))
        val app = app(FakeStore(saved))
        app.openTab(Tab.Updates)

        app.openEntry(server.entries.single())
        assertEquals(1, app.shows<Screen.Reader>().model.chapter.id)
        app.back()
        assertEquals(Tab.Updates, app.shows<Screen.Manga>().tab)
        app.back()

        app.shows<Screen.Updates>()
        assertEquals(2, server.requests.count { it == "updates from 0" })
    }

    @Test
    fun `goes on from the history with the next chapter when the last one is finished`() {
        server.entries = listOf(ChapterEntry(summary(1), chapter(1, isRead = true), 100))
        val app = app(FakeStore(saved))
        app.openTab(Tab.History)

        app.openEntry(server.entries.single())

        assertEquals(2, app.shows<Screen.Reader>().model.chapter.id)
    }

    @Test
    fun `adds a manga from a source to the library`() {
        server.isInLibrary = false
        val app = app(FakeStore(saved))
        app.openTab(Tab.Browse)
        app.openSource(app.shows<Screen.Sources>().model.state.value.sources.single())
        val source = app.shows<Screen.SourceManga>().model
        server.requests.clear()

        app.openManga(source.state.value.manga.single())
        app.shows<Screen.Manga>().model.toggleInLibrary()
        app.back()

        assertSame(source, app.shows<Screen.SourceManga>().model)
        assertTrue(source.state.value.manga.single().isInLibrary)
        assertTrue("in library 10 true" in server.requests)
        assertEquals("Default", server.requests.last())
        app.back()
        app.shows<Screen.Sources>()
    }

    @Test
    fun `does not offer to continue a manga outside the library`() {
        server.isInLibrary = false
        val app = app(FakeStore(saved))
        val library = app.shows<Screen.Library>().model

        app.continueReading(summary(1))
        app.shows<Screen.Reader>().model.next()

        assertTrue(library.state.value.recent.isEmpty())
    }

    @Test
    fun `opens the room the way it was left`() {
        val room = RoomSettings(heightCm = 170, background = Background.Passthrough)
        roomStore.saved = room

        assertEquals(room, app(FakeStore(saved)).room.value)
    }

    @Test
    fun `changes the server, or keeps it when the user goes back`() {
        val store = FakeStore(saved)
        val app = app(store)

        app.changeServer()
        val connect = app.shows<Screen.Connect>()
        assertTrue(connect.canGoBack)
        assertEquals("http://saved", connect.model.initialAddress)
        app.back()
        assertEquals(saved, store.server.value)

        app.changeServer()
        app.shows<Screen.Connect>().model.connect("http://other")
        app.shows<Screen.Library>()
        assertEquals(listOf("http://saved", "http://other"), opened)
    }
}
