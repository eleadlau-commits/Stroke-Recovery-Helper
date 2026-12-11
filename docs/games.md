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

## Milestone 3: range and growth
- **Level caps raised to 6** for Find them, Memory pairs, Watch and tap, What fits, Odd one out, Which one is, Follow instructions, Read the clock, Count money, Writing, Day and date, Numbers and Read and answer. Examples: pairs go 3, 4, 6, 8, 10, 12; scanning grows to 7x9 with 10 look-alike targets; sequences go to 7 on a 4x4 board; patterns go to 6-step units; clock reading ends at exact minutes; instructions go to five steps among nine pictures.
- **Day and date (ORIENT):** uses the phone's date. Levels: day or month; season; yesterday, tomorrow, year; today's date, the day after or before; next Friday's date, days until; the date or day in N days, N days ago. Tested against independent date arithmetic.
- **Numbers (CALC):** counting, adding with pictures, add/subtract to 20, two-digit work, carrying and times tables, then word problems (more, change from a payment, bags of, sharing equally). Generated without end.
- **Read and answer (STORY):** generated stories from people, actions, objects and places. One sentence with pictures, then two people, one person doing two or three things, then four events. Questions: what, where, who, what first, did X (yes/no). From level 4 the story is hidden after Ready and can be read again.
- **Say what is happening (DESCRIBE):** open speech cannot be scored automatically, so the person (or carer) rates it: "I got it", "Nearly", "Not yet". Hints reveal who, then what, then where, then the sentence.
- **Gentle mode** (carer, Games page): every pick question shows the right answer and one other, for severe difficulty.
- **Shell accessibility:** audio-only hides written prompts and word labels and hides games whose answers are written (stories, dates, numbers, clock, money, sentences, writing, describe); tile sizes follow the tile-scale setting; bottom action rows mirror for left-handers; every tap goes through the tap guard.
- Not yet: open-ended role-plays with the phone listening (needs speech scoring), reading passages longer than four sentences, copy-a-shape, jigsaw, maze.

## Content pack 1.1 in the games
`PackContent` (core/srh/games/Pack.kt) reads `pack.json` with a small JSON reader (no library) and feeds: **What goes with it** (220 links, each with a prompt for its relation; distractors are never linked to the cue and never share the answer's group, so a spoon is not offered against a knife for a fork), **Answer questions** (yes/no, then who/what/where/why/how/when as a choice of answers; personal questions are left out), **Everyday talk** (reply choices from the 55 role-play scripts), **Read and answer** (the 16 passages with their questions, mixed with generated stories) and **Build a sentence** (130 sentences; Cantonese by character, English by word). Own generated content is the fallback when the pack is missing. Carer page: level start per game (+/-), writing script (patient's language, Chinese or English), gentle mode, currency and the left bar.

## Semantic therapy activities and hint ladders
Seven feature-based activities (Tell me about it, Which words fit, Which word, What belongs, Which go together, Who does what, Missing letter), feature questions in Odd one out, a hint ladder on every pick game and a longer naming cue ladder: see [semantic-therapy.md](semantic-therapy.md).
