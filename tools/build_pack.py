#!/usr/bin/env python3
"""Rebuild the content pack. Usage: python3 -I tools/build_pack.py [--no-media]
Inputs : content/bank.tsv (existing 127, unchanged), content/phrases.tsv, content/src/*.tsv, content/src/visual_pairs.tsv
Outputs: content/pack/{bank_ext.tsv,pack.json,pack.sqlite,manifest.json,written_jyutping.tsv}, content/img/<id>.jpg, content/audio/<id>.{yue,en,yue-swc}.m4a, content/LICENSES.tsv
Needs  : pip install wordfreq cmudict pycantonese ToJyutping cairosvg pillow; espeak-ng, ffmpeg, npm (for OpenMoji).
Deterministic: same inputs give same item order, distractors, baselines.
"""
import sys, os, re, json, sqlite3, subprocess, pathlib, hashlib, shutil, tempfile, random, wave
from collections import Counter, defaultdict
root = pathlib.Path(__file__).resolve().parent.parent
C = root / "content"; SRC = C / "src"; PACK = C / "pack"
MEDIA = "--no-media" not in sys.argv
PACK_VERSION = "1.1.1"; SCHEMA_VERSION = 1

# ---------- load items ----------
def rows(p):
    return [l.rstrip("\n").split("|") for l in p.read_text(encoding="utf-8").splitlines() if l.strip() and not l.startswith("#")]
feat = {r[0]: r[1:5] for r in rows(SRC / "features_existing.tsv")}
items = []
for r in rows(C / "bank.tsv"):   # id|cat|en|yue|jp|written|emoji|use_yue|use_en|loan
    f = feat[r[0]]
    items.append(dict(id=r[0], cat=r[1], en=r[2], yue=r[3], jp=r[4], written=r[5], emoji=r[6], use_yue=r[7], use_en=r[8], loan=r[9],
                      function=f[0], location=f[1], prop=f[2], group=f[3], src="core"))
for r in rows(SRC / "new_items.tsv"):
    assert len(r) == 10, r
    items.append(dict(id=r[0], cat=r[1], en=r[2], yue=r[3], jp=r[4], written="", emoji=r[5], use_yue="", use_en="", loan="",
                      function=r[6], location=r[7], prop=r[8], group=r[9], src="ext"))
for fn in ("words_nouns.tsv", "words_verbs_adj.tsv"):   # extension 2 (pack 1.1): appended after all earlier rows; never used for baseline/probe sets
    for r in rows(SRC / fn):
        assert len(r) == 10, (fn, r)
        items.append(dict(id=r[0], cat=r[1], en=r[2], yue=r[3], jp=r[4], written="", emoji=r[5], use_yue="", use_en="", loan="",
                          function=r[6], location=r[7], prop=r[8], group=r[9], src="ext2"))
ids = [i["id"] for i in items]; assert len(ids) == len(set(ids)), "duplicate id"
byid = {i["id"]: i for i in items}
for i in items:
    assert re.fullmatch(r"[a-z0-9_]+", i["id"]), i["id"]
    assert all(re.fullmatch(r"[a-z]+[1-6]", s) for s in i["jp"].split()), (i["id"], i["jp"])

# ---------- Jyutping cross-check (ToJyutping) ----------
import ToJyutping
for i in items:
    got = ToJyutping.get_jyutping_text(i["written"] or i["yue"])
    i["jp_check"] = "lib" if got == i["jp"] else "manual"   # manual = differs from library (often colloquial readings); needs native check

# ---------- frequency ----------
from wordfreq import zipf_frequency
import pycantonese
hk = Counter(w for w in pycantonese.hkcancor().words())
for i in items:
    i["zipf_en"] = round(zipf_frequency(i["en"].replace("(to eat)", "").strip(), "en"), 2)
    i["hk_count"] = hk.get(i["yue"], 0)   # HKCanCor token count (CC BY 4.0), small spoken corpus; 0 = not seen
def difficulty(i):
    # heuristic until Cantonese picture-naming norms are available: length, English frequency, not seen in the spoken corpus
    n = len(i["jp"].split()); sc = (n >= 3) + (i["zipf_en"] < 4.3) + (i["hk_count"] == 0)
    d = 1 + (sc >= 1) + (sc >= 3 or (sc >= 2 and n >= 3))
    if i["cat"] in ("action", "feeling"): d = max(d, 2)
    return min(d, 3)
