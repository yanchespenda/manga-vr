package app.mangavr.core

import java.io.IOException

/** The library on one server. Every call throws [ServerException] when it fails. */
interface MangaServer {
    suspend fun categories(): List<Category>

    /** Everything in [category], in no particular order. */
    suspend fun library(category: Category): List<LibraryManga>

    /** Changes how [category] is sorted and filtered to [options], for every device that uses this server. */
    suspend fun saveOptions(category: Category, options: LibraryOptions)

    /** Manga in any category whose title contains [title], ignoring case, sorted by title. */
    suspend fun search(title: String, offset: Int, limit: Int): LibraryPage

    /** Manga in the library that were read last and still have unread chapters, the latest first. */
    suspend fun recentlyRead(): List<MangaSummary>

    /** Chapters of manga in the library, the ones the server found last first. */
    suspend fun updates(offset: Int, limit: Int): ChapterPage

    /** Chapters that were opened, the latest first. */
    suspend fun history(offset: Int, limit: Int): ChapterPage

    /** Starts looking for new chapters of everything in the library. Does not wait for the end. */
    suspend fun startLibraryUpdate()

    suspend fun isUpdatingLibrary(): Boolean

    /** The sources the web interface shows too, by the languages chosen there. Sorted by name. */
    suspend fun sources(): List<Source>

    /** [page] counts from 1. Asks the website behind the source, so it can be slow. */
    suspend fun sourceManga(source: Source, listing: SourceListing, page: Int): SourcePage

    /** Asks the source which filters it has. */
    suspend fun sourceFilters(source: Source): SourceFilters

    /** Keeps [search], in place of an earlier one with that name. Returns every saved search. */
    suspend fun saveSearch(source: Source, search: SavedSearch): List<SavedSearch>

    /** Returns the saved searches that are left. */
    suspend fun deleteSearch(source: Source, name: String): List<SavedSearch>

    suspend fun setInLibrary(mangaId: Int, isInLibrary: Boolean)

    /** The server asks the source first for a manga it has only seen in a list. */
    suspend fun manga(mangaId: Int): MangaDetails

    /** Chapters in the order of the source, first chapter first. The server asks the source when it has none. */
    suspend fun chapters(mangaId: Int): List<Chapter>

    /** Opens a chapter and returns the path of each page, for [page]. The server may have to ask the source first. */
    suspend fun chapterPages(chapterId: Int): List<String>

    /** Encoded image bytes. The server can send something that is not an image, so decoding may fail. */
    suspend fun thumbnail(path: String): ByteArray

    /** Encoded image bytes, as [thumbnail]. */
    suspend fun page(path: String): ByteArray

    /** Saves the last page read, counted from 0. [isFinished] also marks the chapter as read; false never unmarks it. */
    suspend fun saveProgress(chapterId: Int, lastPageRead: Int, isFinished: Boolean)
}

sealed class ServerException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    class Unreachable(cause: Throwable) : ServerException("Server did not answer", cause)
    class LoginRequired : ServerException("Server requires a login")
    class Failed(message: String, cause: Throwable? = null) : ServerException(message, cause)
}
