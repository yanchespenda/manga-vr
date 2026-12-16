package app.mangavr.infra

import app.mangavr.core.Category
import app.mangavr.core.ConnectResult
import app.mangavr.core.FilterState
import app.mangavr.core.LibraryManga
import app.mangavr.core.LibraryOptions
import app.mangavr.core.LibrarySort
import app.mangavr.core.Login
import app.mangavr.core.MangaStatus
import app.mangavr.core.MangaSummary
import app.mangavr.core.SavedSearch
import app.mangavr.core.Server
import app.mangavr.core.ServerException
import app.mangavr.core.ServerInfo
import app.mangavr.core.Source
import app.mangavr.core.SourceFilter
import app.mangavr.core.SourceFilters
import app.mangavr.core.SourceListing
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.Credentials
import okio.Buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val ACCESS = """{"data":{"categories":{"totalCount":1}}}"""
private const val UNAUTHORIZED_FIELD =
    """{"errors":[{"message":"Exception while fetching data (/categories) : Unauthorized\r\n\r\nstack trace"}],"data":null}"""

class SuwayomiTest {
    @TempDir
    lateinit var cacheDir: File

    private val web = MockWebServer()
    private val login = Login("reader", "s3cret")
    private val suwayomi by lazy { Suwayomi(cacheDir) }
    private val manga by lazy { suwayomi.open(Server(web.address, login = null)) }

    @BeforeEach
    fun start() = web.start()

    @AfterEach
    fun close() = web.close()

    private fun image(bytes: ByteArray) =
        MockResponse.Builder().addHeader("Cache-Control", "max-age=86400").body(Buffer().write(bytes)).build()

    private fun sentBody() = web.takeRequest().body!!.utf8()

    @Test
    fun `connects to an open server`() = runBlocking {
        web.answer("AboutServer" to ABOUT, "CheckAccess" to ACCESS)

        val result = suwayomi.connect("${web.address}/", login = null)

        val expected = ConnectResult.Connected(Server(web.address, null), ServerInfo("Suwayomi-Server", "v2.4.2373"))
        assertEquals<ConnectResult>(expected, result)
    }

    @Test
    fun `sends the login on every request to a basic auth server`() = runBlocking {
        web.answer("AboutServer" to ABOUT, "CheckAccess" to ACCESS)

        suwayomi.connect(web.address, login)

        val expected = Credentials.basic("reader", "s3cret")
        assertEquals(expected, web.takeRequest().headers["Authorization"])
        assertEquals(expected, web.takeRequest().headers["Authorization"])
    }

    @Test
    fun `asks for a login when basic auth refuses the request`() = runBlocking {
        web.enqueue(basicAuthRequired())

        assertEquals<ConnectResult>(ConnectResult.LoginRequired, suwayomi.connect(web.address, login = null))
    }

    @Test
    fun `recognises a login mode the app cannot do`() = runBlocking {
        web.answer("AboutServer" to ABOUT, "CheckAccess" to UNAUTHORIZED_FIELD)

        assertEquals<ConnectResult>(ConnectResult.UnsupportedLogin, suwayomi.connect(web.address, login = null))
    }

    @Test
    fun `explains why an address does not work`() = runBlocking {
        web.enqueue(MockResponse.Builder().body("<html></html>").build())

        assertEquals<ConnectResult>(ConnectResult.NotSuwayomi, suwayomi.connect(web.address, login = null))
        assertEquals<ConnectResult>(ConnectResult.InvalidAddress, suwayomi.connect("not an address", login = null))

        val address = web.address
        web.close()
        assertEquals<ConnectResult>(ConnectResult.Unreachable, suwayomi.connect(address, login = null))
    }

    @Test
    fun `works below a subpath`() = runBlocking {
        web.answer("AboutServer" to ABOUT, "CheckAccess" to ACCESS)

        suwayomi.connect("${web.address}/suwayomi", login = null)

        assertEquals("/suwayomi/api/graphql", web.takeRequest().target)
    }

