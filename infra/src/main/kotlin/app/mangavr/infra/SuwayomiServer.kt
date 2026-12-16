package app.mangavr.infra

import app.mangavr.core.Category
import app.mangavr.core.Chapter
import app.mangavr.core.LibraryPage
import app.mangavr.core.MangaDetails
import app.mangavr.core.MangaServer
import app.mangavr.core.MangaStatus
import app.mangavr.core.MangaSummary
import app.mangavr.core.ServerException
import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.Optional
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resumeWithException
import app.mangavr.infra.type.MangaStatus as ApiMangaStatus

private const val UNAUTHORIZED = 401

internal class SuwayomiServer(
    private val address: String,
    private val api: ApolloClient,
    private val thumbnails: OkHttpClient,
    private val pages: OkHttpClient,
) : MangaServer {

    override suspend fun categories(): List<Category> =
        api.query(CategoriesQuery())
            .fetch()
            .categories
            .nodes
            .map { Category(it.id, it.name, it.isDefaultCategory) }

    override suspend fun library(category: Category, offset: Int, limit: Int): LibraryPage {
        val query = LibraryQuery(
            categoryId = if (category.isDefault) Optional.absent() else Optional.present(category.id),
            withoutCategory = if (category.isDefault) Optional.present(true) else Optional.absent(),
            offset = offset,
            limit = limit,
        )
        val mangas = api.query(query).fetch().mangas
        val items = mangas.nodes.map { MangaSummary(it.id, it.title, it.thumbnailUrl, it.unreadCount) }

        return LibraryPage(items, mangas.totalCount)
    }

    override suspend fun manga(mangaId: Int): MangaDetails {
        val manga = api.query(MangaQuery(mangaId)).fetch().manga

        return MangaDetails(
            id = manga.id,
            title = manga.title,
            author = manga.author,
            artist = manga.artist,
            description = manga.description,
            genres = manga.genre,
            status = manga.status.toCore(),
            thumbnailPath = manga.thumbnailUrl,
            unreadCount = manga.unreadCount,
        )
    }

    override suspend fun chapters(mangaId: Int): List<Chapter> =
        api.query(ChaptersQuery(mangaId))
            .fetch()
            .chapters
            .nodes
            .map {
                Chapter(
                    id = it.id,
                    name = it.name,
                    number = it.chapterNumber,
                    scanlator = it.scanlator,
                    isRead = it.isRead,
                    lastPageRead = it.lastPageRead,
                    pageCount = it.pageCount.takeIf { count -> count > 0 },
                )
            }

    override suspend fun chapterPages(chapterId: Int): List<String> {
        val opened = api.mutation(OpenChapterMutation(chapterId)).fetch().fetchChapterPages

        return opened?.pages ?: throw ServerException.Failed("Server could not open the chapter")
    }

    override suspend fun thumbnail(path: String): ByteArray = download(path, thumbnails)

    override suspend fun page(path: String): ByteArray = download(path, pages)

    override suspend fun saveProgress(chapterId: Int, lastPageRead: Int, isFinished: Boolean) {
        val isRead = if (isFinished) Optional.present(true) else Optional.absent()
        api.mutation(SaveProgressMutation(chapterId, lastPageRead, isRead)).fetch()
    }

    /** Cancelling the coroutine also stops the transfer, so pages the reader skipped do not keep loading. */
    private suspend fun download(path: String, http: OkHttpClient): ByteArray {
        val call = http.newCall(Request.Builder().url(address + path).build())

        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) =
                    continuation.resumeWithException(ServerException.Unreachable(e))

                override fun onResponse(call: Call, response: Response) =
                    continuation.resumeWith(runCatching { response.use { it.imageBytes() } })
            })
        }
    }
}

private fun Response.imageBytes(): ByteArray {
    if (code == UNAUTHORIZED) throw ServerException.LoginRequired()
    if (!isSuccessful) throw ServerException.Failed("Image request answered $code")

    return try {
        body.bytes()
    } catch (e: IOException) {
        throw ServerException.Unreachable(e)
    }
}

private fun ApiMangaStatus.toCore(): MangaStatus = when (this) {
    ApiMangaStatus.ONGOING -> MangaStatus.Ongoing
    ApiMangaStatus.COMPLETED -> MangaStatus.Completed
    ApiMangaStatus.LICENSED -> MangaStatus.Licensed
    ApiMangaStatus.PUBLISHING_FINISHED -> MangaStatus.PublishingFinished
    ApiMangaStatus.CANCELLED -> MangaStatus.Cancelled
    ApiMangaStatus.ON_HIATUS -> MangaStatus.OnHiatus
    ApiMangaStatus.UNKNOWN, ApiMangaStatus.UNKNOWN__ -> MangaStatus.Unknown
}
