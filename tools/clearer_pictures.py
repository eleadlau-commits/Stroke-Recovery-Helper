#!/usr/bin/env python3
"""Clearer pictures for words whose drawing did not make anyone say the word (lead, 2026-12-24: "three stars do not show
乾淨"). tools/fix_pictures.py drops those pictures; this script, run after it, gives a picture back where one can work:
  1. a better ARASAAC pictogram, picked by eye from the search results (a scene or an action, not a symbol),
  2. for opposite adjectives, a pair: the asked one on top in an orange frame, the other faded below it, stacked rather
     than side by side because of the patient's right-field loss (the same layout as thick/thin in fix_pictures.py).
Words that no picture can show (question words, days relative to today, feelings about the future, kinship) stay out.
Needs network access to api/static.arasaac.org. Run: python3 -I tools/clearer_pictures.py, then
python3 -I tools/build_pack.py --no-media."""
import io, pathlib, urllib.request
from PIL import Image, ImageDraw
root = pathlib.Path(__file__).resolve().parent.parent
IMG, PHOTO = root / "content/img", root / "content/photo"
LIC = "CC BY-NC-SA 4.0|Sergio Palao / ARASAAC, Government of Aragon"
ORANGE, SIZE = (232, 110, 20), 500

PICTOGRAM = {  # id: ARASAAC pictogram id (what it shows)
    "birthday": 28492,  # a girl behind a cake with candles, a calendar page
    "chop": 6224,       # chopping a tree with an axe
    "clean": 4680,      # (used in the pair below) a sparkling clean sock
    "cold": 35557,      # a person shivering in falling snow
    "count": 2714,      # a finger counting three dots
    "sick": 28742,      # a boy in bed with a thermometer
    "night": 26997,     # a house under a dark sky with the moon
    "open": 7020,       # opening a jar
    "play": 2439,       # two children playing with a ball
    "hug": 4550,        # two people hugging
    "quiet": 5936,      # a finger on the lips, "sss"
    "wait": 39062,      # people sitting in a waiting room
    "find": 21466,      # searching through a box
    "fix": 7263,        # a car and a spanner
    "point": 36964,     # a person pointing
    "give": 28431,      # one hand giving a ball to another
    "put": 5514,        # putting a ball into a box
    "strong": 4655,     # a muscular man flexing his arms
    "dry": 4741,        # jeans drying in the sun (pairs with wet: jeans dripping)
    "learn": 2387,      # a girl studying a book
}


def save(i, im, source):
    for d in (IMG, PHOTO):
        if d.exists(): im.convert("RGB").save(d / f"{i}.jpg", quality=85)
    for lic in (root / "content/LICENSES.tsv", PHOTO / "LICENSES.tsv"):
        if not lic.exists(): continue
        lines = [l for l in lic.read_text(encoding="utf-8").splitlines() if not l.startswith(f"{i}|img/")]
        lines.append(f"{i}|img/{i}.jpg|{source}")
        lic.write_text("\n".join(lines) + "\n", encoding="utf-8")


def fetch(pid):
    cache = pathlib.Path("/tmp/arasaac500") / f"{pid}.png"
    if cache.exists(): png = cache.read_bytes()
    else:
        req = urllib.request.Request(f"https://static.arasaac.org/pictograms/{pid}/{pid}_500.png", headers={"User-Agent": "SRH-PictureBuilder/1.0"})
        png = urllib.request.urlopen(req, timeout=60).read(); cache.parent.mkdir(exist_ok=True); cache.write_bytes(png)
    im = Image.open(io.BytesIO(png)).convert("RGBA"); bg = Image.new("RGBA", im.size, "white"); bg.alpha_composite(im)
    return bg.convert("RGB").resize((SIZE, SIZE), Image.LANCZOS)


def fit(im, w, h):
    """Scale an object picture (white background) to fit w x h, cropped to its ink first."""
    g = im.convert("L").point(lambda v: 255 if v < 245 else 0); box = g.getbbox() or (0, 0, *im.size)
    im = im.crop(box); s = min(w / im.width, h / im.height)
    return im.resize((max(1, int(im.width * s)), max(1, int(im.height * s))), Image.LANCZOS)


