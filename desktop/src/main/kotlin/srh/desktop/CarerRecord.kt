package srh.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import srh.desk.NamingSession

/**
 * The carer records words in their own voice: one row per picture word (the words the naming activity uses), easiest first. Press
 * 錄音, say the word, pause: the recording stops by itself, silence is trimmed, and it is played back. From then on that word is
 * played in the carer's voice everywhere in the app.
 */
@Composable fun OwnRecordings(app: App, back: () -> Unit) {
    val pictureWords = remember {
        val tr = app.bank.trainable.toSet()
        app.bank.words.filter { it.id in tr && Pack.hasPicture(it.id) }.sortedWith(compareBy({ it.difficulty }, { it.yue.length }))
    }
    // A recording is played only when the app says exactly that word, so a sentence is never part carer, part system.
    val words = remember { pictureWords.map { RecRow(it.id, it.yue, NamingSession.shownWord(it).takeIf { w -> w != it.yue }, it.english, it.jyutping) } }
    var onlyMissing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    Frame(app.store, "照顧者錄音", back, width = 0.75f) {
        val recorded = words.count { tick >= 0 && app.sound.hasOwn(it.say) }
        T("按「錄音」，用廣東話清楚讀出粗體的詞語（口語，例如「食」而不是「吃」），然後停一停，錄音會自動完成並播放一次。共 ${words.size} 個詞語，已錄 $recorded 個，未錄 ${words.size - recorded} 個。", 18.sp, color = Pal.muted)
        // Off until the carer has recorded the words: until then every word is in the system voice, so a session never mixes voices.
        var use by remember { mutableStateOf(app.store.useOwn) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Switch(use, { use = it; app.store.useOwn = it }); Spacer(Modifier.width(12.dp))
            T(if (use) "練習中使用我的錄音（沒有錄音的詞語仍用系統聲音）" else "練習中使用我的錄音：未開啟（全部用系統聲音）", 18.sp, FontWeight.SemiBold)
        }
        if (!app.recorder.available()) T("找不到咪高峰。", 18.sp, FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        // Search (2026-12-23): type part of the word (中文、粵拼或英文), or say it, to find it and record it again. Chinese matches by
        // sound as well as by character, so a Simplified or homophone character from the recogniser still finds the word.
        var query by remember { mutableStateOf("") }
        var hearing by remember { mutableStateOf(false) }
        val canHear = app.recorder.available() && (app.sound.hasAzure() || Offline.earReady())
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it }, Modifier.width(360.dp), label = { T("搜尋詞語（中文、粵拼或英文）", 16.sp) }, textStyle = txt(22.sp), singleLine = true)
            Spacer(Modifier.width(12.dp))
            if (canHear) Act(if (hearing) "正在聽……" else "用說話搜尋", enabled = busy == null && !hearing) {
                hearing = true; app.sound.stop()
                scope.launch {
                    val pcm = withContext(Dispatchers.IO) { app.recorder.record(endSilenceMs = 1200, noSpeechMs = 6000, maxMs = 5000) }
                    val heard = pcm?.let { p -> withContext(Dispatchers.IO) { runCatching { app.scorer.recognise(p, srh.core.Lang.YUE, emptyList()).text }.getOrNull() } }
                    query = heard.orEmpty().filter { !it.isWhitespace() && it !in "。，、？！.,?!" }
                    hearing = false
                }
            }
            if (query.isNotEmpty()) { Spacer(Modifier.width(12.dp)); Act("清除") { query = "" } }
            Spacer(Modifier.width(12.dp))
            Act(if (onlyMissing) "顯示全部" else "只顯示未錄音") { onlyMissing = !onlyMissing }
        }
        val q = query.trim().lowercase().replace(Regex("[0-9 ]"), "")
        val qSounds = remember(q) { app.pron.pronounce(q)?.map { it.initial + it.nucleus + it.coda } }
        fun soundsOf(jp: String) = srh.core.Jyutping.parse(jp)?.map { it.initial + it.nucleus + it.coda }
        val found = if (q.isEmpty()) words else words.filter { b ->
            (b.written ?: "").contains(q) || b.say.contains(q) || b.english.lowercase().contains(q) ||
                (b.jyutping.isNotEmpty() && b.jyutping.replace(Regex("[0-9 ]"), "").contains(q)) ||
                (qSounds != null && b.jyutping.isNotEmpty() && soundsOf(b.jyutping)?.let { w -> w.isNotEmpty() && (qSounds.windowed(w.size).any { it == w } || w.windowed(qSounds.size).any { it == qSounds }) } == true)
        }
        // The list of what is not yet recorded is fixed when the filter is switched on, so a word just recorded stays in view.
        val missingAtStart = remember(onlyMissing) { words.filter { !app.sound.hasOwn(it.say) }.map { it.id }.toSet() }
        val shown = if (onlyMissing) found.filter { it.id in missingAtStart } else found
        if (q.isNotEmpty()) T(if (shown.isEmpty()) "找不到「$query」。" else "找到 ${shown.size} 個。", 18.sp, FontWeight.SemiBold, Pal.muted)
        Spacer(Modifier.height(6.dp))
        // The list keeps its place after a recording (2026-12-23: it jumped back to the top every time): the scroll state is kept,
        // and only the rows re-read whether a word has a recording.
        val listState = rememberLazyListState()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            androidx.compose.foundation.VerticalScrollbar(androidx.compose.foundation.rememberScrollbarAdapter(listState),
                Modifier.align(Alignment.CenterEnd).fillMaxHeight(), style = bigScrollbar())
            LazyColumn(Modifier.fillMaxSize().padding(end = 22.dp), state = listState) {
                items(shown, key = { it.id }) { b ->
                    val has = tick >= 0 && app.sound.hasOwn(b.say)
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp)).background(if (has) Pal.soft else Pal.card).padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        // What to say is the Cantonese word (the app says the word in Cantonese); the written form, when different, beside it.
                        Column(Modifier.width(220.dp)) {
                            T(b.say, if (b.say.length > 8) 20.sp else 26.sp, FontWeight.Bold)
                            b.written?.let { T("書面語：$it", 15.sp, color = Pal.muted) }
                        }
                        T(if (busy == b.say) "正在錄音……說完停一停" else if (has) "已錄音" else "", 18.sp, FontWeight.SemiBold, Pal.muted, Modifier.weight(1f))
                        Act(if (has) "重錄" else "錄音", enabled = busy == null) {
                            busy = b.say; app.sound.stop()
                            scope.launch {
                                val pcm = withContext(Dispatchers.IO) { app.recorder.record(endSilenceMs = 1200, noSpeechMs = 8000, maxMs = 6000) }
                                if (pcm != null && pcm.size > 4000) { app.sound.saveOwn(b.say, trimSilence(pcm)); app.sound.playOwn(b.say) }
                                busy = null; tick++
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        if (has) { Act("播放") { app.sound.playOwn(b.say) }; Spacer(Modifier.width(8.dp)); Act("刪除") { app.sound.deleteOwn(b.say); tick++ } }
                    }
                }
            }
        }
    }
}

/** One thing to record: [say] is exactly what the app says (and the recording's key); [written] its 書面語 form when different. */
private class RecRow(val id: String, val say: String, val written: String?, val english: String, val jyutping: String)

