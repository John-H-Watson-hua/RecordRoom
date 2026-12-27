package org.recordroom.core

data class Word(val time: Long, val value: String)

data class Lyric(val time: Long, val value: String, val words: List<Word> = emptyList())

private val tag = Regex("""\[(\d{1,4}):(\d\d)(?:[.:](\d{1,3}))?]""")
private val timedWord = Regex("""<(\d{1,4}):(\d\d)(?:[.:](\d{1,3}))?>([^<]*)""")

private fun MatchResult.ms() =
    groupValues[1].toLong() * 60000 +
        groupValues[2].toLong() * 1000 +
        groupValues[3].padEnd(3, '0').toLong()

fun lyricsOf(text: String): List<Lyric> {
    val shift =
        Regex("""\[offset:([+-]?\d{1,8})]""", RegexOption.IGNORE_CASE)
            .find(text)
            ?.groupValues
            ?.get(1)
            ?.toLong() ?: 0L
    val lines = mutableListOf<Lyric>()
    for (line in text.lineSequence()) {
        val value = tag.replace(line, "").trim()
        if (value.isEmpty()) continue
        val words =
            timedWord.findAll(value).map { Word(it.ms() + shift, it.groupValues[4]) }.toList()
        val plain = if (words.isEmpty()) value else words.joinToString("") { it.value }
        for (t in tag.findAll(line).take(32)) {
            if (lines.size >= 10000) break
            lines.add(Lyric((t.ms() + shift).coerceAtLeast(0), plain, words))
        }
    }
    if (lines.isEmpty()) return text.lines().filter { it.isNotBlank() }.map { Lyric(-1, it) }
    return lines
        .groupBy { it.time }
        .map { (time, parts) ->
            if (parts.size == 1) parts.first()
            else Lyric(time, parts.joinToString("\n") { it.value })
        }
        .sortedBy { it.time }
}
