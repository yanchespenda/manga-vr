package app.mangavr.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow

/** Runs everything straight away, on the thread of the test. */
internal fun testScope() = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

internal fun unreachable() = ServerException.Unreachable(RuntimeException("offline"))

internal fun summary(id: Int) = MangaSummary(id, "Manga $id", thumbnailPath = null, unreadCount = 4)

internal fun chapter(id: Int, isRead: Boolean = false, lastPageRead: Int = 0) =
    Chapter(id, "Ch. $id", id.toDouble(), scanlator = null, isRead, lastPageRead, pageCount = null)

internal class FakeMangaServer(private val librarySize: Int = 0) : MangaServer {
    val default = Category(0, "Default", isDefault = true)
    val action = Category(7, "Action", isDefault = false)
    val requests = mutableListOf<String>()
    val saved = mutableListOf<Progress>()
    var pageCount = 5
    var genres = emptyList<String>()
    var chapters = listOf(chapter(1, isRead = true), chapter(2))
    var recent = emptyList<MangaSummary>()
    var entries = emptyList<ChapterEntry>()
    var updateChecks = 0
    var savedSearches = emptyList<SavedSearch>()
    var isInLibrary = true
    val source = Source("1", "Source", "en", "/icon", supportsLatest = true)
    var failure: ServerException? = null

    var options = LibraryOptions()
    var optionsBefore: LibraryOptions? = null
    var library = List(librarySize) { LibraryManga(summary(it)) }

    private fun part(offset: Int, limit: Int) =
        LibraryPage((offset until minOf(offset + limit, librarySize)).map(::summary), librarySize)

    private fun record(request: String) {
        requests += request
        failure?.let { throw it }
    }

    override suspend fun categories(): List<Category> {
        record("categories")
        return listOf(default.copy(options = options), action)
    }

    override suspend fun library(category: Category): List<LibraryManga> {
        record(category.name)
        return library
    }

    override suspend fun saveOptions(category: Category, options: LibraryOptions) {
        record("options of ${category.name}")
        optionsBefore = category.options
        this.options = options
    }

    override suspend fun search(title: String, offset: Int, limit: Int): LibraryPage {
        record("search '$title' from $offset")
        return part(offset, limit)
    }

    override suspend fun recentlyRead(): List<MangaSummary> {
        record("recent")
        return recent
    }

    override suspend fun updates(offset: Int, limit: Int): ChapterPage {
        record("updates from $offset")
        return ChapterPage(entries.drop(offset).take(limit), entries.size)
    }

    override suspend fun history(offset: Int, limit: Int): ChapterPage {
        record("history from $offset")
        return ChapterPage(entries.drop(offset).take(limit), entries.size)
    }

    override suspend fun startLibraryUpdate() = record("update library")

    override suspend fun isUpdatingLibrary(): Boolean {
        record("is updating")
        return updateChecks-- > 0
    }

    override suspend fun sources(): List<Source> {
        record("sources")
        return listOf(source)
    }

    override suspend fun sourceManga(source: Source, listing: SourceListing, page: Int): SourcePage {
        record("$listing page $page")
        return SourcePage(listOf(summary(page * 10).copy(isInLibrary = false)), hasNext = page < 2)
    }

    override suspend fun sourceFilters(source: Source): SourceFilters {
        record("filters")
        return SourceFilters(listOf(SourceFilter.Field("Done", FilterState.Check(false))), savedSearches)
    }

    override suspend fun saveSearch(source: Source, search: SavedSearch): List<SavedSearch> {
        record("save search ${search.name}")
        savedSearches += search
        return savedSearches
    }

    override suspend fun deleteSearch(source: Source, name: String): List<SavedSearch> {
        record("delete search $name")
        savedSearches = savedSearches.filter { it.name != name }
        return savedSearches
    }

    override suspend fun setInLibrary(mangaId: Int, isInLibrary: Boolean) {
        record("in library $mangaId $isInLibrary")
        this.isInLibrary = isInLibrary
    }

    override suspend fun manga(mangaId: Int): MangaDetails {
        record("manga $mangaId")
        return MangaDetails(mangaId, "Manga $mangaId", null, null, null, genres, MangaStatus.Unknown, null, 0, isInLibrary)
    }

    override suspend fun chapters(mangaId: Int): List<Chapter> {
        record("chapters $mangaId")
        return chapters
    }

    override suspend fun chapterPages(chapterId: Int): List<String> {
        record("pages of $chapterId")
        return List(pageCount) { "/page/$it" }
    }

    override suspend fun thumbnail(path: String): ByteArray = error("Not used")
    override suspend fun page(path: String): ByteArray = error("Not used")

    override suspend fun saveProgress(chapterId: Int, lastPageRead: Int, isFinished: Boolean) {
        record("save $chapterId")
        saved += Progress(chapterId, lastPageRead, isFinished)
    }
}

internal class FakeFinder(var servers: Flow<FoundServer> = emptyFlow()) : ServerFinder {
    override fun find() = servers
}

internal class FakeConnector(var answer: suspend (String, Login?) -> ConnectResult) : ServerConnector {
    override suspend fun connect(address: String, login: Login?) = answer(address, login)
}

internal class FakeStore(saved: Server? = null) : ServerStore {
    override val server = MutableStateFlow(saved)

    override suspend fun save(server: Server) {
        this.server.value = server
    }
}

internal class FakeReadingStore : ReadingStore {
    val saved = mutableMapOf<Pair<String, Int>, ReadingSettings>()

    override suspend fun load(serverAddress: String, mangaId: Int) = saved[serverAddress to mangaId]

    override suspend fun save(serverAddress: String, mangaId: Int, settings: ReadingSettings) {
        saved[serverAddress to mangaId] = settings
    }
}

internal class FakeRoomStore(var saved: RoomSettings? = null) : RoomStore {
    override suspend fun load() = saved

    override suspend fun save(settings: RoomSettings) {
        saved = settings
    }
}
