package app.mangavr.infra

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.mangavr.core.Background
import app.mangavr.core.RoomSettings
import app.mangavr.core.RoomStore
import kotlinx.coroutines.flow.first
import java.io.File

private val HEIGHT = intPreferencesKey("height")
private val DISTANCE = intPreferencesKey("distance")
private val TILT = intPreferencesKey("tilt")
private val BACKGROUND = stringPreferencesKey("background")

/** Create one per process. [file] must end in `.preferences_pb`. */
class DataStoreRoomStore(file: File) : RoomStore {
    private val dataStore = PreferenceDataStoreFactory.create { file }

    override suspend fun load(): RoomSettings? {
        val saved = dataStore.data.first()

        return RoomSettings(
            heightCm = saved[HEIGHT] ?: return null,
            distanceCm = saved[DISTANCE] ?: return null,
            tiltDegrees = saved[TILT] ?: return null,
            background = Background.entries.find { it.name == saved[BACKGROUND] } ?: return null,
        )
    }

    override suspend fun save(settings: RoomSettings) {
        dataStore.edit {
            it[HEIGHT] = settings.heightCm
            it[DISTANCE] = settings.distanceCm
            it[TILT] = settings.tiltDegrees
            it[BACKGROUND] = settings.background.name
        }
    }
}
