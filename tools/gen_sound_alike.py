#!/usr/bin/env python3
"""Sound-alike cues for one-character Cantonese words (referee: the Jyutping onset "b…" means nothing to a person who does not read Jyutping).
For every one-character word in the pack (content/pack/bank_ext.tsv, content/bank.tsv) pick a common character with the same onset and rhyme
but a DIFFERENT tone (杯 bui1 -> 背 bui3), that is NOT a word in the bank itself, not one of the characters of the target, not a particle, and
not offensive or unlucky. The cue is spoken and shown: 杯 -> 好似「背」.
Never an exact homophone (same syllable AND tone: 筆 bat1 -> 畢 bat1): said aloud it IS the answer, so repeating it would be logged as naming
with light help (referee, Dec 2026). Never a tone that is a normal merger of the target's (2~5, 4~6, Rulings.mergedTones): the classifier
accepts that as the word itself. A word with no such near-neighbour has no sound-alike: its first-sound cue stays the Jyutping onset.

Frequency and readings come from the Hong Kong Cantonese Corpus (HKCanCor, via pycantonese: pip install pycantonese): a character is used
only when its main reading in the corpus (at least 60% of its uses; seen at least 5 times) is the cue syllable, so the voice reads it as meant.
content/chars_jyutping.tsv is used for characters the corpus has too few times to judge (they are then skipped: common characters only).

Writes content/src/sound_alike.tsv (word|jyutping|cue character|cue jyutping|same tone, always 0|corpus count) and
core/src/commonMain/kotlin/srh/core/SoundAlikeData.kt. Hand overrides: OVERRIDE below (hand-checked by Claude, needs a native check; wins over the corpus pick).
usage: python3 -I tools/gen_sound_alike.py
"""
import os, re, collections
import pycantonese

root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BANKS = [os.path.join(root, 'content/pack/bank_ext.tsv'), os.path.join(root, 'content/bank.tsv')]
OUT_TSV = os.path.join(root, 'content/src/sound_alike.tsv')
OUT_KT = os.path.join(root, 'core/src/commonMain/kotlin/srh/core/SoundAlikeData.kt')

# Never a cue: particles and grammar words (odd said alone), rude, crude, death, illness and other unlucky words, and characters a person
# might take for a different everyday meaning. Found by reading the whole generated list (hand check, Dec 2026).
BLOCK = set(
    '嘅咗喇啦呀嘛咩囉喎噃㗎嚟咋啩吖喺佢哋嗰啲乜咁噉嘢冇唔係就都仲咪嘞喂哦哎噢呢吓嘩'   # particles, pronouns, grammar
    '屎尿屁屌撚閪柒鳩㞗𨳒𨶙嫖妓娼賤淫姦'   # rude or crude
    '死殺屍墳葬喪亡鬼癌病毒瘟癲傻蠢戇衰賊盜奸騙'   # death, illness, insults, crime
    '的了是不在有我你他她它們這那個也和'   # Mandarin-style grammar words that read oddly as a cue
    '俾揾搞來咸啫咦唉哈拃櫈檯干盃'   # another spelling of a bank word (畀 俾, 搵 揾, 攪 搞, 嚟 來, 鹹 咸, 凳 櫈, 枱 檯, 乾 干, 杯 盃), particles
    '零成下姐'   # spoken readings (零 leng4, 成 seng4, 下 haa5, 姐 ze1) that a voice reading the character alone says differently
    '鮓噓氈'   # odd or slangy alone (鮓 "lousy"), or a likely word in its own right (氈 blanket)
)
# Tone pairs the classifier accepts as the same word (Rulings.mergedTones): a cue in a merged tone is a homophone for many speakers.
MERGED = {(2, 5), (5, 2), (4, 6), (6, 4)}
def tone(s): return int(s[-1])
def near_not_same(cj, syl):
    """True when the cue differs from the target only in tone, and the tone is neither the same nor a normal merger."""
    return toneless(cj) == toneless(syl) and tone(cj) != tone(syl) and (tone(cj), tone(syl)) not in MERGED
# Hand overrides: word|jyutping -> cue character (a clearer everyday word than the corpus pick), or '' for no sound-alike (the onset stays).
OVERRIDE = {
    # a clearer everyday character than the corpus pick
    '蝦|haa1': '霞', '蟹|haai5': '孩', '去|heoi3': '許', 
    '煎|zin1': '箭', '喊|haam3': '函',
    # words the corpus had nothing for (readings checked against chars_jyutping.tsv)
    '橙|caang2': '撐', '麵|min6': '免', '面|min6': '免', '眼|ngaan5': '雁', '牛|ngau4': '偶',
    '骨|gwat1': '掘', '廟|miu2': '苗', '拉|laai1': '賴', '跌|dit3': '秩',
    '甜|tim4': '添',
    # different-tone near-neighbours for words whose corpus pick was an exact homophone (hand-picked, readings from chars_jyutping.tsv)
    '遮|ze1': '借', '牙|ngaa4': '雅', '腦|nou5': '怒', '山|saan1': '傘', '閂|saan1': '傘',
    '嬲|nau1': '紐', '問|man6': '敏', '暖|nyun5': '嫩', '聽|teng1': '艇', '筆|bat1': '拔', '答|daap3': '踏', '沙|saa1': '灑',
    '學|hok6': '殼', '滑|waat6': '挖', '壞|waai6': '歪',
    # hand check of the different-tone list (Dec 2026): a clearer or kinder everyday character than the corpus pick
    '苦|fu2': '富', '褲|fu3': '夫', '椅|ji2': '意', '心|sam1': '審', '深|sam1': '審', '矮|ngai2': '藝',
    '星|sing1': '勝', '繩|sing2': '勝', '鹽|jim4': '掩', '被|pei5': '皮',
    # the cue would be the word's own reading pronunciation (錢 cin2, read cin4: 前), or only an odd or grammar character is left
    '錢|cin2': '', '簿|bou2': '', '袋|doi2': '', '枱|toi2': '', '糖|tong2': '', '蛋|daan2': '', '鞋|haai4': '', '魚|jyu4': '', '海|hoi2': '',
    # no good sound-alike (a colloquial reading, a unique syllable, or only rare characters): the first-sound cue stays the onset
    '嗌|aai3': '', '草|cou2': '粗', '醋|cou3': '粗',
    '釘|deng1': '', '掟|deng3': '', '石|sek6': '',
    '靚|leng3': '', '醒|seng2': '', '鏡|geng3': '', '驚|geng1': '', '頸|geng2': '',
}
CHARS = dict(l.rstrip('\n').split('\t')[:2] for l in open(os.path.join(root, 'content/chars_jyutping.tsv'), encoding='utf8') if '\t' in l)

