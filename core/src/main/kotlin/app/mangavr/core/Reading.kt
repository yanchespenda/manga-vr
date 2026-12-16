package app.mangavr.core

/** Strips are cut into pieces of any size, but a page this many times taller than wide is never a normal page. */
private const val STRIP_RATIO = 2.5f
private val STRIP_GENRES = listOf("webtoon", "long strip", "manhwa", "manhua")

/** How one manga is read. [isChosen] is false while [settings] are only a guess. */
data class Reading(val settings: ReadingSettings = ReadingSettings(), val isChosen: Boolean = false)

interface ReadingStore {
    /** What the user chose for this manga, or null. Manga ids are only unique within one server. */
    suspend fun load(serverAddress: String, mangaId: Int): ReadingSettings?

    suspend fun save(serverAddress: String, mangaId: Int, settings: ReadingSettings)
}

internal fun guessReading(genres: List<String>): Reading {
    val isStrip = genres.any { genre -> STRIP_GENRES.any { genre.contains(it, ignoreCase = true) } }

    return Reading(ReadingSettings(if (isStrip) PageLayout.Webtoon else PageLayout.Single))
}

internal fun isStripPage(width: Int, height: Int) = height > width * STRIP_RATIO

/**
 * The chapter that follows [chapter]. Skips other translations of the same chapter, and stays with the same
 * translators when they made the next one too.
 */
internal fun List<Chapter>.after(chapter: Chapter): Chapter? {
    val later = dropWhile { it.id != chapter.id }.drop(1)
    // Chapters the server could not number share a negative one.
    val next = later.firstOrNull { it.number < 0 || it.number != chapter.number } ?: return null
    if (next.number < 0) return next

    return later.firstOrNull { it.number == next.number && it.scanlator == chapter.scanlator } ?: next
}
