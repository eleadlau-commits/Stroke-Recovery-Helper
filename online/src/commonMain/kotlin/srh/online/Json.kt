package srh.online

/** Tiny JSON reader/writer (no dependency, same code on Android and iOS). Values: Map<String,Any?>, List<Any?>, String, Double/Long, Boolean, null. */
object Json {
    fun write(v: Any?): String = StringBuilder().also { put(it, v) }.toString()

    private fun put(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is String -> quote(sb, v)
            is Boolean, is Int, is Long -> sb.append(v.toString())
            is Double -> sb.append(if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString())
            is Map<*, *> -> { sb.append('{'); var f = true; for ((k, x) in v) { if (!f) sb.append(','); f = false; quote(sb, k.toString()); sb.append(':'); put(sb, x) }; sb.append('}') }
            is List<*> -> { sb.append('['); v.forEachIndexed { i, x -> if (i > 0) sb.append(','); put(sb, x) }; sb.append(']') }
            else -> quote(sb, v.toString())
        }
    }

    private fun quote(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) when {
            c == '"' -> sb.append("\\\""); c == '\\' -> sb.append("\\\\"); c == '\n' -> sb.append("\\n"); c == '\r' -> sb.append("\\r"); c == '\t' -> sb.append("\\t")
            c < ' ' -> sb.append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> sb.append(c)
        }
        sb.append('"')
    }

    /** Returns null when the text is not valid JSON. */
    fun parse(text: String): Any? = try { P(text).run { val v = value(); ws(); if (i != s.length) throw IllegalArgumentException(); v } } catch (e: Exception) { null }

    /** First balanced {...} object in free text (models sometimes wrap JSON in prose or code fences). */
    fun firstObject(text: String): Map<String, Any?>? {
        var start = text.indexOf('{')
        while (start >= 0) {
            var depth = 0; var inStr = false; var esc = false
            for (j in start until text.length) {
                val c = text[j]
                if (inStr) { if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false }
                else if (c == '"') inStr = true else if (c == '{') depth++ else if (c == '}') { depth--; if (depth == 0) {
                    @Suppress("UNCHECKED_CAST") val m = parse(text.substring(start, j + 1)) as? Map<String, Any?>
                    if (m != null) return m
                    break
                } }
            }
            start = text.indexOf('{', start + 1)
        }
        return null
    }

    private class P(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun value(): Any? { ws(); return when (val c = s[i]) {
            '{' -> { i++; val m = LinkedHashMap<String, Any?>(); ws(); if (s[i] == '}') { i++; m } else { while (true) { ws(); val k = str(); ws(); expect(':'); m[k] = value(); ws(); if (s[i] == ',') i++ else { expect('}'); break } }; m } }
            '[' -> { i++; val l = ArrayList<Any?>(); ws(); if (s[i] == ']') { i++; l } else { while (true) { l += value(); ws(); if (s[i] == ',') i++ else { expect(']'); break } }; l } }
            '"' -> str()
            't' -> lit("true", true); 'f' -> lit("false", false); 'n' -> lit("null", null)
            else -> if (c == '-' || c.isDigit()) num() else throw IllegalArgumentException() } }
        fun expect(c: Char) { if (s[i] != c) throw IllegalArgumentException(); i++ }
        fun lit(w: String, v: Any?): Any? { if (!s.startsWith(w, i)) throw IllegalArgumentException(); i += w.length; return v }
        fun num(): Any { val st = i; while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++; val t = s.substring(st, i); return t.toLongOrNull() ?: t.toDouble() }
        fun str(): String {
            expect('"'); val sb = StringBuilder()
            while (true) { val c = s[i++]; when (c) {
                '"' -> return sb.toString()
                '\\' -> when (val e = s[i++]) { 'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r'); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                    'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }; else -> sb.append(e) }
                else -> sb.append(c) } }
        }
    }
}

@Suppress("UNCHECKED_CAST") fun Map<String, Any?>.obj(k: String) = this[k] as? Map<String, Any?>
fun Map<String, Any?>.str(k: String) = this[k] as? String
fun Map<String, Any?>.int(k: String) = (this[k] as? Number)?.toInt()
fun Map<String, Any?>.bool(k: String) = this[k] as? Boolean
fun Map<String, Any?>.strings(k: String) = (this[k] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
