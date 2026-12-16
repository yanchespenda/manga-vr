package app.mangavr.infra

import app.mangavr.core.Background
import app.mangavr.core.RoomSettings
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DataStoreRoomStoreTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `keeps the room`() = runBlocking {
        val store = DataStoreRoomStore(File(dir, "room.preferences_pb"))
        assertNull(store.load())
        val settings = RoomSettings(heightCm = 150, distanceCm = 90, tiltDegrees = -10, Background.Passthrough)

        store.save(settings)

        assertEquals(settings, store.load())
    }
}
