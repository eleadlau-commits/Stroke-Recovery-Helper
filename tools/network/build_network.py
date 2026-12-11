#!/usr/bin/env python3 -I
"""Build content/pack/network.tsv: a large, weighted, typed bilingual word-link network.

Inputs (see docs/network.md for how to fetch them; WORK is the folder holding the extracts):
  WORK/cn_enzh.tsv        ConceptNet 5.7 edges between English and Chinese nodes (tools/network/extract_conceptnet.py)
  WORK/nb_vec.npy, nb_terms.txt   ConceptNet Numberbatch 19.08 vectors for en/zh terms (extract_numberbatch.py)
  WORK/hk_counts.json     HKCanCor word counts (pycantonese)
  NLTK_DATA/corpora/wordnet, OMW/cow/wn-data-cmn.tab   Princeton WordNet 3.0, Chinese Open Wordnet (OMW 1.4)
  content/pack/pack.json  the hand-made pack (words, 220 hand links)
  content/src/network_seed_hk.tsv   words and links written by Claude by hand (Hong Kong daily life)
Output: content/pack/network.tsv and content/pack/network_report.json
"""
import json, re, os, sys, collections, math, random
import numpy as np
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WORK = Path(os.environ.get("NETWORK_WORK", "/home/user/work"))
NLTK = os.environ.get("NLTK_DATA_DIR", "/home/user/dl/nd2")
COW = os.environ.get("COW_TAB", "/home/user/dl/nd/omw-1.4/cow/wn-data-cmn.tab")
MIN_ZIPF, MIN_COS = 3.0, 0.55
import nltk; nltk.data.path.insert(0, NLTK)
from nltk.corpus import wordnet as wn
from wordfreq import zipf_frequency, top_n_list
from opencc import OpenCC
import ToJyutping
s2hk, t2s = OpenCC("s2hk"), OpenCC("t2s")

# ---- Mandarin to Cantonese spoken substitutions (small, hand-written; a native check is still needed) ----
MAP = {'吃':'食','喝':'飲','看':'睇','說':'講','走路':'行路','走':'行','哭':'喊','孩子':'細路','小孩':'細路','睡覺':'瞓覺','房子':'屋','漂亮':'靚','給':'畀','拿':'攞','聊天':'傾偈','洗澡':'沖涼','男孩':'男仔','女孩':'女仔','東西':'嘢','雨傘':'遮','自行車':'單車','腳踏車':'單車','汽車':'車','肚子':'肚','衣服':'衫','襯衫':'恤衫','褲子':'褲','鞋子':'鞋','帽子':'帽','西紅柿':'番茄','土豆':'薯仔','馬鈴薯':'薯仔','玉米':'粟米','冰箱':'雪櫃','鑰匙':'鎖匙','便宜':'平','找':'搵','尋找':'搵','扔':'掉','丟':'掉','爺爺':'爺爺','奶奶':'嫲嫲','外公':'公公','外婆':'婆婆','丈夫':'老公','妻子':'老婆','嬰兒':'BB','事情':'事','聰明':'叻','厲害':'叻','脖子':'頸','嘴':'口','嘴巴':'口','臉':'面','肥皂':'番梘','香皂':'番梘','下雨':'落雨','小':'細','也':'都','不':'唔','沒有':'冇','哪裡':'邊度','怎樣':'點樣','喜歡':'鍾意','知道':'知道','懂':'識','這':'呢','那':'嗰','他':'佢','她':'佢','現在':'而家','什麼':'乜嘢'}
def clean_zh(z):
    t = s2hk.convert(z.replace("+", ""))
    t = MAP.get(t, t)
    if len(t) > 2 and t.endswith("的"): t = t[:-1]
    return t if re.fullmatch(r"[一-鿿]{1,5}", t) else None
def key_of(s): return f"{s.offset():08d}-{'a' if s.pos() in 'as' else s.pos()}"

hk = json.load(open(WORK / "hk_counts.json"))
zhdeg = json.load(open(WORK / "zh_deg.json"))   # how many ConceptNet edges each Chinese word has: a stand-in for how ordinary the word is
terms = open(WORK / "nb_terms.txt").read().split("\n"); tidx = {t: i for i, t in enumerate(terms)}
V = np.load(WORK / "nb_vec.npy").astype(np.float32); V /= np.linalg.norm(V, axis=1, keepdims=True) + 1e-9
cow = collections.defaultdict(list)
for l in open(COW, encoding="utf8"):
    if l.startswith("#"): continue
    p = l.rstrip("\n").split("\t")
    if len(p) >= 3: cow[p[0]].append(p[2])

