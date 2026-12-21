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

## Numbers and time: levels, progress, lessons

- Five kinds (乘和除, 加和減, 比較大小, 直立數線, 認鐘), five levels each (`core/.../desk/Numbers.kt`, `Tracker.levelName`).
- `Tracker` (core) reads the log: a level goes up when 5 of the last 6 answers at it were right without a hint and the median time is
  under 25 s; it goes down when 3 of the last 4 were wrong. After a step down, only answers since then count. Every 4th task is one
  level easier (review). Practice is 10 tasks, the kinds in turn.
- `Tracker.insights` turns the log into plain sentences for the carer (carer screen, "進度"): level, recent accuracy, error patterns
  (mirror clock times, sum for product, reversed number line, right-side misses in scanning, words still missed).
- `Lessons` (core): seven taught lessons, one idea per step, read aloud, with a picture; three practice questions follow. The menu
  suggests a lesson when the last 6 answers of a kind were mostly wrong, and so does the end screen of a practice round.

## Phase 2 (planned)
Sentences (verb-centred, frames, everyday scripts), deliberate-speech pacing (one syllable per beat, record and compare), "feel and guess"
with the carer (stereognosis), vertical calendar and HK money, carer progress page. Phase 3: offline speech, reading modes, sharing the log
with the phone app.
