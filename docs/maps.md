# Carer maps (Progress > Maps)

Four pictures of the practice log, each labelled on screen as an estimate, not a diagnosis. Core: `core/.../srh/maps/`; screen: `android/.../MapsUi.kt`.

**Gate rule** (`docs/semantic-map.md`): no state label or range for a single word or concept pair until the estimator passes its coverage check. Single words show raw recent results only; ranges are shown for regions (word-network domains) and only with at least 5 words and 15 clean tries. Helped tries (cue, model, fewer options) are left out of every estimate.

1. **Error profile**: fits an approximate semantic-phonological (SP) naming model (after Foygel and Dell 2000; `tools/maps/sp_grid.py` generates `SpTable.kt`) to each language's naming error mix. Gives meaning-to-word and word-to-sound strengths as fractions of typical, with 95% ranges, a plain reading, observed vs model shares, and a poor-fit warning. Needs 30 typed answers per language. Sound errors are used only when the log says whether the answer was a real word (new `realWord` field); other classes are not used. Not checked against Dell's published fits; typical weight fixed at 0.04 (about 96% correct in this network).
2. **Meaning map**: every tried word placed in 2D semantic space (classical MDS of the network's word-vector cluster similarities; words near their cluster, pulled toward linked clusters). Dot shapes show raw recent results (right lately, mixed, not right lately, tried once). Regions list counts and, with enough data, a region estimate and range, lowest first. Saying and understanding are kept apart.
3. **Word swaps**: which word was given or picked instead of which (naming: the classifier's matched concept, new `matched` field; pictures: the one picked), drawn on the map positions; solid when the two are linked in the word network, dashed when not.
4. **Two languages**: words tried at least twice in both languages sorted into four boxes (mostly right in both, one only, neither), a log odds of "same words hard in both" with a bootstrap range (20 paired words or more), and region estimates side by side.

Known limits: one person gives few data points; region estimates inherit the estimator's simulation results; the 2D map is a picture of the network, not of the patient; the SP model is an approximation and Cantonese sound errors depend on the classifier's real-word judgement.
