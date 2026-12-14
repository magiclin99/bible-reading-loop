package io.github.magiclin99.bibleloop.data

/** 正典順序。前 39 卷舊約，後 27 卷新約。 */
object Books {
    val ORDER = listOf(
        "創", "出", "利", "民", "申", "書", "士", "得", "撒上", "撒下", "王上", "王下",
        "代上", "代下", "拉", "尼", "斯", "伯", "詩", "箴", "傳", "歌", "賽", "耶", "哀",
        "結", "但", "何", "珥", "摩", "俄", "拿", "彌", "鴻", "哈", "番", "該", "亞", "瑪",
        "太", "可", "路", "約", "徒", "羅", "林前", "林後", "加", "弗", "腓", "西", "帖前",
        "帖後", "提前", "提後", "多", "門", "來", "雅", "彼前", "彼後", "約壹", "約貳",
        "約參", "猶", "啟",
    )
    const val OT_COUNT = 39

    fun isOT(abbr: String) = ORDER.indexOf(abbr) in 0 until OT_COUNT
    fun unit(abbr: String) = if (abbr == "詩") "篇" else "章"
}
