package app.mangavr.quest

import android.app.Application
import app.mangavr.core.AppModel
import app.mangavr.infra.DataStoreReadingStore
import app.mangavr.infra.DataStoreRoomStore
import app.mangavr.infra.DataStoreServerStore
import app.mangavr.infra.LanServerFinder
import app.mangavr.infra.Suwayomi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

class MangaVrApplication : Application() {
    val model by lazy {
        val suwayomi = Suwayomi(cacheDir)
        AppModel(
            finder = LanServerFinder(),
            connector = suwayomi,
            store = DataStoreServerStore(File(filesDir, "server.preferences_pb")),
            readingStore = DataStoreReadingStore(File(filesDir, "reading.preferences_pb")),
            roomStore = DataStoreRoomStore(File(filesDir, "room.preferences_pb")),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            openServer = suwayomi::open,
        )
    }
}
