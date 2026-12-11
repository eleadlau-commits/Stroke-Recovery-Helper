#!/usr/bin/env python3
"""Check content/src/cues.tsv against the pack and write core/src/commonMain/kotlin/srh/core/CueData.kt.
Every pack item must have one row. A cue is either text in both languages or "-" (no sensible answer: never offered).
Fails (exit 1) when a row is missing or extra, a field is malformed, a carrier has no gap, or any cue text contains the item's own word
(Cantonese word in the Cantonese text, English word or its -s/-es/-ing/-ed forms in the English text; either word in the other text too).
usage: python3 -I tools/gen_cues.py [--check]"""
import sys, os, re
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(root, 'content/src/cues.tsv')
BANK = os.path.join(root, 'content/pack/bank_ext.tsv')
OUT = os.path.join(root, 'core/src/commonMain/kotlin/srh/core/CueData.kt')
GAP = '＿＿'
KEYS = {'order', 'when', 'who', 'does', 'with', 'like', 'opposite'}

def gloss(en): return re.sub(r'\s*\([^)]*\)', '', en).strip()
items = {}
for l in open(BANK, encoding='utf8').read().splitlines():
    if not l.strip() or l.startswith('#'): continue
    r = l.split('|'); items[r[0]] = dict(id=r[0], cat=r[1], en=gloss(r[2]), yue=r[3])

# English for the "*" carrier: article from the word (plural and mass nouns take none)
PLURAL = {'grapes', 'cherries', 'peas', 'chips', 'crisps', 'bean sprouts', 'red dates', 'chopsticks', 'scissors', 'glasses', 'tissues', 'trousers',
          'shoes', 'socks', 'earrings', 'gloves', 'shorts', 'pyjamas', 'slippers', 'underpants', 'sandals', 'boots', 'sunglasses', 'matches',
          'dentures', 'eye drops', 'playing cards', 'headphones', 'lips', 'scales', 'noodles', 'dice'}
MASS = {'rice', 'bread', 'milk', 'cheese', 'chocolate', 'ice cream', 'chicken', 'soup', 'honey', 'salt', 'sugar', 'oil', 'pork', 'beef', 'tofu', 'congee',
        'pizza', 'roast goose', 'barbecue pork', 'soy sauce', 'vinegar', 'jam', 'butter', 'yoghurt', 'popcorn', 'seaweed', 'spinach', 'lettuce', 'celery',
        'cabbage', 'broccoli', 'garlic', 'ginger', 'corn', 'water', 'tea', 'coffee', 'juice', 'beer', 'red wine', 'soya milk', 'cola', 'milk tea', 'lemon tea',
        'coffee with tea', 'chrysanthemum tea', 'money', 'paper', 'medicine', 'toothpaste', 'shampoo', 'toilet paper', 'washing powder', 'sellotape', 'glue',
        'thread', 'rope', 'wool', 'ointment', 'cough syrup', 'medicated oil', 'Chinese herbal medicine', 'mahjong', 'Chinese chess',
        'sticky tape', 'choy sum', 'bitter melon', 'winter melon', 'lotus root', 'white radish', 'spring onion', 'mooncake', 'red bean soup', 'chilli',
        'vegetable', 'sand', 'grass', 'fog', 'snow', 'rain', 'wind', 'fire', 'thunder', 'lightning', 'bamboo'}
THE = {'sun', 'moon', 'sea', 'wind', 'MTR'}
def art(en):
    if en in PLURAL: return ''
    if en in MASS: return 'some '
    if en in THE: return 'the '
    return 'an ' if en[0].lower() in 'aeiou' else 'a '
def be(en): return 'These are ' if en in PLURAL else 'This is '
CARRIER = {
    'food': lambda w: ('我想食' + GAP, "I'd like to eat " + (art(w) if w not in MASS else 'some ') + GAP),
    'drink': lambda w: ('我想飲' + GAP, "I'd like to drink some " + GAP),
    'animal': lambda w: ('呢種動物係' + GAP, 'This animal is ' + ('' if w in PLURAL else art(w).replace('some ', '')) + GAP),
    'body': lambda w: ('呢度係' + GAP, ('These are my ' if w in PLURAL else 'This is my ') + GAP),
    'place': lambda w: ('我而家去' + GAP, "I'm going to the " + GAP),
}
def thing(w): return ('呢個係' + GAP, be(w) + ('' if w in PLURAL else art(w).replace('some ', '')) + GAP)

