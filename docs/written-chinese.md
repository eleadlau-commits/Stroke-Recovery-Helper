# Written Chinese (書面語) and the carer language

## Patient side: how Cantonese is written
Carer Settings > Practice > **Written Chinese style**:
- **Written Chinese (書面語)**, the default: Standard Written Chinese in Traditional characters, as taught in Hong Kong (我想看電視, 我們, 不是).
- **Written Cantonese (口語)**: Cantonese written as spoken (我想睇電視, 我哋, 唔係).
- **Both**: written Chinese, with the spoken Cantonese underneath on the reading screens (Read aloud, stories, questions) where the two differ.

The app holds spoken Cantonese everywhere; `srh.core.Written` converts at display time (`T.of`, `Cell.label`,
`Ctx.uiText`, `Ctx.shownFormOf` / `shownWordOf`, and the package-level `Text` in `CarerUi.kt` for any other Chinese on patient screens).

### Text, Jyutping and voice always match (owner's ruling, Dec 2026)
E found 站 (stand) shown with kei5 and spoken as 企 under 書面語. The rule now:
- **書面語**: the shown text, its Jyutping **and** the voice are all the written form, read in Cantonese: 站 zaam6, 看書 hon3 syu1, 不是 bat1 si6.
- **口語**: the spoken form, its Jyutping and its voice: 企 kei5.
- **Both**: the written line with its own Jyutping, and under it the spoken line with its own Jyutping. **The voice reads the spoken form**, because
  that is the practice target (naming and repeating aim at the everyday spoken word); the written line is there to read along.
- How: `Written.form` gives the shown line, its Jyutping, the spoken line (Both) and the voice text; `Written.voiceOf` decides what free text the
  voice reads (`Audio.play`, `Ctx.sayText`). Jyutping of written forms: `content/pack/written_jyutping.tsv`, made by `tools/written_forms.py`
  (ToJyutping, then the word-level entries of `content/src/jp_fixes.tsv` and `content/src/written_jp_fixes.tsv`). Core test `WrittenJyutpingTest`
  checks every written word and phrase has Jyutping that fits its characters (`chars_jyutping.tsv`, plus readings listed in the test).
- Voices, in order: the carer's own recording; the natural (Azure) voice of the text the style reads (the download list holds both the spoken and
  the written form of every word, phrase, sentence, question, script turn and story); the phone's voice of that text; the bundled placeholder voice:
  `audio/<id>.yue.m4a` (spoken) or, under 書面語 where the forms differ, `audio/<id>.yue-swc.m4a` (espeak-ng, written form, 106 clips).
  A carer recording is per word, not per style: it plays in every style.
- A phrase can set its own written form where the rule would be wrong for it (`content/phrases.tsv` column 6: the board's 唔該 = "please" → 麻煩你,
  while 唔該 in a sentence stays 謝謝).
- Speech scoring accepts either: the lexicon holds the written form with its Jyutping next to the spoken word (`Bank.lexicon`), so saying 站 or 企
  is right for "stand" (in every style). A written form shared by two words (拎 and 揸 are both 拿) or sounding like another word is left out, so it
  never scores as the other word. Read aloud already accepts either reading (`ReadAligner.alignEither`).
- Audit: `python3 -I tools/written_forms.py --audit <file>` lists every word, phrase, sentence, question, script turn, passage and passage question
  under each style with its text, Jyutping, what the voice reads and from where, and anything that does not match.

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
