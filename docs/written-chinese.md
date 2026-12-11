# Written Chinese (書面語) and the carer language

## Patient side: how Cantonese is written
Carer Settings > Practice > **Written Chinese style**:
- **Written Chinese (書面語)**, the default: Standard Written Chinese in Traditional characters, as taught in Hong Kong (我想看電視, 我們, 不是).
  Where a word or line is said aloud (naming, repeating, the talk board, games), the spoken Cantonese is shown under it.
- **Written Cantonese (口語)**: Cantonese written as spoken (我想睇電視, 我哋, 唔係). Only the spoken form is shown.
- **Both**: written Chinese, with the spoken Cantonese underneath where the two differ, on every screen, reading screens included.

The app holds spoken Cantonese everywhere; `srh.core.Written` converts at display time (`T.of`, `Cell.label`,
`Ctx.uiText`, `Ctx.shownFormOf` / `shownWordOf`, and the package-level `Text` in `CarerUi.kt` for any other Chinese on patient screens).

### What is said: the spoken word, in every style (referee, Dec 2026)
PR 55 made 書面語 say the written form everywhere (站 zaam6, 吃 hek3). The referee failed that: Hong Kong speakers say 食, 飲, 畀, 睇, 行路, 傾偈,
提子, 士多啤梨, 雪櫃, 鎖匙, 我好痛, 我想食嘢, 早晨, not 吃 hek3, 喝, 給, 看, 走路, 聊天, 葡萄, 草莓, 冰箱, 鑰匙, 我很痛, 我想吃東西, 早安. Naming and
repetition must train the spoken register. **Owner decision pending**; this is the recommended option:
- **Naming (Say it), Repeat, Match, Phrases, the talk board, the games, cues and carrier phrases (我想食＿＿)**: the target, its voice, its
  Jyutping and its model are always the spoken word (食 sik6), in every written style.
- **書面語 labels**: the written form is the main label (吃 hek3) and the spoken word with its Jyutping is the second line under it (食 sik6),
  as Both did already. Both is unchanged. 口語 shows only the spoken form.
- **Reading tasks** read the written form aloud under 書面語, because their target is reading the written text: Read aloud (words, phrases,
  approved sentences), the reading route in Say it (讀出嚟, 睇字), stories in the games (the story and its question, when shown), and writing
  (the word being written, 睡覺 not 瞓覺). There the written form is shown alone with its own Jyutping (吃 hek3, 我想看電視 hon3), the voice reads
  it, and the bundled clip is `audio/<id>.yue-swc.m4a`. Under Both and 口語 reading tasks say the spoken form, as before.
- **Scoring** accepts either reading everywhere (unchanged): the lexicon holds the written form with its Jyutping next to the spoken word
  (`Bank.lexicon`), and Read aloud accepts either reading (`ReadAligner.alignEither`).

**The switch** (one line): `Written.speechTarget` in `core/src/commonMain/kotlin/srh/core/Written.kt`. `SpeechTarget.SPOKEN` (above, the
default) or `SpeechTarget.SHOWN` (PR 55: under 書面語 everything says the written form, no spoken line). Everything else reads it:
`Written.readsWritten(reading)` (the voice reads the written form), `Written.showsSpokenLine(reading)` (a label carries the spoken line),
`Written.form(..., reading)` (`ShownForm`: shown line and Jyutping, spoken line and Jyutping, `voice` and `voiceJyutping`),
`Written.voiceOf(text, reading = ...)` (free text: `Audio.play`, `Ctx.sayText`), `Written.clipTag` (which bundled clip). In the app a reading task
passes `reading = true` to `Ctx.shownFormOf`, `Ctx.say`, `Ctx.sayText`, `ListenButton`, `WordRow` and `Audio.play`; everything else is spoken by default.
Tests: core `WrittenJyutpingTest` (under 書面語 "eat" names as 食 sik6 with `eat.yue.m4a`, labelled 吃 with 食 sik6 under it; a reading task reads
吃 hek3 and 我想看電視; Both and 口語 unchanged; the switch restores PR 55).

- Jyutping of written forms: `content/pack/written_jyutping.tsv`, made by `tools/written_forms.py` (ToJyutping, then the word-level entries of
  `content/src/jp_fixes.tsv` and `content/src/written_jp_fixes.tsv`). Core test `WrittenJyutpingTest` checks every written word and phrase has
  Jyutping that fits its characters (`chars_jyutping.tsv`, plus readings listed in the test).