for i in items: i["difficulty"] = difficulty(i)

# ---------- English phonemes ----------
import cmudict
cmu = cmudict.dict()
def ph(w):
    k = w.lower().replace("-", " ")
    if k in cmu: return [re.sub(r"\d", "", p) for p in cmu[k][0]]
    parts = k.split()
    if len(parts) > 1 and all(p in cmu for p in parts): return [re.sub(r"\d", "", p) for p in sum((cmu[p][0] for p in parts), [])]
    return None
for i in items: i["ph"] = ph(re.sub(r"\(.*\)", "", i["en"]).strip())

# ---------- distractors ----------
ONSET = re.compile(r"^(ng|gw|kw|[bpmfdtnlgkhzcsjw])?([a-z]+?)([1-6])$")
def syl(s):
    m = ONSET.match(s); return (m.group(1) or "", m.group(2), int(m.group(3)))
def sim_yue(a, b):
    sa, sb = [syl(x) for x in a["jp"].split()], [syl(x) for x in b["jp"].split()]
    sc = 0
    for x, y in zip(sa, sb):
        sc += 2 * (x[1] == y[1]) + (x[0] == y[0]) + 0.5 * (x[2] == y[2])
    if sa[-1][1] == sb[-1][1] and sa[-1][0] == sb[-1][0]: sc += 1
    return sc
def sim_en(a, b):
    pa, pb = a["ph"], b["ph"]
    if not pa or not pb: return 0
    sc = 0
    if pa[0] == pb[0]: sc += 2
    if len(pa) > 1 and len(pb) > 1 and pa[:2] == pb[:2]: sc += 2
    if pa[-2:] == pb[-2:]: sc += 3   # rhyme
    return sc
def zh(i): return i["written"] or i["yue"]
def core_en(i): return re.sub(r"\(.*\)", "", i["en"]).strip().lower()
def ident(a, b):
    # same word, or a word inside the other in the same category (杯/馬克杯, 燈/燈膽, 菜/椰菜, 糖/砂糖): a picture or a word could be either
    if a["jp"] == b["jp"] or core_en(a) == core_en(b) or a["yue"] == b["yue"] or zh(a) == zh(b): return True
    if a["cat"] == b["cat"] and (a["yue"] in b["yue"] or b["yue"] in a["yue"]): return True
    return frozenset((a["id"], b["id"])) in NOT_DISTRACT
# pairs never offered as each other's distractor: synonyms, hypernyms and near-synonyms (content/src/not_distractors.tsv)
NOT_DISTRACT = {frozenset(r[:2]) for r in rows(SRC / "not_distractors.tsv")}
for pr in NOT_DISTRACT: assert all(x in byid for x in pr), pr
OVERRIDE = {r[0]: r[1].split(",") for r in rows(SRC / "distractor_overrides.tsv")}
for k, v in OVERRIDE.items(): assert k in byid and all(x in byid for x in v), (k, v)
act = {"action", "feeling", "adjective", "social"}
for t in items:
    others = [o for o in items if o["id"] != t["id"] and not ident(t, o) and (o["cat"] in act) == (t["cat"] in act)]
    sem = [o for o in others if o["group"] == t["group"]] + [o for o in others if o["cat"] == t["cat"] and o["group"] != t["group"]]
    # close in familiarity first, so distractors are fair, then id for determinism
    sem.sort(key=lambda o: (o["group"] != t["group"], abs(o["difficulty"] - t["difficulty"]), o["id"]))
    t["sem"] = OVERRIDE.get(t["id"]) or [o["id"] for o in sem[:4]]
    t["pho_yue"] = [o["id"] for o in sorted((o for o in others if sim_yue(t, o) >= 4), key=lambda o: (-sim_yue(t, o), o["id"]))[:3]]
    t["pho_en"] = [o["id"] for o in sorted((o for o in others if sim_en(t, o) >= 3), key=lambda o: (-sim_en(t, o), o["id"]))[:3]]
    t["unrelated"] = [o["id"] for o in sorted((o for o in others if o["cat"] != t["cat"]), key=lambda o: hashlib.md5((t["id"] + o["id"]).encode()).hexdigest())[:4]]
