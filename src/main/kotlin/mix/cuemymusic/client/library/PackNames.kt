package mix.cuemymusic.client.library

import java.util.Locale

object PackNames {
    private val FORMATTING = Regex("§.")
    private val VERSION = Regex("(?i)v?\\d[\\w.]*|\\[.*]|\\(.*\\)")
    private val AUTHOR = Regex("(?im)(?:^|[.!|,\\-–]\\s*)by:?\\s+@?([\\p{L}\\p{N}_.\\- ]{2,32}?)[\\s.!]*$")

    fun prettify(raw: String): String {
        var s = FORMATTING.replace(raw, "").trim().removePrefix("file/")
        s = s.replace(Regex("(?i)\\.zip$"), "")
        if (' ' !in s) s = s.replace(Regex("[-_]+"), " ")
        val words = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.map { word ->
            if (word == word.lowercase(Locale.ROOT) && !VERSION.matches(word)) word.replaceFirstChar(Char::uppercaseChar) else word
        }
        return words.joinToString(" ").ifEmpty { raw }
    }

    fun author(description: String): String? =
        AUTHOR.find(FORMATTING.replace(description, ""))?.groupValues?.get(1)?.trim()
}
