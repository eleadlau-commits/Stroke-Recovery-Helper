# Architecture: plug-in modules

Everything runs on the phone and works fully offline. An optional online layer (`online/` module, off by default, see `docs/online.md`) is the only code that can use the network. Pure Kotlin core (JVM-tested, reusable on iOS later) plus a thin Android shell.

```
core/ (pure Kotlin)                              android/ (Compose shell)
  Model, Lexicon, Jyutping, Classifier             MainActivity   shell: routes, themes, mic + photo + camera launchers
  Policy, Rulings                                  Modules.kt     activity registry (the plug-in point)
  SessionEngine, ChoiceEngine, TileEngine          Patient.kt     patient activities (Match, Say, Repeat, Build, Board, Together, Chat)
  Bank, BankData                                   Carer.kt       carer area (library, check-ins, progress, backup)
  Progress (log reader)                            Store.kt       storage, assets, photos, backup zip
  srh.speech (SpeechJudge, Recognizer)             Audio.kt, speech/  playback, recording, on-device recogniser
```

## 1. App shell and modes
Three ways to use it, one app: **Patient** (default, no setup, no management, no scores), **Together** (carer and patient at one screen; carer coaching strip, carer-rated results), **Carer area** (long-press the lock: library, check-ins, progress, backup). The shell only knows `Screen.Home | Play(moduleId, lang) | Carer | Check`.

## 2. Activity plug-in interface (`Modules.kt`)
```kotlin
interface ActivityModule { val id: String; val icon: String; val titleKey: String; val onHome: Boolean
    @Composable fun Run(env: Env, lang: Lang, onExit: () -> Unit) }
```
Add an activity: write a composable that takes `Ctx` (bank, lexicon, classifier, store, audio), build or reuse an engine from core, log through the engine (`drainLog()` then `store.append(lines)`), add one line to `Modules.all`. Rules: one task per screen; no "wrong" feedback, no red or green; dots not scores; picture on a plain background; every word has audio; Stop always available. A together variant is a module that passes `together = true` (carer coaching text, carer verdicts, `InputSource.CARER`). Engine contract for a new exercise: `current()`, an answer call, `finished`, `drainLog()` returning JSON lines `{"type":..., "session":..., "concept":..., "lang":..., "at":..., ...}`; `Progress` reads these lines, so new types need a reader there to show in the carer's Progress.

## 3. Content pack (`content/`)
`pack/bank_ext.tsv` (id, category, English, Cantonese, Jyutping, written form, emoji, cue use yue/en, loanword, difficulty, frequency, distractor ids, picture, licence), `img/<id>.jpg`, `audio/<id>.<yue|en>.m4a`, `pack.json` (sets: baseline, probe_a, probe_b), `phrases.tsv`. Bundled into the APK by the Gradle `copyPack` task. Probe words are never practised. Items with no picture and no emoji are left out of practice. Carer-added words (ids `c_...`) are stored on the phone and merge into the same bank. Each check-in logs its word-list version (`"set":"BASELINE:1:<hash>"`, `CheckSets.version`): when a content fix swaps a word in a list (PR 48: son to teacher), check-ins on the same list are compared on the words both used only (`CheckSets.shared`, `Check.vs`, the carer Check-ins tab and `Progress.change`).

## 4. Speech scoring (`core/.../speech`, `android/.../speech`)
`SpeechScorer.recognise(pcm, lang, expected)` returns a hypothesis; `SpeechJudge` routes it through the same `Classifier` to ACCEPT, CLOSE, MISS, SELF_RATE, RETRY or NO_SPEECH. Results enter `SessionEngine.record(..., InputSource.ASR)` and are always confirmable. Not yet wired into Say; manual buttons stay as the fallback. Read-aloud (`read`, `readtogether` modules) scores a spoken reading against written text word by word and measures speed and pauses; see `docs/speech.md`.

## 5. Learner model and scheduler
Today: `Policy` (cue ladder, ratings), `Progress.words` (needs-practice flag from the last five tries), `Ctx.pick` (weak words first, favourites, then a spread), Match level remembered per language, check-ins on baseline and probe words with a change threshold. Next: proper spaced intervals per word and language from `Policy.rating`, difficulty from the pack's `difficulty` field, and distractors from the pack's lists. Keep it behind `Ctx.pick` so activities do not change.

## 6. Carer library
Search, category chips, whole-category switch, starred priority words, gallery and camera photos, own voice per language, add/edit/delete own words with suggested Jyutping (`CharPron`). Voice priority: own recording, then bundled voice, then phone TTS.

## 6b. Optional online layer
`online/` (pure Kotlin, depends on `core`, never the reverse). Every call goes through `Gateway`, which refuses unless the carer switched the feature on and added a key, removes names, enforces a monthly cap and writes an audit line. Features: scored conversation, picture description, advisory semantic judging, content generation (engine), plain-language summary. See `docs/online.md`.

## 7. Storage and backup
Append-only `attempts.jsonl` (never overwritten), SharedPreferences for settings and carer words, photos and recordings in app storage. **Backup** writes one zip (settings, custom words, photos, voices, log); **Restore** reads it. A later move to SQLite/SQLDelight with encryption is planned (`db/schema.sql`); the zip format is the stable external interface.

## Tests
`gradle :core:jvmTest` (about 60 tests: classifier cases, session modes, matching, tiles, bank, whole pack). The Android shell is only checked by building it in Android Studio.