    @Test
    fun `reads categories with the options of the web interface`() = runBlocking {
        web.enqueue(
            json(
                """{"data":{"categories":{"nodes":[
                    {"id":0,"name":"Default","isDefaultCategory":true,"meta":[]},
                    {"id":7,"name":"Action","isDefaultCategory":false,"meta":[
                        {"key":"webUI_sortBy","value":"dateAdded"},{"key":"webUI_sortDesc","value":"true"}]}]}}}""",
            ),
        )

        val options = LibraryOptions(LibrarySort.DateAdded, isDescending = true)
        val expected = listOf(Category(0, "Default", isDefault = true), Category(7, "Action", isDefault = false, options))
        assertEquals(expected, manga.categories())
    }

    @Test
    fun `reads a category`() = runBlocking {
        web.enqueue(
            json(
                """{"data":{"mangas":{"nodes":[
                    {"id":5,"title":"Title","thumbnailUrl":"/api/v1/manga/5/thumbnail","unreadCount":3,"inLibrary":true,
                     "status":"COMPLETED","sourceId":"2499283573021220255","inLibraryAt":"1765000000","downloadCount":2,
                     "bookmarkCount":1,"hasDuplicateChapters":true,"chapters":{"totalCount":9},
                     "trackRecords":{"nodes":[{"trackerId":4}]},"lastReadChapter":{"lastReadAt":"1765000001"},
                     "latestFetchedChapter":null,"latestUploadedChapter":{"uploadDate":"1765000002000"},
                     "__typename":"MangaType"}]}}}""",
            ),
        )

        val expected = LibraryManga(
            summary = MangaSummary(5, "Title", "/api/v1/manga/5/thumbnail", 3),
            chapterCount = 9,
            downloadCount = 2,
            bookmarkCount = 1,
            hasDuplicates = true,
            status = MangaStatus.Completed,
            sourceId = "2499283573021220255",
            trackers = setOf(4),
            addedAt = 1_765_000_000,
            lastReadAt = 1_765_000_001,
            fetchedAt = 0,
            uploadedAt = 1_765_000_002_000,
        )
        assertEquals(listOf(expected), manga.library(Category(7, "Action", isDefault = false)))
        assertContains(sentBody(), """"variables":{"categoryId":7}""")
    }

    @Test
    fun `asks for manga without a category to fill the default one`() = runBlocking {
        web.enqueue(json("""{"data":{"mangas":{"nodes":[]}}}"""))

        manga.library(Category(0, "Default", isDefault = true))

        assertContains(sentBody(), """"variables":{"withoutCategory":true}""")
    }

    @Test
    fun `stores only the options that changed`() = runBlocking {
        web.enqueue(json("""{"data":{"setCategoryMetas":{"metas":[]}}}"""))
        val options = LibraryOptions(LibrarySort.DateAdded, isDescending = true)
        val category = Category(7, "Action", isDefault = false, options)

        manga.saveOptions(category, options)
        manga.saveOptions(category, options.copy(unread = true))

        assertEquals(1, web.requestCount)
        val settings = """[{"key":"webUI_hasUnreadChapters","value":"true"}]"""
        assertContains(sentBody(), """"variables":{"categoryId":7,"settings":$settings}""")
    }

    @Test
    fun `searches titles in every category`() = runBlocking {
        web.enqueue(json("""{"data":{"mangas":{"totalCount":0,"nodes":[]}}}"""))

        manga.search("one", offset = 0, limit = 50)

        assertContains(sentBody(), """"variables":{"title":"one","offset":0,"limit":50}""")
    }

    @Test
    fun `reads manga details, with an unknown status from a newer server`() = runBlocking {
        web.enqueue(
            json(
                """{"data":{"manga":{"id":5,"title":"Title","author":"Author","artist":null,"description":null,
                    "genre":["Drama"],"status":"SOMETHING_NEW","thumbnailUrl":null,"unreadCount":0,
                    "inLibrary":true,"initialized":true,"__typename":"MangaType"}}}""",
            ),
        )

        val details = manga.manga(5)

        assertEquals("Author", details.author)
        assertNull(details.thumbnailPath)
        assertEquals(listOf("Drama"), details.genres)
        assertEquals(MangaStatus.Unknown, details.status)
    }

