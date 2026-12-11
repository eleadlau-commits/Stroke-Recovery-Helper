import gzip,numpy as np
terms=[];vecs=[]
f=gzip.open('/home/user/dl/nb.txt.gz','rt',encoding='utf8')
f.readline()
for line in f:
    if not(line.startswith('/c/en/') or line.startswith('/c/zh/')): continue
    t,rest=line.split(' ',1)
    if '_' in t[6:] and t.startswith('/c/en/') : continue
    terms.append(t[3:]); vecs.append(np.array(rest.split(),dtype=np.float16))
np.save('nb_vec.npy',np.stack(vecs)); open('nb_terms.txt','w').write('\n'.join(terms))
print(len(terms))