# ---------------- 1. concepts ----------------
pack = json.load(open(ROOT / "content/pack/pack.json"))
concepts = []   # dict(id,en,yue,jp,pos,zipf,hk,reg,pic,syn,src)
by_yue = {}
def reg_of(c): return "S" if c >= 3 else "s" if c > 0 else "W"
for it in pack["items"]:
    en = it["en"].lower()
    pos = "v" if it["cat"] == "action" else "a" if it["cat"] == "adjective" else "n"
    syn = None
    for cand in (en, en.replace(" ", "_"), (wn.morphy(en, pos) or "")):
        ss = wn.synsets(cand, pos) if cand else []
        if ss: syn = ss[0].name(); break
    c = dict(id=it["id"], en=en, yue=it["yue"], jp=it["jp"], pos=pos, zipf=it.get("zipf_en") or zipf_frequency(en, "en"), hk=it.get("hk_count", 0), reg="P", pic=1 if it.get("img") else 0, syn=syn, src="pack")
    concepts.append(c); by_yue[c["yue"]] = c
n_pack = len(concepts)
used_en = {c["en"] for c in concepts}

cands = [w for w in top_n_list("en", 60000) if re.fullmatch(r"[a-z]{3,}", w)]
new = []
for w in cands:
    z = zipf_frequency(w, "en")
    if z < MIN_ZIPF: continue
    if "en/" + w not in tidx or w in used_en: continue
    sss = [s_ for pos in "nvar" for s_ in wn.synsets(w, pos) if w in s_.lemma_names() and not s_.instance_hypernyms()]   # w must be a dictionary form itself (not "tissues", "asks")
    if not sss: continue
    best = None
    for rank, s in enumerate(sss[:6]):
        for zz in cow.get(key_of(s), []):
            t = clean_zh(zz)
            if not t or "zh/" + t2s.convert(t) not in tidx: continue
            cos = float(V[tidx["en/" + w]] @ V[tidx["zh/" + t2s.convert(t)]])
            c = hk.get(t, 0)
            zf = 1.5 + math.log10(1 + zhdeg.get(t2s.convert(t), 0)) * 1.2   # how ordinary the written word is; keeps rare or odd forms (魚夫, 日曆日) from winning on vector agreement alone
            score = cos + (0.08 if c >= 3 else 0.04 if c > 0 else 0) - 0.015 * rank - 0.02 * max(0, len(t) - 2) + 0.03 * (min(zf, 6) - 3)
            if best is None or score > best[0]: best = (score, cos, t, c, s)
    if best and best[1] >= MIN_COS:
        s = best[4]
        new.append(dict(id="w_" + w, en=w, yue=best[2], jp=None, pos="a" if s.pos() in "as" else s.pos(), zipf=round(z, 2), hk=best[3], reg=reg_of(best[3]), pic=0, syn=s.name(), src="net", cos=round(best[1], 3)))
new.sort(key=lambda c: -c["zipf"])
n_dropped_dup = 0
for c in new:   # one concept per Cantonese word: the more frequent English word keeps it; the other becomes an alias
    if c["yue"] in by_yue:
        by_yue[c["yue"]].setdefault("alias", []).append(c["en"]); n_dropped_dup += 1; continue
    by_yue[c["yue"]] = c; concepts.append(c)
# hand-written Hong Kong seed words (Claude, in-session): id|en|yue|pos|note
seed_words, seed_links = [], []
sp = ROOT / "content/src/network_seed_hk.tsv"
if sp.exists():
    mode = None
    for l in open(sp, encoding="utf8"):
        l = l.rstrip("\n")
        if not l or l.startswith("#"):
            if l.startswith("#words"): mode = "w"
            elif l.startswith("#links"): mode = "l"
            continue
        p = l.split("|")
        if mode == "w":
            if p[2] in by_yue: continue
            c = dict(id=p[0], en=p[1], yue=p[2], jp=None, pos=p[3], zipf=zipf_frequency(p[1], "en"), hk=hk.get(p[2], 0), reg="H", pic=0, syn=None, src="claude_hk")
            concepts.append(c); by_yue[p[2]] = c
        elif mode == "l": seed_links.append(p)