    @Test
    fun `reads chapters, with no page count for one that was never opened`() = runBlocking {
        web.enqueue(
            json(
                """{"data":{"chapters":{"nodes":[
                    {"id":1,"name":"Ch. 1","chapterNumber":1.0,"scanlator":null,"isRead":true,"lastPageRead":32,"pageCount":33,
                     "__typename":"ChapterType"},
                    {"id":2,"name":"Ch. 1.5","chapterNumber":1.5,"scanlator":"Group","isRead":false,"lastPageRead":0,"pageCount":-1,
                     "__typename":"ChapterType"}
                ]}}}""",
            ),
        )

        val (first, second) = manga.chapters(5)

        assertEquals(33, first.pageCount)
        assertNull(second.pageCount)
        assertEquals(1.5, second.number)
    }

    @Test
    fun `opens a chapter and downloads a page`() = runBlocking {
        val bytes = byteArrayOf(1, 2, 3)
        web.enqueue(json("""{"data":{"fetchChapterPages":{"pages":["/api/v1/manga/5/chapter/1/page/0"]}}}"""))
        web.enqueue(image(bytes))

        val paths = manga.chapterPages(1)

        assertContentEquals(bytes, manga.page(paths.single()))
        web.takeRequest()
        assertEquals("/api/v1/manga/5/chapter/1/page/0", web.takeRequest().target)
    }

    @Test
    fun `sends the login with images`() = runBlocking {
        web.enqueue(image(byteArrayOf(1)))
        web.enqueue(image(byteArrayOf(1)))
        val locked = suwayomi.open(Server(web.address, login))

        locked.page("/page")
        locked.thumbnail("/thumbnail")

        val expected = Credentials.basic("reader", "s3cret")
        assertEquals(expected, web.takeRequest().headers["Authorization"])
        assertEquals(expected, web.takeRequest().headers["Authorization"])
    }

    @Test
    fun `reads an image from disk the second time`() = runBlocking {
        val bytes = byteArrayOf(1, 2, 3)
        web.enqueue(image(bytes))
        web.enqueue(image(bytes))

        repeat(2) { assertContentEquals(bytes, manga.page("/page")) }
        repeat(2) { assertContentEquals(bytes, manga.thumbnail("/thumbnail")) }

        assertEquals(2, web.requestCount)
    }

    @Test
    fun `drops old pages when the cache is full, and keeps the covers`() = runBlocking {
        val small = Suwayomi(cacheDir, thumbnailCacheBytes = 100_000, pageCacheBytes = 100_000)
            .open(Server(web.address, login = null))
        repeat(6) { web.enqueue(image(ByteArray(40_000))) }

        small.thumbnail("/thumbnail")
        repeat(4) { small.page("/page/$it") }
        delay(500.milliseconds) // The cache evicts in the background.
        small.thumbnail("/thumbnail")
        assertEquals(5, web.requestCount)

        small.page("/page/0")
        assertEquals(6, web.requestCount)
    }

    @Test
    fun `reports a missing image`() {
        web.enqueue(MockResponse.Builder().code(404).build())

        assertFailsWith<ServerException.Failed> { runBlocking { manga.page("/page") } }
    }

