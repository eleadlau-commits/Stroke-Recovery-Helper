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
import srh.desk.NamingSession
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * The carer's own pictures (2026-12-26: "表達不太好不清楚同埋唔靚的圖片。可否讓我自己尋找影相加入？"). Every word, searchable; each row
 * shows its picture now. 選擇相片 picks a photo file on this computer (one taken with a phone and copied over, or one saved from the
 * web); 貼上 takes a picture copied to the clipboard (in a browser: right-click the picture, 複製圖片). 還原 goes back to the built-in
 * picture. A word that had no picture gets into the activities once it has one.
 */
@Composable fun CarerPictures(app: App, back: () -> Unit) {
    val words = remember { app.bank.words.filter { it.category !in setOf("social", "phrase") }.sortedWith(compareBy({ !Pack.hasPicture(it.id) }, { it.category }, { it.difficulty })) }
    var tick by remember { mutableStateOf(0) }
    var note by remember { mutableStateOf("") }
    Frame(app.store, "照顧者圖片", back, width = 0.8f) {
        T("為詞語換上更清楚的相片：按「選擇相片」揀電腦裏的相片檔，或者在瀏覽器的圖片上按右鍵「複製圖片」，再按「貼上」。相片最好只有一樣東西、背景簡單。", 18.sp, color = Pal.muted)
        Spacer(Modifier.height(8.dp))
        var query by remember { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it }, Modifier.width(360.dp), label = { T("搜尋詞語（中文或英文）", 16.sp) }, textStyle = txt(22.sp), singleLine = true)
            if (query.isNotEmpty()) { Spacer(Modifier.width(12.dp)); Act("清除") { query = "" } }
            Spacer(Modifier.width(16.dp)); T(note, 18.sp, FontWeight.Bold)
        }
        val q = query.trim().lowercase()
        val shown = if (q.isEmpty()) words else words.filter { b -> NamingSession.shownWord(b).contains(q) || b.yue.contains(q) || b.english.lowercase().contains(q) }
        Spacer(Modifier.height(6.dp))
        val listState = rememberLazyListState()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            androidx.compose.foundation.VerticalScrollbar(androidx.compose.foundation.rememberScrollbarAdapter(listState),
                Modifier.align(Alignment.CenterEnd).fillMaxHeight(), style = bigScrollbar())
            LazyColumn(Modifier.fillMaxSize().padding(end = 22.dp), state = listState) {
                items(shown, key = { it.id }) { b ->
                    val own = tick >= 0 && Pack.customPicture(b.id) != null
                    val has = tick >= 0 && Pack.hasPicture(b.id)
                    fun save(bytes: ByteArray?) {
                        note = if (bytes == null) "讀不到這張相片。" else runCatching {
                            org.jetbrains.skia.Image.makeFromEncoded(bytes)   // can the app show it?
                            File(Pack.customDir, "${b.id}.img").writeBytes(bytes); forgetPicture(b.id); tick++
                            "已更換「${NamingSession.shownWord(b)}」的圖片。"
                        }.getOrElse { "這個檔案不是相片，或格式不支援。" }
                    }
                    key(tick) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp)).background(if (own) Pal.soft else Pal.card).padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (has) Picture(b.id, 96.dp) else Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) { T("沒有圖片", 16.sp, color = Pal.muted) }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                T(NamingSession.shownWord(b), 26.sp, FontWeight.Bold)
                                T(if (own) "你的相片" else if (has) "程式的圖片" else "", 15.sp, color = Pal.muted)
                            }
                            Act("選擇相片") { save(pickImageFile()) }
                            Spacer(Modifier.width(8.dp))
                            Act("貼上") { save(clipboardImage()) }
                            if (own) { Spacer(Modifier.width(8.dp)); Act("還原") { File(Pack.customDir, "${b.id}.img").delete(); forgetPicture(b.id); tick++; note = "已還原。" } }
                        }
                    }
                }
            }
        }
    }
}

/** A photo file chosen in Windows' own open dialog (bytes), or null. Large files (over 20 MB) are refused. */
private fun pickImageFile(): ByteArray? {
    val d = java.awt.FileDialog(null as java.awt.Frame?, "選擇相片", java.awt.FileDialog.LOAD)
    d.file = "*.jpg;*.jpeg;*.png;*.webp;*.bmp;*.gif"
    d.isVisible = true
    val f = d.files.firstOrNull() ?: return null
    return f.takeIf { it.length() in 1..20_000_000 }?.readBytes()
}

/** A picture on the clipboard, as PNG bytes, or null. */
private fun clipboardImage(): ByteArray? {
    val cb = java.awt.Toolkit.getDefaultToolkit().systemClipboard
    if (runCatching { cb.isDataFlavorAvailable(java.awt.datatransfer.DataFlavor.imageFlavor) }.getOrDefault(false) != true) return null
    return runCatching {
    val img = cb.getData(java.awt.datatransfer.DataFlavor.imageFlavor) as java.awt.Image
    val bi = java.awt.image.BufferedImage(img.getWidth(null), img.getHeight(null), java.awt.image.BufferedImage.TYPE_INT_RGB)
    val g = bi.createGraphics(); g.color = java.awt.Color.WHITE; g.fillRect(0, 0, bi.width, bi.height); g.drawImage(img, 0, 0, null); g.dispose()
    ByteArrayOutputStream().also { javax.imageio.ImageIO.write(bi, "png", it) }.toByteArray()
    }.getOrNull()
}
