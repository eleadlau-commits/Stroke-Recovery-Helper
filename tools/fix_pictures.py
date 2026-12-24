#!/usr/bin/env python3
"""Replace pictures that are wrong or culturally confusing for a Hong Kong / UK user (2026-12-11 phone test).
ARASAAC pictograms are Spanish-made: weekday strips use Spanish letters (L M X J V S D), money is euros, the
"temple" is a church, the post office is Spain's yellow Correos, and some carry Spanish text. This script:
  1. swaps in better ARASAAC pictograms (ids picked by eye from the search results),
  2. draws Hong Kong style weekday strips (一 二 三 四 五 六 日, Sunday in red) for monday..sunday,
  3. paints over Spanish onomatopoeia in sneeze and thunder,
  4. (second review, 2026-12-11) fixes verbs and adjectives that were shown as objects, euro signs, Spanish text,
     identical pictures for different words, and non-Hong Kong cues; draws a few pictures there was no pictogram for;
     drops pictures that could not be fixed (the item then stays out of picture exercises; its emoji is blanked in
     the source tables so the app shows no wrong picture either).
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
    cache = pathlib.Path("/tmp/arasaac500") / f"{pid}.png"   # downloaded pictograms are data only; cached between runs
    if cache.exists(): png = cache.read_bytes()
    else:
        png = urllib.request.urlopen(f"https://static.arasaac.org/pictograms/{pid}/{pid}_500.png", timeout=30).read()
        cache.parent.mkdir(exist_ok=True); cache.write_bytes(png)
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

# ---------------------------------------------------------------------------------------------------------------
# Part 2 (2026-12-11 review of every picture). Every pictogram id below was looked at full size before use.
import numpy as np
SWAP2 = {
    # P0
    "watch": 2549, "restaurant": 32408, "pharmacy": 37368, "supermarket": 6618, "wash": 2371,
    "wash_hands": 8975, "turn_off": 8027, "choose": 30510, "mop_v": 3323,
    # P1: identical or near-identical pictures for different words
    "lamp": 4936, "turn_on": 8103, "clinic": 35121, "knit": 9040, "kick": 5961, "pay": 39710, "lock": 37200,
    "pork": 29193, "glasses": 3329, "shorts": 13638, "broom": 2693, "sweep": 2658,
    # verbs and adjectives that were shown as objects
    "cut": 5975, "wipe": 4878, "knock": 4687, "carry": 8982, "call": 4691, "text": 37867, "stir": 5981, "sew": 2722,
    "like": 21917, "get_dressed": 2781, "draw": 8088, "type": 21851, "fix": 39983, "break": 9033, "big": 4658,
    "small": 4716, "fast": 37850, "spicy": 4719, "fry": 39477,
    # other wrong pictures
    "fish": 2520, "comb": 2852, "read_v": 31680, "laugh": 30393, "close": 24021, "help": 32648, "shop": 35695,
    "park": 32987, "bathroom": 33954, "bedroom": 33068, "livingroom": 33074, "cup": 2581, "glass": 2610,
    "medicine": 8163, "bandage": 8331, "charger": 38255, "scales": 36618, "stretch": 36637, "fold": 16861,
    "hang_clothes": 11384, "wear": 28587, "lorry": 6956, "sandwich": 3383,
    # P2
    "brother": 2423, "sister": 2422,   # added earlier (de85c19); their licence rows had been lost
    "cake": 29230, "chicken": 4952, "ruler": 2815, "mobile": 25269, "old_man": 4560, "old_woman": 10194, "ferry": 30612,
}
# no fitting picture: drop it (the emoji is blanked in the source tables too). rice and teapot go back to their OpenMoji.
DROP = ["good_night", "plug_in", "sell", "smile", "slow", "sour", "seaweed", "spatula", "son", "daughter", "afternoon",
        "ugly", "minibus", "understand", "brush", "rice", "teapot"]
def drop(i):
    for d in (IMG, PHOTO):
        f = d / f"{i}.jpg"
        if f.exists(): f.unlink()
    for lic in (root / "content/LICENSES.tsv", PHOTO / "LICENSES.tsv"):
        if lic.exists():
            lines = [l for l in lic.read_text(encoding="utf-8").splitlines() if not l.startswith(f"{i}|img/")]
            lic.write_text("\n".join(lines) + "\n", encoding="utf-8")
# 2026-12-24 (lead: "three stars do not show 乾淨"): every remaining drawing was checked for whether a viewer would say
# the target word. These would not (an abstract word, or the picture names something else: stars, a moon for night, a
# bottle for full, a magnifier for find, arrows on squares for big and small). They leave picture exercises; then
# tools/clearer_pictures.py gives 28 of them a clearer picture (a scene, an action, or an opposite pair).
DROP += ['answer', 'ask', 'bad', 'beautiful', 'big', 'birthday', 'bitter', 'bring', 'brother', 'carer', 'choose', 'chop', 'clean', 'cold', 'come', 'count', 'dictionary', 'difficult', 'dry', 'easy', 'empty', 'evening', 'far', 'fast', 'fat', 'find', 'fix', 'fly', 'follow', 'forget', 'friend', 'full', 'give', 'go', 'granddaughter', 'grandson', 'healthy', 'heavy', 'here', 'hold', 'how_much', 'hug', 'hungry', 'husband', 'lead', 'learn', 'like', 'long', 'mall', 'morning', 'narrow', 'near', 'neighbour', 'new', 'newyear', 'night', 'old_age', 'open', 'physio', 'play', 'point', 'put', 'quiet', 'remember', 'rough', 'salty', 'say', 'short', 'sick', 'sister', 'skinny', 'small', 'smooth', 'soft', 'spicy', 'strong', 'summer', 'tall', 'there', 'think', 'thirsty', 'today', 'tomorrow', 'turn', 'typhoon', 'unlock', 'wait', 'want', 'warm', 'weak', 'wear', 'week', 'what', 'when', 'where', 'why', 'wide', 'wife', 'winter', 'worry', 'yesterday', 'young', 'yours']
for i in DROP: drop(i); print("dropped", i)
for i, pid in SWAP2.items():
    save(i, fetch(pid), f"ARASAAC pictogram {pid}|{LIC}"); print("swapped", i, pid)

def arr(im): return np.array(im).astype(int)
def img(a): return Image.fromarray(np.clip(a, 0, 255).astype("uint8"))
YY, XX = np.mgrid[0:500, 0:500]
def box(x0, y0, x1, y1): return (XX >= x0) & (XX < x1) & (YY >= y0) & (YY < y1)
def neutral_light(a, lo=200): return (a.min(axis=2) > lo) & ((a.max(axis=2) - a.min(axis=2)) < 25)

def opaque(pid):   # where the pictogram itself is (not its transparent background)
    fetch(pid); return np.array(Image.open(pathlib.Path("/tmp/arasaac500") / f"{pid}.png").convert("RGBA"))[..., 3] > 0
# taxi: Hong Kong red taxi, no Spanish "LIBRE" sign
a = arr(fetch(2580)); ws = a[175, 300].copy(); red = np.array([200, 30, 40])
body = opaque(2580) & neutral_light(a) & ~box(222, 112, 278, 138) & ~box(203, 150, 266, 190)
a[body] = a[body] * red // 255
im = img(a); ImageDraw.Draw(im).polygon([(205, 157), (261, 152), (266, 178), (210, 189)], fill=tuple(ws))
a = arr(im); m = box(200, 148, 270, 192) & neutral_light(a); a[m] = ws
save("taxi", img(a), f"ARASAAC pictogram 2580 (recoloured Hong Kong red, Spanish sign removed)|{LIC}")
# security guard: euro sign on the glass door painted out
a = arr(fetch(3343)); glass = a[300, 120].copy()
m = box(60, 70, 165, 200) & (a[..., 2] > a[..., 0] + 6) & (a.min(axis=2) > 90); a[m] = glass
save("securityguard", img(a), f"ARASAAC pictogram 3343 (euro sign removed)|{LIC}")
# wallet: euro notes made plain (no numbers, no euro colours)
a = arr(fetch(2689)); top = YY < 185
m = top & (box(215, 105, 310, 170) | box(355, 110, 445, 175)) & (a.max(axis=2) < 120); a[m] = 255
m = top & (a.max(axis=2) > 120) & ~((a[..., 0] > 120) & (a[..., 1] < 80)); a[m] = 255
save("wallet", img(a), f"ARASAAC pictogram 2689 (euro notes made plain)|{LIC}")
# postman: Spanish yellow Correos box and trolley recoloured Hong Kong Post green, horn logo removed
a = arr(fetch(2690)); green = np.array([0, 122, 75])
yel = (a[..., 0] > 180) & (a[..., 1] > 150) & (a[..., 2] < 110); a[yel] = green
a[box(408, 290, 470, 342)] = green
save("postman", img(a), f"ARASAAC pictogram 2690 (post box and trolley recoloured Hong Kong green, logo removed)|{LIC}")
# kiss and shout: Spanish onomatopoeia ("MUAK!", "EH!!") painted out
im = fetch(11525); ImageDraw.Draw(im).polygon([(25, 195), (165, 195), (165, 232), (104, 262), (25, 272)], fill="white")
save("kiss", im, f"ARASAAC pictogram 11525 (text removed)|{LIC}")
a = arr(fetch(4686)); m = (((XX > 372) & (YY < 118)) | ((XX > 394) & (YY < 168))) & ((a.max(axis=2) - a.min(axis=2)) < 30); a[m] = 255
save("shout", img(a), f"ARASAAC pictogram 4686 (text removed)|{LIC}")
# buy: euro price tags rewritten in dollars
im = fetch(8985); d = ImageDraw.Draw(im); fb = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 17)
for (x0, y0, x1, y1), t in (((256, 154, 288, 172), "$6"), ((403, 154, 436, 172), "$10")):
    d.rectangle((x0, y0, x1, y1), fill=(255, 238, 0)); d.text(((x0 + x1) / 2, (y0 + y1) / 2), t, font=fb, fill="black", anchor="mm")
save("buy", im, f"ARASAAC pictogram 8985 (euro prices changed to dollars)|{LIC}")
# letter: Spanish address and euro stamp value replaced by plain lines
im = fetch(2688); d = ImageDraw.Draw(im)
d.rectangle((235, 240, 450, 372), fill="white"); d.rectangle((400, 108, 448, 128), fill=(214, 236, 240))
for y in (265, 297, 329): d.line((250, y, 430, y), fill=(90, 90, 90), width=5)
save("letter", im, f"ARASAAC pictogram 2688 (address and stamp value removed)|{LIC}")
# bakery: the baguette in the shop window replaced by two round buns (a Hong Kong bakery sells buns)
im = fetch(6576); ImageDraw.Draw(im).rectangle((40, 190, 458, 448), fill="white")
bun = fetch(36501).crop((70, 90, 430, 405)); bun.thumbnail((190, 190))
im.paste(bun, (55, 250)); im.paste(bun, (250, 250))
save("bakery", im, f"ARASAAC pictograms 6576 and 36501 (buns instead of a baguette)|{LIC}")
# bus: Hong Kong style red double-decker built from the red city bus
src = fetch(2263); out = Image.new("RGB", (500, 500), "white"); H = 72
out.paste(src.crop((0, 160, 500, 340)), (0, 160 + H - 40))
up = src.crop((0, 160, 500, 160 + H + 8)); up.paste(src.crop((295, 160, 385, 160 + H + 8)), (385, 0)); up.paste(src.crop((470, 160, 500, 160 + H + 8)), (470, 0))
out.paste(up, (0, 120))
save("bus", out, f"ARASAAC pictogram 2263 (made into a double-decker)|{LIC}")

# drawn for this app, in the ARASAAC style (thick black outlines, flat colours)
def drawn(what): return f"drawn for this app: {what}|CC BY-NC-SA 4.0|this project"
K = (0, 0, 0)
def canvas(): im = Image.new("RGB", (500, 500), "white"); return im, ImageDraw.Draw(im)
def thick_thin(pick):
    """(2026-12-22 real use: the patient could not tell what the side-by-side books meant.) One book per row,
    stacked, never side by side (right-field loss): the asked one on top, in an orange frame, the other below it,
    faded. A red book lying flat, seen from the front and a little above, so its page block shows how thick it is."""
    S, W = 4, 500 * 4; OUT, COVER, TOP, SIDE, PAGE, LINE = K, (196, 40, 40), (214, 70, 60), (160, 30, 30), (250, 244, 225), (205, 195, 165)
    def one(d, x, y, w, t):
        c, skew, lift = 7 * S, 60 * S, 70 * S
        d.polygon([(x, y), (x + w, y), (x + w + skew, y - lift), (x + skew, y - lift)], fill=TOP, outline=OUT, width=3 * S)
        d.rectangle([x, y, x + w, y + c], fill=COVER, outline=OUT, width=3 * S)
        d.rectangle([x, y + c, x + w, y + c + t], fill=PAGE, outline=OUT, width=3 * S)
        n = max(2, t // (9 * S))
        for k in range(1, n): yy = y + c + k * t // n; d.line([(x + 6 * S, yy), (x + w - 6 * S, yy)], fill=LINE, width=S)
        d.rectangle([x, y + c + t, x + w, y + 2 * c + t], fill=COVER, outline=OUT, width=3 * S)
        d.polygon([(x + w, y), (x + w + skew, y - lift), (x + w + skew, y - lift + 2 * c + t), (x + w, y + 2 * c + t)], fill=SIDE, outline=OUT, width=3 * S)
    im = Image.new("RGB", (W, W), "white")
    for r, t in enumerate((80 * S, 6 * S) if pick == "thick" else (6 * S, 80 * S)):
        layer = Image.new("RGB", (W, W // 2), "white"); w, skew, lift, c = 260 * S, 60 * S, 70 * S, 7 * S
        one(ImageDraw.Draw(layer), (W - w - skew) // 2, (W // 2 - (lift + 2 * c + t)) // 2 + lift, w, t)
        if r == 1: layer = Image.blend(layer, Image.new("RGB", layer.size, "white"), 0.65)
        im.paste(layer, (0, r * W // 2))
    ImageDraw.Draw(im).rounded_rectangle([14 * S, 10 * S, W - 14 * S, W // 2 - 6 * S], radius=24 * S, outline=(232, 110, 20), width=9 * S)
    return im.resize((500, 500), Image.LANCZOS)
for i in ("thick", "thin"):
    other = "thin" if i == "thick" else "thick"
    save(i, thick_thin(i), drawn(f"a {i} book in an orange frame, a faded {other} book below it"))
im, d = canvas()   # Chinese chess piece
d.ellipse((90, 120, 410, 420), fill=(150, 100, 50), outline=K, width=8); d.ellipse((90, 80, 410, 380), fill=(236, 200, 140), outline=K, width=8)
d.ellipse((130, 120, 370, 340), outline=(190, 30, 30), width=8)
d.text((250, 232), "帥", font=ImageFont.truetype(font, 150), fill=(190, 30, 30), anchor="mm")
save("chess", im, drawn(f"a Chinese chess piece (帥)"))
im, d = canvas()   # how much: dollar sign and question mark
fb = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 260)
d.text((165, 250), "$", font=fb, fill=(30, 120, 60), anchor="mm"); d.text((345, 250), "?", font=fb, fill=K, anchor="mm")
save("how_much", im, drawn(f"a dollar sign and a question mark"))
im, d = canvas()   # UK / Hong Kong three-pin plug (BS 1363), seen from the pin side
d.rounded_rectangle((110, 90, 390, 370), radius=40, fill=(245, 245, 245), outline=K, width=8)
d.rectangle((228, 120, 272, 220), fill=(170, 170, 170), outline=K, width=6)              # earth pin, top, vertical
for x in (150, 280): d.rectangle((x, 255, x + 70, 290), fill=(205, 175, 60), outline=K, width=6)   # live and neutral, horizontal
d.line((250, 370, 250, 420), fill=K, width=8); d.line((250, 420, 250, 470), fill=K, width=24); d.line((250, 420, 250, 470), fill=(60, 60, 60), width=12)
save("plug", im, drawn(f"a three-pin plug as used in Hong Kong and the UK"))
print("part 2 done")