# Claude-written Cantonese associations (content/src/network_llm.tsv: cue_id|partner_yue|partner_en|type|strength 1-9), generated in-session, not human norms
llm_rows = []
lp = ROOT / "content/src/network_llm.tsv"
n_llm_new = 0
if lp.exists():
    for l in open(lp, encoding="utf8"):
        p = l.rstrip("\n").split("|")
        if len(p) != 5 or p[0] not in {c["id"] for c in concepts[:n_pack]}: continue
        yue = MAP.get(p[1], p[1])
        if not re.fullmatch(r"[\u4e00-\u9fffA-Za-z0-9]{1,6}", yue) or yue == by_yue.get(yue, {}).get("yue") and False: continue
        if yue not in by_yue:
            c = dict(id="l_" + re.sub(r"[^a-z0-9]+", "_", p[2].lower()).strip("_") + "_%d" % len(concepts), en=p[2].lower(), yue=yue, jp=None, pos="n", zipf=zipf_frequency(p[2].lower(), "en"), hk=hk.get(yue, 0), reg="H", pic=0, syn=None, src="claude_hk")
            concepts.append(c); by_yue[yue] = c; n_llm_new += 1
        llm_rows.append((p[0], by_yue[yue]["id"], p[3], int(p[4])))
print("claude associations", len(llm_rows), "new words from them", n_llm_new)
for c in concepts:
    if not c["jp"]:
        jp = ToJyutping.get_jyutping_text(c["yue"]); c["jp"] = jp
ids = {c["id"]: i for i, c in enumerate(concepts)}
for cid, pid, t_, st_ in []: pass
N = len(concepts)
print("concepts", N, "pack", n_pack, "new", N - n_pack, "dup-aliased", n_dropped_dup)

# ---------------- 2. vectors ----------------
def vec_for(c):
    vs = []
    for node in ("en/" + c["en"].replace(" ", "_"), "en/" + (wn.morphy(c["en"].split()[-1] if " " in c["en"] else c["en"]) or c["en"])):
        if node in tidx: vs.append(V[tidx[node]]); break
    zt = "zh/" + t2s.convert(c["yue"])
    if zt in tidx: vs.append(V[tidx[zt]])
    if not vs: return None
    v = np.mean(vs, axis=0); return v / (np.linalg.norm(v) + 1e-9)
M = np.zeros((N, V.shape[1]), np.float32); have = np.zeros(N, bool)
for i, c in enumerate(concepts):
    v = vec_for(c)
    if v is not None: M[i] = v; have[i] = True
print("with vectors", have.sum())

# ---------------- 3. evidence ----------------
ev = collections.defaultdict(lambda: dict(types=collections.defaultdict(float), src=set(), cn=0.0, wn=0.0, emb=0.0, hand=0.0, llm=0.0))
def pair(a, b):
    a, b = int(a), int(b)
    return (a, b) if a < b else (b, a)

# 3a ConceptNet
node2c = collections.defaultdict(set)
for i, c in enumerate(concepts):
    node2c["en/" + c["en"].replace(" ", "_")].add(i)
    for al in c.get("alias", []): node2c["en/" + al].add(i)
    node2c["zh/" + t2s.convert(c["yue"])].add(i)
RELMAP = {"IsA": ("category", .75), "PartOf": ("part_of", .75), "HasA": ("part_of", .6), "UsedFor": ("function", .7), "AtLocation": ("place", .7), "Antonym": ("opposite", .9),
          "HasProperty": ("property", .55), "CapableOf": ("action_object", .55), "Causes": ("cause_effect", .5), "MadeOf": ("part_of", .65), "ReceivesAction": ("action_object", .5),
          "Synonym": ("similar", .7), "SimilarTo": ("similar", .6), "RelatedTo": ("related", .4), "MotivatedByGoal": ("cause_effect", .45), "HasSubevent": ("sequence", .45),
          "HasPrerequisite": ("sequence", .5), "Desires": ("goes_with", .4), "CausesDesire": ("cause_effect", .4), "HasFirstSubevent": ("sequence", .45), "LocatedNear": ("place", .5), "DistinctFrom": ("opposite", .3)}
