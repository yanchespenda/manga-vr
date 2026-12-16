package app.mangavr.infra

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.mangavr.core.Login
import app.mangavr.core.Server
import app.mangavr.core.ServerStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

/** Create one per process. [file] must end in `.preferences_pb` and be private to the app: the password is stored as is. */
class DataStoreServerStore(file: File) : ServerStore {
    private val dataStore = PreferenceDataStoreFactory.create { file }

    override val server: Flow<Server?> = dataStore.data.map { preferences ->
        preferences[ADDRESS]?.let { address ->
            val username = preferences[USERNAME]
            val password = preferences[PASSWORD]
            Server(address, if (username != null && password != null) Login(username, password) else null)
        }
    }

    override suspend fun save(server: Server) {
        dataStore.edit { preferences ->
            preferences.clear()
            preferences[ADDRESS] = server.address
            server.login?.let {
                preferences[USERNAME] = it.username
                preferences[PASSWORD] = it.password
            }
        }
    }

    private companion object {
        val ADDRESS = stringPreferencesKey("server_address")
        val USERNAME = stringPreferencesKey("server_username")
        val PASSWORD = stringPreferencesKey("server_password")
    }
}
