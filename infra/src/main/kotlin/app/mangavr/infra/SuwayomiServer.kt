package app.mangavr.infra

import app.mangavr.core.Category
import app.mangavr.core.Chapter
import app.mangavr.core.ChapterEntry
import app.mangavr.core.ChapterPage
import app.mangavr.core.LibraryManga
import app.mangavr.core.LibraryOptions
import app.mangavr.core.LibraryPage
import app.mangavr.core.MangaDetails
import app.mangavr.core.MangaServer
import app.mangavr.core.MangaStatus
import app.mangavr.core.MangaSummary
import app.mangavr.core.SavedSearch
import app.mangavr.core.ServerException
import app.mangavr.core.Source
import app.mangavr.core.SourceFilters
import app.mangavr.core.SourceListing
import app.mangavr.core.SourcePage
import app.mangavr.infra.fragment.ChapterFields
import app.mangavr.infra.fragment.MangaFields
import app.mangavr.infra.type.ContentWarning
import app.mangavr.infra.type.FetchSourceMangaType
import app.mangavr.infra.type.MetaInput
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

/** Enough chapters to find [RECENT_MANGA] different manga, even after reading a lot of one. */
private const val RECENT_CHAPTERS = 200
private const val RECENT_MANGA = 12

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
            .map { category ->
                val settings = category.meta.associate { it.key to it.value }
                Category(category.id, category.name, category.isDefaultCategory, libraryOptions(settings))
            }

    override suspend fun library(category: Category): List<LibraryManga> {
        val query = LibraryQuery(
            categoryId = if (category.isDefault) Optional.absent() else Optional.present(category.id),
            withoutCategory = if (category.isDefault) Optional.present(true) else Optional.absent(),
        )

        return api.query(query).fetch().mangas.nodes.map { it.toCore() }
    }

    override suspend fun saveOptions(category: Category, options: LibraryOptions) {
        val changes = options.changesSince(category.options).map { (key, value) -> MetaInput(key = key, value = value) }
        if (changes.isNotEmpty()) api.mutation(SaveCategorySettingsMutation(category.id, changes)).fetch()
    }

    override suspend fun search(title: String, offset: Int, limit: Int): LibraryPage {
        val mangas = api.query(SearchLibraryQuery(title, offset, limit)).fetch().mangas
        val items = mangas.nodes.map { it.mangaFields.toCore() }

        return LibraryPage(items, mangas.totalCount)
    }

    override suspend fun recentlyRead(): List<MangaSummary> =
        api.query(RecentlyReadQuery(RECENT_CHAPTERS))
            .fetch()
            .chapters
            .nodes
            .map { it.manga.mangaFields }
            .distinctBy { it.id }
            .filter { it.unreadCount > 0 }
            .take(RECENT_MANGA)
            .map { it.toCore() }

    override suspend fun updates(offset: Int, limit: Int): ChapterPage {
        val chapters = api.query(UpdatesQuery(offset, limit)).fetch().chapters
        val items = chapters.nodes.map {
            ChapterEntry(it.manga.mangaFields.toCore(), it.chapterFields.toCore(), it.fetchedAt.toString().toLong())
        }

        return ChapterPage(items, chapters.totalCount)
    }

    override suspend fun history(offset: Int, limit: Int): ChapterPage {
        val chapters = api.query(HistoryQuery(offset, limit)).fetch().chapters
        val items = chapters.nodes.map {
            ChapterEntry(it.manga.mangaFields.toCore(), it.chapterFields.toCore(), it.lastReadAt.toString().toLong())
        }

        return ChapterPage(items, chapters.totalCount)
    }

    override suspend fun startLibraryUpdate() {
        api.mutation(UpdateLibraryMutation()).fetch()
    }

    override suspend fun isUpdatingLibrary(): Boolean =
        api.query(LibraryUpdateStatusQuery()).fetch().libraryUpdateStatus.jobsInfo.isRunning

    override suspend fun sources(): List<Source> {
        val answer = api.query(SourcesQuery()).fetch()
        val choice = SourceChoice(answer.metas.nodes.associate { it.key to it.value })

        return answer.sources.nodes
            .filter { source ->
                val settings = source.meta.associate { it.key to it.value }
                choice.includes(source.lang, isAdult = source.contentWarning != ContentWarning.SAFE, settings)
            }
            .map { Source(it.id.toString(), it.name, it.lang, it.iconUrl, it.supportsLatest) }
    }

    override suspend fun sourceManga(source: Source, listing: SourceListing, page: Int): SourcePage {
        val type = when (listing) {
            SourceListing.Popular -> FetchSourceMangaType.POPULAR
            SourceListing.Latest -> FetchSourceMangaType.LATEST
            is SourceListing.Search -> FetchSourceMangaType.SEARCH
        }
        val search = listing as? SourceListing.Search
        val mutation = SourceMangaMutation(
            source = source.id,
            type = type,
            query = Optional.presentIfNotNull(search?.text),
            filters = Optional.presentIfNotNull(search?.filters?.map { (path, state) -> state.toInput(path) }),
            page = page,
        )
        val found = api.mutation(mutation).fetch().fetchSourceManga
            ?: throw ServerException.Failed("Source sent nothing")

        return SourcePage(found.mangas.map { it.mangaFields.toCore() }, found.hasNextPage)
    }

    override suspend fun sourceFilters(source: Source): SourceFilters {
        val answer = api.query(SourceFiltersQuery(source.id)).fetch().source

        return SourceFilters(answer.toCore(), savedSearches(answer.meta.associate { it.key to it.value }))
    }

    override suspend fun saveSearch(source: Source, search: SavedSearch): List<SavedSearch> =
        changeSearches(source) { withSearch(it, search) }

    override suspend fun deleteSearch(source: Source, name: String): List<SavedSearch> =
        changeSearches(source) { withoutSearch(it, name) }

    /** Reads them again first, because another device may have saved one too. */
    private suspend fun changeSearches(source: Source, change: (Map<String, String>) -> String): List<SavedSearch> {
        val settings = api.query(SourceSettingsQuery(source.id)).fetch().source.meta.associate { it.key to it.value }
        val searches = change(settings)
        api.mutation(SaveSourceSettingMutation(source.id, SAVED_SEARCHES, searches)).fetch()

        return savedSearches(mapOf(SAVED_SEARCHES to searches))
    }

    override suspend fun setInLibrary(mangaId: Int, isInLibrary: Boolean) {
        api.mutation(SetInLibraryMutation(mangaId, isInLibrary)).fetch()
    }

    override suspend fun manga(mangaId: Int): MangaDetails {
        val known = api.query(MangaQuery(mangaId)).fetch().manga.mangaDetails
        val manga = if (known.initialized) {
            known
        } else {
            api.mutation(FetchMangaMutation(mangaId, fetchManga = true, fetchChapters = false))
                .fetch()
                .fetchMangaAndChapters
                ?.manga
                ?.mangaDetails
                ?: known
        }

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
            isInLibrary = manga.inLibrary,
        )
    }

    override suspend fun chapters(mangaId: Int): List<Chapter> =
        knownChapters(mangaId).ifEmpty {
            api.mutation(FetchMangaMutation(mangaId, fetchManga = false, fetchChapters = true)).fetch()
            knownChapters(mangaId)
        }

    private suspend fun knownChapters(mangaId: Int): List<Chapter> =
        api.query(ChaptersQuery(mangaId)).fetch().chapters.nodes.map { it.chapterFields.toCore() }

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