nedge = 0
for l in open(WORK / "cn_enzh.tsv"):
    r, s, e, w = l.rstrip("\n").split("\t")
    m = RELMAP.get(r)
    if not m: continue
    A, B = node2c.get(s), node2c.get(e)
    if not A or not B: continue
    for a in A:
        for b in B:
            if a == b: continue
            cs = float(M[a] @ M[b]) if have[a] and have[b] else None
            if cs is not None and cs < 0.3: continue      # sense gate: ConceptNet merges senses (river mouth, body mouth); the vectors must agree
            d = ev[pair(a, b)]; t, rel = m
            d["types"][t] += rel * min(float(w), 3.0) ** 0.5
            d["src"].add("c"); d["cn"] += rel * min(float(w), 3.0) ** 0.5; nedge += 1
            # direction: store (from,to) for directed types
            d.setdefault("dir", {}).setdefault(t, (a, b))
print("conceptnet evidence edges", nedge)

# 3b WordNet
syn_of = {i: wn.synset(c["syn"]) for i, c in enumerate(concepts) if c["syn"]}
syn2c = collections.defaultdict(list)
for i, s in syn_of.items(): syn2c[s].append(i)
def add_wn(a, b, t, s, directed=True):
    d = ev[pair(a, b)]; d["src"].add("w"); d["wn"] = max(d["wn"], s); d["types"][t] += s
    if directed: d.setdefault("dir", {}).setdefault(t, (a, b))
lex = {i: s_.lexname() for i, s_ in syn_of.items()}
CONCRETE = {"noun.food", "noun.animal", "noun.plant", "noun.artifact", "noun.body", "noun.substance", "noun.person", "noun.object", "noun.quantity", "noun.shape", "noun.group"}
children = collections.defaultdict(list)
for i, s in syn_of.items():
    for h in s.hypernyms() + s.instance_hypernyms(): children[h].append(i)
for i, s in syn_of.items():
    # ancestors up to 3 levels
    frontier = [s]; seen = {s}
    for depth in (1, 2, 3):
        nxt = []
        for x in frontier:
            for h in x.hypernyms() + x.instance_hypernyms():
                if h in seen: continue
                seen.add(h); nxt.append(h)
                if h.min_depth() >= 4:     # not the very top ("entity", "object", "someone"): those say nothing
                    for j in syn2c.get(h, []): add_wn(i, j, "category", {1: .8, 2: .6, 3: .4}[depth])
        frontier = nxt
    for rel, sc in ((s.part_meronyms(), .7), (s.substance_meronyms(), .6)):
        for m_ in rel:
            for j in syn2c.get(m_, []): add_wn(j, i, "part_of", sc)
    for lem in s.lemmas():
        for an in lem.antonyms():
            for j in syn2c.get(an.synset(), []): add_wn(i, j, "opposite", .9, False)
    for e_ in s.entailments() + s.causes():
        for j in syn2c.get(e_, []): add_wn(i, j, "cause_effect", .55)
for h, kids in children.items():   # co-hyponyms: same direct parent, only when the family is small enough to be a real group
    if 2 <= len(kids) <= 25 and lex.get(kids[0]) in CONCRETE:
        for x in range(len(kids)):
            for y in range(x + 1, len(kids)): add_wn(kids[x], kids[y], "same_group", .55, False)
print("after wordnet pairs", len(ev))

# 3c embeddings: mutual-ish nearest neighbours
K = 12
idxs = np.where(have)[0]
Mh = M[idxs]
for st in range(0, len(idxs), 1000):
    sim = Mh[st:st + 1000] @ Mh.T
    for r in range(sim.shape[0]):
        sim[r, st + r] = -1
    top = np.argpartition(-sim, K, axis=1)[:, :K]
    for r in range(sim.shape[0]):
        a = idxs[st + r]
        for t_ in top[r]:
            cs = float(sim[r, t_])
            if cs < 0.45: continue
            b = idxs[t_]; d = ev[pair(a, b)]; d["src"].add("e"); d["emb"] = max(d["emb"], cs)

# embedding score for every candidate pair that has any other evidence (so strength uses it too)
def cos_pair(a, b): return float(M[a] @ M[b]) if have[a] and have[b] else None
for (a, b), d in ev.items():
    if d["emb"] == 0:
        cs = cos_pair(a, b)
        if cs is not None: d["emb"] = max(cs, 0)

# 3d hand links (pack) and Claude's Hong Kong seed links
HAND = {"used_with": "goes_with", "used_for_by": "function", "place_of": "place", "part_of": "part_of", "opposite": "opposite", "same_group": "same_group", "action_object": "action_object",
        "maker_product": "goes_with", "wears": "goes_with", "typical_pair": "goes_with", "cause_effect": "cause_effect", "sequence": "sequence"}
