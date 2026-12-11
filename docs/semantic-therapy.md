# Semantic therapy activities and hint ladders

Built from the principles behind E's therapist's worksheets (not copies of the sheets). Design brief and the referee's verdicts (PASS with required changes) are in the project files: `design/semantic-therapy-activities-brief.md`.

## Activities (Games hub, "Words and meaning")
| Game | Principle | Levels |
|---|---|---|
| Tell me about it (DESCRIBE_IT) | Semantic feature analysis: group, use, place, looks, goes with, parts, then the name | 1-2 choose the feature (feature matching); 3-4 say it out loud, then rate (production tier); name last |
| Which words fit (FEATURES) | Feature verification and selection | 1 "Is it ...?" yes/no; 2-4 pick every word that fits among verified-false ones (4: false ones from the same features, the confusable kind) |
| Which word (WORDMATCH) | Semantic distractor contrast with nuance | name among its place, use, group, part, a sibling; any slip gets the exact difference ("kitchen is where you find it; its name is wok") |
| What belongs (GROUP) | Categorisation, then generative naming | pick all members among verified non-members (3+: non-members from a parent group); then "name more" counted by taps, model on request |
| Which go together (TOGETHER) | Semantic relatedness, then explain why | 3 items sharing 2+ features with the centre vs unrelated ones (3+: one decoy sharing 1); "say why" rated, reasons on request |
| Odd one out (ODD, extended) | Odd one out with the reason | levels 2+ mix in feature-set questions: pictures only at 2, with words from 3, near groups from 4; "say why" rated |
| Who does what (VERBS) | Verb networks (VNeST style) | who, to what, with what, where, then the action word |
| Missing letter (MISSING) | Orthographic support | English letter (last, first, then middle; vowel against vowel later), Cantonese character; wrong choices never make another word |

Naming (Say it) uses the same data: the cue ladder is now group, use, place, carrier phrase, first sound (English) or first syllable (Cantonese), word choice of three, written word, model. Steps with no content are skipped. Each word starts one step below the cue it needed last time (help fades over sessions); baseline and probes get no cues. A choice-cue answer is logged with cue CHOICE (recognition, not naming). After a heard slip, the screen shows the exact difference when the feature set knows both words.

## Hint ladders (all pick games)
One engine (`PickEngine.hint()`): each tap gives the next, stronger step; the step reached is logged (`"hints"`), and `"fewer"` records how many options were removed (fewer options raise the chance of a lucky tap). Near-reveals (highlight, the group as a question) sit second to last; the last step shows the answer and is logged as not correct. Levels go up only on unaided successes; they go down after two misses or two answers that needed one of the last two steps. Direction is a carer setting: AUTO (build up for language, start fully helped and fade for memory games), always build up, or always start helped. The Hint button is shown more strongly once after a carer-set wait (default 12 s); nothing moves on by itself. Spoken answers (say it, say why, name more) are logged as `gamerated` events (self or carer), never as accuracy.

## Data: `content/src/facets.txt`
62 items (54 nouns with pack pictures, 8 verbs), 247 terms. Every value is true (+), hand-verified false (-) or ambiguous (?); distractors come only from false values; ambiguous ones are never shown; parents close upwards (apple is fruit, so food). Polysemy is noted per item (pot = cooking pot). `python3 -I tools/gen_facets.py` checks the file (unknown keys, a distractor that is true or ambiguous directly or through a parent) and regenerates `core/.../FacetData.kt`; `FacetsTest` checks every generated question against the data.

**Provisional:** written by Claude, not a clinician. Cantonese wording has not been checked by a native speaker, so every row has `yue_ok = 0` and the Cantonese versions stay hidden from the patient until the carer turns on "allow wording not yet checked" (Games settings). Set `yue_ok` to 1 per row once checked.

## Not built yet (referee build order B to E)
Personal photos with carer-written features (top priority next), spaced retrieval within a session, cue coach for every activity, script cues, self-cueing card, scene description with feature prompts, copy-and-recall writing, reading as a self-cue, network-based nuance (needs 100+ links above confidence 0.75 hand-checked first), cross-language cues (log intrusions), phonological components analysis (needs speech scoring), barrier game, multiple exemplars, untrained probe sets and a timed fluency probe. Category priming before naming is deliberately not built (cumulative semantic interference); naming sets stay mixed.

## Phase B (personal items, spaced retrieval, carer coach, scripts)

