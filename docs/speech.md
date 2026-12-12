# Offline speech scoring

The app hears the patient's answer on the phone and scores it with the existing classifier. The offline check sends nothing anywhere. The app does have the INTERNET permission, used only by the optional online features the carer switches on (Azure speech checking and natural voices, Claude features; see docs/online.md); with those off, nothing leaves the phone.

## How it decides
Not "transcribe and hope". The recording goes through four gates (code in `core/src/commonMain/kotlin/srh/speech/`):

1. **Audio gate** (`AudioAnalyzer`): silent, too short, too quiet, clipped or noisy clips are never scored. Bad audio means "say it again", not "wrong".
2. **Two decoding passes** on the same model (as recorded; loudness-normalised and padded). Passes that disagree lower confidence a lot.
3. **Target verification** (`TargetVerifier`): the transcript is turned into Jyutping (word list first, then `content/chars_jyutping.tsv`) and compared by sound and tone with the target and with every other word in the bank. So a homophone character or a carrier phrase ("係蘋果") still counts, and "a different known word" is told apart from "not clear".
4. **Classifier** (`Classifier`, unchanged): error type and credit.

`SpeechJudge.judge(...)` returns a `SpeechOutcome` with a `route`:

| Route | Meaning | What the app does |
|---|---|---|
| ACCEPT | exact target, clean audio, passes agree | record RIGHT, no carer needed |
| CLOSE | clearly near (first syllable only, sound-alike) | record CLOSE, play the model |
| MISS | clearly another word, high confidence | record NOT_YET gently, show and play the model |
| SELF_RATE | cannot tell | play the model, patient or carer taps right / close / not yet |
| RETRY | unusable recording | ask again, not counted |
| NO_SPEECH | silence | record NO_ANSWER |

It fails safe: the speech engine's own language model often "repairs" a slip into the right word, so a sound error can look correct. ACCEPT therefore needs a clean recording and agreeing passes, and the engine can never produce a MISS by itself unless it heard another real word loud and clear. Tone and sound errors that the engine silently repairs are not detectable from speech alone; the carer's view and the repeated-attempt log still catch patterns. All thresholds are in `SpeechPolicy`, `AudioLimits` and `Rulings`, provisional until measured (below).

## Engine choice
**sherpa-onnx + SenseVoice-Small, Cantonese fine-tune (`sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09`, int8, about 226 MB).** Open source, runs fully offline through ONNX Runtime on any ARM phone, handles Cantonese and English in one model, and has a Kotlin API. Considered and not chosen: Whisper tiny/base (poor Cantonese; large is too big and slow), Paraformer (no Cantonese), Vosk (no good Cantonese model). Weak points: no per-word confidence (we build confidence from audio quality and pass agreement), trained mostly on adult typical speech, so dysarthric or very slow speech will do worse. That is why SELF_RATE exists and why the Speech check screen exists.

## Easiest setup (in the app)
1. Library: `./gradlew :app:fetchSherpaAar -PsherpaVersion=<version>` (best effort; if it fails, download the `.aar` by hand into `android/app/libs/`) and sync.
2. On the phone: carer Settings, **Data**, **Speech recognition**, **1. Download model** (opens the browser, about 150 MB), then **2. Import downloaded file** and pick the `.tar.bz2`. The app unpacks it itself. The model runs on the phone; recognition with it sends nothing.
3. **Say it** now shows a *Say it* microphone button. Clear results (ACCEPT, CLOSE, MISS) are recorded automatically as ASR-sourced; unsure ones show the word, play the model and the person rates themselves; no speech model means the same self-rating as before. With a carer present the carer's Right/Close/Not yet buttons stay as they are.

## Setup by hand (Windows, Android Studio)
1. **Library.** Download the sherpa-onnx Android `.aar` from the sherpa-onnx GitHub releases (file name like `sherpa-onnx-<version>.aar`, listed in the release assets or in the Android build docs on k2-fsa.github.io/sherpa/onnx/android) and put it in `android/app/libs/`. Sync Gradle. Without it the app still builds; Speech check says the engine is missing.
2. **Model.** Download `sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09.tar.bz2` from the sherpa-onnx `asr-models` release page and extract it (Windows 10+ `tar -xf file.tar.bz2` works). You need only `model.int8.onnx` and `tokens.txt`.
3. **Put the model on the phone** (either way):
   - USB debugging on: `adb push <folder-with-the-two-files> /sdcard/Android/data/com.srh.helper/files/models/sensevoice` (create the app once first so the folder exists), or
   - Copy the folder to the phone's storage and, in the **Speech check** app icon, tap *Import model from a folder*.
4. Open **Speech check**, pick a word, tap *Say it*. First use loads the model (a few seconds).

