# Windows app (desktop/)

A second app, for Windows, fitted to one patient: right homonymous hemianopia, mild right-sided inattention, dyspraxia, stereognosis
problems, anomia, slow incomplete sentences, imprecise articulation (better when deliberate), and confusion about time, dates and number
(times tables still recited). Design proposal: https://claude.ai/artifact/EYPqcmAmLe7uvdf511cU5p

## Layout rules (every patient screen)
- Content column from the left edge, 60 % of the window by default (carer setting 50-80 %), then an orange **anchor line**. Nothing to read
  or press is ever right of it. Scanning is the one exception: its field widens with the level (55 % to 100 %), which is the training.
- Options are always **one column, top to bottom**, numbered 1-4, with "共 N 個選擇" above them.
- Vertical number line and (phase 2) vertical week; clock face marks its right half in the anchor colour.
- No scrolling on patient screens (the carer screen may scroll). Every screen must fit 1366 x 768: check the CI screenshots.
- Notebook Ink colours (docs/design.md); no red or green for right or wrong.

## Input (mouse, right hand)
Whole-row buttons at least 64-76 dp tall, act on release, repeated clicks within 0.4 s ignored, no drag, double-click, right-click or hover.
Keys as a second way: Space = main action, 1-4 = options, 0 = hint, Esc = back.

## Code
- `core/src/commonMain/kotlin/srh/desk/`: activity logic (Today/orientation, naming session and hint ladder, scanning, numbers and time),
  pure Kotlin, tested by `./gradlew :core:jvmTest --tests 'srh.desk.*'` (runs in the cloud container).
- `desktop/`: Compose Multiplatform shell. Needs Google's Maven repository, so it builds on GitHub Actions (windows-latest) or a PC,
  not in the cloud container. `./gradlew :desktop:run` runs it; `:desktop:packageMsi` makes the installer.
- Voices: Azure neural TTS as WAV, cached in `%APPDATA%\StrokeRecoveryHelper\voices`; without a key, the Windows zh-HK voice if installed.
  Speech check: Azure transcription judged by the shared `SpeechJudge` (gentle). Without a key he rates himself after hearing the word.
- Log: `%APPDATA%\StrokeRecoveryHelper\log.jsonl`, types `desk_today`, `desk_naming`, `desk_scan`, `desk_number`.
- CI: `.github/workflows/windows-build.yml`. Main branch publishes release `latest-windows-build` (StrokeRecoveryHelper-Windows.msi) and
  `windows-screens-latest`; pull requests publish `windows-screens-pr-<n>`.

## Phase 2 (planned)
Sentences (verb-centred, frames, everyday scripts), deliberate-speech pacing (one syllable per beat, record and compare), "feel and guess"
with the carer (stereognosis), vertical calendar and HK money, carer progress page. Phase 3: offline speech, reading modes, sharing the log
with the phone app.
