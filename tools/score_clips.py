"""Score the Speech check log. Usage: python tools/score_clips.py clips/clips.tsv
Columns: file, concept, lang, truth(said_target|said_close|said_other), route, transcript, jyutping, confidence, targetSim, reason."""
import csv, sys
from collections import Counter
rows = [r for r in csv.reader(open(sys.argv[1], encoding="utf-8"), delimiter="\t") if len(r) >= 5]
n = len(rows)
by = Counter((r[3], r[4]) for r in rows)
def cnt(truth, route): return by[(truth, route)]
print(f"{n} clips")
for t in ("said_target", "said_close", "said_other"):
    tot = sum(v for (a, _), v in by.items() if a == t)
    print(f"{t:12} total {tot:3}  " + "  ".join(f"{r}:{cnt(t, r)}" for r in ("ACCEPT", "CLOSE", "MISS", "SELF_RATE")))
wrong = sum(v for (a, _), v in by.items() if a != "said_target")
right = sum(v for (a, _), v in by.items() if a == "said_target")
fa = cnt("said_close", "ACCEPT") + cnt("said_other", "ACCEPT")
fm = cnt("said_target", "MISS")
sr = sum(v for (_, r), v in by.items() if r == "SELF_RATE")
print(f"false accept (wrong or close, ACCEPTed): {fa}/{wrong}  = {fa / max(wrong, 1):.1%}   target < 3%")
print(f"false miss   (right, MISS):              {fm}/{right}  = {fm / max(right, 1):.1%}   target < 2%")
print(f"sent to self-rating:                     {sr}/{n}  = {sr / max(n, 1):.1%}   target < 30% on clean audio")
