# Games module

Patient side: **Games** tile on the home screen opens a hub; one task per screen, no scores, no failure screens (a miss shows the answer and moves on). Carer side: **Games (on/off, progress)** in the carer area.

Code: `core/src/commonMain/kotlin/srh/games` (pure Kotlin, JVM-tested: `gradle :core:jvmTest`) and `android/.../Games.kt` (Compose, the only Android file; three one-line hooks in Patient.kt, MainActivity.kt, Carer.kt).

| Game | Domain | Levels 1 to 4 |
|---|---|---|
| Find them (SCAN) | attention | grid 3x4 to 6x7, 3 to 6 targets spread over both halves incl. both edge columns; level 3+ uses look-alikes; optional bold left bar |
| Who is this (FAMILY) | memory (people) | the carer's own photos of people (category people/family with a photo; hidden until two exist): photo to name, then name to photo; 2 to 4 choices |
| Shopping list (SHOPPING) | memory | look at 2, 3, 4, 5 items, press Ready, they disappear, pick them out of 4 to 9 in any order |
| Watch and tap (SEQUENCE) | memory | squares light up, repeat the order: 2x2 with 2 or 3, 3x3 with 4 or 5; a slip replays the pattern (logged once); both sides always used |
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
| Which clock (MATCHCLOCK) | time | a time in numbers, pick the matching clock face (same levels as Read the clock) |
| Count money (MONEY) | money | 1 to 4 coins/notes, HKD or GBP (carer setting) |

Adaptive: 3 right in a row goes up a level, 2 misses in a row goes down; the level a session ended at is stored in the log (`gamelevel` events) and used next time. Events: `{"type":"game",...,"game","level","correct","latencyMs"}` (scanning adds left/right clearing times).

Pictures: when every picture on a screen has a content-pack photo (`Content.pictureId` maps game keys to pack ids), the photos are used; otherwise all emoji, so a photo never stands out among emoji. People always use the carer's photos.

Provisional: all Cantonese text is the author's draft and needs a native check; pictures are emoji (older phones may show some as boxes); the content pack photos and audio are not wired in yet. Not yet built: jigsaw, copy-a-shape, mazes, finger tracing of characters, setting the hands of a clock by dragging, date and day orientation, sort-by-changing-rule.

## Writing (Writing game)
Finger tracing, stroke by stroke, for Traditional Chinese (written form of each word where it differs from speech) and English letters. Modes by level: 1 to 2 trace (full faint model, next stroke lit), 3 to 4 copy (faint model), 5 to 6 write from memory (model only on request, counted as help). Words get longer with level (8 to 60 strokes; 3 to 9 letters). Strokes are judged one at a time against the model's centre line (position, direction, length, all forgiving); any order is accepted (order slips are only logged); a stroke that does not fit is simply not kept, and after two tries the model stroke is filled in ("helped"); a word with many helps does not count as right, so the level eases. Logged as `game` events with mode, strokes, helps, fails, orderSlips.

Data: `android/app/src/main/assets/strokes.txt`, built by `tools/gen_strokes.py` from Make Me a Hanzi `graphics.txt` (Arphic Public License; derived from Arphic PL KaitiM GB and UKai). 422 characters cover the bank; five Cantonese-only characters (佢 咗 啲 攰 梘) have no stroke data, so words containing them are skipped. Credits: see content/LICENSES.tsv.
