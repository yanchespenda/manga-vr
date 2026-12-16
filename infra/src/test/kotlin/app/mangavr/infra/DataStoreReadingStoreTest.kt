package app.mangavr.infra

import app.mangavr.core.PageLayout
import app.mangavr.core.ReadingDirection
import app.mangavr.core.ReadingSettings
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DataStoreReadingStoreTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `keeps settings apart by manga and by server`() = runBlocking {
        val store = DataStoreReadingStore(File(dir, "reading.preferences_pb"))
        val settings = ReadingSettings(PageLayout.Webtoon, ReadingDirection.LeftToRight)

        store.save("http://one", 1, settings)

        assertEquals(settings, store.load("http://one", 1))
        assertNull(store.load("http://one", 2))
        assertNull(store.load("http://two", 1))
    }
}