hand_pairs = set()
for l in pack["links"]:
    a, b = ids[l["a"]], ids[l["b"]]; d = ev[pair(a, b)]; d["src"].add("h"); d["hand"] = 1.0
    d["types"][HAND[l["rel"]]] += 5; d.setdefault("dir", {})[HAND[l["rel"]]] = (a, b); d["handtype"] = HAND[l["rel"]]; hand_pairs.add(pair(a, b))
for p in seed_links:
    a, b = ids.get(p[0]), ids.get(p[1])
    if a is None or b is None: print("seed link skipped", p); continue
    d = ev[pair(a, b)]; d["src"].add("l"); d["llm"] = float(p[3]) if len(p) > 3 and p[3] else .6
    d["types"][p[2]] += 3; d.setdefault("dir", {})[p[2]] = (a, b)

llm_flag = []
for cid, pid, t_, st_ in llm_rows:
    a, b = ids[cid], ids[pid]
    if a == b: continue
    cs = cos_pair(a, b)
    weak = cs is not None and cs < 0.12        # self-check: the vectors see no relation (often property or Hong Kong culture links that vectors are bad at). Keep it, but lower its confidence.
    if weak: llm_flag.append((concepts[a]["en"], concepts[a]["yue"], concepts[b]["en"], concepts[b]["yue"], t_, st_, round(cs, 2)))
    d = ev[pair(a, b)]; d["src"].add("l"); d["llm"] = max(d["llm"], st_ / 9.0 * (0.7 if weak else 1.0)); d["llmweak"] = d.get("llmweak", True) and weak
    d["types"][t_] += 2.5; d.setdefault("dir", {}).setdefault(t_, (a, b))
print("llm links the vectors disagree with (kept, lower confidence)", len(llm_flag))
json.dump(llm_flag, open(WORK / "llm_flagged.json", "w"), ensure_ascii=False)

# ---------------- 4. calibrate the embedding score on the hand links, against HARD negatives ----------------
# positives: the 220 hand links. negatives: random pairs from the same WordNet domain (food with food, ...), so "related to anything in the same area" is not enough.
rng = random.Random(7)
bylex = collections.defaultdict(list)
for i, l_ in lex.items():
    if have[i]: bylex[l_].append(i)
pos_c = [cos_pair(a, b) for (a, b) in hand_pairs if cos_pair(a, b) is not None]
neg_pairs = []
keys = [k for k, v in bylex.items() if len(v) > 50]
while len(neg_pairs) < 6000:
    k = rng.choice(keys); a, b = rng.sample(bylex[k], 2)
    if pair(a, b) not in hand_pairs: neg_pairs.append((a, b))
neg_c = [float(M[a] @ M[b]) for a, b in neg_pairs]
x = np.array(pos_c + neg_c); y = np.array([1] * len(pos_c) + [0] * len(neg_c), float)
wts = np.where(y == 1, 0.5 * len(y) / len(pos_c), 0.5 * len(y) / len(neg_c))
bb, aa = 0.0, 1.0
for _ in range(4000):   # weighted logistic regression by gradient descent
    p = 1 / (1 + np.exp(-(aa * x + bb))); g = wts * (p - y)
    aa -= 0.8 * float((g * x).mean()); bb -= 0.8 * float(g.mean())
def s_emb(cs): return 1 / (1 + math.exp(-(aa * cs + bb)))
def auc(pos, neg): return float(np.mean([[1.0 if p_ > n_ else 0.5 if p_ == n_ else 0.0 for n_ in neg[:800]] for p_ in pos]))
report = dict(emb_calibration=dict(a=round(aa, 2), b=round(bb, 2), auc_hand_vs_samedomain_random=round(auc(pos_c, neg_c), 3), n_hand=len(pos_c), n_neg=len(neg_c)))
print("embedding calibration", report["emb_calibration"])

