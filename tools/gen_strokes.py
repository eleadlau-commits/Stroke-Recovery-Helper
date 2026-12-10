#!/usr/bin/env python3
"""Build android/app/src/main/assets/strokes.txt from Make Me a Hanzi graphics.txt (Arphic Public License, derived from Arphic PL KaitiM GB / UKai).
usage: gen_strokes.py graphics.txt chars.txt out.txt
One line per character: char|svg path;svg path;...|x,y x,y ...;x,y ...  (paths in the source's y-up space, medians already flipped to screen space, 1024 square)."""
import json, sys
src, chars, out = sys.argv[1:4]
want = set(open(chars, encoding='utf8').read().strip())
n = 0
with open(src, encoding='utf8') as f, open(out, 'w', encoding='utf8') as o:
    for line in f:
        d = json.loads(line)
        if d['character'] in want:
            med = ';'.join(' '.join(f"{x},{900 - y}" for x, y in m) for m in d['medians'])
            o.write(f"{d['character']}|{';'.join(d['strokes'])}|{med}\n"); n += 1
print(n, 'characters', file=sys.stderr)
