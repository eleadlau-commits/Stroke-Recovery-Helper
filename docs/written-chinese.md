# Written Chinese (書面語) and the carer language

## Patient side: how Cantonese is written
Carer Settings > Practice > **Written Chinese style**:
- **Written Chinese (書面語)**, the default: Standard Written Chinese in Traditional characters, as taught in Hong Kong (我想看電視, 我們, 不是).
- **Written Cantonese (口語)**: Cantonese written as spoken (我想睇電視, 我哋, 唔係).
- **Both**: written Chinese, with the spoken Cantonese underneath on the reading screens (Read aloud, stories, questions) where the two differ.

Only what is shown changes. The app holds spoken Cantonese everywhere; `srh.core.Written` converts at display time (`T.of`, `Cell.label`,
`Ctx.uiText`, `Ctx.shownWordOf`, and the package-level `Text` in `CarerUi.kt` for any other Chinese on patient screens). Audio always speaks the
Cantonese behind the text (`Written.spokenOf` in `Audio.play`); naming targets and the classifier are unchanged.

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