vis = defaultdict(list)
for r in rows(SRC / "visual_pairs.tsv"):
    vis[r[0]].append(r[1]); vis[r[1]].append(r[0])
for i in items: i["visual"] = sorted(set(vis.get(i["id"], [])))
for a, b in ((a, b) for a in vis for b in vis[a]): assert frozenset((a, b)) not in NOT_DISTRACT and byid[a]["yue"] != byid[b]["yue"], ("visual pair is the same thing", a, b)
for k in vis: assert k in byid, k

# ---------- images (OpenMoji, CC BY-SA 4.0) ----------
IMG = C / "img"; AUD = C / "audio"
lic = []
def emoji_file(e, svgdir):
    cps = [f"{ord(c):04X}" for c in e]
    for cand in ("-".join(cps), "-".join(c for c in cps if c != "FE0F")):
        p = svgdir / f"{cand}.svg"
        if p.exists(): return p
if MEDIA:
    import cairosvg
    from PIL import Image
    cache = pathlib.Path(os.environ.get("OPENMOJI_DIR", tempfile.gettempdir() + "/openmoji_cache"))
    svgdir = cache / "package/color/svg"
    if not svgdir.exists():
        cache.mkdir(parents=True, exist_ok=True)
        subprocess.run(["npm", "pack", "openmoji@17.0.0", "--silent"], cwd=cache, check=True)
        subprocess.run(["tar", "xzf", next(cache.glob("openmoji-*.tgz"))], cwd=cache, check=True)
    IMG.mkdir(exist_ok=True)
    for i in items:
        i["img"] = ""
        # a photo (content/photo/<id>.jpg from tools/fetch_photos.py) always wins over an illustration
        ph_ = C / "photo" / f"{i['id']}.jpg"
        if ph_.exists():
            shutil.copy(ph_, IMG / f"{i['id']}.jpg"); i["img"] = f"img/{i['id']}.jpg"; continue
        if not i["emoji"]: continue
        s = emoji_file(i["emoji"], svgdir)
        if not s: i["emoji_missing"] = True; continue
        png = cairosvg.svg2png(url=str(s), output_width=480, output_height=480, background_color="white")
        import io
        im = Image.open(io.BytesIO(png)).convert("RGB"); im.save(IMG / f"{i['id']}.jpg", quality=82, optimize=True)
        i["img"] = f"img/{i['id']}.jpg"
        lic.append((i["id"], i["img"], "OpenMoji 17.0.0 (openmoji.org) " + s.name, "CC BY-SA 4.0", "OpenMoji contributors / HfG Schwäbisch Gmünd"))
    # pictures of items that no longer have one (dropped as wrong) must not linger in the APK
    keep = {f"{i['id']}.jpg" for i in items if i["img"]}
    for f in IMG.glob("*.jpg"):
        if f.name not in keep: f.unlink(); print("removed stale picture", f.name)
    # photos with their own licence rows
    pl = C / "photo" / "LICENSES.tsv"
    if pl.exists():
        lic = [l for l in lic if not (C / "photo" / f"{l[0]}.jpg").exists()]
        lic += [tuple(l.split("|")) for l in pl.read_text(encoding="utf-8").splitlines()[1:] if l.strip()]
else:
    for i in items: i["img"] = f"img/{i['id']}.jpg" if (IMG / f"{i['id']}.jpg").exists() else ""
# check: no two different items may share a byte-identical picture (that was how watch = look and lamp = lightbulb slipped through)
seen = {}
for i in items:
    if not i["img"]: continue
    h = hashlib.sha256((C / i["img"]).read_bytes()).hexdigest()
    assert h not in seen, f"identical picture for {seen.get(h)} and {i['id']}"
    seen[h] = i["id"]

# ---------- audio (espeak-ng, offline; quality: robotic placeholder) ----------
def tones(jp): return [int(s[-1]) for s in jp.split()]
def wav_ok(p):
    with wave.open(str(p)) as w: return w.getnframes() / w.getframerate()
def m4a(wavp, outp):
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(wavp), "-ac", "1", "-ar", "22050", "-af", "silenceremove=start_periods=1:start_threshold=-50dB,apad=pad_dur=0.15,loudnorm=I=-18:TP=-2",
                    "-c:a", "aac", "-b:a", "40k", str(outp)], check=True)
