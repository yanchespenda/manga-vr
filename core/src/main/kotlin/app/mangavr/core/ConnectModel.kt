package app.mangavr.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

data class ConnectState(
    val found: List<FoundServer> = emptyList(),
    val isSearching: Boolean = false,
    /** The address being checked. */
    val checking: String? = null,
    /** The address that asked for a login. */
    val loginFor: String? = null,
    val problem: ConnectProblem? = null,
)

enum class ConnectProblem { InvalidAddress, Unreachable, NotSuwayomi, WrongLogin, UnsupportedLogin }

/** The connect dialog. Call it from one thread, the one [scope] runs on. */
class ConnectModel internal constructor(
    val initialAddress: String,
    private val finder: ServerFinder,
    private val connector: ServerConnector,
    private val scope: CoroutineScope,
    private val onConnected: suspend (Server) -> Unit,
) {
    private val _state = MutableStateFlow(ConnectState())
    val state: StateFlow<ConnectState> = _state.asStateFlow()

    private var searchJob: Job? = null
    private var connectJob: Job? = null

    /** Searches again from an empty list. The dialog calls this when it opens, and [stopSearch] when it closes. */
    fun search() {
        searchJob?.cancel()
        _state.update { it.copy(found = emptyList(), isSearching = true) }
        searchJob = scope.launch {
            try {
                finder.find().collect { server -> _state.update { it.copy(found = it.found + server) } }
            } catch (_: IOException) {
                // No usable network: same as finding nothing, and the address can still be typed.
            }
            _state.update { it.copy(isSearching = false) }
        }
    }

    fun stopSearch() {
        searchJob?.cancel()
        _state.update { it.copy(isSearching = false) }
    }

    fun connect(address: String, login: Login? = null) {
        connectJob?.cancel()
        _state.update { it.copy(checking = address, problem = null) }
        connectJob = scope.launch {
            val result = connector.connect(address, login)
            if (result is ConnectResult.Connected) {
                onConnected(result.server)
                return@launch
            }

            val needsLogin = result == ConnectResult.LoginRequired
            _state.update {
                it.copy(
                    checking = null,
                    loginFor = if (needsLogin) address else it.loginFor,
                    problem = result.toProblem(hadLogin = login != null),
                )
            }
        }
    }

    /** Goes back from the login to the list of servers. */
    fun cancelLogin() {
        connectJob?.cancel()
        _state.update { it.copy(checking = null, loginFor = null, problem = null) }
    }
}

private fun ConnectResult.toProblem(hadLogin: Boolean): ConnectProblem? = when (this) {
    is ConnectResult.Connected -> null
    ConnectResult.InvalidAddress -> ConnectProblem.InvalidAddress
    ConnectResult.Unreachable -> ConnectProblem.Unreachable
    ConnectResult.NotSuwayomi -> ConnectProblem.NotSuwayomi
    ConnectResult.LoginRequired -> if (hadLogin) ConnectProblem.WrongLogin else null
    ConnectResult.UnsupportedLogin -> ConnectProblem.UnsupportedLogin
}