private fun MangaFields.toCore() = MangaSummary(id, title, thumbnailUrl, unreadCount, inLibrary)

private fun LibraryQuery.Node.toCore() = LibraryManga(
    summary = mangaFields.toCore(),
    chapterCount = chapters.totalCount,
    downloadCount = downloadCount,
    bookmarkCount = bookmarkCount,
    hasDuplicates = hasDuplicateChapters,
    status = status.toCore(),
    sourceId = sourceId.toString(),
    trackers = trackRecords.nodes.map { it.trackerId }.toSet(),
    addedAt = inLibraryAt.toString().toLong(),
    lastReadAt = lastReadChapter?.lastReadAt.toLongOrZero(),
    fetchedAt = latestFetchedChapter?.fetchedAt.toLongOrZero(),
    uploadedAt = latestUploadedChapter?.uploadDate.toLongOrZero(),
)

private fun Any?.toLongOrZero() = this?.toString()?.toLong() ?: 0

private fun ChapterFields.toCore() = Chapter(
    id = id,
    name = name,
    number = chapterNumber,
    scanlator = scanlator,
    isRead = isRead,
    lastPageRead = lastPageRead,
    pageCount = pageCount.takeIf { it > 0 },
)

internal fun ApiMangaStatus.toCore(): MangaStatus = when (this) {
    ApiMangaStatus.ONGOING -> MangaStatus.Ongoing
    ApiMangaStatus.COMPLETED -> MangaStatus.Completed
    ApiMangaStatus.LICENSED -> MangaStatus.Licensed
    ApiMangaStatus.PUBLISHING_FINISHED -> MangaStatus.PublishingFinished
    ApiMangaStatus.CANCELLED -> MangaStatus.Cancelled
    ApiMangaStatus.ON_HIATUS -> MangaStatus.OnHiatus
    ApiMangaStatus.UNKNOWN, ApiMangaStatus.UNKNOWN__ -> MangaStatus.Unknown
}