if MEDIA:
    AUD.mkdir(exist_ok=True)
    tmp = pathlib.Path(tempfile.mkdtemp())
    tone_mismatch = []
    # phrases (p_*) get clips too, named by their id like the words, so the app can play them offline
    phrase_items = [dict(id=r[0], yue=r[1], jp=r[2], en=r[3], written="") for r in rows(C / "phrases.tsv")]
    for i in items + phrase_items:
        text = i["written"] or i["yue"]
        # Cantonese: read the characters, check the tones espeak chose against our Jyutping; if they differ, speak the Jyutping itself.
        out = subprocess.run(["espeak-ng", "-v", "yue", "-q", "-x", text], capture_output=True, text=True).stdout
        got = [int(d) for d in re.findall(r"\d", out)]
        if got == tones(i["jp"]): voice, inp, i["yue_audio"] = "yue", text, "tts-chars"
        else: voice, inp, i["yue_audio"] = "yue-Latn-jyutping", i["jp"], "tts-jyutping"; tone_mismatch.append(i["id"])
        subprocess.run(["espeak-ng", "-v", voice, "-s", "130", inp, "-w", str(tmp / "a.wav")], check=True)
        m4a(tmp / "a.wav", AUD / f"{i['id']}.yue.m4a")
        en = re.sub(r"\(.*\)", "", i["en"]).strip()
        subprocess.run(["espeak-ng", "-v", "en-gb-x-rp", "-s", "130", en, "-w", str(tmp / "b.wav")], check=True)
        m4a(tmp / "b.wav", AUD / f"{i['id']}.en.m4a")
        i["en_audio"] = "tts"
    print("audio: Cantonese tone mismatch (used Jyutping voice) for", len(tone_mismatch), "items")
    for i in items + phrase_items:
        for lang, k in (("yue", "yue_audio"), ("en", "en_audio")):
            lic.append((i["id"], f"audio/{i['id']}.{lang}.m4a", "espeak-ng 1.51 offline synthesis (" + i[k] + ")", "GPL-3.0 tool; output is the user's own, no restriction asserted", "generated"))
    shutil.rmtree(tmp)
else:
    # no new audio: keep what the committed pack says about the existing clips, so a --no-media rebuild reproduces it byte for byte
    _old = {}
    try: _old = {x["id"]: x for x in json.loads((PACK / "pack.json").read_text(encoding="utf-8"))["items"]}
    except Exception: pass
    for i in items:
        o = _old.get(i["id"], {})
        i["yue_audio"] = o.get("yue_audio") or "tts"; i["en_audio"] = o.get("en_audio") or "tts"
if MEDIA:
    missing = [i["id"] for i in items if i["img"] and not any(l[0] == i["id"] and l[1] == i["img"] for l in lic)]
    assert not missing, ("pictures without a licence row", missing)
    (C / "LICENSES.tsv").write_text("id|file|source|licence|author\n" + "\n".join("|".join(l) for l in lic) + "\n", encoding="utf-8")

# ---------- baselines & probes ----------
# Concrete, picture-ready nouns only; stratified over categories; same list in both languages so they can be compared.
ELIG = [i for i in items if i["cat"] not in act and i["src"] != "ext2" and i["img"] and i["id"] not in ("tv", "mtr", "bathroom", "kitchen_room", "livingroom", "bedroom")] if MEDIA or any(i["img"] for i in items) else []
quota = {"food": 6, "animal": 4, "household": 5, "kitchen": 2, "clothes": 3, "body": 4, "people": 3, "place": 2, "transport": 2, "nature": 3, "drink": 1, "other": 5}
DCAP = {1: 14, 2: 16, 3: 10}
def stratified(pool, seed, n=40):
    rnd = random.Random(seed); pool = sorted(pool, key=lambda i: i["id"]); rnd.shuffle(pool)
    pick, cat_n, d_n = [], Counter(), Counter()
    for i in pool:   # pass 1: respect category quota and difficulty mix
        if len(pick) < n and cat_n[i["cat"]] < quota.get(i["cat"], 3) and d_n[i["difficulty"]] < DCAP[i["difficulty"]]:
            pick.append(i); cat_n[i["cat"]] += 1; d_n[i["difficulty"]] += 1
    for i in pool:   # pass 2: top up
        if len(pick) < n and i not in pick: pick.append(i)
    return pick
