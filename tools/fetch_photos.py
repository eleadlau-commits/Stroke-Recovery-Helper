#!/usr/bin/env python3
"""Fetch openly licensed pictures for items that have none, into content/photo/<id>.jpg (+ content/photo/LICENSES.tsv), then rerun build_pack.py.
Source: ARASAAC pictograms (https://arasaac.org), CC BY-NC-SA 4.0, author Sergio Palao, origin ARASAAC (http://www.arasaac.org), property of the Government of Aragon. Non-commercial use only.
Needs network access to api.arasaac.org and static.arasaac.org.  Usage: python3 -I tools/fetch_photos.py [--all] [id ...]
It takes the first search hit for the English word; the contact sheet it writes (content/photo/review.html) must be eyeballed, wrong hits deleted, then rebuilt.
"""
import sys, json, urllib.request, urllib.parse, io, pathlib
from PIL import Image
root = pathlib.Path(__file__).resolve().parent.parent
pack = json.loads((root / "content/pack/pack.json").read_text(encoding="utf-8"))
out = root / "content/photo"; out.mkdir(exist_ok=True)
args = [a for a in sys.argv[1:] if not a.startswith("--")]
want = [i for i in pack["items"] if (i["id"] in args if args else ("--all" in sys.argv or not i["img"]))]
lic = out / "LICENSES.tsv"; have = lic.read_text(encoding="utf-8").splitlines() if lic.exists() else ["id|file|source|licence|author"]
for i in want:
    q = urllib.parse.quote(i["en"].split("(")[0].strip())
    try:
        hits = json.load(urllib.request.urlopen(f"https://api.arasaac.org/v1/pictograms/en/bestsearch/{q}", timeout=20))
        pid = hits[0]["_id"]
        png = urllib.request.urlopen(f"https://static.arasaac.org/pictograms/{pid}/{pid}_500.png", timeout=30).read()
    except Exception as e:
        print("skip", i["id"], e); continue
    im = Image.open(io.BytesIO(png)).convert("RGBA"); bg = Image.new("RGB", im.size, "white"); bg.paste(im, mask=im.split()[3]); bg.save(out / f"{i['id']}.jpg", quality=85)
    have = [l for l in have if not l.startswith(i["id"] + "|")] + [f"{i['id']}|img/{i['id']}.jpg|ARASAAC pictogram {pid}|CC BY-NC-SA 4.0|Sergio Palao / ARASAAC, Government of Aragon"]
    print("ok", i["id"], pid)
lic.write_text("\n".join(have) + "\n", encoding="utf-8")
(out / "review.html").write_text("<meta charset=utf-8>" + "".join(f"<figure style='display:inline-block;margin:6px'><img src='{p.name}' width=140><figcaption>{p.stem}</figcaption></figure>" for p in sorted(out.glob("*.jpg"))), encoding="utf-8")
