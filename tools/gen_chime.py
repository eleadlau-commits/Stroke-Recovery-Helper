#!/usr/bin/env python3
"""Generates the answer sounds in android/app/src/main/assets/sfx/ (usage: python3 -I tools/gen_chime.py; needs ffmpeg).
ding.ogg: a soft two-tone chime for a right answer (C6 then E6, about 300 ms, gentle attack, quiet: peak about -14 dBFS).
near.ogg: one softer, lower tone for "nearly" (G5, about 220 ms, peak about -20 dBFS). Nothing is played on a miss."""
import math, wave, struct, subprocess, pathlib, tempfile
OUT = pathlib.Path(__file__).resolve().parent.parent / "android/app/src/main/assets/sfx"
SR = 44100

def tone(freq, start, dur, amp, n):
    out = [0.0] * n
    a0 = int(start * SR)
    for i in range(int(dur * SR)):
        t = i / SR
        env = min(1.0, t / 0.012) * math.exp(-t * 7.0)      # 12 ms soft attack, bell-like decay
        v = amp * env * (math.sin(2 * math.pi * freq * t) + 0.18 * math.sin(2 * math.pi * 2 * freq * t) + 0.05 * math.sin(2 * math.pi * 3 * freq * t))
        if a0 + i < n: out[a0 + i] += v
    return out

def write(name, parts, total):
    n = int(total * SR)
    mix = [0.0] * n
    for p in parts:
        for i, v in enumerate(tone(*p, n)): mix[i] += v
    # 20 ms fade out at the end so nothing clicks
    for i in range(int(0.02 * SR)): mix[n - 1 - i] *= i / (0.02 * SR)
    tmp = pathlib.Path(tempfile.mkdtemp()) / "a.wav"
    with wave.open(str(tmp), "w") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1, min(1, v)) * 32767)) for v in mix))
    OUT.mkdir(parents=True, exist_ok=True)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(tmp), "-c:a", "libvorbis", "-q:a", "4", "-map_metadata", "-1", str(OUT / name)], check=True)
    print(name, (OUT / name).stat().st_size, "bytes")

write("ding.ogg", [(1046.5, 0.0, 0.28, 0.16), (1318.5, 0.11, 0.30, 0.15)], 0.42)
write("near.ogg", [(784.0, 0.0, 0.22, 0.08)], 0.26)