used = set(); sets = {}
FROZEN = SRC / "sets.tsv"   # frozen since 1.1.0 so a patient's earlier results stay comparable; delete it to pick new sets
if FROZEN.exists():
    sets = {r[0]: r[1].split(",") for r in rows(FROZEN)}
    for name, v in sets.items():
        for x in v:
            assert x in byid and byid[x]["cat"] not in act, (name, x)
            if MEDIA: assert byid[x]["img"], ("set item lost its picture", name, x)
else:
  for name, seed in (("baseline", 11), ("probe_a", 22), ("probe_b", 33)):
    pool = [i for i in ELIG if i["id"] not in used]
    s = stratified(pool, seed); used |= {i["id"] for i in s}
    sets[name] = [i["id"] for i in sorted(s, key=lambda i: i["id"])]
assert not (set(sets["baseline"]) & set(sets["probe_a"])) and not (set(sets["probe_a"]) & set(sets["probe_b"])) and not (set(sets["baseline"]) & set(sets["probe_b"]))
# probes should not be neighbours of baseline words (so training baseline words cannot cue them): drop same-group conflicts
for k, v in sets.items(): assert len(set(v)) == len(v)
for name, v in sets.items():
    for x in v: byid[x].setdefault("sets", []).append(name)

# ---------- text content: sentences, questions, scripts, passages, links ----------
# hand corrections on top of ToJyutping (content/src/jp_fixes.tsv). Context-aware: a word-level entry (2+ characters) is applied first, and a
# single-character fix never applies inside a matched word-level entry. A word-level entry that reads a single-fixed character differently
# (相信 soeng1, 著名 zyu3) is an EXCEPTION word: 相 soeng2 ("photo") and 著 zoek3 ("wear") must not leak into it.
JPFIX = [(r[0], r[1].split()) for r in rows(SRC / "jp_fixes.tsv")]
for k, v in JPFIX: assert len(k) == len(v), (k, v)
assert len({k for k, _ in JPFIX}) == len(JPFIX), "jp_fixes.tsv: duplicate entry"
JP_SINGLE = {k: v[0] for k, v in JPFIX if len(k) == 1}
JP_WORDS = sorted(((k, v) for k, v in JPFIX if len(k) > 1), key=lambda kv: -len(kv[0]))   # longest first
JP_EXCEPT = {k: v for k, v in JP_WORDS if any(ch in JP_SINGLE and v[n] != JP_SINGLE[ch] for n, ch in enumerate(k))}
def jp_list(zh):
    lst = [list(x) for x in ToJyutping.get_jyutping_list(zh)]
    chars = "".join(c for c, _ in lst)
    covered = [False] * len(lst)
    for k, v in JP_WORDS:   # word-level entries, longest first; a shorter one never overwrites part of a longer match
        for m in re.finditer(re.escape(k), chars):
            span = range(m.start(), m.start() + len(k))
            if any(covered[p] for p in span): continue
            for n, p in enumerate(span):
                if lst[p][1]: lst[p][1] = v[n]
                covered[p] = True
    for p, (c, j) in enumerate(lst):
        if j and c in JP_SINGLE and not covered[p]: lst[p][1] = JP_SINGLE[c]
    return lst, chars
def jp_text(zh): return " ".join(j for _, j in jp_list(zh)[0] if j)
def jp_check(texts):
    """Build check: a single-fixed character inside a known exception word must keep the exception's reading. Returns the problems found."""
    bad = []
    for w, v in JP_EXCEPT.items():   # the exception word on its own
        got = [j for _, j in jp_list(w)[0]]
        if got != v: bad.append(f"exception word {w}: got {' '.join(got)}, want {' '.join(v)}")
    for tid, zh in texts:
        lst, chars = jp_list(zh)
        for w, v in JP_EXCEPT.items():
            for m in re.finditer(re.escape(w), chars):
                got = [lst[m.start() + n][1] for n in range(len(w))]
                if got != v: bad.append(f"{tid}: {w} in {zh!r} read {' '.join(got)}, want {' '.join(v)} (a single-character fix leaked in)")
    return bad
