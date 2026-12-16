package app.mangavr.core

import java.io.IOException

/** The library on one server. Every call throws [ServerException] when it fails. */
interface MangaServer {
    suspend fun categories(): List<Category>

    /** Manga in [category], sorted by title. */
    suspend fun library(category: Category, offset: Int, limit: Int): LibraryPage

    /** Manga in any category whose title contains [title], ignoring case, sorted by title. */
    suspend fun search(title: String, offset: Int, limit: Int): LibraryPage

    /** Manga in the library that were read last and still have unread chapters, the latest first. */
    suspend fun recentlyRead(): List<MangaSummary>

    suspend fun manga(mangaId: Int): MangaDetails

    /** Chapters in reading order, first chapter first. */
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