errs = []
def contains(text, item, lang):
    yue, en = item['yue'], item['en']
    hits = []
    if yue and yue in text: hits.append(yue)
    words = [en] + ([en[:-1]] if en.endswith('s') and len(en) > 3 else [])
    for w in words:
        if re.search(r'(?<![A-Za-z])' + re.escape(w) + r'(s|es|ing|ed|d)?(?![A-Za-z])', text, re.I): hits.append(w)
    return hits

rows, seen = [], set()
for n, l in enumerate(open(SRC, encoding='utf8').read().splitlines(), 1):
    if not l.strip() or l.startswith('#'): continue
    p = l.split('|')
    if len(p) != 6: errs.append(f'{n}: {len(p)} fields'); continue
    iid = p[0]
    if iid not in items: errs.append(f'{n}: {iid} is not a pack item'); continue
    if iid in seen: errs.append(f'{n}: duplicate {iid}')
    seen.add(iid); it = items[iid]
    out = [iid]
    for k, f in zip(('group', 'use', 'place', 'clue', 'carrier'), p[1:]):
        f = f.strip()
        key = ''
        if f == '-': out += ['', '', ''] if k == 'clue' else ['', '']; continue
        if f == '*':
            if k != 'carrier': errs.append(f'{n}: {iid} "*" only for carrier'); continue
            t = CARRIER.get(it['cat'], thing)(it['en']) if it['cat'] in CARRIER or it['cat'] in ('kitchen', 'household', 'clothes', 'health', 'money', 'hobby', 'nature') else None
            if t is None: errs.append(f'{n}: {iid}: no "*" carrier for category {it["cat"]}'); continue
            yue, en = t
        else:
            if k == 'clue':
                m = re.match(r'(\w+):\s*(.*)$', f)
                if not m or m.group(1) not in KEYS: errs.append(f'{n}: {iid} clue needs a key ({f})'); continue
                key, f = m.group(1), m.group(2)
            if f.count(' / ') != 1: errs.append(f'{n}: {iid} {k} needs "yue / en": {f}'); continue
            yue, en = [x.strip() for x in f.split(' / ')]
        if not yue or not en: errs.append(f'{n}: {iid} {k} empty side'); continue
        if k == 'carrier' and (GAP not in yue or GAP not in en): errs.append(f'{n}: {iid} carrier needs {GAP}')
        if re.search(r'[A-Za-z]{3,}', yue) and iid not in ('baby',): errs.append(f'{n}: {iid} {k}: English in the Cantonese text: {yue}')
        if re.search(r'[一-鿿]', en): errs.append(f'{n}: {iid} {k}: Chinese in the English text: {en}')
        if '俾' in yue: errs.append(f'{n}: {iid}: 俾 (use 畀)')
        for side in (yue, en):
            h = contains(side, it, k)
            if h: errs.append(f'{n}: {iid} {k} gives the word away ({"/".join(h)}): {side}')
        if '|' in yue + en or '\n' in yue + en: errs.append(f'{n}: bad character')
        out += [key, yue, en] if k == 'clue' else [yue, en]
    rows.append(out)
for iid in items:
    if iid not in seen: errs.append(f'missing row: {iid}')
if errs:
    print('\n'.join(errs)); print(f'{len(errs)} problems'); sys.exit(1)
if '--check' in sys.argv: print(f'ok: {len(rows)} items'); sys.exit(0)

# One line per item: id|group yue|group en|use yue|use en|place yue|place en|clue key|clue yue|clue en|carrier yue|carrier en.
# Split into constants under 60 KB (UTF-8) each: the JVM limits one string constant to 65,535 bytes.
lines = ['|'.join(r) for r in rows]
chunks, cur, size = [], [], 0
for l in lines:
    b = len(l.encode('utf8')) + 1
    if size + b > 60000: chunks.append(cur); cur, size = [], 0
    cur.append(l); size += b
chunks.append(cur)
with open(OUT, 'w', encoding='utf8') as o:
    o.write('package srh.core\n\n// GENERATED by tools/gen_cues.py from content/src/cues.tsv. Edit that file, then rerun the script.\n')
    o.write('// id|group yue|group en|use yue|use en|place yue|place en|clue key|clue yue|clue en|carrier yue|carrier en ("" = no such cue for this item)\n')
    o.write('internal object CueData {\n')
    for i, c in enumerate(chunks):
        o.write(f'    private const val C{i} = """\n' + '\n'.join(c).replace('$', '${"$"}') + '\n"""\n')
    o.write('    val ROWS: String get() = ' + ' + '.join(f'C{i}' for i in range(len(chunks))) + '\n}\n')
print(f'wrote {OUT}: {len(rows)} items, {len(chunks)} chunks')
