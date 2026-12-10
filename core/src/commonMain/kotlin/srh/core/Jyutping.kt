package srh.core

/** Jyutping parsing and similarity. Comparison is on sound and tone, never on characters. */
data class Syl(val initial: String, val nucleus: String, val coda: String, val tone: Int) {
    val sound get() = "$initial$nucleus$coda"
}

object Jyutping {
    private val INITIALS = listOf("ng", "gw", "kw", "b", "p", "m", "f", "d", "t", "n", "l", "g", "k", "h", "w", "z", "c", "s", "j")
        .sortedByDescending { it.length }
    private val NUCLEI = listOf("aa", "oe", "eo", "yu", "a", "e", "i", "o", "u")
    private val CODAS = setOf("", "i", "u", "m", "n", "ng", "p", "t", "k")

    fun syllable(raw: String): Syl? {
        val s = raw.trim().lowercase()
        if (s.length < 2 || s.last() !in '1'..'6' || !s.dropLast(1).all { it in 'a'..'z' }) return null
        val body = s.dropLast(1)
        val tone = s.last() - '0'
        if (body == "m" || body == "ng") return Syl("", body, "", tone)
        for (ini in listOf("") + INITIALS) {
            if (!body.startsWith(ini)) continue
            val rest = body.drop(ini.length)
            for (nuc in NUCLEI) if (rest.startsWith(nuc) && rest.drop(nuc.length) in CODAS) return Syl(ini, nuc, rest.drop(nuc.length), tone)
        }
        return null
    }

    /** "ping4 gwo2" or "ping4gwo2" -> syllables; null if any part is not valid Jyutping. */
    fun parse(s: String): List<Syl>? {
        val clean = s.trim().lowercase()
        if (clean.isEmpty()) return null
        val parts = Regex("[a-z]+[1-6]").findAll(clean).map { it.value }.toList()
        if (parts.isEmpty() || parts.joinToString("") != clean.filter { it !in " '.-" }) return null
        return parts.map { syllable(it) ?: return null }
    }

    fun key(s: List<Syl>) = s.joinToString("") { it.sound + it.tone }

    fun sameSound(a: Syl, b: Syl) = a.sound == b.sound

    /** Same sounds, different tone on at least one syllable. */
    fun toneOnly(a: List<Syl>, b: List<Syl>) =
        a.size == b.size && a.indices.all { sameSound(a[it], b[it]) } && a.indices.any { a[it].tone != b[it].tone }

    /** The colloquial ("lazy") form of a target syllable: n- to l-, dropped ng-, gw/kw to g/k, -ng to -n, -k to -t. One direction only. */
    fun lazy(s: Syl, r: Rulings = Rulings.PROVISIONAL): Syl {
        var ini = s.initial; var coda = s.coda
        if (r.lazyInitialNtoL && ini == "n") ini = "l"
        if (r.lazyDropInitialNg && ini == "ng") ini = ""
        if (r.lazyGwKwToGK && ini == "gw") ini = "g"
        if (r.lazyGwKwToGK && ini == "kw") ini = "k"
        if (r.lazyCodaNgToN && coda == "ng") coda = "n"
        if (r.lazyCodaKToT && coda == "k") coda = "t"
        return s.copy(initial = ini, coda = coda)
    }

    private fun toneOk(r: Int, t: Int, merged: Set<Pair<Int, Int>>) = r == t || (r to t) in merged || (t to r) in merged

    /** True if the response is the target said in a common colloquial way or with a merged tone pair. Not symmetric. */
    fun variantOf(resp: List<Syl>, target: List<Syl>, merged: Set<Pair<Int, Int>>, rulings: Rulings = Rulings.PROVISIONAL) =
        resp.size == target.size && resp.indices.all { i ->
            val r = resp[i]; val t = target[i]
            (r.sound == t.sound || r.sound == lazy(t, rulings).sound) && toneOk(r.tone, t.tone, merged)
        }

    private fun grp(groups: List<List<String>>, x: String, y: String) = groups.any { x in it && y in it }
    private val INI_G = listOf(listOf("b", "p"), listOf("d", "t"), listOf("g", "k"), listOf("z", "c"), listOf("m", "n", "ng"), listOf("n", "l"), listOf("gw", "kw"), listOf("f", "h"), listOf("s", "z", "c"))
    private val NUC_G = listOf(listOf("aa", "a"), listOf("oe", "eo"), listOf("i", "yu"), listOf("o", "u"), listOf("e", "i"))
    private val COD_G = listOf(listOf("p", "t", "k"), listOf("m", "n", "ng"), listOf("i", "u"))
    private val TONE_G = listOf(listOf(2, 5), listOf(4, 6), listOf(3, 6), listOf(1, 3))

    /** Heuristic syllable similarity (initial .3, nucleus .3, coda .2, tone .2). Weights need tuning with an SLT. */
    fun sylSim(a: Syl, b: Syl): Double {
        fun part(x: String, y: String, g: List<List<String>>) = if (x == y) 1.0 else if (grp(g, x, y)) 0.5 else 0.0
        val tone = if (a.tone == b.tone) 1.0 else if (TONE_G.any { a.tone in it && b.tone in it }) 0.5 else 0.0
        return 0.3 * part(a.initial, b.initial, INI_G) + 0.3 * part(a.nucleus, b.nucleus, NUC_G) + 0.2 * part(a.coda, b.coda, COD_G) + 0.2 * tone
    }

    fun sim(a: List<Syl>, b: List<Syl>) = seqSim(a, b) { x, y -> 1.0 - sylSim(x, y) }
}

/** Normalised edit similarity in 0..1 with a substitution cost function. */
fun <T> seqSim(a: List<T>, b: List<T>, sub: (T, T) -> Double): Double {
    val n = a.size; val m = b.size
    if (n == 0 && m == 0) return 1.0
    val d = Array(n + 1) { DoubleArray(m + 1) }
    for (i in 0..n) d[i][0] = i.toDouble()
    for (j in 0..m) d[0][j] = j.toDouble()
    for (i in 1..n) for (j in 1..m) d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + sub(a[i - 1], b[j - 1]))
    return 1.0 - d[n][m] / maxOf(n, m)
}