wordkeys = sorted({(i["written"] or i["yue"]): i["id"] for i in items if len(i["written"] or i["yue"]) >= 2}.items(), key=lambda kv: -len(kv[0]))
def concepts_in(zh):   # concept ids whose Cantonese word occurs in the text (words of 2+ characters only)
    found = []
    for w, cid in wordkeys:
        if w in zh and cid not in found: found.append(cid)
    return found
sentences = [dict(id=r[0], level=int(r[1]), yue=r[2], jp=jp_text(r[2]), en=r[3], concepts=concepts_in(r[2])) for r in rows(SRC / "sentences.tsv")]
questions = [dict(id=r[0], kind=r[1], yue=r[2], jp=jp_text(r[2]), en=r[3], ans_yue=r[4], ans_jp=jp_text(r[4]), ans_en=r[5], concepts=concepts_in(r[2])) for r in rows(SRC / "questions.tsv")]
turns = [dict(script=r[0], title_yue=r[1], title_en=r[2], level=int(r[3]), n=int(r[4]), speaker=r[5], yue=r[6], jp=jp_text(r[6]), en=r[7]) for r in rows(SRC / "scripts.tsv")]
passages = [dict(id=r[0], level=int(r[1]), title_yue=r[2], title_en=r[3], yue=r[4], jp=jp_text(r[4]), en=r[5]) for r in rows(SRC / "passages.tsv")]
pqs = [dict(passage=r[0], n=int(r[1]), kind=r[2], yue=r[3], jp=jp_text(r[3]), en=r[4], ans_yue=r[5], ans_en=r[6]) for r in rows(SRC / "passage_questions.tsv")]
links = [dict(a=r[0], b=r[1], rel=r[2], note=r[3] if len(r) > 3 else "") for r in rows(SRC / "links.tsv")]
for l in links: assert l["a"] in byid and l["b"] in byid, l
assert {t["script"] for t in turns} and all(q["passage"] in {p["id"] for p in passages} for q in pqs)
texts = {"s": [(x["id"], x["yue"]) for x in sentences], "q": [(x["id"], x["yue"]) for x in questions],
         "t": [(f"{x['script']}_{x['n']}", x["yue"]) for x in turns], "p": [(x["id"], x["yue"]) for x in passages]}
# polyphone check over every Cantonese text that gets Jyutping (answers and passage questions too)
_jp_bad = jp_check([(f"{k}_{tid}", zh) for k, lst in texts.items() for tid, zh in lst] + [(f"qa_{x['id']}", x["ans_yue"]) for x in questions] +
                   [(f"pq_{x['passage']}_{x['n']}", x["yue"]) for x in pqs])
assert not _jp_bad, "jp_fixes.tsv: fixed character inside an exception word:\n" + "\n".join(_jp_bad)
print("jyutping fixes:", len(JP_SINGLE), "single characters,", len(JP_WORDS), "word-level entries,", len(JP_EXCEPT), "exception words checked")
if MEDIA:
    (AUD / "t").mkdir(exist_ok=True); tmp = pathlib.Path(tempfile.mkdtemp())
    for kind, lst in texts.items():
        for tid, zh in lst:
            subprocess.run(["espeak-ng", "-v", "yue", "-s", "125", zh, "-w", str(tmp / "a.wav")], check=True)
            m4a(tmp / "a.wav", AUD / "t" / f"{kind}_{tid}.yue.m4a")
    shutil.rmtree(tmp)
audio_t = lambda kind, tid: f"audio/t/{kind}_{tid}.yue.m4a"

