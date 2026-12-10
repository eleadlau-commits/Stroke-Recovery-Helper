package com.srh.helper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import srh.core.*

/**
 * PROTOTYPE HARNESS, not the patient UI. It lets the carer or developer type what the person said and see how the
 * Kotlin engine classifies it. Not yet built or run in Android Studio. The real screens follow the design v2 rules:
 * one task per screen, 64 dp targets, one-handed default, audio on every text, a stop-now button.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val clf = Classifier(Seed.lexicon())
        val words = listOf("apple", "dog", "cat", "kettle", "fork", "bus")
        setContent { MaterialTheme { Harness(clf, words) } }
    }
}

@Composable
private fun Harness(clf: Classifier, words: List<String>) {
    var index by remember { mutableIntStateOf(0) }
    var lang by remember { mutableStateOf(Lang.YUE) }
    var answer by remember { mutableStateOf("") }
    var jyutping by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf<String?>(null) }
    val target = words[index]
    val lex = remember { Seed.lexicon() }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(lex.lexemeFor(target, lang)?.canonical ?: target, fontSize = 40.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button({ lang = Lang.YUE }, Modifier.heightIn(min = 64.dp)) { Text("廣東話") }
            Button({ lang = Lang.EN }, Modifier.heightIn(min = 64.dp)) { Text("English") }
            Button({ index = (index + 1) % words.size; answer = ""; jyutping = ""; shown = null }, Modifier.heightIn(min = 64.dp)) { Text("Next") }
        }
        OutlinedTextField(answer, { answer = it }, Modifier.fillMaxWidth(), label = { Text("What was said / written") }, textStyle = androidx.compose.ui.text.TextStyle(fontSize = 22.sp))
        OutlinedTextField(jyutping, { jyutping = it }, Modifier.fillMaxWidth(), label = { Text("Jyutping heard (optional)") })
        Button({
            val r = clf.classify(Task(target, lang), Response(answer, jyutping.ifBlank { null }, source = InputSource.CARER, modality = Modality.SPEECH))
            val s = Policy.support(r, lang)
            shown = "${r.primary} (${r.credit}) → next: ${s.exercise}, cue ${s.cue}" + if (r.needsConfirmation) "\nCarer should confirm" else ""
        }, Modifier.fillMaxWidth().heightIn(min = 64.dp)) { Text("Check", fontSize = 22.sp) }
        shown?.let { Text(it, fontSize = 20.sp) }
    }
}
