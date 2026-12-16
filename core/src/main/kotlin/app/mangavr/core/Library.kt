package app.mangavr.core

/** [isDefault] marks the server's built-in category, which holds every manga that has no other category. */
data class Category(
    val id: Int,
    val name: String,
    val isDefault: Boolean,
    val options: LibraryOptions = LibraryOptions(),
)

/** [thumbnailPath] is for [MangaServer.thumbnail]. Only a source lists manga that are not in the library. */
data class MangaSummary(
    val id: Int,
    val title: String,
    val thumbnailPath: String?,
    val unreadCount: Int,
    val isInLibrary: Boolean = true,
)

data class LibraryPage(val items: List<MangaSummary>, val totalCount: Int)

data class MangaDetails(
    val id: Int,
    val title: String,
    val author: String?,
    val artist: String?,
    val description: String?,
    val genres: List<String>,
    val status: MangaStatus,
    val thumbnailPath: String?,
    val unreadCount: Int,
    val isInLibrary: Boolean,
)

enum class MangaStatus { Unknown, Ongoing, Completed, Licensed, PublishingFinished, Cancelled, OnHiatus }

/** [lastPageRead] counts from 0. [pageCount] is null until the server has opened the chapter once. */
data class Chapter(
    val id: Int,
    val name: String,
    val number: Double,
    val scanlator: String?,
    val isRead: Boolean,
    val lastPageRead: Int,
    val pageCount: Int?,
)

/** A chapter outside its manga, as in the updates and the history. [epochSeconds] is when it arrived or was read. */
data class ChapterEntry(val manga: MangaSummary, val chapter: Chapter, val epochSeconds: Long)

data class ChapterPage(val items: List<ChapterEntry>, val totalCount: Int)

/** A website or folder the server can read manga from. [iconPath] is for [MangaServer.thumbnail]. */
data class Source(
    val id: String,
    val name: String,
    /** A code such as "en", "all", or "localsourcelang". */
    val language: String,
    val iconPath: String,
    val supportsLatest: Boolean,
)

/** What to list of a [Source]. */
sealed interface SourceListing {
    data object Popular : SourceListing
    data object Latest : SourceListing
    data class Search(val text: String, val filters: FilterChanges = emptyMap()) : SourceListing
}

data class SourcePage(val items: List<MangaSummary>, val hasNext: Boolean)
