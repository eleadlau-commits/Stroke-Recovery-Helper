# Written Chinese (書面語) and the carer language

## Patient side: how Cantonese is written
Carer Settings > Practice > **Written Chinese style**:
- **Written Chinese (書面語)**, the default: Standard Written Chinese in Traditional characters, as taught in Hong Kong (我想看電視, 我們, 不是).
  Whether the spoken Cantonese is shown under a word depends on "Voice under written Chinese" (below): with the default "Written form" the
  written form is shown alone and said as written.
- **Written Cantonese (口語)**: Cantonese written as spoken (我想睇電視, 我哋, 唔係). Only the spoken form is shown.
- **Both**: written Chinese, with the spoken Cantonese underneath where the two differ, on every screen, reading screens included.

The app holds spoken Cantonese everywhere; `srh.core.Written` converts at display time (`T.of`, `Cell.label`,
`Ctx.uiText`, `Ctx.shownFormOf` / `shownWordOf`, and the package-level `Text` in `CarerUi.kt` for any other Chinese on patient screens).

### What is said: carer setting "Voice under written Chinese" (owner's decision, 2026-12-11)
PR 55 made 書面語 say the written form everywhere (站 zaam6, 吃 hek3). The referee failed that: Hong Kong speakers say 食, 飲, 畀, 睇, 行路, 傾偈,
提子, 士多啤梨, 雪櫃, 鎖匙, 我好痛, 我想食嘢, 早晨, not 吃 hek3, 喝, 給, 看, 走路, 聊天, 葡萄, 草莓, 冰箱, 鑰匙, 我很痛, 我想吃東西, 早安, and
recommended "Split by task" below. **E decided on 2026-12-11 to make it a carer setting with "Written form" as the default.**

Carer Settings > Practice > **Voice under written Chinese**, right under the written style. It only applies under 書面語 and Both; under
口語 it is greyed out ("Only used with Written Chinese (書面語) or Both") and the voice always says the spoken word.
- **Written form** (default, PR 55): 書面語 words are said as written everywhere (站 zaam6, 吃 hek3), in naming, repeating, the talk board,
  games, cues and reading tasks. Under 書面語 the written form is shown alone with its own Jyutping; under Both the spoken line stays under it.
