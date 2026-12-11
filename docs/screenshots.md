# Screenshots

Every screen of the app is rendered on the JVM (Robolectric with native graphics, captured by [Roborazzi](https://github.com/takahirom/roborazzi)), so layout problems show up before a build reaches a phone.

## What is captured
- A small phone: **360 x 640 dp** (xhdpi), at **font scale 1.0 and 1.3**.
- Patient screens in **Cantonese and English** (`yue`, `en`, `yue-fs130`, `en-fs130`): Who, Home (first run and normal), the activity groups, Today's in-between screen, Done, Match, Say it (first item, praise, naming, hints, Show me), Say it with the carer present, Yes/No, Together, Repeat, Phrases, Read aloud, Build the word, Talk board, Photo chat, Talk and Describe (online), PACE, Games today, the Games hub, the self-cue card stages and the first screen of every game.
- Carer screens in **English and Chinese** (`en`, `zh`, `en-fs130`, `zh-fs130`), most with a few weeks of made-up practice in the log: Dashboard (empty and with data), Library (and a category filter), Add word, Check-in, a check-in session, every Progress tab (including Maps), every Settings page, Profile, Games, Online/Azure, Backup, How to use, Credits, the speech recognition dialog, the placement assessment (intro, the first step of each part, the end). The first screen is also rendered in the real app shell (MainActivity). Not rendered: the carer PIN dialog (an AlertDialog with a text field never goes idle under Robolectric) and the "Who is this" game (needs two carer photos of people).

File names are `<screen>__<variant>.png`, for example `p11-say-1__yue-fs130.png` (patient screens start with `p`, carer screens with `c`).

## Layout check
Each capture also runs an automatic check (`android/app/src/test/kotlin/com/srh/helper/ShotSupport.kt`, `Layout`). It writes `layout-report.txt` next to the images, one line per finding:

| Finding | Meaning |
|---|---|
| `TEXT CUT` | a text does not fit its box (cut off or ellipsised) |
| `OFF SCREEN` | a button or text outside a scrolling list reaches past the window |
| `CLIPPED` | a button or text outside a scrolling list is partly hidden by its parent |
| `KEY BUTTON` | Next, Skip, I got it, Done, Stop, ... is not fully visible without scrolling |
| `NEEDS SCROLL` | (patient) something tappable sits below the fold of a scrolling screen, which docs/design.md does not allow |
| `NOT RENDERED` | a screen could not be reached in the test (the reason follows) |

`OFF SCREEN` and `KEY BUTTON` findings on patient screens (shot names starting with `p`) fail the build (CI step "Layout gate", after the screenshots are published). Every other finding, and every finding on carer screens, is a warning: read it with the images.

## Where to find them
GitHub Actions (`.github/workflows/android-test-build.yml`) runs the screenshot tests after the APK has been built and published, and publishes a zip of all images plus `layout-report.txt` as a **release asset**:
- each pull request: release tag `screens-pr-<number>` (pre-release, replaced on every run),
- the main branch `claude/bilingual-classifier`: release tag `screens-latest`.

The same files are attached to the run as the workflow artifact `screens`, and the run summary shows how many images were made, any failing test and the layout findings. A screenshot failure never blocks the APK.

## Run them yourself
Android Studio terminal, from `android/`:

```
./gradlew :app:testDebugUnitTest
```

Images land in `android/app/build/outputs/roborazzi/`. One screen: `./gradlew :app:testDebugUnitTest --tests '*PatientShots.say*'`. (No Roborazzi Gradle plugin: the tests always record, so the APK build never depends on it.)

## Rule
**Every pull request that touches the UI gets its screenshots looked at before it is merged**: open `screens-pr-<number>`, look at the changed screens in all four variants (the font 1.3 ones first), and read `layout-report.txt`. A new screen needs a test in `PatientShots`, `CarerShots` or `AppShots`.

## Build identity
The APK carries which build it is: `versionCode` = the Actions run number, `versionName` = `0.1.<run number>`, and `BuildConfig.BUILD_ID` = the short commit (the PR head for pull requests) and the UTC build date. Builds from Android Studio say `0.1.0-local` and `local <date>`. Every CI build is signed with the same key, kept as the repository secrets `DEBUG_KEYSTORE_B64` (the keystore, base64) and `DEBUG_KEYSTORE_PASSWORD`, so a new test APK installs over the old one and keeps the patient's data. The key is never in the repository (an earlier committed key was retired on 11 Dec 2026). Without the secrets a build still works but is signed with a throwaway key.
