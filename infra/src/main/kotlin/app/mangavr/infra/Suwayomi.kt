package app.mangavr.infra

import app.mangavr.core.ConnectResult
import app.mangavr.core.Login
import app.mangavr.core.MangaServer
import app.mangavr.core.Server
import app.mangavr.core.ServerConnector
import app.mangavr.core.ServerException
import app.mangavr.core.ServerInfo
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

private const val THUMBNAIL_CACHE_BYTES = 200L * 1024 * 1024
private const val PAGE_CACHE_BYTES = 500L * 1024 * 1024

// Opening a chapter makes the server ask the source, which can be slow.
private const val READ_TIMEOUT_SECONDS = 60L

/**
 * Entry point to Suwayomi servers. Create one per process: it owns the image caches in [cacheDir].
 * How long an image stays fresh comes from the server's Cache-Control header, one day at the time of writing.
 */
class Suwayomi internal constructor(cacheDir: File, thumbnailCacheBytes: Long, pageCacheBytes: Long) : ServerConnector {

    constructor(cacheDir: File) : this(cacheDir, THUMBNAIL_CACHE_BYTES, PAGE_CACHE_BYTES)

    private val http = OkHttpClient.Builder()
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    // Separate caches, so that reading does not push the covers out.
    private val thumbnails = http.newBuilder()
        .cache(Cache(File(cacheDir, "thumbnails"), thumbnailCacheBytes))
        .build()
    private val pages = http.newBuilder()
        .cache(Cache(File(cacheDir, "pages"), pageCacheBytes))
        .build()

    fun open(server: Server): MangaServer =
        SuwayomiServer(
            address = server.address,
            api = apolloClient(server.address, http.withLogin(server.login)),
            thumbnails = thumbnails.withLogin(server.login),
            pages = pages.withLogin(server.login),
        )

    override suspend fun connect(address: String, login: Login?): ConnectResult {
        val baseUrl = normalizeAddress(address) ?: return ConnectResult.InvalidAddress
        val server = Server(baseUrl, login)

        return when (val probe = probe(server, http)) {
            is Probe.Suwayomi -> checkAccess(server, probe.info)
            Probe.LoginRequired -> ConnectResult.LoginRequired
            Probe.NotSuwayomi -> ConnectResult.NotSuwayomi
            Probe.Unreachable -> ConnectResult.Unreachable
        }
    }

    private suspend fun checkAccess(server: Server, info: ServerInfo): ConnectResult =
        try {
            apolloClient(server.address, http.withLogin(server.login)).use { it.query(CheckAccessQuery()).fetch() }
            ConnectResult.Connected(server, info)
        } catch (_: ServerException.LoginRequired) {
            ConnectResult.UnsupportedLogin
        } catch (_: ServerException) {
            ConnectResult.Unreachable
        }
}