# ---------------- 5. combine ----------------
def grade_word(z): return 1 if z >= 5 else 2 if z >= 4.5 else 3 if z >= 4 else 4 if z >= 3.5 else 5
for c in concepts: c["grade"] = grade_word(c["zipf"])
TYPE_PRIORITY = ["opposite", "category", "part_of", "function", "place", "same_group", "action_object", "cause_effect", "sequence", "goes_with", "property", "similar", "related"]
links = []
for (a, b), d in ev.items():
    typed_sup = max(min(0.9, 1 - math.exp(-0.5 * d["cn"])) if d["cn"] > 0 else 0, d["wn"])
    se = s_emb(d["emb"]) if d["emb"] > 0 else 0
    strength = 0.55 * se + 0.45 * typed_sup + (0.08 if (se > 0.3 and typed_sup > 0) else 0)
    if d["hand"]: strength = max(strength, 0.85)
    if d["llm"]: strength = max(strength, 0.75 * d["llm"] + 0.25 * strength) if "h" not in d["src"] else strength   # Claude-written, weighted below hand-made and below corroborated links
    strength = min(strength, 0.99)
    if strength <= 0: continue
    nsrc = len(d["src"])
    # keep only links with typed evidence or embedding support strong enough; an embedding-only link needs to be near the top of the calibrated scale
    ea, eb = concepts[a]["en"], concepts[b]["en"]
    if "h" not in d["src"] and "l" not in d["src"] and len(ea) >= 4 and len(eb) >= 4 and (ea[:5] == eb[:5] or ea in eb or eb in ea): continue   # word-family pairs (lonely/loneliness) say nothing about meaning
    typed = [t for t in TYPE_PRIORITY if t in d["types"] and t != "related"]
    if "h" not in d["src"] and "l" not in d["src"]:
        if nsrc == 1 and "e" in d["src"] and d["emb"] < 0.55: continue
        if nsrc == 1 and "c" in d["src"] and d["cn"] < 0.9: continue     # one weak ConceptNet edge alone is noise
        if nsrc == 1 and ("w" in d["src"] or "c" in d["src"]) and d["emb"] < 0.45: continue   # a single dictionary edge must be backed by the vectors (spot-check: most errors were WordNet-only sibling links)
        if "e" not in d["src"] and d["emb"] < 0.35: continue
        if strength < 0.3: continue
    t = d.get("handtype") or (max(typed, key=lambda t_: (d["types"][t_], -TYPE_PRIORITY.index(t_))) if typed else ("related" if "related" in d["types"] else "related"))
    fr = d.get("dir", {}).get(t, (a, b))
    conf = 0.2 + 0.2 * (nsrc - 1) + (0.2 if d["emb"] >= 0.55 else 0) + (0.15 if "w" in d["src"] else 0)
    if "h" in d["src"]: conf = 0.95
    elif "l" in d["src"]: conf = min(0.5 + 0.12 * (nsrc - 1), 0.75) - (0.15 if d.get("llmweak") and nsrc == 1 else 0)
    conf = min(conf, 0.92)
    za, zb = concepts[a]["zipf"], concepts[b]["zipf"]
    ga, gb = concepts[a]["grade"], concepts[b]["grade"]
    links.append([fr[0], fr[1], t, round(strength, 3), round(conf, 3), "".join(sorted(d["src"])), max(ga, gb)])
# cap each word's links so hubs cannot dominate (keep the strongest 60 each)
deg = collections.defaultdict(list)
for k, l in enumerate(links): deg[l[0]].append((l[3], k)); deg[l[1]].append((l[3], k))
drop = set()
for w_, lst in deg.items():
    lst.sort(reverse=True)
    for _, k in lst[60:]:
        if "h" not in links[k][5]: drop.add(k)
links = [l for k, l in enumerate(links) if k not in drop]
# difficulty grade 1-5 (5 hardest): weaker links and rarer words are harder; strength is ranked so the grades spread evenly
order = sorted(range(len(links)), key=lambda k: links[k][3])
for r, k in enumerate(order):
    pct = r / max(1, len(order) - 1)          # 0 = weakest
    links[k][6] = 1 + int(round(4 * (0.6 * (1 - pct) + 0.4 * (links[k][6] - 1) / 4)))
print("links", len(links))

# ---------------- 5b. domain, concreteness and clusters (used by the games to pick distractors that cannot also be right) ----------------
dom = {}
for i, c in enumerate(concepts):
    if c["syn"]:
        ln = wn.synset(c["syn"]).lexname(); dom[i] = ln.split(".")[1] if ln.startswith("noun.") else ("adj" if ln.startswith("adj") else "verb")
