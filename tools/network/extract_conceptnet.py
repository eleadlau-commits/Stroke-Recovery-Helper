import gzip,sys
out=open('cn_enzh.tsv','w')
n=0
for line in gzip.open('/home/user/dl/cn.csv.gz','rt',encoding='utf8'):
    p=line.rstrip('\n').split('\t')
    if len(p)<5: continue
    s,e=p[2],p[3]
    if not((s.startswith('/c/en/') or s.startswith('/c/zh/')) and (e.startswith('/c/en/') or e.startswith('/c/zh/'))): continue
    r=p[1]
    if r in('/r/ExternalURL','/r/dbpedia/genre','/r/dbpedia/influencedBy','/r/dbpedia/knownFor','/r/dbpedia/field','/r/dbpedia/product','/r/dbpedia/language','/r/dbpedia/genus','/r/dbpedia/occupation','/r/dbpedia/capital','/r/dbpedia/leader'): continue
    # weight is in json
    import re
    m=re.search(r'"weight": ([0-9.]+)',p[4]); w=m.group(1) if m else '1'
    s='/'.join(s.split('/')[:5]); e='/'.join(e.split('/')[:5])
    out.write(f"{r[3:]}\t{s[3:]}\t{e[3:]}\t{w}\n"); n+=1
print(n)