## Measuring it (do this before a patient relies on it)
There are no real Cantonese recordings in the build environment, so accuracy has not been measured. Use Speech check: say about 60 words yourself (some right, some deliberately close, some wrong, some in a noisy room), tapping what you really said each time. Then:

    adb pull /sdcard/Android/data/com.srh.helper/files/clips clips
    python tools/score_clips.py clips/clips.tsv

It reports, per route, how often it was right, the false-accept rate (said wrong or close but ACCEPTed) and the false-miss rate (said right but MISS), and the share sent to self-rating. Targets: false accept under 3%, false miss under 2%, SELF_RATE under 30% on clean audio. If it misses these, raise `SpeechPolicy.acceptMin` / `missMin` or switch more clips to SELF_RATE. For the real patient, record them saying words with a carer's labels the same way.

## For the screens (Say screen)
```kotlin
val speech = SpeechService(applicationContext, bank.lexicon())      // once
speech.warmUp()                                                      // when the Say screen opens
if (speech.status() == SpeechStatus.READY) speech.listen(Task(conceptId, lang), ctx, scope = null, cb = object : SpeechService.Callback {
    override fun onLevel(db: Double) { /* level bar */ }
    override fun onOutcome(o: SpeechOutcome, clip: srh.speech.Audio) {
        when (o.route) {
            Route.ACCEPT, Route.CLOSE, Route.MISS, Route.NO_SPEECH -> engine.record(o.verdict!!, o.classifier, o.transcript, o.jyutping, InputSource.ASR)
            Route.SELF_RATE -> { /* play the model; patient or carer taps right / close / not yet */ }
            Route.RETRY -> { /* "say it again", not counted */ }
        }
    }
})
```
`speech.stop()` is the Done button; `speech.cancel()` leaves the screen. RECORD_AUDIO must be granted first.

## Read aloud
Module `read` (patient) and `readtogether` (carer-led, with a detail panel). The patient sees a word, phrase or short sentence (Cantonese characters with Jyutping, or English), can hear it, and reads it. `ReadAloudJudge` (core, `srh/speech/ReadAloud.kt`) then:

- aligns what was heard with the written text unit by unit (a Chinese character or an English word): read as written, **slip** (same sound other tone in Cantonese, near spelling in English), another word, or missed, plus extra words;
- measures fluency from the audio alone: time to start, speed in characters or words per minute (pauses in or out), number and length of pauses of 0.4 s or more;
- uses the same confidence gate as word scoring. Unsure goes to self-rating (the person, or the carer in the together version); fluency is still logged.

The patient only ever sees the words read well shaded, then the model played for the rest, and "Try again" or "Next". No marks for errors, no numbers. The carer panel shows accuracy, speed, pauses and what was heard. Tone slips are only detectable when the recogniser writes a different-tone character, so a tone error that the engine silently repairs shows as correct.

Logging (`type:"read"` lines in `attempts.jsonl`): `concept, lang, text, units, ok, slip, sub, omit, ins, accuracy (measured by the phone only; null when rated or skipped), credit, source (ASR|SELF|CARER), rating, skipped, confidence, unitsPerMin, pauses, pauseMs, longestPauseMs, onsetMs, level, latencyMs`. `Progress.reading(lines)` gives one `ReadStat` per session: mean accuracy over measured readings only, counts of measured, rated and skipped readings, median speed and pauses per item. Ratings are never averaged with measured accuracy; a skipped (unusable) recording logs nothing but the skip. Difficulty steps up after two good readings in a row (0.8 or better) and down after two weak ones (under 0.5); the level is remembered per language.

## How strict the check is (carer setting, 2026-12-12)

Carer Settings > Data > "How strict is the speech check" (pref `speechstrict`, `SpeechStrictness` in core). The first real-phone test showed that the
original thresholds almost never accepted a right word: a single cloud reading with ordinary confidence (0.6 to 0.8) on phone-microphone
audio scored under the 0.7 accept line, and soft speech (under -38 dBFS) or a 12 dB SNR was asked again instead of being judged.

| | Gentle (default) | Standard | Strict (original) |
|---|---|---|---|
| Quiet or noisy clip | still recognised | still recognised | asked again |
| Too quiet below | -52 dBFS | -46 dBFS | -38 dBFS |
| Quality once words were recognised | at least 0.6 | at least 0.45 | as measured |
| Accept at confidence | 0.45 | 0.55 | 0.7 |
| Near miss, not another word (one syllable: same rhyme plus initial or tone; longer: similarity and one syllable exact) | similarity 0.5 and up = close | 0.6 and up = close | classifier NEAR only |
| Another bank word heard exactly | miss from confidence 0.3: "That sounded like 碗. Listen and try again" | miss from 0.45 | miss from 0.8, else self-rating |
| Wait for the first sound | 15 s | 15 s | 8 s |
| Pause that ends the answer | 2.5 s | 2 s | 2 s |

A different word heard exactly is still a miss, silence is still "no answer", and passes that disagree still go to self-rating.