- **Split by task** (the referee's recommendation): naming (Say it), Repeat, Match, Phrases, the talk board, the games, cues and carrier
  phrases (我想食＿＿) say the spoken word (食 sik6); the label is the written form (吃 hek3) with the spoken word and its Jyutping under it.
  Reading tasks read the written form: Read aloud (words, phrases, approved sentences), the reading route in Say it (讀出嚟, 睇字), stories in
  the games (the story and its question, when shown) and writing (睡覺 not 瞓覺). Under 書面語 a reading task shows the written form alone.
- **Spoken form**: the voice always says the spoken word, in reading tasks too; the written text is only a label, with the spoken word and
  its Jyutping under it (Read aloud included).
- **Scoring** accepts either reading in every option: the lexicon holds the written form with its Jyutping next to the spoken word
  (`Bank.lexicon`), and Read aloud accepts either reading (`ReadAligner.alignEither`).
- **Bundled clip**: wherever the written form is said, `audio/<id>.yue-swc.m4a` (the written form); elsewhere `audio/<id>.yue.m4a`.

**Code.** `SpeechTarget` in `core/src/commonMain/kotlin/srh/core/Written.kt`: `SHOWN` (Written form), `SPLIT` (Split by task),
`ALWAYS_SPOKEN` (Spoken form). Saved as `Store.speechTarget` (pref `speechtarget`, in the backup keys), set with `Ctx.setSpeechTarget`.
`Written.speechTarget` reads `Written.speechTargetSetting`, which the app replaces with a Compose-state holder (`StateSetting` in Ui.kt), so
a change applies at once. Everything else reads it: `Written.readsWritten(reading)` (the voice reads the written form),
`Written.showsSpokenLine(reading)` (a label carries the spoken line), `Written.form(..., reading)` (`ShownForm`: shown line and Jyutping,
spoken line and Jyutping, `voice` and `voiceJyutping`), `Written.voiceOf(text, reading = ...)` (free text: `Audio.play`, `Ctx.sayText`),
`Written.clipTag` (which bundled clip). In the app a reading task passes `reading = true` to `Ctx.shownFormOf`, `Ctx.say`, `Ctx.sayText`,
`ListenButton`, `WordRow` and `Audio.play`; everything else is not a reading task by default.
Tests: core `WrittenJyutpingTest`: the default is Written form; each of the three options for "eat" (吃 hek3 / 食 sik6) and 站 / 企, naming
and reading; Both follows the setting; 口語 ignores it. Screenshots: `p11-say-eat-*` and `p11-say-stand-*` (default and `-split`), carer
`c07-settings-practice-*`.

- Jyutping of written forms: `content/pack/written_jyutping.tsv`, made by `tools/written_forms.py` (ToJyutping, then the word-level entries of
  `content/src/jp_fixes.tsv` and `content/src/written_jp_fixes.tsv`). Core test `WrittenJyutpingTest` checks every written word and phrase has
  Jyutping that fits its characters (`chars_jyutping.tsv`, plus readings listed in the test).
- Voices, in order: the carer's own recording (per word, every style and task); the natural (Azure) voice of the text being said; the phone's
  voice of that text; the bundled placeholder voice: `audio/<id>.yue.m4a` (spoken) or, where the written form is said and differs,
  `audio/<id>.yue-swc.m4a` (espeak-ng, written form, 106 clips).
- Download list (`Ctx.voiceTexts`, "Download voices") follows the setting: always the spoken form of every word, phrase, sentence, question,
  script turn and story. Under 書面語 or Both, also written forms: with **Written form** the written form of all of those; with **Split by
  task** only what reading tasks read (every bank word and phrase, approved sentences, stories and their questions); with **Spoken form** none.
  The Azure page recounts when the setting or the style changes.
- A phrase can set its own written form where the rule would be wrong for it (`content/phrases.tsv` column 6: the board's 唔該 = "please" → 麻煩你,
  while 唔該 in a sentence stays 謝謝). A written form shared by two words (拎 and 揸 are both 拿) or sounding like another word is left out of
  the lexicon, so it never scores as the other word.
- Audit: `python3 -I tools/written_forms.py --audit <file>` lists every word, phrase, sentence, question, script turn, passage and passage question
  under each style with what is shown, what is said in naming and what is said in reading (with the voice source of each), and anything that does
  not match. Its `SPEECH_TARGET` mirrors the setting (default `SHOWN`; `--target SPLIT` or `--target ALWAYS_SPOKEN` for the others).
- Known gap: with Split by task or Spoken form, talk board cards and the right-answer tick show the written label alone under 書面語 and
  Both (the voice says the spoken phrase).

### First-sound cue for one-character words
A one-character word's first sound is the whole word, so the cue used to be its Jyutping onset (杯 bui1 → "b…"), which means nothing to a person
who does not read Jyutping. Now, on their own, the person gets a near-neighbour said aloud and shown: a common character with the same onset and
rhyme in ANOTHER tone, 杯 bui1 → 好似「背」 bui3, 豬 zyu1 → 好似「住」 zyu6, 筆 bat1 → 好似「拔」 bat6 (`ItemCues.firstSound(..., carerPresent)`,
`ItemCues.soundAlike`). With a carer (Together, or "carer present") the onset stays, as a prompt for the carer to say.

- **Never an exact homophone.** The first version used the same tone where one existed: 106 of its 202 cues were exact homophones
  (筆 bat1 → 畢 bat1, 茶 caa4 → 查 caa4, 菜 coi3 → 賽 coi3). Said aloud they ARE the answer, so a person repeating one was logged as naming with
  light help, inflating progress and the hint-level data (referee, Dec 2026). Exact homophones are now dropped, not moved to the model step:
  a word with no different-tone near-neighbour falls back to the onset. A tone that is a normal merger of the target's (2~5, 4~6,
  `Rulings.mergedTones`) is never used either: the classifier would accept it as the word itself.
- **Table**: `python3 -I tools/gen_sound_alike.py` → `content/src/sound_alike.tsv` and `core/.../SoundAlikeData.kt`. Corpus pick: HKCanCor
  (pycantonese) by frequency (seen at least 5 times, main reading at least 60% of uses), read with that same tone on its own
  (`chars_jyutping.tsv`), never a one-character word of the library, no particles, nothing rude or unlucky; hand-checked, with overrides in the
  script (a kinder or clearer character: 星 → 勝 not 性, 矮 → 藝 not 危; none where the cue would be the word's own reading pronunciation:
  錢 cin2 read cin4 → not 前; 簿 袋 枱 糖 蛋 likewise).
- **Counts**: 179 of 237 one-character words have a different-tone cue; 58 fall back to the onset (靚 leng3, 腳 goek3, 熱 jit6, 門 mun4 ...).
- **Logged and kept out of the tone estimate.** An attempt on which the sound-alike was shown carries `"hint":"SOUND_ALIKE"` (`Attempt.hint`,
  also a `hint` column in the attempts CSV). Its tone slips may be the cue's tone copied, so the carer error profile counts them apart
  (`ErrorProfile.toneAfterSoundAlike`, shown as a note under the error groups) and leaves them out of the tone share and a word's top error;
  the maps never treat such a try as unaided (`WordTrial.soundAlike`), so they never reach the lesion profile.
- Tests: `ItemCuesTest.noFirstSoundSoundAlikeIsAnExactHomophone` (no cue has the target's Jyutping or a merged tone, every cue reads as
  listed), `ItemCuesTest.toneSlipAfterASoundAlikeIsLoggedAndCountedApart`.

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