# ---------- word network: keep its pack (P) rows in step with the pack, apply hand fixes ----------
def sync_network():
    nf = PACK / "network.tsv"
    if not nf.exists(): return
    L = nf.read_text(encoding="utf-8").split("\n")
    ci, cl, li = L.index("@concepts"), L.index("@clusters"), L.index("@links")
    head = [l for l in L[ci + 1:cl] if l.startswith("#")]
    con = [l.split("|") for l in L[ci + 1:cl] if l and not l.startswith("#")]
    fixes = rows(SRC / "network_fixes.tsv")
    for c in con:
        i = byid.get(c[0])
        if i and c[7] == "P":
            c[1], c[2], c[3], c[8] = i["en"], i["yue"], i["jp"], "1" if i["img"] else "0"
        for f in fixes:
            if f[0] == c[0]:
                for k, v in zip((1, 2, 3), f[1:4]):
                    if v: c[k] = v
    merge = {f[1]: f[2] for f in fixes if f[0] == "merge"}
    # a non-pack concept that now has the same Cantonese word as a pack concept is the same word: merge it too
    pack_yue = {c[2]: c[0] for c in con if c[7] == "P"}
    for c in con:
        if c[7] != "P" and c[2] in pack_yue: merge.setdefault(c[0], pack_yue[c[2]])
    ids = [c[0] for c in con]; pos = {x: n for n, x in enumerate(ids)}
    keep = [c for c in con if c[0] not in merge]; newpos = {c[0]: n for n, c in enumerate(keep)}
    def to(n): x = ids[int(n)]; return newpos[merge.get(x, x)]
    links = {}
    lhead = [l for l in L[li + 1:] if l.startswith("#")]
    for l in L[li + 1:]:
        if not l or l.startswith("#"): continue
        a, b, *rest = l.split("|"); a2, b2 = to(a), to(b)
        if a2 == b2: continue
        k = (min(a2, b2), max(a2, b2))   # one link per pair: keep the stronger when a merge brings two together
        if k not in links or int(rest[1]) > int(links[k][1][1]): links[k] = ((a2, b2), rest)
    dup = [y for y, n in Counter(c[2] for c in keep).items() if n > 1]
    assert not dup, ("network has the same Cantonese word twice", dup[:10])
    out = L[:ci + 1] + head + ["|".join(c) for c in keep] + L[cl:li + 1] + lhead + ["|".join([str(a), str(b)] + r) for (a, b), r in links.values()] + [""]
    nf.write_text("\n".join(out), encoding="utf-8")
    print("network:", len(keep), "concepts,", len(links), "links,", len(merge), "merged")
sync_network()

# ---------- write outputs ----------
PACK.mkdir(exist_ok=True)
cols = ["id", "cat", "en", "yue", "jp", "written", "emoji", "use_yue", "use_en", "loan", "difficulty", "freq_rank", "distractors", "picture", "licence"]
# freq rank within pack: by English zipf descending, ties by HK count
order = sorted(items, key=lambda i: (-i["zipf_en"], -i["hk_count"], i["id"]))
for n, i in enumerate(order, 1): i["freq_rank"] = n
def lic_of(i): return "CC BY-SA 4.0 (OpenMoji)" if i["img"] and not (C / "photo" / f"{i['id']}.jpg").exists() else ("see LICENSES.tsv" if i["img"] else "")
with open(PACK / "bank_ext.tsv", "w", encoding="utf-8") as f:
    f.write("# Same first 10 columns as content/bank.tsv, then optional: difficulty(1-3)|freq_rank|distractor ids (comma, semantic first)|picture file|licence\n")
    for i in items:
        f.write("|".join([i["id"], i["cat"], i["en"], i["yue"], i["jp"], i["written"], i["emoji"], i["use_yue"], i["use_en"], i["loan"], str(i["difficulty"]),
                          str(i["freq_rank"]), ",".join(i["sem"]), i["img"], lic_of(i)]) + "\n")
phr = [r for r in rows(C / "phrases.tsv")]
pack = dict(pack_version=PACK_VERSION, schema_version=SCHEMA_VERSION, languages=["yue", "en"],
            items=[{k: i.get(k) for k in ("id", "cat", "en", "yue", "jp", "written", "emoji", "difficulty", "freq_rank", "zipf_en", "hk_count", "jp_check",
                    "function", "location", "prop", "group", "sem", "pho_yue", "pho_en", "visual", "unrelated", "img", "yue_audio", "en_audio", "sets", "use_yue", "use_en", "loan", "src")}
                   | {"yue_audio_file": f"audio/{i['id']}.yue.m4a", "en_audio_file": f"audio/{i['id']}.en.m4a"} for i in items],
            sets=sets, sentences=sentences, questions=questions, script_turns=turns, passages=passages, passage_questions=pqs, links=links, phrases=[dict(id=r[0], yue=r[1], jp=r[2], en=r[3], emoji=r[4]) for r in phr])
