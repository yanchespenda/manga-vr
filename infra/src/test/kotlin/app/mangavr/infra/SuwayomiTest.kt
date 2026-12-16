package app.mangavr.infra

import app.mangavr.core.Category
import app.mangavr.core.ConnectResult
import app.mangavr.core.LibraryPage
import app.mangavr.core.Login
import app.mangavr.core.MangaStatus
import app.mangavr.core.MangaSummary
import app.mangavr.core.Server
import app.mangavr.core.ServerException
import app.mangavr.core.ServerInfo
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
    fun `reads categories`() = runBlocking {
        web.enqueue(
            json(
                """{"data":{"categories":{"nodes":[
                    {"id":0,"name":"Default","isDefaultCategory":true},
                    {"id":7,"name":"Action","isDefaultCategory":false}]}}}""",
            ),
        )

        val expected = listOf(Category(0, "Default", isDefault = true), Category(7, "Action", isDefault = false))
        assertEquals(expected, manga.categories())
    }

    @Test
    fun `reads one part of a category`() = runBlocking {
        web.enqueue(
            json(
                """{"data":{"mangas":{"totalCount":723,"nodes":[
                    {"id":5,"title":"Title","thumbnailUrl":"/api/v1/manga/5/thumbnail","unreadCount":3}]}}}""",
            ),
        )

        val page = manga.library(Category(7, "Action", isDefault = false), offset = 50, limit = 1)

        assertEquals(LibraryPage(listOf(MangaSummary(5, "Title", "/api/v1/manga/5/thumbnail", 3)), 723), page)
        assertContains(sentBody(), """"variables":{"categoryId":7,"offset":50,"limit":1}""")
    }

    @Test
    fun `asks for manga without a category to fill the default one`() = runBlocking {
        web.enqueue(json("""{"data":{"mangas":{"totalCount":0,"nodes":[]}}}"""))

        manga.library(Category(0, "Default", isDefault = true), offset = 0, limit = 50)

        assertContains(sentBody(), """"variables":{"withoutCategory":true,"offset":0,"limit":50}""")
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
                    "genre":["Drama"],"status":"SOMETHING_NEW","thumbnailUrl":null,"unreadCount":0}}}""",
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
                    {"id":1,"name":"Ch. 1","chapterNumber":1.0,"scanlator":null,"isRead":true,"lastPageRead":32,"pageCount":33},
                    {"id":2,"name":"Ch. 1.5","chapterNumber":1.5,"scanlator":"Group","isRead":false,"lastPageRead":0,"pageCount":-1}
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
            """{"manga":{"id":$id,"title":"Manga $id","thumbnailUrl":null,"unreadCount":$unread}}"""
        val nodes = listOf(read(3, 2), read(1, 0), read(3, 2), read(2, 5)).joinToString()
        web.answer("RecentlyRead" to """{"data":{"chapters":{"nodes":[$nodes]}}}""")

        assertEquals(listOf(3, 2), manga.recentlyRead().map { it.id })
    }
}
