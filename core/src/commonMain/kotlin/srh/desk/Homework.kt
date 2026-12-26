package srh.desk

/** Where a homework item is done in the app. */
enum class Place { TODAY, NAMING, SORT, CLOZE, BUILD, CLEAR, NUMBERS, LESSON, SCAN, LISTEN }

/** One line of today's homework: what to do, how much, and how much is done so far (from today's log). */
class HomeworkItem(val place: Place, val title: String, val target: Int, val done: Int, val lessonId: String = "") {
    val finished get() = done >= target
}

/**
 * Today's homework, made fresh each day from the log: a short, fixed core (orientation, naming, numbers) plus one lesson chosen for
 * him (the kind he is weakest at lately, otherwise a different lesson each day for review), and on alternate days scanning or
 * listening. Progress is counted from today's answers, so it fills in as he works, whichever way he reaches the activity.
 */
object Homework {
    /** [ready]: lessons he is ready for (taking away and dividing only once adding and multiplying are secure). */
    fun plan(day: Moment, recs: List<Rec>, isToday: (Long) -> Boolean, lessons: List<Lesson>, weak: NumKind?,
             ready: (Lesson) -> Boolean = { true }): List<HomeworkItem> {
        val today = recs.filter { isToday(it.at) }
        fun n(type: String, pred: (Rec) -> Boolean = { true }) = today.count { it.type == type && pred(it) }
        val dayNo = day.year * 400 + day.month * 31 + day.day
        val open = lessons.filter(ready).ifEmpty { lessons }
        val lesson = weak?.let { w -> open.filter { it.kind == w }.maxByOrNull { it.level } } ?: open[dayNo % open.size]
        val out = mutableListOf(
            HomeworkItem(Place.TODAY, "今天：日期和時間", 1, n("desk_today")),
            HomeworkItem(Place.NAMING, "找字：說出 8 個名稱", 8, n("desk_naming")),
            HomeworkItem(Place.SORT, "分類：${Sort.PER_SESSION} 題", Sort.PER_SESSION, n("desk_sort")),
            HomeworkItem(Place.LESSON, "講解：${lesson.title}", 1, if (today.any { it.type == "desk_lesson" && it.kind == lesson.id }) 1 else 0, lesson.id),
            HomeworkItem(Place.NUMBERS, "數字和時間：練習 12 題", 12, n("desk_number") { it.concept.isEmpty() }),
        )
        // Filling in and building sentences are separate (2026-12-24: mixing them confused him): one of the two each day.
        out += if (dayNo % 2 == 0) HomeworkItem(Place.CLOZE, "填充：${Sentences.PER_SESSION} 題", Sentences.PER_SESSION, n("desk_sentence") { it.kind == "cloze" })
            else HomeworkItem(Place.BUILD, "砌句：${Sentences.PER_SESSION} 題", Sentences.PER_SESSION, n("desk_sentence") { it.kind == "build" })
        // Clear speech every day (2026-12-26: his talk is slurred though single words are clear)
        val lines = ClearSpeech.CHAINS_PER_SESSION * 3
        out += HomeworkItem(Place.CLEAR, "說清楚：$lines 句", lines, n("desk_clear"))
        out += if (dayNo % 2 == 0) HomeworkItem(Place.SCAN, "掃描：3 版", 3, n("desk_scan")) else HomeworkItem(Place.LISTEN, "聽新聞或經文：1 篇", 1, n("desk_listen"))
        return out.map { if (it.done > it.target) HomeworkItem(it.place, it.title, it.target, it.target, it.lessonId) else it }
    }
}