def pair(top, bottom):
    """Asked picture on top in an orange frame, the other below it, faded. Both are (image, scale 0-1 of the half)."""
    S = SIZE * 2; out = Image.new("RGB", (S, S), "white"); half = S // 2
    for r, (im, sw, sh) in enumerate((top, bottom)):
        cell = Image.new("RGB", (S, half), "white"); o = fit(im, int((S - 120) * sw), int((half - 60) * sh))
        cell.paste(o, ((S - o.width) // 2, (half - o.height) // 2))
        if r == 1: cell = Image.blend(cell, Image.new("RGB", cell.size, "white"), 0.65)
        out.paste(cell, (0, r * half))
    ImageDraw.Draw(out).rounded_rectangle([28, 20, S - 28, half - 12], radius=48, outline=ORANGE, width=18)
    return out.resize((SIZE, SIZE), Image.LANCZOS)


def glass(level):
    """A drinking glass, filled with water to `level` (0 = empty, 1 = full)."""
    im = Image.new("RGB", (400, 500), "white"); d = ImageDraw.Draw(im)
    top, bot, l, r, lb, rb = 30, 470, 60, 340, 100, 300
    if level > 0:
        y = bot - (bot - top - 20) * level
        xl = lb + (l - lb) * (bot - y) / (bot - top); xr = rb + (r - rb) * (bot - y) / (bot - top)
        d.polygon([(xl, y), (xr, y), (rb, bot), (lb, bot)], fill=(120, 185, 235))
    d.line([(l, top), (lb, bot), (rb, bot), (r, top)], fill=(0, 0, 0), width=12, joint="curve")
    return im


def pencil(length):
    im = Image.new("RGB", (900, 140), "white"); d = ImageDraw.Draw(im); x0, x1, y0, y1 = 20, 20 + length, 35, 105
    d.rectangle([x0, y0, x1 - 90, y1], fill=(250, 200, 30), outline=(0, 0, 0), width=8)
    d.rectangle([x0, y0, x0 + 50, y1], fill=(240, 140, 150), outline=(0, 0, 0), width=8)
    d.polygon([(x1 - 90, y0), (x1, (y0 + y1) / 2), (x1 - 90, y1)], fill=(235, 205, 160), outline=(0, 0, 0), width=8)
    d.polygon([(x1 - 30, (y0 + y1) / 2 - 12), (x1, (y0 + y1) / 2), (x1 - 30, (y0 + y1) / 2 + 12)], fill=(0, 0, 0))
    return im.crop((0, 0, x1 + 20, 140))


if __name__ == "__main__":
    for i, pid in PICTOGRAM.items():
        if i == "clean": continue
        save(i, fetch(pid), f"ARASAAC pictogram {pid}|{LIC}"); print("pictogram", i, pid)
    apple = Image.open(root / "content/photo/apple.jpg").convert("RGB")
    row = next(l for l in (root / "content/LICENSES.tsv").read_text(encoding="utf-8").splitlines() if l.startswith("apple|img/"))
    apple_lic = "|".join(row.split("|")[3:5]) + f" (apple photo: {row.split('|')[2].split(' (')[0]}, by {row.split('|')[4]})"
    person = fetch(4656)  # a standing man
    wide = lambda f: fit(person, 400, 480).resize((int(fit(person, 400, 480).width * f), fit(person, 400, 480).height))
    full, empty, longp, shortp = glass(0.9), glass(0), pencil(820), pencil(300)
    sock_clean, sock_dirty = fetch(4680), Image.open(root / "content/img/dirty.jpg").convert("RGB")
    drawn = "drawn for this app"
    pairs = {  # id: (top, bottom, what), each (image, width share, height share)
        "big": ((apple, 1, 1), (apple, .25, .3), "the same apple photo, big in an orange frame, small and faded below"),
        "small": ((apple, .25, .3), (apple, 1, 1), "the same apple photo, small in an orange frame, big and faded below"),
        "full": ((full, 1, 1), (empty, 1, 1), "a full glass of water in an orange frame, an empty glass faded below"),
        "empty": ((empty, 1, 1), (full, 1, 1), "an empty glass in an orange frame, a full glass faded below"),
        "long": ((longp, 1, 1), (shortp, 300 / 820, 1), "a long pencil in an orange frame, a short pencil faded below"),
        "short": ((shortp, 300 / 820, 1), (longp, 1, 1), "a short pencil in an orange frame, a long pencil faded below"),
        "fat": ((wide(2.0), 1, 1), (wide(0.5), 1, 1), "a fat man in an orange frame, a thin man faded below (ARASAAC 4656, widened and narrowed)"),
        "skinny": ((wide(0.5), 1, 1), (wide(2.0), 1, 1), "a thin man in an orange frame, a fat man faded below (ARASAAC 4656, narrowed and widened)"),
        "clean": ((sock_clean, 1, 1), (sock_dirty, 1, 1), "a clean sock (ARASAAC 4680) in an orange frame, the dirty sock faded below"),
    }
    for i, (top, bottom, what) in pairs.items():
        lic = LIC if i in ("fat", "skinny", "clean") else "CC BY-NC-SA 4.0|this project"
        if i in ("big", "small"): lic = apple_lic
        save(i, pair(top, bottom), f"{drawn}: {what}|{lic}"); print("pair", i)
