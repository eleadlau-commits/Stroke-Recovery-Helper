#!/usr/bin/env python3
"""Rebuild the real photos listed in content/src/real_photos.tsv into content/photo/<id>.jpg and content/img/<id>.jpg,
and write their rows into content/photo/LICENSES.tsv and content/LICENSES.tsv. Then run `python3 -I tools/build_pack.py --no-media`.

Why: the patient has right-field loss and perceptual problems, so every picture should be one clear object, centred, on a plain
white background, with nothing else in the frame. Each photo in the list was picked by eye from 6 to 14 candidates.

Sources (both reachable from the cloud container, no rate limit):
- openimages: Open Images V7 (Flickr photos, CC BY 2.0, photographer in the author column). The object is cut out with the
  Open Images segmentation mask (detail = "<subset>:<mask png>") and put on white. Masks: storage.googleapis.com/openimages/v5/
  <subset>-masks/<subset>-masks-<first hex digit>.zip, read with HTTP range requests (no full download).
- abo: Amazon Berkeley Objects (CC BY 4.0), product photos already on white (detail = path under images/original/).
- commons: Wikimedia Commons (CC0 / CC BY / CC BY-SA, author per picture); image = the file's 960 px thumbnail URL on
  upload.wikimedia.org, detail = "trim" (white background: crop to the object) or "clean" (plain light background: the
  border colour is replaced by white, then cropped) or "full" (a scene such as a street or a room: the centre square of
  the photo, unchanged). Commons search hardly answers from the cloud, so most were picked on E's PC (2026-12-22) and
  downloaded here; set SRH_PHOTO_CACHE to a folder of <id>.img files to build from an earlier download.

Every picture: object trimmed to its bounding box, 8 % white margin, square, 480 x 480 JPEG (quality 86).
Usage: python3 -I tools/real_photos.py [id ...]     (needs Pillow and numpy)
"""
import io, sys, zipfile, pathlib, urllib.request, urllib.error
import numpy as np
from PIL import Image, ImageFilter

ROOT = pathlib.Path(__file__).resolve().parent.parent
C = ROOT / "content"; SIZE, PAD, Q = 480, 0.08, 86


class RangeFile(io.RawIOBase):
    """Seekable read-only file over HTTP range requests, so zipfile can pull one mask out of a 400 MB archive."""
    B = 1 << 20

    def __init__(self, url):
        self.url, self.pos, self.cache = url, 0, {}
        self.size = int(urllib.request.urlopen(urllib.request.Request(url, method="HEAD"), timeout=60).headers["Content-Length"])

    def seekable(self): return True
    def readable(self): return True
    def tell(self): return self.pos

    def seek(self, off, whence=0):
        self.pos = off if whence == 0 else (self.pos + off if whence == 1 else self.size + off)
        return self.pos

    def _block(self, i):
        if i not in self.cache:
            a = i * self.B; b = min(self.size, a + self.B) - 1
            req = urllib.request.Request(self.url, headers={"Range": f"bytes={a}-{b}"})
            self.cache[i] = urllib.request.urlopen(req, timeout=60).read()
            if len(self.cache) > 64: self.cache.pop(next(iter(self.cache)))
        return self.cache[i]

    def read(self, n=-1):
        n = self.size - self.pos if n < 0 else max(0, min(n, self.size - self.pos)); out = bytearray()
        while n > 0:
            i, off = divmod(self.pos, self.B); chunk = self._block(i)[off:off + n]
            out += chunk; self.pos += len(chunk); n -= len(chunk)
        return bytes(out)

    def readinto(self, b):
        d = self.read(len(b)); b[:len(d)] = d; return len(d)


UA = "SRH-PictureBuilder/1.0 (educational aphasia-therapy picture set)"


def get(url, tries=12, cached=None):
    """Download with a polite User-Agent, waiting out HTTP 429. With SRH_PHOTO_CACHE set, a file <dir>/<id>.img that
    an earlier download run left there is used instead (Wikimedia throttles hard, so the downloads can be done slowly
    first and the pictures built afterwards)."""
    import os, time
    cache = os.environ.get("SRH_PHOTO_CACHE")
    if cache and cached and (pathlib.Path(cache) / f"{cached}.img").exists():
        return (pathlib.Path(cache) / f"{cached}.img").read_bytes()
    for t in range(tries):
        try:
            return urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": UA}), timeout=60).read()
        except urllib.error.HTTPError as e:
            if e.code != 429 or t == tries - 1: raise
            ra = e.headers.get("retry-after"); time.sleep(int(ra) + 1 if ra and ra.isdigit() else 10)


