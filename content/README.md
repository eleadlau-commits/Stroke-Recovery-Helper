# Content pack v1.0.0

325 everyday items (food, drink, kitchen, household, clothes, body, people, places, nature, animals, transport, 40 actions and feelings), each with a Traditional Chinese word, Jyutping with tones, English word, category and group, Semantic Feature Analysis cues (function, location, property), difficulty 1 to 3, frequency, four kinds of distractor, a picture where one exists, and audio in both languages.

## Files
- `bank.tsv`, `phrases.tsv`: the original 127 words and 23 phrases (unchanged; the app generates `BankData.kt` from them).
- `src/new_items.tsv`, `src/features_existing.tsv`, `src/visual_pairs.tsv`: hand-written sources for the 198 added items, cue features for the original items, and look-alike pairs.
- `pack/bank_ext.tsv`: all 325 rows, same first 10 columns as `bank.tsv`, then `difficulty|freq_rank|distractors|picture|licence`. New rows come after the original 127, so probe positions are unchanged.
- `pack/pack.sqlite` (schema in `db/pack_schema.sql`) and `pack/pack.json`: the full pack. SQLite is the app format; JSON is for tools and review.
- `img/<id>.jpg` (480 px), `audio/<id>.yue.m4a` and `<id>.en.m4a` (mono AAC), `LICENSES.tsv` (`id|file|source|licence|author`).
- Total media about 8 MB, so it can ship in the APK or as a downloadable pack.

## Rebuild
`pip install wordfreq cmudict pycantonese ToJyutping cairosvg pillow`, with `espeak-ng`, `ffmpeg` and `npm` installed, then `python3 -I tools/build_pack.py`. It is deterministic. `--no-media` rebuilds only the data files.
To replace illustrations with photos, run `python3 -I tools/fetch_photos.py` (needs api.arasaac.org and static.arasaac.org; ARASAAC pictograms are CC BY-NC-SA, non-commercial only), check `content/photo/review.html`, delete wrong hits, and rebuild. Photos always win over illustrations. A patient's own photos belong in the app's `personal_concept.own_photo_path`, not here.

## Known limits (please read)
- **Pictures:** 261 of 325 items have an OpenMoji illustration (CC BY-SA 4.0, credit "OpenMoji"). 64 items have none yet (mostly body parts, rooms, some foods and appliances); the app should leave them out of picture exercises until a picture is added. These are illustrations, not photos.
- **Audio is a robotic offline placeholder** (espeak-ng). Cantonese tones were checked against the Jyutping automatically, and 41 items fell back to a Jyutping-driven voice, but intelligibility has not been judged by a native speaker. A family member recording the words in their own voice would likely beat it for this patient.
- **Jyutping:** cross-checked against the ToJyutping library. 18 items differ (`jp_check = manual`), mostly colloquial readings the library does not use (媽媽 maa1 maa1, 袋 doi2). Needs a native speaker's look. All entries are my judgement, not a clinician's.
- **Difficulty and frequency are heuristics**: syllable count, English Zipf frequency (wordfreq) and token count in the HKCanCor spoken corpus (CC BY 4.0, small). Cantonese picture norms (Zhong et al. 2024) were not available offline, so no imageability scores. Replace `difficulty` with norms when obtained.
- **Distractors are computed**: semantic = same group first, then same category; phonological = Jyutping syllable overlap (Cantonese) or CMUdict onset/rhyme (English); visual pairs are 30 hand-picked; unrelated = seeded random from another category. Spot-check before relying on them.
- **SFA cues are English only** for now; Cantonese cue wording is a follow-up.
- **Sets:** `baseline`, `probe_a`, `probe_b` (40 each, disjoint, concrete picturable nouns spread over categories and difficulty, same ids for both languages). Probes must never be trained or shown with feedback.