items = []
seen = set()
bank_chars = set()
for f in BANKS:
    for l in open(f, encoding='utf8'):
        if l.startswith('#') or not l.strip(): continue
        p = l.rstrip('\n').split('|')
        if len(p) < 5: continue
        w, jp = p[3], p[4].strip()
        if len(w) == 1: bank_chars.add(w)
        if len(w) == 1 and jp and (w, jp) not in seen:
            seen.add((w, jp)); items.append((w, jp))
# written forms of one-character words (站 for 企) are targets too in spirit: never use them as a cue
for f in BANKS:
    for l in open(f, encoding='utf8'):
        if l.startswith('#') or not l.strip(): continue
        p = l.rstrip('\n').split('|')
        if len(p) > 5 and len(p[3]) == 1 and len(p[5]) == 1: bank_chars.add(p[5])

# character -> reading counts from HKCanCor (only tokens whose characters and syllables line up one to one)
reading = collections.defaultdict(collections.Counter)
freq = collections.Counter()
for t in pycantonese.hkcancor().tokens():
    if not t.jyutping or not t.word: continue
    syl = re.findall(r'[a-z]+[1-6]', t.jyutping)
    chars = [c for c in t.word if '一' <= c <= '鿿']
    if len(syl) != len(chars) or len(chars) != len(t.word): continue
    for c, s in zip(chars, syl):
        reading[c][s] += 1; freq[c] += 1

def main_reading(c):
    r = reading.get(c)
    if not r: return None
    s, n = r.most_common(1)[0]
    return s if n >= 0.6 * sum(r.values()) else None

def toneless(s): return s.rstrip('123456')

by_syl = collections.defaultdict(list)
for c in freq:
    m = main_reading(c)
    if m and freq[c] >= 3 and c not in BLOCK and c not in bank_chars:
        by_syl[toneless(m)].append((c, m, freq[c]))

rows = []
for w, jp in sorted(items, key=lambda x: x[1]):
    syl = jp.split()[0]
    key = f'{w}|{syl}'
    if key in OVERRIDE:
        c = OVERRIDE[key]
        if c:
            cj = CHARS.get(c) or main_reading(c) or syl
            assert near_not_same(cj, syl), f'{key}: {c} reads {cj}: not a different-tone near-neighbour'
            assert c not in bank_chars and c not in BLOCK, f'{key}: {c} is a bank word or blocked'
            rows.append((w, syl, c, cj, int(cj == syl), freq[c]))
        continue
    # same onset and rhyme, another tone that is not a normal merger of the target's; seen at least 5 times in the corpus
    pool = [x for x in by_syl.get(toneless(syl), []) if x[0] != w and near_not_same(x[1], syl) and x[2] >= 5
            and CHARS.get(x[0], x[1]) == x[1]]   # read the same on its own (儲 cyu5, 錫 sik3): else a voice would say it differently
    if not pool: continue
    c, m, n = max(pool, key=lambda x: x[2])
    rows.append((w, syl, c, m, int(m == syl), n))

with open(OUT_TSV, 'w', encoding='utf8') as f:
    f.write('# GENERATED by tools/gen_sound_alike.py (HKCanCor frequencies). word|jyutping|cue|cue jyutping|same tone (always 0)|corpus count\n')
    for r in rows: f.write('|'.join(map(str, r)) + '\n')
with open(OUT_KT, 'w', encoding='utf8') as f:
    f.write('package srh.core\n\n')
    f.write('// GENERATED by tools/gen_sound_alike.py from the HKCanCor corpus (content/src/sound_alike.tsv). Rerun the script to change it.\n')
    f.write('// word|its jyutping|a common character with the same onset and rhyme in another tone (never an exact homophone)|that character\'s jyutping\n')
    f.write('internal object SoundAlikeData {\n    const val ROWS = """\n')
    for r in rows: f.write(f'{r[0]}|{r[1]}|{r[2]}|{r[3]}\n')
    f.write('"""\n}\n')
assert not any(r[4] for r in rows), 'an exact homophone slipped in'
print(f'{len(rows)} of {len(items)} one-character words have a different-tone sound-alike; {len(items) - len(rows)} fall back to the onset')
missing = [f'{w}{jp}' for w, jp in items if not any(r[0] == w and r[1] == jp.split()[0] for r in rows)]
if missing: print('no sound-alike (onset only):', ' '.join(missing))
