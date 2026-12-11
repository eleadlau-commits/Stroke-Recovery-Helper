# Word-link network

`content/pack/network.tsv` holds 7,756 words and 25,471 typed, weighted links (1.2 MB, 0.3 MB gzipped). The 740 pack words keep their ids; the other 7,016 are new. It replaces nothing: the 220 hand-made links are inside it, marked `h`, and `pack.json` still carries them.

## What a link is
`a|b|type|strength|conf|src|grade` (a, b are line numbers in the concepts section, strength and conf are 0-99).
- **type**: goes_with, category, same_group, part_of, function, place, property, opposite, similar, action_object, cause_effect, sequence, related (untyped, near in meaning). Directed types read "a type b".
- **strength** 0-1: how strongly the two words belong together. It is a model score, NOT a human association count (see "Not built"). It blends ConceptNet and WordNet evidence with an embedding score calibrated on the 220 hand links against random same-area pairs (AUC 0.90), plus Claude's hand-written strengths.
- **conf** 0-1: how sure we are the link is real. Hand-made 0.95; links seen by several sources up to 0.92; links known from one source only 0.2-0.5; Claude-written ones at most 0.75 (0.60 when the vectors disagree).
- **src**: h hand-made, l Claude-written (in-session), c ConceptNet, w WordNet, e embedding. Several letters = agreement.
- **grade** 1-5 (5 hardest): from link strength (ranked, so grades spread evenly) and the rarer word's English frequency.

Words carry a **register**: P pack word (checked in earlier work), H written by Claude (Hong Kong everyday), S attested 3+ times in the HKCanCor spoken corpus, s attested 1-2 times, W only found in Chinese WordNet (written form, may sound unnatural spoken). `pictured` is 1 only for the 624 pack words with a verified picture. Words without a picture are used in text and audio tasks only.

## How it was built (`tools/network/`)
Everything is free for non-commercial use; licences are in `content/LICENSES.tsv`.
1. Words: English words with Zipf 3.0 or more that are dictionary forms in WordNet; the Chinese word is chosen from Chinese Open Wordnet candidates by agreement with the English vector (Numberbatch, multilingual), a small Mandarin to Cantonese substitution list (吃 to 食 and so on), HKCanCor attestation and how ordinary the word is. Traditional characters via OpenCC (HK variants); Jyutping by ToJyutping. One concept per Cantonese word.
2. Links: ConceptNet typed edges between our words (kept only where the vectors agree the senses match), WordNet hypernyms, parts, antonyms and small sibling groups of concrete words, embedding near neighbours, the 220 hand links, and about 5,800 Claude-written Cantonese associations for the 740 pack words (4 batches, strengths 1-9).
3. A single weak edge from one dictionary source is dropped unless the vectors back it. Word-family pairs (lonely/loneliness) are dropped. Each word keeps at most its 60 strongest links.
Rebuild: fetch ConceptNet assertions and Numberbatch 19.08 (S3 buckets `conceptnet.s3.amazonaws.com` and `s3.amazonaws.com/conceptnet`), run `extract_conceptnet.py` and `extract_numberbatch.py`, get WordNet and OMW 1.4 from nltk_data, then `python3 tools/network/build_network.py` (env vars `NETWORK_WORK`, `NLTK_DATA_DIR`, `COW_TAB`). Needs `nltk wordfreq pycantonese ToJyutping opencc-python-reimplemented numpy`.

## How the games use it
`Gen.make(LINK)` asks `PackContent.networkLink(level)` first (when `network.tsv` loaded): it picks a link of a clear type, with confidence 0.45 or more (or hand-made), whose grade suits the level (level 1: grades 1-2 ... level 6: 4-5); half the questions use pictures (pack words only), half are text-only. Wrong options are never linked to the cue; at level 2 and up one, at level 4 and up two, are words linked to the right answer (plausible but wrong). Written-only (W) words are kept out of questions until a native speaker checks them. `WordNetwork.neighbours(id)` gives strongest links for a word web or carer tools.