    @Test
    fun `stops a download when it is cancelled`() = runBlocking {
        web.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.Stall).build())

        val download = async { manga.page("/page") }
        delay(200.milliseconds)

        withTimeout(2.seconds) { download.cancelAndJoin() }
    }

    @Test
    fun `marks a chapter as read only when it is finished`() = runBlocking {
        repeat(2) { web.enqueue(json("""{"data":{"updateChapter":{"chapter":{"id":1}}}}""")) }

        manga.saveProgress(chapterId = 1, lastPageRead = 4, isFinished = false)
        manga.saveProgress(chapterId = 1, lastPageRead = 32, isFinished = true)

        assertContains(sentBody(), """"variables":{"chapterId":1,"lastPageRead":4}""")
        assertContains(sentBody(), """"variables":{"chapterId":1,"lastPageRead":32,"isRead":true}""")
    }

    @Test
    fun `turns server errors into one line, and a lost login into its own error`() {
        web.enqueue(json("""{"errors":[{"message":"Source failed\r\n\r\nstack trace"}],"data":null}"""))
        web.enqueue(json(UNAUTHORIZED_FIELD))
        web.enqueue(MockResponse.Builder().code(500).build())

        val failure = assertFailsWith<ServerException.Failed> { runBlocking { manga.chapterPages(1) } }
        assertEquals("Source failed", failure.message)
        assertFailsWith<ServerException.LoginRequired> { runBlocking { manga.categories() } }
        assertFailsWith<ServerException.Failed> { runBlocking { manga.categories() } }

        web.close()
        assertFailsWith<ServerException.Unreachable> { runBlocking { manga.categories() } }
    }

    @Test
    fun `never prints the password`() {
        assertFalse("s3cret" in Server(web.address, login).toString())
    }

    @Test
    fun `lists each manga that was read last once, without the finished ones`() = runBlocking {
        fun read(id: Int, unread: Int) =
            """{"manga":{"id":$id,"title":"Manga $id","thumbnailUrl":null,"unreadCount":$unread,
                "inLibrary":true,"__typename":"MangaType"}}"""
        val nodes = listOf(read(3, 2), read(1, 0), read(3, 2), read(2, 5)).joinToString()
        web.answer("RecentlyRead" to """{"data":{"chapters":{"nodes":[$nodes]}}}""")

        assertEquals(listOf(3, 2), manga.recentlyRead().map { it.id })
    }

    private val chapterFields =
        """"id":7,"name":"Ch. 7","chapterNumber":7.0,"scanlator":null,"isRead":false,"lastPageRead":2,"pageCount":20"""
    private val mangaFields =
        """"id":5,"title":"Title","thumbnailUrl":null,"unreadCount":3,"inLibrary":false,"__typename":"MangaType""""

    @Test
    fun `lists new and read chapters with their time`() = runBlocking {
        fun answer(time: String) =
            """{"data":{"chapters":{"totalCount":80,"nodes":[
                {"__typename":"ChapterType",$chapterFields,$time,"manga":{$mangaFields}}]}}}"""
        web.answer(
            "Updates" to answer(""""fetchedAt":"1765000000""""),
            "History" to answer(""""lastReadAt":"1765000001""""),
        )

        val updates = manga.updates(offset = 0, limit = 50)
        val history = manga.history(offset = 0, limit = 50)

        assertEquals(80, updates.totalCount)
        assertEquals("Title", updates.items.single().manga.title)
        assertEquals(1_765_000_000, updates.items.single().epochSeconds)
        assertEquals(2, history.items.single().chapter.lastPageRead)
        assertEquals(1_765_000_001, history.items.single().epochSeconds)
    }

    @Test
    fun `starts a library update and asks whether it still runs`() = runBlocking {
        val status = """{"jobsInfo":{"isRunning":true}}"""
        web.answer(
            "UpdateLibrary" to """{"data":{"updateLibrary":{"updateStatus":$status}}}""",
            "LibraryUpdateStatus" to """{"data":{"libraryUpdateStatus":$status}}""",
        )

        manga.startLibraryUpdate()

        assertTrue(manga.isUpdatingLibrary())
    }

    @Test
    fun `lists sources and searches in one`() = runBlocking {
        web.enqueue(
            json(
                """{"data":{"sources":{"nodes":[
                    {"id":"2499283573021220255","name":"Site","lang":"en","iconUrl":"/icon","supportsLatest":true,
                     "contentWarning":"SAFE","meta":[]},
                    {"id":"2","name":"Site","lang":"af","iconUrl":"/icon","supportsLatest":true,
                     "contentWarning":"SAFE","meta":[]}]},
                    "metas":{"nodes":[{"key":"webUI_browseLanguages","value":"[\"en\",\"all\"]"}]}}}""",
            ),
        )
        web.enqueue(json("""{"data":{"fetchSourceManga":{"hasNextPage":true,"mangas":[{$mangaFields}]}}}"""))

        val source = manga.sources().single()
        val page = manga.sourceManga(source, SourceListing.Search("one"), page = 2)

        assertEquals(Source("2499283573021220255", "Site", "en", "/icon", supportsLatest = true), source)
        assertTrue(page.hasNext)
        assertFalse(page.items.single().isInLibrary)
        web.takeRequest()
        assertContains(sentBody(), """"variables":{"source":"2499283573021220255","type":"SEARCH","query":"one","filters":[],"page":2}""")
    }

    private val source = Source("5", "Site", "en", "/icon", supportsLatest = true)

    @Test
    fun `reads the filters of a source, also in a group inside a group`() = runBlocking {
        web.enqueue(
            json(
                """{"data":{"source":{"meta":[],"filters":[
                    {"__typename":"HeaderFilter","name":"Note"},
                    {"__typename":"SortFilter","name":"Sort","values":["New","Old"],"sorted":null},
                    {"__typename":"GroupFilter","name":"Tags","filters":[
                        {"__typename":"TriStateFilter","name":"Drama","state":"EXCLUDE"},
                        {"__typename":"GroupFilter","name":"A","filters":[
                            {"__typename":"CheckBoxFilter","name":"Action","isOn":true}]}]}]}}}""",
            ),
        )

        val tags = listOf(
            SourceFilter.Field("Drama", FilterState.ThreeWay(false)),
            SourceFilter.Group("A", listOf(SourceFilter.Field("Action", FilterState.Check(true)))),
        )
        val expected = listOf(
            SourceFilter.Note("Note"),
            SourceFilter.Field("Sort", FilterState.Sort(null, isAscending = false), listOf("New", "Old")),
            SourceFilter.Group("Tags", tags),
        )
        assertEquals(SourceFilters(expected, saved = emptyList()), manga.sourceFilters(source))
    }

    @Test
    fun `searches with filters`() = runBlocking {
        web.enqueue(json("""{"data":{"fetchSourceManga":{"hasNextPage":false,"mangas":[]}}}"""))
        val filters = mapOf(
            listOf(1) to FilterState.Sort(1, isAscending = true),
            listOf(2, 1, 0) to FilterState.Check(false),
        )

        manga.sourceManga(source, SourceListing.Search("", filters), page = 1)

        val sort = """{"position":1,"sortState":{"ascending":true,"index":1}}"""
        val group = """{"groupChange":{"groupChange":{"checkBoxState":false,"position":0},"position":1},"position":2}"""
        assertContains(sentBody(), """"query":"","filters":[$sort,$group],"page":1}""")
    }

    @Test
    fun `saves a search next to the ones another device made`() = runBlocking {
        val theirs = """{\"Base\":{\"query\":\"one\"}}"""
        web.enqueue(json("""{"data":{"source":{"meta":[{"key":"webUI_savedSearches","value":"$theirs"}]}}}"""))
        web.enqueue(json("""{"data":{"setSourceMeta":{"meta":{"key":"webUI_savedSearches"}}}}"""))

        val saved = manga.saveSearch(source, SavedSearch("Mine", "two", emptyMap()))

        assertEquals(listOf("Base" to "one", "Mine" to "two"), saved.map { it.name to it.text })
        web.takeRequest()
        assertContains(sentBody(), """\"Base\":{\"query\":\"one\"},\"Mine\"""")
    }

    @Test
    fun `asks the source for a manga that was only listed so far`() = runBlocking {
        fun details(isKnown: Boolean) =
            """{"manga":{$mangaFields,"author":null,"artist":null,"genre":[],"status":"ONGOING",
                "description":${if (isKnown) "\"Story\"" else "null"},"initialized":$isKnown}}"""
        web.answer(
            "Manga" to """{"data":${details(isKnown = false)}}""",
            "FetchManga" to """{"data":{"fetchMangaAndChapters":${details(isKnown = true)}}}""",
        )

        assertEquals("Story", manga.manga(5).description)
    }

    @Test
    fun `asks the source for chapters when the server has none`() = runBlocking {
        web.enqueue(json("""{"data":{"chapters":{"nodes":[]}}}"""))
        web.enqueue(json("""{"data":{"fetchMangaAndChapters":null}}"""))
        web.enqueue(json("""{"data":{"chapters":{"nodes":[{"__typename":"ChapterType",$chapterFields}]}}}"""))

        assertEquals(listOf(7), manga.chapters(5).map { it.id })
        web.takeRequest()
        assertContains(sentBody(), """"variables":{"id":5,"fetchManga":false,"fetchChapters":true}""")
    }

    @Test
    fun `adds a manga to the library`() = runBlocking {
        web.enqueue(json("""{"data":{"updateManga":{"manga":{"id":5}}}}"""))

        manga.setInLibrary(5, isInLibrary = true)

        assertContains(sentBody(), """"variables":{"id":5,"inLibrary":true}""")
    }
}