- Voices, in order: the carer's own recording (per word, every style and task); the natural (Azure) voice of the text being said; the phone's
  voice of that text; the bundled placeholder voice: `audio/<id>.yue.m4a` (spoken) or, in a 書面語 reading task where the forms differ,
  `audio/<id>.yue-swc.m4a` (espeak-ng, written form, 106 clips).
- Download list (`Ctx.voiceTexts`, "Download voices"): the spoken form of every word, phrase, sentence, question, script turn and story; the
  written form only of what reading tasks read (every bank word and phrase, approved sentences, stories and their questions).
- A phrase can set its own written form where the rule would be wrong for it (`content/phrases.tsv` column 6: the board's 唔該 = "please" → 麻煩你,
  while 唔該 in a sentence stays 謝謝). A written form shared by two words (拎 and 揸 are both 拿) or sounding like another word is left out of
  the lexicon, so it never scores as the other word.
- Audit: `python3 -I tools/written_forms.py --audit <file>` lists every word, phrase, sentence, question, script turn, passage and passage question
  under each style with what is shown, what is said in naming and what is said in reading (with the voice source of each), and anything that does
  not match. Its `SPEECH_TARGET` mirrors the switch.
- Known gap: talk board cards and the right-answer tick show the written label alone under 書面語 and Both (the voice says the spoken phrase).

### First-sound cue for one-character words
A one-character word's first sound is the whole word, so the cue used to be its Jyutping onset (杯 bui1 → "b…"), which means nothing to a person
who does not read Jyutping. Now, on their own, the person gets a common character that sounds the same, said aloud and shown: 杯 → 好似「背」,
豬 → 好似「珠」 (`ItemCues.firstSound(..., carerPresent)`, `ItemCues.soundAlike`). With a carer (Together, or "carer present") the onset stays, as a
prompt for the carer to say. Table: `tools/gen_sound_alike.py` → `content/src/sound_alike.tsv` and `core/.../SoundAlikeData.kt`: the same syllable,
the same tone where a common one exists (else another tone), from the HKCanCor corpus (pycantonese) by frequency, read the same on its own
(`chars_jyutping.tsv`), never a one-character word of the library, no particles, nothing rude or unlucky, hand-checked (overrides in the script).
202 of 237 one-character words have one; the rest (靚 leng3, 腳 goek3, 熱 jit6 ...) keep the onset. Test: `ItemCuesTest`.

- **Read aloud**: the person reads the written form; reading the spoken form instead also counts (`ReadItem.spoken`, `ReadAligner.alignEither`),
  so 看 read as hon3 or as the colloquial 睇 tai2 are both right.
- **Finger writing**: in written Chinese a word is written in its standard form (瞓覺 → 睡覺). `assets/strokes.txt` now covers 791 characters
  (Make Me a Hanzi), every character of the library words in both styles except 4 rare Hong Kong ones (掟 梘 糭 踭).
- **佢**: 他 in pack stories, scripts and everyday questions (`T(..., person = true)`), 它 in game prompts about a pictured thing.
- **Unchecked**: the conversion is rule-based and Claude's draft, not a native teacher's. `python3 -I tools/swc_review.py` writes every
  converted line to `content/written-chinese-review.tsv` for review; a wrong line is fixed by adding it to `FIX_TABLE` in `Written.kt`.
  The existing "allow unchecked Cantonese wording" switch for word-meaning activities still applies in both styles.

## Carer side: English or Chinese
Settings > Account > **Carer language**: English or 中文 (Standard Written Chinese, Traditional, Hong Kong). It is independent of the patient's language.
- Text is in `assets/carer_zh.tsv` (English, tab, Chinese; `{}` = a value the app fills in). Any line not there stays English. DRAFT, needs a native check.
- Every plain `Text("...")` in the carer area goes through `CarerText.tr` (the package-level `Text` in `CarerUi.kt`, active under `LocalCarerUi`),
  so new carer screens are translated by adding their lines to the table, not by wrapping each call.
- `CarerText.lang` is Compose state, so switching redraws the whole screen at once. (It used to be a plain field, so each element only changed
  when something else made it redraw, such as a tap.)
- Android 13+ per-app language (Settings > Apps > Stroke Recovery Helper > Language, English or 中文（香港）) sets the same choice, and the
  in-app switch updates Android's setting. The activity handles the change itself (`configChanges`), so the app does not restart.
- Not translated yet: text drawn inside charts, numbers formatted in sentences built from several pieces, and PDF/CSV exports.
