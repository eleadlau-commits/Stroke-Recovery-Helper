package srh.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import srh.online.NeuralVoice
import srh.core.Lang

/**
 * Carer settings (opened by holding "照顧者設定" on the home screen). The carer area may scroll; patient screens never do.
 * The Azure key is typed here, never sent anywhere but the carer's own Azure resource, and kept in the settings file on this computer.
 */
@Composable fun CarerScreen(app: App, onFullScreen: (Boolean) -> Unit, close: () -> Unit, back: () -> Unit) {
    val st = app.store
    var key by remember { mutableStateOf(st.azureKey) }
    var region by remember { mutableStateOf(st.azureRegion) }
    var note by remember { mutableStateOf(st.todayNote) }
    var width by remember { mutableStateOf(st.contentWidth) }
    var rate by remember { mutableStateOf(st.voiceRate) }
    var voice by remember { mutableStateOf(st.voiceId) }
    var speech by remember { mutableStateOf(st.speechCheck) }
    var chime by remember { mutableStateOf(st.chime) }
    var colours by remember { mutableStateOf(st.colours) }
    var full by remember { mutableStateOf(st.fullScreen) }
    var naming by remember { mutableStateOf(st.level("naming", 2)) }
    var strict by remember { mutableStateOf(st.speechStrict) }
    var recording by remember { mutableStateOf(false) }
    if (recording) { OwnRecordings(app) { recording = false }; return }
    var picturesOpen by remember { mutableStateOf(false) }
    if (picturesOpen) { CarerPictures(app) { picturesOpen = false }; return }
    Frame(st, "照顧者設定", back, width = 0.75f) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            Section("進度（由練習記錄自動分析）")
            val insights = remember { srh.desk.Tracker.insights(st.records(), { st.level("num." + it.name, 1) }) { id -> app.bank.find(id)?.let { srh.desk.NamingSession.shownWord(it) } ?: id } +
                listOfNotNull(srh.desk.Listening.insight(st.records(), st.listenLevel), srh.desk.PronTrack.insight(st.records(), app.pron)) }
            if (insights.isEmpty()) T("未有練習記錄。", 18.sp, color = Pal.muted)
            insights.forEach { ins ->
                Spacer(Modifier.height(8.dp)); T(ins.title, 20.sp, FontWeight.Bold)
                ins.lines.forEach { T("・" + it, 18.sp) }
            }
            T("程度會自動調整：同一級最近 6 題有 5 題自己答對（不用提示、不太慢）就升一級；連續答錯就降一級。", 16.sp, color = Pal.muted)

            Section("今天的安排（在「今天」讀出）")
            OutlinedTextField(note, { note = it; st.todayNote = it }, Modifier.fillMaxWidth(), textStyle = txt(20.sp), singleLine = true)

            Section("Azure 語音（自然的粵語聲音和語音檢查）")
            T("輸入你自己的 Azure Speech 金鑰和地區（例如 eastasia）。有金鑰時聲音自然得多，語音辨識也準確得多。沒有金鑰時，程式用離線聲音和離線辨識（質素較低，較常要他自己評分）。", 18.sp, color = Pal.muted)
            OutlinedTextField(key, { key = it; st.azureKey = it }, Modifier.fillMaxWidth(), label = { T("金鑰", 16.sp) }, textStyle = txt(18.sp),
                singleLine = true, visualTransformation = PasswordVisualTransformation())
            OutlinedTextField(region, { region = it; st.azureRegion = it }, Modifier.width(320.dp), label = { T("地區", 16.sp) }, textStyle = txt(18.sp), singleLine = true)
            Spacer(Modifier.height(8.dp))
            T(if (app.sound.hasAzure()) "已設定金鑰。" else "未設定金鑰。", 18.sp, FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.width(360.dp)) { Btn("試聽聲音", height = 56.dp, size = 20.sp) { app.sound.say("你好，今日我哋一齊練習講嘢。") } }

            Section("離線聲音和語音辨識（不用金鑰）")
            val v = Offline.ready(Offline.VOICE); val e = Offline.ready(Offline.EAR)
            T(when { !Offline.native -> "這部電腦載入不到離線引擎。"; v && e -> "已安裝，不用上網也可以發聲和檢查說話。"; else -> "未安裝完成。" }, 18.sp, FontWeight.Bold)
            if (Offline.status.isNotBlank()) T(Offline.status, 18.sp, color = Pal.muted)
            if (Offline.native && !(v && e) && !Offline.busy) Box(Modifier.width(360.dp)) { Btn("下載（約 270 MB，只需一次）", height = 56.dp, size = 20.sp) { Offline.ensure(st) } }

            Section("Windows 粵語聲音（不用金鑰，比離線聲音清楚）")
            val wv = app.sound.windowsVoiceName
            T(when { wv != null -> "已安裝：" + app.sound.windowsVoices.joinToString("、") { it.name + if (it.male) "（男）" else "（女）" } + "。沒有金鑰時會用這個聲音。"; !app.sound.windowsVoiceChecked -> "正在檢查……"; else -> "未安裝。" }, 18.sp, FontWeight.Bold)
            if (wv == null) T("安裝方法：Windows「設定」→「時間與語言」→「語言與地區」→「新增語言」→ 選「中文（香港特別行政區）」→ 勾選「文字轉語音」→ 安裝。完成後關掉再開啟本程式。", 18.sp, color = Pal.muted)
            else Box(Modifier.width(360.dp)) { Btn("試聽 Windows 聲音", height = 56.dp, size = 20.sp) { app.sound.say("你好，今日我哋一齊練習講嘢。") } }

            Section("照顧者錄音（用你自己的聲音讀詞語）")
            T("已錄：${app.sound.ownCount()} 個。在錄音頁開啟「練習中使用我的錄音」後，「說出名稱」裏錄齊的題目（問題、提示、答案都錄好）全題用你的聲音；未錄齊的題目全題用系統聲音，一題之內不會轉聲。", 18.sp, color = Pal.muted)
            Box(Modifier.width(360.dp)) { Btn("錄製詞語", height = 56.dp, size = 20.sp) { recording = true } }

            Section("圖片（換上你自己的相片）")
            T("圖片不清楚或不好看時，可以為該詞語換上你自己的相片。", 18.sp, color = Pal.muted)
            Box(Modifier.width(360.dp)) { Btn("更換詞語圖片", height = 56.dp, size = 20.sp) { picturesOpen = true } }

            Section("咪高峰")
            // 2026-12-24 ("收音不清楚"): choose the microphone and hear a test recording, to check his voice is picked up well.
            var mic by remember { mutableStateOf(st.microphone ?: "") }
            var test by remember { mutableStateOf("") }
            val scope = rememberCoroutineScope()
            val mics = remember { app.recorder.microphones() }
            (listOf("" to "Windows 預設") + mics.map { it to it }).forEach { (v, l) ->
                Box(Modifier.fillMaxWidth(0.8f).padding(bottom = 6.dp)) {
                    Btn(l, look = if (v == mic) Look.PRIMARY else Look.NORMAL, height = 48.dp, size = 18.sp) { mic = v; st.microphone = v.ifBlank { null }; app.recorder.microphone = v.ifBlank { null } }
                }
            }
            T("按「試錄」，請他說「蘋果」，然後會播放錄音。聲音應該清楚、不太細。如果太細：坐近咪高峰（約一個手掌距離）、減少背景聲音，或在 Windows「設定」→「系統」→「聲音」→ 輸入裝置 → 把「音量」調高。耳筒咪通常比手提電腦內置咪清楚。", 16.sp, color = Pal.muted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(360.dp)) { Btn("試錄（5 秒）", height = 56.dp, size = 20.sp) {
                    scope.launch {
                        test = "正在錄音，請說話……"
                        val pcm = withContext(Dispatchers.IO) { app.recorder.record(endSilenceMs = 1500, noSpeechMs = 5000, maxMs = 5000) }
                        val peak = app.recorder.lastPeak
                        test = when {
                            pcm == null -> "用不到這個咪高峰。"
                            !app.recorder.lastSpoke && peak < 0.02f -> "聽不到聲音。請檢查咪高峰是否接好，或選另一個。"
                            !app.recorder.lastSpoke || peak < 0.05f -> "聲音太細（${(peak * 100).toInt()}%）。請坐近一點或調高輸入音量。"
                            else -> "收音正常（最大音量 ${(peak * 100).toInt()}%）。"
                        }
                        if (pcm != null) app.sound.playPcm(pcm)
                    }
                } }
                Spacer(Modifier.width(16.dp)); T(test, 18.sp, FontWeight.Bold)
            }

            Section("語音檢查的標準")
            Choices(listOf("loose" to "寬鬆", "gentle" to "中等", "standard" to "嚴格"), strict) { strict = it; st.speechStrict = it }
            T("寬鬆：程式較少要他自己評分，聽到接近的讀音也會算對或差不多。", 16.sp, color = Pal.muted)

            Section("聲音")
            Choices(NeuralVoice.forLang(Lang.YUE).map { it.id to (if (it.id.contains("WanLung")) "男聲" else if (it.id.contains("HiuGaai")) "女聲二" else "女聲") }, voice) { voice = it; st.voiceId = it }
            key(voice) { T(app.sound.voiceNow(), 18.sp, FontWeight.Bold) }
            Box(Modifier.width(360.dp)) { Btn("試聽", height = 56.dp, size = 20.sp) { app.sound.say("你好，今日我哋一齊練習講嘢。") } }
            Spacer(Modifier.height(6.dp))
            Choices(listOf(0 to "正常", -10 to "稍慢", -20 to "慢", -30 to "很慢"), rate) { rate = it; st.voiceRate = it }

            Section("畫面")
            T("內容區闊度（由左邊起計）：${(width * 100).toInt()}%。他看得到右邊多一點時，可以慢慢加闊。", 18.sp)
            Choices(listOf(0.5f to "50%", 0.6f to "60%", 0.7f to "70%", 0.8f to "80%"), width) { width = it; st.contentWidth = it }
            Toggle("全螢幕", full) { full = it; st.fullScreen = it; onFullScreen(it) }
            Toggle("對錯顏色（對：綠色加剔；錯：紅色加交叉）", colours) { colours = it; st.colours = it; Pal.colours = it }
            Toggle("答對時「叮」一聲", chime) { chime = it; st.chime = it }
            Toggle("語音檢查（需要金鑰和咪高峰；關掉時由他自己評分）", speech) { speech = it; st.speechCheck = it }

            Section("數字和時間的程度（會按表現自動調整，也可在這裏直接設定）")
            for (k in srh.desk.NumKind.values()) {
                var lv by remember { mutableStateOf(st.level("num." + k.name, 1)) }
                T("${k.title}：第 $lv 級（${srh.desk.Tracker.levelName(k, lv)}）", 18.sp)
                Choices((1..srh.desk.NUM_MAX_LEVEL).map { it to "$it" }, lv) { lv = it; st.setLevel("num." + k.name, it)
                    st.append(listOf(srh.desk.LogLine.of("type" to "desk_skip", "at" to System.currentTimeMillis(), "kind" to k.name, "level" to it, "by" to "carer"))) }
                Spacer(Modifier.height(6.dp))
            }

            Section("找字的難度")
            Choices(listOf(1 to "容易", 2 to "中等", 3 to "較難"), naming) { naming = it; st.setLevel("naming", it) }

            ListenCarer(app)

            Section("資料")
            T("練習記錄：${st.logLines()} 條。資料夾：${st.dir.absolutePath}", 16.sp, color = Pal.muted)
            T("版本：${Pack.build}", 16.sp, color = Pal.muted)
            Spacer(Modifier.height(16.dp))
            Box(Modifier.width(360.dp)) { Btn("關閉程式", height = 56.dp, size = 20.sp) { close() } }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable private fun Section(s: String) { Spacer(Modifier.height(20.dp)); T(s, 22.sp, FontWeight.Bold); Spacer(Modifier.height(6.dp)) }

@Composable private fun <V> Choices(opts: List<Pair<V, String>>, cur: V, pick: (V) -> Unit) {
    Row { opts.forEach { (v, l) -> Box(Modifier.width(150.dp).padding(end = 10.dp)) { Btn(l, look = if (v == cur) Look.PRIMARY else Look.NORMAL, height = 52.dp, size = 20.sp) { pick(v) } } } }
}

@Composable private fun Toggle(label: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Switch(on, set); Spacer(Modifier.width(14.dp)); T(label, 20.sp)
    }
}
