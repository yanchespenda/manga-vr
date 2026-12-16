package app.mangavr.infra

import app.mangavr.core.Login
import app.mangavr.core.Server
import app.mangavr.core.ServerException
import app.mangavr.core.ServerInfo
import com.apollographql.apollo.ApolloCall
import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.exception.ApolloException
import com.apollographql.apollo.exception.ApolloHttpException
import com.apollographql.apollo.exception.ApolloNetworkException
import com.apollographql.apollo.network.okHttpClient
import okhttp3.Credentials
import okhttp3.OkHttpClient

private const val SERVER_NAME = "Suwayomi-Server"
private const val UNAUTHORIZED = 401

internal fun apolloClient(address: String, http: OkHttpClient): ApolloClient =
    ApolloClient.Builder()
        .serverUrl("$address/api/graphql")
        .okHttpClient(http)
        .build()

internal fun OkHttpClient.withLogin(login: Login?): OkHttpClient {
    if (login == null) return this
    val credentials = Credentials.basic(login.username, login.password, Charsets.UTF_8)

    return newBuilder()
        .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("Authorization", credentials).build()) }
        .build()
}

/** Runs the call and returns its data, or throws a [ServerException]. */
internal suspend fun <D : Operation.Data> ApolloCall<D>.fetch(): D {
    val response = execute()
    response.exception?.let { throw it.toServerException() }
    response.errors?.firstOrNull()?.let { error ->
        // The server reports a missing login as a field error, and appends a stack trace to every message.
        val message = error.message.lineSequence().first()
        throw if (message.endsWith("Unauthorized")) ServerException.LoginRequired() else ServerException.Failed(message)
    }

    return response.data ?: throw ServerException.Failed("Server sent no data")
}

private fun ApolloException.toServerException(): ServerException = when {
    this is ApolloNetworkException -> ServerException.Unreachable(this)
    this is ApolloHttpException && statusCode == UNAUTHORIZED -> ServerException.LoginRequired()
    else -> ServerException.Failed("Unexpected answer from the server", this)
}

internal sealed interface Probe {
    data class Suwayomi(val info: ServerInfo) : Probe
    data object LoginRequired : Probe
    data object NotSuwayomi : Probe
    data object Unreachable : Probe
}

/** Asks [server] what it is. Only basic auth hides the answer behind a login. */
internal suspend fun probe(server: Server, http: OkHttpClient): Probe {
    val response = apolloClient(server.address, http.withLogin(server.login)).use { it.query(AboutServerQuery()).execute() }
    val about = response.data?.aboutServer
    val failure = response.exception

    return when {
        about != null && about.name == SERVER_NAME -> Probe.Suwayomi(ServerInfo(about.name, about.version))
        failure is ApolloNetworkException -> Probe.Unreachable
        failure is ApolloHttpException && failure.asksForBasicAuth() -> Probe.LoginRequired
        else -> Probe.NotSuwayomi
    }
}

private fun ApolloHttpException.asksForBasicAuth() =
    statusCode == UNAUTHORIZED &&
        headers.any { it.name.equals("WWW-Authenticate", ignoreCase = true) && it.value.startsWith("Basic", ignoreCase = true) }
