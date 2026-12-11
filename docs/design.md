# Design system: "Notebook Ink"

**Read this before adding or changing any patient-facing screen.** Every thread follows it, so new screens look and behave like the rest. If a rule here blocks you, ask for a change to this doc instead of working around it. Mock-ups and the referee's reasoning: https://claude.ai/artifact/2AUSPFfdPZ6ScYiRDk1SPD (Notebook family), https://claude.ai/artifact/DY2HBHjeaMYfjfDyQiQUAY and https://claude.ai/artifact/9uQ5NkPKFryZ5axjvaxPBH (earlier rounds).

## Idea
A well-set paper notebook that talks back. Calm, adult, high contrast, one task per screen. Pen-and-paper is the benchmark: the screen must be at least as clear as a good printed page, then add what paper cannot do (sound, adapting, memory).

## Where the code is
`Design.kt` (palette `Pal`, fonts, line icons, `Drift`), `Ui.kt` (theme and shared components). Do not define colours, fonts or icon paths in a screen file.

## Tokens (`Pal`)
Paper `#F8F7F3`, card white, hairline `#CBD3E6`, ink navy `#1B2B5B` (14:1), muted `#46517A` (6:1), accent = ink navy, soft accent `#E6EAF5`. Tile tints (clay, sage, plum) are kept only for the carer area and legacy chips; the patient home no longer uses them. Light "Graphite" alternate (`#F3F5F7` paper, `#1F2933` ink) is planned as a setting.

## Type
Atkinson Hyperlegible Next (Latin); Chinese uses the phone's Noto Sans CJK (sans, never serif: thin strokes hurt low vision and writing practice). The target word 50 to 54 sp bold. Controls 26 sp semibold. **No secondary text under 16 sp** on patient screens (dates, captions, jyutping). Line height 1.3 em.

## Components (use these, do not build your own)
- `BigButton` (primary and soft), `ChipButton`, `PicTap`, `Pic` (every picture on one tile: photo, pack illustration or emoji fallback), `Dots`, `TopBar`, `CalmCheck`, `DoneScreen`.
- Lists and menus: `PagedGrid` + `PagedNav`: fixed pages (4 per page; 6 on the Games hub), **Back and Next together and centred** (field loss or neglect must not hide one), 88x72 dp targets. **No hidden scrolling and no sideways rows on patient screens.** A screen that overflows is a bug: shrink content or page it.
- Icons: `LineIcon` only (1.8 stroke, 24 grid). Add a path to `iconPaths`. **No emoji as interface elements.** Emoji appear only as a picture fallback inside `Pic`.
- Home tiles are index cards: ink top edge, icon and label left-aligned. Tile order never implies priority except by the placement result (`Store.homeFocus`).

## Colour rules
Content colour: `PatientTheme` provides `LocalContentColor = ink` and a text style with **no colour** (a colour there overrides every Button and Surface and made white-on-navy labels dark). Any Surface or Button with a dark background must set its own `contentColor` (white); dark text on a dark fill is a bug.
No red and no green for right or wrong, anywhere. Never colour as the only cue (colour-vision deficiency): icon plus label always. Text contrast 4.5:1 minimum, aim for 7:1 on patient text. Gold or yellow is never text and never the only cue. Pictures are always shown in full colour.

## Motion and feedback
- Press: a 3 dp accent outline appears at once and stays about 300 ms, with a slight dip and a light haptic tick (repeat-tap and tremor friendly).
- Praise and finish: `CalmCheck` (draws in once). No stars or bursts.
- **Right answer** (every activity that takes an answer: Say it, Repeat, Read aloud, Match, Yes/No, Build, the games; not placement): `RightMark` (Ui.kt), a big `CalmCheck`, the word and the praise, held about 1.2 s, with a soft two-tone chime (`assets/sfx/ding.ogg`, about 300 ms, quiet; made by `tools/gen_chime.py`, played through SoundPool so it never stops the voice). "Nearly": a quieter mark and a softer single tone (`near.ogg`). A miss: no sound, a speaker and "Listen again".
- Playing: a control that plays a word shows it while the sound lasts (`SpeakButton`: filled, white on ink, "播放緊 / Playing"; talk board cards: a static 3 dp ink outline and a speaker), then returns to normal. No glow, no pulse.
- **One-shot motion only**, except the home Drift below. No looping glow, pulse or flashing; nothing faster than 3 Hz. All motion respects the phone's remove-animations setting (`reduceMotion()`).
- **Drift** (home screen only): the background gradient moves very slowly. Rules from the referee: pale stops within 2 to 3 lightness points, text always on solid cards, full cycle at least 120 s (peak under 8 px/s), pauses on any touch and for 60 s after, off with reduce-motion, off when the carer switches "Still background" on. Never on exercise, feedback, Talk, Read or dashboard screens.
- **Gentle cue**: once per home visit, after 10 s with no touch, one soft ring around Today; cancelled by any touch; under reduce-motion a static 3 dp outline instead. Never the only prompt, never inside an exercise.
- Sound cues: soft and short, one shot, never looped. **The right-answer chime is ON by default: owner's decision (E, Dec 2026, after phone testing: "when he gets it right there should be confirmations ... maybe just a sound of ding").** Carer Settings > Patient screen: "Sounds: ding on right answers" (on) and "Spoken praise" (off; when on, the voice says 好叻 / Well done after the chime). Nothing plays on a miss.

## Navigation
Home: greeting and date, Today (with a four-stop route that fills as activities finish, regardless of right or wrong: no streaks, no empty-day marks), four tiles. Lists page, they do not scroll. Placement result may reorder (`homeFocus`).

## Optional modes (planned, not built)
Task colour worlds (a band and accent per task family, neutral surface, maximum four, none inside a task), a monochrome off-black on off-white mode (good for scanning and reading, never forced on naming or Talk), Evening dark (follows system, offered as a setting), Wayfinding high-contrast theme. Referee notes are in the mock-up pages above.

## Checklist for a new screen
1. One task. Shared components only. 2. No emoji chrome, no red or green. 3. Nothing scrolls or overflows at 360x640 dp and at large font scale. 4. Targets at least 72 dp tall for primary actions. 5. Secondary text 16 sp or more. 6. Pictures via `Pic`. 7. Every word has audio. 8. Stop always reachable. 9. Motion one-shot and reduce-motion safe. 10. Test with the emulator at font scale 1.3.

## Carer area
Same system in a cool grey shell: `CarerTheme` (surface containers set so nothing turns Material lilac), bottom navigation with `LineIcon` only, all text 16 sp minimum, sparklines 5 px with a round end dot. Carer rows use line icons wherever one exists. **No streaks anywhere** (patient or carer): show days this week, not a chain.

## Known gaps
Carer area keeps its own grey theme. Some practice screens keep a vertical-scroll fallback. Cantonese line height untested on a device. Items with no pack picture still use an emoji fallback.
