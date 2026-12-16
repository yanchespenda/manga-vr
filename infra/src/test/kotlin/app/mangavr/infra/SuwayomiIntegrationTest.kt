package app.mangavr.infra

import app.mangavr.core.ConnectResult
import app.mangavr.core.Login
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Reads from a real server when SUWAYOMI_URL is set. Changes nothing on it, so it never opens a chapter or saves progress. */
@EnabledIfEnvironmentVariable(named = "SUWAYOMI_URL", matches = ".+")
class SuwayomiIntegrationTest {
    @TempDir
    lateinit var cacheDir: File

    @Test
    fun `reads the library`() = runBlocking {
        val login = System.getenv("SUWAYOMI_USER")?.let { Login(it, System.getenv("SUWAYOMI_PASSWORD").orEmpty()) }
        val suwayomi = Suwayomi(cacheDir)
        val connected = assertIs<ConnectResult.Connected>(suwayomi.connect(System.getenv("SUWAYOMI_URL"), login))
        val server = suwayomi.open(connected.server)

        val categories = server.categories()
        val libraries = categories.associateWith { server.library(it) }
        println("${connected.info}: " + libraries.map { (category, all) -> "#${category.id}=${all.size}" })
        println(categories.map { it.options }.distinct())

        val manga = libraries.values.first { it.isNotEmpty() }.first().summary
        assertEquals(manga.title, server.manga(manga.id).title)
        assertTrue(server.search(manga.title.uppercase(), offset = 0, limit = 50).items.any { it.id == manga.id })
        assertTrue(server.chapters(manga.id).isNotEmpty())
        assertTrue(server.recentlyRead().all { it.unreadCount > 0 })
        println("updates=${server.updates(0, 5).totalCount} history=${server.history(0, 5).totalCount}")
        println("updating=${server.isUpdatingLibrary()} sources=${server.sources().size}")
        assertTrue(server.sources().all { server.thumbnail(it.iconPath).isNotEmpty() })
        server.sources().forEach { source ->
            val filters = server.sourceFilters(source)
            println("${source.name} ${source.language}: ${filters.filters.size} filters, saved ${filters.saved}")
        }
        assertTrue(server.thumbnail(manga.thumbnailPath!!).isNotEmpty())
    }
}
