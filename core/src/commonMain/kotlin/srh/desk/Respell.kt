package srh.desk

/**
 * What the voice is given in place of a character it reads with the wrong sound (2026-12-30: 長短 was read 獎短, zoeng2).
 * Only the speech changes: the screen, the recordings and every text keep the real character (scripture is never altered).
 * 長 is coeng4 (長短, 長針, 好長) except in the words below, where it is zoeng2 (長大, 校長); coeng4 is given as 腸, which has
 * only that sound.
 */
object Respell {
    /** Words where 長 is zoeng2 (grow, head of): left as they are. */
    private val zoeng2 = listOf(
        "長大", "長高", "長肉", "長出", "長得", "長成", "長進", "長滿", "長嘢", "長嚟", "生長", "成長", "增長", "滋長",
        "校長", "家長", "院長", "部長", "局長", "會長", "隊長", "班長", "市長", "首長", "署長", "處長", "司長", "科長", "組長", "社長",
        "店長", "船長", "機長", "酋長", "團長", "所長", "館長", "廠長", "總長", "議長", "董事長", "秘書長", "族長", "家長",
        "長老", "長輩", "長者", "長官", "長子", "長女", "長孫", "長兄", "長姊", "兄長", "年長", "師長", "尊長", "學長", "官長",
    )

    fun forVoice(text: String): String {
        if ('長' !in text) return text
        val keep = BooleanArray(text.length)
        for (w in zoeng2) {
            var i = text.indexOf(w)
            while (i >= 0) { for (k in i until i + w.length) if (text[k] == '長') keep[k] = true; i = text.indexOf(w, i + 1) }
        }
        return buildString { text.forEachIndexed { i, c -> append(if (c == '長' && !keep[i]) '腸' else c) } }
    }
}