syn_idx = np.array([i for i in dom if have[i]])
for i, c in enumerate(concepts):     # words with no WordNet sense (Hong Kong words, some pack words) take the most common domain among their nearest neighbours
    if i in dom: continue
    if have[i]:
        sims = M[syn_idx] @ M[i]; top = syn_idx[np.argsort(-sims)[:7]]
        dom[i] = collections.Counter(dom[j] for j in top).most_common(1)[0][0]
    else: dom[i] = "?"
PACK_CONCRETE = {"food", "drink", "kitchen", "household", "clothes", "body", "people", "place", "nature", "animal", "transport", "hobby", "health"}
CONC_DOMS = {"food", "animal", "plant", "artifact", "body", "object", "substance", "person", "location"}
pack_cat = {it["id"]: it["cat"] for it in pack["items"]}
for i, c in enumerate(concepts):
    if c["id"] in pack_cat: c["conc"] = int(pack_cat[c["id"]] in PACK_CONCRETE)
    else: c["conc"] = int(c["pos"] == "n" and dom[i] in CONC_DOMS and c["reg"] != "W" and c["zipf"] >= 3.3 and " " not in c["en"] or (c["reg"] == "H" and c["pos"] == "n" and dom[i] in CONC_DOMS))
    c["dom"] = dom[i]
K_CL = 96
rngk = np.random.default_rng(3)
Xh = M[have]; cent = Xh[rngk.choice(len(Xh), K_CL, replace=False)].copy()
for _ in range(25):
    asg = np.argmax(Xh @ cent.T, axis=1)
    for k in range(K_CL):
        m_ = Xh[asg == k]
        if len(m_): v = m_.mean(0); cent[k] = v / (np.linalg.norm(v) + 1e-9)
asg_all = np.argmax(M @ cent.T, axis=1)
for i, c in enumerate(concepts): c["cl"] = int(asg_all[i]) if have[i] else -1
CSIM = np.clip(cent @ cent.T, 0, 1)
# ---------------- 6. write ----------------
out = ROOT / "content/pack/network.tsv"
with open(out, "w", encoding="utf8") as f:
    f.write("# network v1: concepts then links. strength/conf are 0-99 (model scores, not human norms), grade 1-5 (5 hardest); src letters: h=hand-made, l=Claude hand-written (Hong Kong), c=ConceptNet, w=WordNet, e=embedding (Numberbatch)\n@concepts\n# id|en|yue|jyutping|pos|grade|zipf*10|register(P pack-checked, H Claude-written HK, S spoken-attested, s rare in speech corpus, W written only)|picture(0/1)|domain|cluster|concrete(0/1: an everyday thing you can picture)\n")
    for c in concepts:
        f.write(f"{c['id']}|{c['en']}|{c['yue']}|{c['jp']}|{c['pos']}|{c['grade']}|{int(round(c['zipf'] * 10))}|{c['reg']}|{c['pic']}|{c['dom']}|{c['cl']}|{c['conc']}\n")
    f.write("@clusters\n# cosine x 100 between cluster centres (96 clusters of the word vectors), row per cluster; two words in clusters with a high value are close in meaning\n")
    for r in CSIM: f.write(",".join(str(int(round(x * 99))) for x in r) + "\n")
    f.write("@links\n# a|b|type|strength|conf|src|grade   (a, b are line numbers in @concepts, from 0; directed types read 'a type b')\n")
    for a, b, t, s, c_, src, g in sorted(links, key=lambda l: (l[0], l[1])):
        f.write(f"{a}|{b}|{t}|{int(round(s * 99))}|{int(round(c_ * 99))}|{src}|{g}\n")
report.update(concepts=N, concepts_pack=n_pack, concepts_new=N - n_pack, links=len(links), pictured=sum(c["pic"] for c in concepts),
              by_type=dict(collections.Counter(l[2] for l in links)), by_source=dict(collections.Counter(l[5] for l in links)),
              by_grade=dict(collections.Counter(l[6] for l in links)), register=dict(collections.Counter(c["reg"] for c in concepts)),
              hand_links_in_network=sum(1 for l in links if "h" in l[5]))
json.dump(report, open(ROOT / "content/pack/network_report.json", "w"), indent=1)
json.dump(dict(concepts=concepts, links=links), open(WORK / "network_dump.json", "w"), ensure_ascii=False, default=str)
print(json.dumps(report, indent=1)[:1500]); print(out.stat().st_size, "bytes")
