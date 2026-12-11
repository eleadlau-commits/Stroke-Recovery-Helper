#!/usr/bin/env python3
"""Replace pictures that are wrong or culturally confusing for a Hong Kong / UK user (2026-12-11 phone test).
ARASAAC pictograms are Spanish-made: weekday strips use Spanish letters (L M X J V S D), money is euros, the
"temple" is a church, the post office is Spain's yellow Correos, and some carry Spanish text. This script:
  1. swaps in better ARASAAC pictograms (ids picked by eye from the search results),
  2. draws Hong Kong style weekday strips (一 二 三 四 五 六 日, Sunday in red) for monday..sunday,
  3. paints over Spanish onomatopoeia in sneeze and thunder.
Needs network access to api/static.arasaac.org and a CJK font (WenQuanYi Zen Hei or Noto CJK).
Run: python3 -I tools/fix_pictures.py"""
import io, pathlib, urllib.request
from PIL import Image, ImageDraw, ImageFont
root = pathlib.Path(__file__).resolve().parent.parent
IMG, PHOTO = root / "content/img", root / "content/photo"
LIC = "CC BY-NC-SA 4.0|Sergio Palao / ARASAAC, Government of Aragon"
SWAP = {  # id: ARASAAC pictogram id, and why
    "money": 5091,         # euro notes and coins -> dollar sign (HK$, also reads as money in the UK)
    "bank": 36830,         # euro sign on the door -> dollar sign
    "temple": 39573,       # Spanish church -> Chinese temple
    "postoffice": 36233,   # yellow Correos -> red post box
    "wave": 6009,          # a sea wave for the action "wave" -> person waving
    "chop": 10185,         # a pork chop for the action "chop" -> cutting vegetables
    "kitchen_room": 33070, # a frying pan for the room -> a kitchen
    "remember": 37369,     # Spanish note "dia 3 MEDICO" -> no text
}
def save(i, im, source):
    for d in (IMG, PHOTO):
        if d.exists(): im.save(d / f"{i}.jpg", quality=85)
    for lic in (root / "content/LICENSES.tsv", PHOTO / "LICENSES.tsv"):
        if not lic.exists(): continue
        lines = lic.read_text(encoding="utf-8").splitlines()
        lines = [l for l in lines if not l.startswith(f"{i}|img/")]
        lines.append(f"{i}|img/{i}.jpg|{source}")
        lic.write_text("\n".join(lines) + "\n", encoding="utf-8")
def fetch(pid):
    png = urllib.request.urlopen(f"https://static.arasaac.org/pictograms/{pid}/{pid}_500.png", timeout=30).read()
    im = Image.open(io.BytesIO(png)).convert("RGBA"); bg = Image.new("RGB", im.size, "white"); bg.paste(im, mask=im.split()[3]); return bg
for i, pid in SWAP.items():
    save(i, fetch(pid), f"ARASAAC pictogram {pid}|{LIC}")
    print("swapped", i, pid)
font = next(p for p in ["/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc", "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"] if pathlib.Path(p).exists())
DAYS = ["monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"]
for k, day in enumerate(DAYS):
    im = Image.new("RGB", (500, 500), "white"); d = ImageDraw.Draw(im)
    w, x0, y0 = 62, 33, 219
    for j, ch in enumerate("一二三四五六日"):
        x = x0 + j * w; big = j == k
        box = (x - 8, y0 - 22, x + w + 8, y0 + w + 22) if big else (x, y0, x + w, y0 + w)
        if not big: d.rectangle(box, fill="white", outline="black", width=3)
        f = ImageFont.truetype(font, 58 if big else 40)
        col = (214, 40, 40) if j == 6 else (40, 80, 160)
        if big: continue
        d.text(((box[0] + box[2]) / 2, (box[1] + box[3]) / 2), ch, font=f, fill=col, anchor="mm")
    x = x0 + k * w; box = (x - 8, y0 - 22, x + w + 8, y0 + w + 22)   # the day itself, drawn last so it sits on top
    d.rectangle(box, fill=(214, 226, 70), outline="black", width=6)
    d.text(((box[0] + box[2]) / 2, (box[1] + box[3]) / 2), "一二三四五六日"[k], font=ImageFont.truetype(font, 58), fill=(214, 40, 40) if k == 6 else (40, 80, 160), anchor="mm")
    save(day, im, "drawn for this app (Hong Kong weekday strip, after the ARASAAC design)|CC BY-NC-SA 4.0|this project, adapted from ARASAAC")
    print("drew", day)
# Spanish words drawn inside two pictures
for i, (pid, poly) in {"sneeze": (16703, [(294, 212), (455, 158), (476, 212), (302, 256)]), "thunder": (3225, [(170, 410), (455, 410), (455, 478), (170, 478)])}.items():
    im = fetch(pid)
    fill = im.getpixel((420, 380)) if i == "thunder" else (255, 255, 255)
    ImageDraw.Draw(im).polygon(poly, fill=fill)
    save(i, im, f"ARASAAC pictogram {pid} (Spanish text removed)|{LIC}")
    print("cleaned", i)
