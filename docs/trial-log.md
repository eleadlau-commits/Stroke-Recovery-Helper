# Trial log fields (schema v2)

Every scored trial line in `attempts.jsonl` now carries these fields. Old lines (no `v`) still read; readers must treat missing fields as unknown.

| Field | Meaning |
|:--|:--|
| `v` | schema version (2) |
| `cueLevel` | cue-ladder step in force when answered: `NONE, SEMANTIC, CARRIER_PHRASE, FIRST_SYLLABLE/FIRST_SOUND, WRITTEN_FORM, MODEL`; `FEWER_OPTIONS` (Match repeat after a miss); `TILE_HINT` (Build) |
| `assist` | strongest help: `NONE` (alone), `CARER_PRESENT` (carer at screen, no help this trial), `PROMPTED` (hint, cue, fewer options), `MODELLED` (answer shown or said first: errorless copy, or a Match repeat right after a miss) |
| `carerPresent` | carer at the screen (Together, "Carer present" setting, or carer-scored) |
| `hint` | naming attempts only, when present: `SOUND_ALIKE` = a sound-alike first-sound cue (杯: 好似「背」, the same syllable in another tone) was shown on this try. Tone slips with it are counted apart from the tone share (docs/written-chinese.md) |
| `foils` | Match and placement pick/yes-no trials: wrong options, each `{fc, sem, snd, vis, src}` |

`sem` is 1 for the same item, 0.8 for an explicit relation, 0.6 for the same category, else 0 (from the lexicon). `snd` is Jyutping or phoneme similarity. `vis` is 1 for written look-alikes. `src` is `rules-v1`: provisional, to be replaced by norms (for example THINGS similarity) without changing the layout.

Covered: naming attempts (`attempt`), Match (`choice`), Build (`tiles`), placement items and span. Not yet: games (`game` lines; their options are picture cells without concept ids, so foil closeness needs concept ids on cells first) and read-aloud.
