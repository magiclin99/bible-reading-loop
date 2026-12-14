package io.github.magiclin99.bibleloop.data

/**
 * 搜尋框裡的經節位置：「約3:16」「約翰福音 3」「詩23」「約 3 16」。
 * 簡稱與全名都收，長的先比（「約壹」不可被「約」吃掉）。
 */
object RefParser {
    private val re = Regex("^\\s*(\\D+?)\\s*(\\d+)(?:\\s*[:：章篇\\s]\\s*(\\d+)\\s*節?)?\\s*$")

    fun parse(text: String, names: Map<String, String>, chapterCount: (String) -> Int, verseCount: (String, Int) -> Int): VerseRef? {
        val m = re.matchEntire(text) ?: return null
        val name = m.groupValues[1].trim()
        val abbr = when {
            names.containsKey(name) -> name
            else -> names.entries.firstOrNull { it.value == name }?.key
        } ?: return null
        val ch = m.groupValues[2].toInt()
        if (ch < 1 || ch > chapterCount(abbr)) return null
        val v = m.groupValues[3].toIntOrNull() ?: 1
        if (v < 1 || v > verseCount(abbr, ch)) return null
        return VerseRef(abbr, ch, v)
    }
}
