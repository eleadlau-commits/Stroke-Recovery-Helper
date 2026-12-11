#!/usr/bin/env python3
"""Writes content/written-chinese-review.tsv: every Cantonese line in the app and pack next to its Standard Written Chinese (書面語) form,
as the app's converter (core/.../Written.kt) makes it. For a native reader: fix a wrong line by adding it to FIX_TABLE in Written.kt.
This mirrors the Kotlin rules (same tables, read from the .kt file); the Kotlin test WrittenTest checks the app side.
usage: python3 -I tools/swc_review.py"""
import os, re, json, glob
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
src=open(os.path.join(ROOT,'core/src/commonMain/kotlin/srh/core/Written.kt'),encoding='utf8').read()
def tab(name):
    m=re.search(r'private const val '+name+r' = """(.*?)"""',src,re.S); return [l.strip() for l in m.group(1).strip().split('\n') if l.strip() and not l.strip().startswith('#')]
PH={}
for l in tab('PHRASE_TABLE'):
    a,_,b=l.partition('|'); PH[a]=b
ML=max(map(len,PH))
RU=[]
for l in tab('RULE_TABLE'):
        i=l.rfind(' =>'); RU.append((re.compile(l[:i].replace('\\u4e00','\u4e00').replace('\\u9fff','\u9fff')), re.sub(r'\$(\d)',r'\\\1',l[i+3:].strip())))
FIX=dict(l.split('|',1) for l in tab('FIX_TABLE'))
def swc(s,person=False):
    if s in FIX: return FIX[s]
    out=[];i=0
    while i<len(s):
        for n in range(min(ML,len(s)-i),0,-1):
            if s[i:i+n] in PH: out.append(PH[s[i:i+n]]); i+=n; break
        else: out.append(s[i]); i+=1
    t=''.join(out)
    for r,b in RU: t=r.sub(b,t)
    return t.replace('佢','他' if person else '它')

def corpus():
    out = {}
    p = json.load(open(os.path.join(ROOT, 'content/pack/pack.json'), encoding='utf8'))
    def walk(o, src):
        if isinstance(o, dict):
            for v in o.values(): walk(v, src)
        elif isinstance(o, list):
            for v in o: walk(v, src)
        elif isinstance(o, str) and re.search('[\u4e00-\u9fff]', o): out.setdefault(o, src)
    walk(p, 'pack')
    for f in glob.glob(os.path.join(ROOT, '**/src/*Main/**/*.kt'), recursive=True):
        if 'Written.kt' in f: continue
        for m in re.findall(r'"([^"\n$]*[\u4e00-\u9fff][^"\n$]*)"', open(f, encoding='utf8').read()): out.setdefault(m, os.path.basename(f))
    return out

if __name__ == '__main__':
    rows = sorted((s, src) for s, src in corpus().items())
    with open(os.path.join(ROOT, 'content/written-chinese-review.tsv'), 'w', encoding='utf8') as f:
        f.write('# source\twritten Cantonese (spoken)\tStandard Written Chinese shown (DRAFT, unchecked)\n')
        n = 0
        for s, src in rows:
            t = swc(s, person=(src == 'pack'))
            if t != s: f.write(f'{src}\t{s}\t{t}\n'); n += 1
    print(n, 'lines differ')