def square(im):
    w, h = im.size; s = max(w, h); side = int(s * (1 + 2 * PAD))
    c = Image.new("RGB", (side, side), "white"); c.paste(im, ((side - w) // 2, (side - h) // 2))
    return c.resize((SIZE, SIZE), Image.LANCZOS)


def cutout(photo, mask):
    im = Image.open(io.BytesIO(photo)).convert("RGB")
    m = Image.open(io.BytesIO(mask)).convert("L").resize(im.size, Image.BILINEAR)
    ys, xs = np.where(np.asarray(m) > 127)
    soft = m.point(lambda v: 255 if v > 127 else 0).filter(ImageFilter.GaussianBlur(1.2))
    comp = Image.composite(im, Image.new("RGB", im.size, "white"), soft)
    return square(comp.crop((xs.min(), ys.min(), xs.max() + 1, ys.max() + 1)))


def opened(photo):
    im = Image.open(io.BytesIO(photo))
    if im.mode in ("RGBA", "LA", "P"):
        im = im.convert("RGBA"); bg = Image.new("RGBA", im.size, "white"); bg.alpha_composite(im); im = bg
    return im.convert("RGB")


def cleaned(photo, tol=38):
    """Plain light background (grey, off-white): replace the border colour with white, keep the object and its shading."""
    im = opened(photo); a = np.asarray(im).astype(np.int16)
    bg = np.median(np.concatenate([a[0], a[-1], a[:, 0], a[:, -1]]), axis=0)
    fg = (np.abs(a - bg).max(axis=2) > tol).astype(np.uint8) * 255
    m = Image.fromarray(fg).filter(ImageFilter.MaxFilter(5)).filter(ImageFilter.GaussianBlur(1.5))
    comp = Image.composite(im, Image.new("RGB", im.size, "white"), m)
    ys, xs = np.where(np.asarray(m) > 40)
    return square(comp.crop((xs.min(), ys.min(), xs.max() + 1, ys.max() + 1)))


def trimmed(photo, thr=240):
    im = opened(photo)
    ys, xs = np.where((np.asarray(im) < thr).any(axis=2))
    if len(xs): im = im.crop((xs.min(), ys.min(), xs.max() + 1, ys.max() + 1))
    return square(im)


def full(photo):
    """A scene (a street, a beach, a room): no background to remove, so keep the photo and take its centre square."""
    im = opened(photo); w, h = im.size; s = min(w, h)
    return im.crop(((w - s) // 2, (h - s) // 2, (w - s) // 2 + s, (h - s) // 2 + s)).resize((SIZE, SIZE), Image.LANCZOS)


_zips = {}
def mask_bytes(subset, name):
    key = (subset, name[0])
    if key not in _zips:
        _zips[key] = zipfile.ZipFile(RangeFile(f"https://storage.googleapis.com/openimages/v5/{subset}-masks/{subset}-masks-{name[0]}.zip"))
    return _zips[key].read(name)


def build(row):
    pid, src, image, detail, lic, author, link = row
    if src == "openimages":
        subset, mask = detail.split(":")
        im = cutout(get(f"https://open-images-dataset.s3.amazonaws.com/{subset}/{image}.jpg"), mask_bytes(subset, mask))
        source = f"Open Images V7 photo {image} ({link}), cut out on white with its Open Images segmentation mask"
    elif src == "abo":
        im = trimmed(get(f"https://amazon-berkeley-objects.s3.amazonaws.com/images/original/{detail}"))
        source = f"Amazon Berkeley Objects (ABO) dataset, {link} image {image} (amazon-berkeley-objects.s3.amazonaws.com), trimmed and centred on white"
    elif src == "commons":
        im = {"clean": cleaned, "trim": trimmed, "full": full}[detail](get(image, cached=pid))
        source = f"Wikimedia Commons {link}" + {"clean": ", background whitened and centred on white",
                                                 "trim": ", trimmed and centred on white", "full": ", centre square"}[detail]
    else:
        raise SystemExit(f"unknown source {src} for {pid}")
    for d in ("photo", "img"): im.save(C / d / f"{pid}.jpg", quality=Q, optimize=True)
    return f"{pid}|img/{pid}.jpg|{source}|{lic}|{author}"


def put_rows(path, new):
    lines = path.read_text(encoding="utf-8").splitlines(); head, body = lines[0], lines[1:]
    out, done = [], set()
    for l in body:
        k, f = (l.split("|") + [""])[:2]
        if k in new and f == f"img/{k}.jpg":
            if k not in done: out.append(new[k]); done.add(k)
        else: out.append(l)
    out += [v for k, v in new.items() if k not in done]
    path.write_text("\n".join([head] + out) + "\n", encoding="utf-8")


if __name__ == "__main__":
    rows = [l.split("|") for l in (C / "src" / "real_photos.tsv").read_text(encoding="utf-8").splitlines() if l and not l.startswith("#")]
    want = set(sys.argv[1:])
    new = {}
    for r in rows:
        if want and r[0] not in want: continue
        new[r[0]] = build(r); print("ok", r[0], flush=True)
    put_rows(C / "photo" / "LICENSES.tsv", new); put_rows(C / "LICENSES.tsv", new)
    print(len(new), "photos; now run: python3 -I tools/build_pack.py --no-media")