## Honest error rates (spot-check by Claude, not a native speaker or clinician)
- 100 random links from the non-Claude part (earlier build): about 11% clearly wrong, 4% right pair but wrong type, 15% doubtful. Most errors were word-sense slips (instrument 儀器 for the musical sense) and sibling links between loosely related words. A filter that drops single-source edges not backed by the vectors was added after the first, worse sample (about 19% wrong), and the 11% is from the sample after it.
- 60 random Claude-written links: about 3% wrong pair, 8% wrong type (property/place used loosely), none harmful.
- Cantonese word choice and Jyutping for the 5,357 non-pack words not written by Claude are unchecked by a native speaker; 4,370 are marked W (written form only).
- Strengths are not human frequencies. They order links sensibly (hand links score above random same-area pairs 90% of the time) but a 0.7 is not "70% of people say it".

## Not built / unreachable from the build environment
- **Small World of Words** (SWOW-EN, SWOW-ZH), the best human association strengths: smallworldofwords.org is blocked here, and the only GitHub copy of the English file lives in a repository this session was not allowed to read. Download `SWOW-EN.R100` and the Chinese file from the site yourself and add them: the build has a slot for it (src letter `s`) but it is not coded yet.
- **words.hk** and **Hugging Face** (other embedding models): blocked. ConceptNet Numberbatch fills the embedding role; words.hk would improve the spoken-form check and its licence has not been verified.
- **Chinese relations from Chinese WordNet**: only word lists are in OMW, no relations; ConceptNet zh edges are used instead.
- Pictures for the new words (ARASAAC is reachable; `tools/fetch_photos.py` could be extended) and audio for them.

## Typed or neutral prompts (hand check)
A link question says its type ("Where is it found?", "Which is the opposite?") only when `NetLink.typedOk`: hand-made links, or Claude-written links with confidence 0.75 or more. Every other link gets the neutral "Which one goes with it best?", and the slip line after Say it the neutral "a different word in the same area".
- Hand check (`content/src/network_checked.tsv`, 160 links with conf 0.75 or more, by Claude, provisional): **0 of the 93 links in the typed subset were wrong (0%, under the 10% bar)**, so the typed prompts stay. Of the 67 dictionary and embedding links in the same sample, 20 (30%) had the wrong type or direction; those stay neutral. `NetworkTest.typedLinksPassTheHandCheck` recomputes the figure and fails at 10% or more.
- In this build every link in the typed subset (220) is hand-made: Claude-only links (src `l` without `h`) top out at conf 0.74, so none of them reach 0.75. The older spot check of 60 Claude-only links (3% wrong pair, 8% wrong type) is above 10% combined, so they must not be raised to 0.75 without a new hand check.
- "Opposite" is asked and said only for hand-made links. The base build asked 鴨 (duck) "which is the opposite?" with the answer 雞 (chicken, pictured as a rooster): a ConceptNet antonym (conf 0.59) that pairs things that are merely different. `NetworkTest.oppositeOnlyFromHandMadeLinks` checks it.

## Distractor rules (added after play-testing)
A wrong option must not be able to be right. A wrong option is rejected if it is linked to the cue or the answer at any strength, shares a neighbour (link strength 0.4 or more) with either, or sits in a nearby cluster of the word vectors (96 clusters, `@clusters` matrix in network.tsv; closeness under 0.12 at levels 1-2, under 0.22 above). It must be the same kind as the answer (noun with noun, verb with verb), an everyday concrete thing when the answer is a noun (`concrete` column), never a number word or a rare or function word, and at levels 1-2 from a different WordNet domain than both cue and answer. Picture questions use only concrete pictured words. `NetworkTest.noWrongOptionCanAlsoBeRight` checks ~9,000 generated wrong options; its dump (`core/build/network_questions.txt`) was audited against the word vectors: median cosine to cue/answer 0.05, 99th percentile 0.25, none above 0.45 (true cue-answer pairs: median 0.40). The graph can only know about links that exist, so a pairing nobody linked can still slip through: judge by play-testing.
New columns in `@concepts`: `domain|cluster|concrete`.
