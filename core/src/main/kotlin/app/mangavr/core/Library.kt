package app.mangavr.core

/** [isDefault] marks the server's built-in category, which holds every manga that has no other category. */
data class Category(val id: Int, val name: String, val isDefault: Boolean)

/** [thumbnailPath] is for [MangaServer.thumbnail]. */
data class MangaSummary(
    val id: Int,
    val title: String,
    val thumbnailPath: String?,
    val unreadCount: Int,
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
