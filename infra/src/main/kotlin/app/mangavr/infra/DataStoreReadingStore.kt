package app.mangavr.infra

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.mangavr.core.PageLayout
import app.mangavr.core.ReadingDirection
import app.mangavr.core.ReadingSettings
import app.mangavr.core.ReadingStore
import kotlinx.coroutines.flow.first
import java.io.File

/** Create one per process. [file] must end in `.preferences_pb`. */
class DataStoreReadingStore(file: File) : ReadingStore {
    private val dataStore = PreferenceDataStoreFactory.create { file }

    private fun key(serverAddress: String, mangaId: Int) = stringPreferencesKey("$mangaId $serverAddress")

    override suspend fun load(serverAddress: String, mangaId: Int): ReadingSettings? {
        val words = dataStore.data.first()[key(serverAddress, mangaId)]?.split(' ') ?: return null
        val layout = PageLayout.entries.find { it.name == words.first() } ?: return null
        val direction = ReadingDirection.entries.find { it.name == words.last() } ?: return null

        return ReadingSettings(layout, direction)
    }

    override suspend fun save(serverAddress: String, mangaId: Int, settings: ReadingSettings) {
        dataStore.edit { it[key(serverAddress, mangaId)] = "${settings.layout.name} ${settings.direction.name}" }
    }
}
