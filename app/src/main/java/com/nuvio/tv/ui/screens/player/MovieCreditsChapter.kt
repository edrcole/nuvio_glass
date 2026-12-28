package com.nuvio.tv.ui.screens.player

private val CREDITS_TITLE = Regex("\\b(credits|end titles?|closing titles?)\\b", RegexOption.IGNORE_CASE)
private val NOT_END_CREDITS = Regex("\\b(opening|post|mid|after|scene)\\b", RegexOption.IGNORE_CASE)

/** A title that only counts: nothing, "12", "Chapter 12", "Scene 12" or a time. */
private val NUMBERED_TITLE = Regex("\\s*((chapter|scene)?\\s*\\d*|[\\d:.]+)\\s*", RegexOption.IGNORE_CASE)

private const val MIN_MOVIE_MS = 60 * 60_000L
private const val MIN_NUMBERED_CHAPTERS = 4
private const val LAST_CHAPTER_FROM = 0.88
private const val SHORTEST_CREDITS_MS = 60_000L
private const val LONGEST_CREDITS_MS = 15 * 60_000L

/**
 * Where a movie's credits start by its own chapters, or null when they don't say. A chapter named for the credits
 * is taken at its word. Discs usually give the credits the last chapter, so when the chapters are only numbered
 * the last one counts too, provided it is near the end and about as long as credits are.
 */
internal fun creditsStartFromChapters(chapters: List<PlayerChapter>, durationMs: Long): Long? {
    if (chapters.size < 2 || durationMs < MIN_MOVIE_MS) return null
    val sorted = chapters.sortedBy { it.startMs }
    sorted.firstOrNull { chapter ->
        val title = chapter.title.orEmpty()
        chapter.startMs in durationMs / 2 until durationMs && CREDITS_TITLE.containsMatchIn(title) && !NOT_END_CREDITS.containsMatchIn(title)
    }?.let { return it.startMs }
    val last = sorted.last()
    val lengthMs = durationMs - last.startMs
    return last.startMs.takeIf {
        sorted.size >= MIN_NUMBERED_CHAPTERS && NUMBERED_TITLE.matches(last.title.orEmpty()) &&
            it >= durationMs * LAST_CHAPTER_FROM && lengthMs in SHORTEST_CREDITS_MS..LONGEST_CREDITS_MS
    }
}
