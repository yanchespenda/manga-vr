package app.mangavr.infra

import app.mangavr.core.Login
import app.mangavr.core.Server
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DataStoreServerStoreTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `starts empty, then remembers the last server`() = runBlocking {
        val store = DataStoreServerStore(File(dir, "server.preferences_pb"))
        val locked = Server("http://192.168.1.10:4567", Login("reader", "s3cret"))
        val open = Server("https://manga.example.com", login = null)

        assertNull(store.server.first())

        store.save(locked)
        assertEquals(locked, store.server.first())

        // The old login must not stick to the new server.
        store.save(open)
        assertEquals(open, store.server.first())
    }
}
