# Games module

Patient side: **Games** tile on the home screen opens a hub; one task per screen, no scores, no failure screens (a miss shows the answer and moves on). Carer side: **Games (on/off, progress)** in the carer area.

Code: `core/src/commonMain/kotlin/srh/games` (pure Kotlin, JVM-tested: `gradle :core:jvmTest`) and `android/.../Games.kt` (Compose, the only Android file; three one-line hooks in Patient.kt, MainActivity.kt, Carer.kt).

| Game | Domain | Levels 1 to 4 |
|---|---|---|
| Find them (SCAN) | attention | grid 3x4 to 6x7, 3 to 6 targets spread over both halves incl. both edge columns; level 3+ uses look-alikes; optional bold left bar |
| Memory pairs (PAIRS) | memory | 3, 4, 6, 8 pairs; level 1 shows the cards first |
| What fits (PATTERN) | patterns | AB, AAB/ABB, ABC, ABCD/AABB; gap moves from the end to anywhere |
| Odd one out (ODD) | patterns | picture vs shape, similar shapes, different group, near group |
| Which one is (CATEGORY) | semantic | 2 to 4 pictures, near categories at 3+ |
| What goes with it (LINK) | semantic | 27 cue/answer links (use, place, pair, part), far then near distractors |
| Word web (WEB) | semantic | 7 words x 3 links (use, place, goes-with), links accumulate on screen |
| Actions (ACTION) | verbs | 12 action pictures, picture-only options |
| Yes or no (YESNO) | language | picture, category, everyday facts, trickier facts |
| Follow instructions (FOLLOW) | language | 1, 2, 3 steps in order; level 4 within one category |
| Build a sentence (SENTENCE) | language | 2 to 7 word tiles, both languages |
| Everyday talk (SCRIPT) | language | 10 dim sum / phone / shop / bus / clinic exchanges, pick the reply |
| Put in order (STEPS) | daily life | 7 routines (tea, bus, hands, phone call...), 3 to 5 steps |
| Read the clock (CLOCK) | time | hours, halves, quarters, 5 minutes |
| Count money (MONEY) | money | 1 to 4 coins/notes, HKD or GBP (carer setting) |

Adaptive: 3 right in a row goes up a level, 2 misses in a row goes down; the level a session ended at is stored in the log (`gamelevel` events) and used next time. Events: `{"type":"game",...,"game","level","correct","latencyMs"}` (scanning adds left/right clearing times).

Provisional: all Cantonese text is the author's draft and needs a native check; pictures are emoji (older phones may show some as boxes); the content pack photos and audio are not wired in yet. Not yet built: jigsaw, copy-a-shape, mazes, finger tracing of characters, spatial sequence recall, remember-a-shopping-list, set-a-clock, family names with photos, sort-by-changing-rule.
