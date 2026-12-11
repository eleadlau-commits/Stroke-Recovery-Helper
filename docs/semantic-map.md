# Semantic map estimator (core, no UI)

Code: `core/src/commonMain/kotlin/srh/map/MapEstimator.kt`. Simulator and gate: `core/src/jvmTest/kotlin/srh/map/`. Design: the project's "Diagnostic backbone" design document (v2).

**Unit**: a concept pair (two concepts plus the relation), not a "link": a failed pair cannot be split into a damaged link versus a damaged concept.
**Wording** (decided): never "lost"; the state is "not available now". **Claims are cluster-first**; single pairs only after many clean tries. Research export is off by default and carer-only (not built yet). Norms from family volunteers are skipped for now: priors and foil closeness come from `rules-v1` and can be replaced later without changing the data layout.

## What it does
`MapEstimator.fit(trials, nowDay)` takes `PairTrial`s (pair, cluster, right/wrong, number of options, day, `Assist`) and returns per-pair and per-cluster estimates of the chance the person can use the pair on a fair try, with 95% ranges.
- Guess chance 1/options and a 5% slip are built in.
- Partial pooling: each pair's prior has the cluster's typical strength as its mean; the cluster means and the pooling tightness are averaged over a grid (not plugged in).
- Older trials count less (`tauDays`, default 45).
- Trials with help (`PROMPTED`, `MODELLED`) are counted but not used as evidence of unaided strength (needs the schema v2 `assist` field).
- **Labels are off by default** (`labelsEnabled = false`): every pair is `UNKNOWN` until the gate below is passed.

## Gate status: NOT PASSED
Run: `SRH_GATE=1 SRH_GATE_N=14 gradle :core:jvmTest --tests 'srh.map.*' --rerun` (writes `core/build/semantic-map-gate.txt`). 220 pairs, 22 clusters, 1,100 trials, 14 simulated patients per row. The generator differs from the estimator (logit-normal strengths, drift, fatigue, partly unflagged help).

| Scenario | Labelled | Labelled and correct | Pair ranges contain truth | Cluster ranges contain truth (lenient) | Pair width / cluster width |
|:--|:--|:--|:--|:--|:--|
| clustered | 24% | 19% | 91% | 100% | 0.50 / 0.36 |
| no clusters | 2% | 1% | 93% | 100% | 0.70 / 0.43 |
| drift | 22% | 15% | 86% | 99% | 0.52 / 0.36 |
| therapy trend | 28% | 22% | 83% | 96% | 0.49 / 0.36 |
| fatigue | 26% | 21% | 86% | 99% | 0.50 / 0.36 |
| carer help 20% (70% flagged) | 28% | 22% | 88% | 99% | 0.52 / 0.38 |
| all together | 35% | 24% | 76% | 93% | 0.51 / 0.39 |

Required before any state or range reaches a screen: pair ranges at least 93% in every row. Missing in 6 of 7 rows (better than the first plug-in version, which was 69 to 83%). The cluster check is lenient (a tolerance of 0.05 and the cluster mean is the prior mean, not the exact mean), and cluster ranges are wide (0.36 to 0.43), so "covers the truth" is partly because the range is wide. Known gaps: fatigue and unflagged help are not modelled; the 0.2 and 0.8 cut-offs are provisional.

Until the gate passes, carer screens show counts and raw results only.
