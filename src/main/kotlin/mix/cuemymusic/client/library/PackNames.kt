package mix.cuemymusic.client.library

import java.util.Locale

object PackNames {
    private val FORMATTING = Regex("§.")
    private val VERSION = Regex("(?i)v?\\d[\\w.]*|\\[.*]|\\(.*\\)")
    private val AUTHOR = Regex("(?im)(?:^|[.!|,\\-–]\\s*)by:?\\s+@?([\\p{L}\\p{N}_.\\- ]{2,32}?)[\\s.!]*$")

    private const val MAX_SERVER_TITLE = 64

    fun prettify(raw: String): String {
        var s = FORMATTING.replace(raw, "").trim().removePrefix("file/")
        s = s.replace(Regex("(?i)\\.zip$"), "")
        if (' ' !in s) s = s.replace(Regex("[-_]+"), " ")
        val words = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.map { word ->
            if (word == word.lowercase(Locale.ROOT) && !VERSION.matches(word)) word.replaceFirstChar(Char::uppercaseChar) else word
        }
        return words.joinToString(" ").ifEmpty { raw }
    }

    /** Derives a short display name from a server resource pack's description when Minecraft gives it a generic title. */
    fun serverTitle(description: String): String? {
        val line = FORMATTING.replace(description, "").lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return null
        val match = AUTHOR.find(line)
        val cleaned = if (match != null && match.range.first > 0) line.substring(0, match.range.first).trim() else line
        return cleaned.takeIf { it.isNotEmpty() && it.length <= MAX_SERVER_TITLE }
    }

    fun author(description: String): String? =
        AUTHOR.find(FORMATTING.replace(description, ""))?.groupValues?.get(1)?.trim()
}
