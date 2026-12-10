"""Generate content/chars_jyutping.tsv: one most-likely Jyutping reading per Han character.
Source: pycantonese (rime-cantonese data, CC BY 4.0). Run: pip install pycantonese && python3 tools/gen_char_jyutping.py"""
import pycantonese as pc, re
rows = []
for cp in list(range(0x4E00, 0xA000)):
    c = chr(cp)
    r = pc.characters_to_jyutping(c)
    if len(r) == 1 and r[0][1] and re.fullmatch(r"[a-z]+[1-6]", r[0][1]):
        rows.append(f"{c}\t{r[0][1]}")
open("content/chars_jyutping.tsv", "w", encoding="utf-8").write("\n".join(rows) + "\n")
print(len(rows), "characters")
