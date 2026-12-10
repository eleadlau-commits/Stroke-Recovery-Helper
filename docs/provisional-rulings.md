# Provisional clinical rulings

All of these are the author's best guess so the Cantonese prototype can run. None is reviewed by a clinician. They live in one file, `core/src/commonMain/kotlin/srh/core/Rulings.kt`; change a value there, run `gradle :core:jvmTest`, and fix any case-table rows whose expected class changes.

| Ruling | Provisional value | To confirm with |
| --- | --- | --- |
| Tone pairs treated as normal variation | 2/5 and 4/6 accepted; 3/6 stays an error | Cantonese-speaking SLT |
| Relaxed pronunciation accepted (target to relaxed form only) | n to l, dropped ng-, gw/kw to g/k, -ng to -n, -k to -t | Cantonese-speaking SLT |
| Other-language answer | Full credit, but never "easy"; near credit in strict mode | Laura McGlee |
| Sound-alike threshold, mixed threshold, near-credit threshold | 0.6, 0.5, 0.8 on an author-chosen similarity scale | Both, using real attempts |
| Perseveration window | last 10 attempts, different item only | Laura McGlee |
| Near-tie flag | top two classes within 0.1 go to the carer | Both |
| Fast-answer threshold | 1.5 times the person's own median correct uncued time; 8 s until 5 answers exist | Laura McGlee |