(PACK / "pack.json").write_text(json.dumps(pack, ensure_ascii=False, indent=1), encoding="utf-8")
db = PACK / "pack.sqlite"
if db.exists(): db.unlink()
con = sqlite3.connect(db); con.executescript((root / "db" / "pack_schema.sql").read_text(encoding="utf-8"))
con.execute(f"PRAGMA user_version={SCHEMA_VERSION}")
con.execute("INSERT INTO pack_meta VALUES (?,?,?)", (PACK_VERSION, SCHEMA_VERSION, "ARASAAC pictograms CC BY-NC-SA, OpenMoji CC BY-SA 4.0; espeak-ng placeholder audio"))
for i in items:
    con.execute("INSERT INTO concept VALUES (?,?,?,?,?,?,?,?,?,?,?)", (i["id"], i["cat"], i["group"], i["difficulty"], i["freq_rank"], i["emoji"], i["img"] or None, i["function"], i["location"], i["prop"], i["src"]))
    con.execute("INSERT INTO lexeme VALUES (?,?,?,?,?,?,?,?,?)", (i["id"] + ":yue", i["id"], "yue", i["yue"], i["written"] or i["yue"], i["jp"], f"audio/{i['id']}.yue.m4a", i["hk_count"], i["jp_check"]))
    con.execute("INSERT INTO lexeme VALUES (?,?,?,?,?,?,?,?,?)", (i["id"] + ":en", i["id"], "en", i["en"], i["en"], " ".join(i["ph"]) if i["ph"] else None, f"audio/{i['id']}.en.m4a", i["zipf_en"], "cmudict" if i["ph"] else "none"))
    for kind in ("sem", "pho_yue", "pho_en", "visual", "unrelated"):
        for n, d in enumerate(i[kind]): con.execute("INSERT INTO distractor VALUES (?,?,?,?)", (i["id"], d, kind, n))
for name, v in sets.items():
    for n, x in enumerate(v): con.execute("INSERT INTO item_set VALUES (?,?,?)", (name, x, n))
for x in sentences: con.execute("INSERT INTO sentence VALUES (?,?,?,?,?,?,?)", (x["id"], x["level"], x["yue"], x["jp"], x["en"], ",".join(x["concepts"]), audio_t("s", x["id"])))
for x in questions: con.execute("INSERT INTO question VALUES (?,?,?,?,?,?,?,?,?,?)", (x["id"], x["kind"], x["yue"], x["jp"], x["en"], x["ans_yue"], x["ans_jp"], x["ans_en"], ",".join(x["concepts"]), audio_t("q", x["id"])))
for x in turns: con.execute("INSERT INTO script_turn VALUES (?,?,?,?,?,?,?,?,?,?,?)", (x["script"], x["title_yue"], x["title_en"], x["level"], x["n"], x["speaker"], x["yue"], x["jp"], x["en"], audio_t("t", f"{x['script']}_{x['n']}"), None))
for x in passages: con.execute("INSERT INTO passage VALUES (?,?,?,?,?,?,?,?)", (x["id"], x["level"], x["title_yue"], x["title_en"], x["yue"], x["jp"], x["en"], audio_t("p", x["id"])))
for x in pqs: con.execute("INSERT INTO passage_question VALUES (?,?,?,?,?,?,?,?)", (x["passage"], x["n"], x["kind"], x["yue"], x["jp"], x["en"], x["ans_yue"], x["ans_en"]))
for x in links: con.execute("INSERT INTO link VALUES (?,?,?,?)", (x["a"], x["b"], x["rel"], x["note"]))
con.commit(); con.execute("VACUUM"); con.close()
n_img = sum(1 for i in items if i["img"])
manifest = dict(pack_version=PACK_VERSION, schema_version=SCHEMA_VERSION, items=len(items), with_picture=n_img, sentences=len(sentences), questions=len(questions), scripts=len({t["script"] for t in turns}), script_turns=len(turns), passages=len(passages), passage_questions=len(pqs), links=len(links), sets={k: len(v) for k, v in sets.items()},
                jp_manual_check=sum(1 for i in items if i["jp_check"] == "manual"))
(PACK / "manifest.json").write_text(json.dumps(manifest, indent=1), encoding="utf-8")
print(manifest)

# ---------- written (書面語) forms: their Jyutping table and, with media, their placeholder voices (audio/<id>.yue-swc.m4a) ----------
subprocess.run([sys.executable, "-I", str(root / "tools" / "written_forms.py")] + (["--media"] if MEDIA else []), check=True)