- **Personal items as feature targets.** In Carer > Words, a word that is the carer's own or has their own photo gets a **Features** button. The carer taps what is true (group first, then use, place, looks, goes with, parts), with both languages shown, so that choice counts as the check. Stored as `facets` log lines (last one per word wins). Wrong options are inherited only where every built-in item of the chosen group has them hand-verified false, so a personal item never gets a guessed distractor. Personal items are picked first half of the time in Tell me about it, Which words fit and Which word, and they feed the naming hints.
- **Spaced retrieval.** In Say it practice, a new word named right with no help comes back after 3 more items, then after 6, before it is left for another day.
- **Carer coach.** With "Carer present" on, picture-choice activities show one quiet line telling the carer to wait 10 to 15 seconds and what the next hint will do.
- **Scripts.** From level 3, half the script questions ask the patient to say the reply out loud (self or carer rating, never scored as accuracy). Picked replies get staged hints: first words, fewer choices, highlight, answer.

## Phase C (verbs, scene description, self-cueing card)

- **Verb webs end with a sentence (VNeST).** After who, to what, with what and where, the person builds a sentence from one set ("A chef cooks rice."). Wrong choices are a verified-wrong object or agent and, from level 2, the roles swapped round ("Rice cooks a chef."). From level 3 they say the sentence (rated). Three verbs added (wash the dishes, cut, watch a film), 11 in all.
- **Scene description scaffolded by features.** Say what is happening now gives questions before words: who is it, what are they doing, what do they (verb), where are they, then "now say it all in one sentence". Only after those come the words, then the model sentence. Got it with no hint moves the level up; words or the model count as heavy help.
- **Self-cueing card.** In Say it, a card of four questions the person asks themselves (what group, what is it for, where is it, first sound). Tapping a step reads it aloud and is logged as `selfCues` on the attempt; it is not an app cue, so it never moves the cue ladder. The card fades: full card with words, then icons only after 5 words named with it and no app hint, then hidden behind a small "My card" link after 15.

## Phase D (copy and recall, reading route, network nuance, cross-language cue)

- **Copy and recall (CART), new game "Copy and recall".** Each word: copy it three times from the model, write it from memory, then say it (rated by the person or the carer). Copies are logged as `cartcopy`; only the from-memory step counts for the level. Uses the Writing script setting.
- **Reading route (carer switch in Settings).** For someone who reads better than they name: the first showing of a word in Say it has no automatic voice and asks them to read it out loud, and a "Read it" button shows the written word when stuck. That jumps the cue ladder to the written word and is logged as that cue, so it never counts as unaided naming.
- **Nuance lines from the word network.** After a heard slip outside the feature set, Say it explains the link from the network. A hand check of 160 links with confidence 0.75 or more (`content/src/network_checked.tsv`) found all 93 hand-made or Claude-written links right, but 30% of dictionary and embedding links had the wrong type or direction. So only hand-made or Claude-written links with confidence 0.75 or more get a typed sentence; every other link gets the neutral "a different word in the same area". "Opposite" is only said for hand-made links (docs/network.md, "Typed or neutral prompts").
- **Cross-language cue (carer switch in Settings).** The word in the other language becomes one step of the Say it ladder (after the first sound, before the choice), logged as its own cue kind `OTHER_LANGUAGE`, so it never inflates single-language scores. Every attempt now logs `"intrusion":true` when the answer (or the classifier's suggestion) was the word in the other language.

## Phase E (sounds of the word, get it across, multiple exemplars)

- **Sounds of the word (PCA), new game.** The sound-side twin of the feature activities: which picture starts with the same sound, which rhymes, how many beats, and in Cantonese at level 4 which has the same tone on the first syllable. Answers come from sound data (`content/src/pca.tsv`, built by `tools/gen_pca.py`: English from the CMU Pronouncing Dictionary, Cantonese from the pack's Jyutping), so every wrong choice is provably different on the part asked. Tone contrasts never use the common merger pairs (2/5, 3/6, 4/6). Level 4 uses the hard kind of wrong choice (same rhyme but a different start, or the other way round). From level 3 some items are said aloud and rated by the person or the carer; they are not scored until speech scoring can check sounds.
- **Get it across (PACE), Together only.** The person and the carer take turns to get a hidden picture across by any means; the other guesses. Logged as `pace` lines with the outcome (first try, after questions, not yet) and the ways used (said, gesture, drew, wrote, pointed, described). Only the person's turns count; it rates the message, never the word. Not in the games hub, only under Together.
- **Multiple exemplars.** In Say it, each new showing of a word cycles through its pictures (the carer's own photo, the bundled picture, the symbol), so the word is tied to the thing and not to one picture. Each showing is logged as an `exemplar` line. The errorless first showing keeps the best picture.
- **Not built, by the referee's ruling:** atypical-members-first ordering and priming before naming. Both are only to be run as planned experiments with a measured comparison, not as defaults. Category priming before naming stays off (cumulative semantic interference); blocks stay mixed.
