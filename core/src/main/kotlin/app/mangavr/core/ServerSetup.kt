package app.mangavr.core

import kotlinx.coroutines.flow.Flow

data class Login(val username: String, val password: String) {
    override fun toString() = "Login(username=$username)"
}

/** [address] is the base URL without a trailing slash. */
data class Server(val address: String, val login: Login?)

data class ServerInfo(val name: String, val version: String)

/** [info] is null for a host that asks for a login before saying what it is: probably Suwayomi, not certain. */
data class FoundServer(val address: String, val info: ServerInfo?)

interface ServerFinder {
    /** Searches the local network once and emits servers as they answer. Cancel the collection to stop. */
    fun find(): Flow<FoundServer>
}

interface ServerConnector {
    /** Checks what the user typed or picked. Nothing is saved. */
    suspend fun connect(address: String, login: Login?): ConnectResult
}

sealed interface ConnectResult {
    data class Connected(val server: Server, val info: ServerInfo) : ConnectResult
    data object InvalidAddress : ConnectResult
    data object Unreachable : ConnectResult
    data object NotSuwayomi : ConnectResult

    /** No login was given, or the server refused it. */
    data object LoginRequired : ConnectResult

    /** The server uses Suwayomi's "simple login" or "UI login", which this app cannot do yet. */
    data object UnsupportedLogin : ConnectResult
}

interface ServerStore {
    /** Null until the first server is saved. */
    val server: Flow<Server?>

    suspend fun save(server: Server)
}
