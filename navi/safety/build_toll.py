"""OSM에서 요금소(toll)와 하이패스 전용 나들목의 요금소(hpgate) → kr-toll.tsv   (0.2.46)

줄 형식: 종류 \t 위도 \t 경도 \t 이름.  주차장 요금소와 공사 중인 것은 뺀다. 하이패스 전용은 나들목·연결로 이름이나 메모에 그렇게 적힌 것만.
OSM에 등록된 것만 나온다. 출처: © OpenStreetMap contributors (ODbL)
사용: python build_toll.py south-korea-latest.osm.pbf OUT.tsv
"""
import osmium,collections,sys,math,re
HP=re.compile(r'하이패스|hi-?pass',re.I); ONLY=re.compile(r'hi-?pass only|하이패스 ?전용',re.I)
MAIN={'motorway','motorway_link','trunk','trunk_link'}; CAR=MAIN|{'primary','secondary','tertiary','unclassified','primary_link','secondary_link','tertiary_link'}
B={}; HJ={}
for o in osmium.FileProcessor(sys.argv[1],osmium.osm.NODE).with_filter(osmium.filter.KeyFilter('barrier','highway')):
    t=o.tags; p=(o.location.lat,o.location.lon)
    if t.get('barrier')=='toll_booth': B[o.id]=(p,t.get('name') or '',bool(ONLY.search(t.get('note') or '')) or t.get('payment:cash')=='no')
    elif t.get('highway')=='motorway_junction' and HP.search((t.get('name') or '')+(t.get('ref') or '')): HJ[o.id]=p
links=[]; on={}
for w in osmium.FileProcessor(sys.argv[1],osmium.osm.WAY).with_filter(osmium.filter.KeyFilter('highway')):
    h=w.tags.get('highway')
    if h not in CAR: continue
    ns=[n.ref for n in w.nodes]
    for n in ns:
        if n in B and (h in MAIN or w.tags.get('toll')=='yes'): on[n]=h
    if h.endswith('_link'): links.append((ns,h,bool(HP.search(w.tags.get('destination') or '') and not re.search('하이패스센터',w.tags.get('destination') or ''))))
# 이어진 연결로 묶음: 하이패스 나들목 표시가 있는 묶음의 요금소는 하이패스 전용. 일반 요금소 이름이 붙은 큰 묶음(분기점)까지 번지지 않게 표시에서 2km 안만
par=list(range(len(links)))
def f(x):
    while par[x]!=x: par[x]=par[par[x]]; x=par[x]
    return x
own={}
for i,(ns,_,_) in enumerate(links):
    for n in ns:
        if n in own: par[f(i)]=f(own[n])
        else: own[n]=i
mark=collections.defaultdict(list); nodes=collections.defaultdict(set)
for i,(ns,_,d) in enumerate(links):
    r=f(i); nodes[r]|=set(ns)
    for n in ns:
        if n in HJ: mark[r].append(HJ[n])
def dist(a,b): return math.hypot((a[0]-b[0])*111320,(a[1]-b[1])*111320*math.cos(math.radians(a[0])))
hp=set()
for r,ps in mark.items():
    for n in nodes[r]&set(on):
        if any(dist(B[n][0],p)<2000 for p in ps): hp.add(n)
hp|={n for n in on if B[n][2]}
out=sorted({('hpgate' if n in hp else 'toll',round(B[n][0][0],5),round(B[n][0][1],5),B[n][1].replace('\t',' ')) for n in on})
open(sys.argv[2],'w').write(''.join(f'{k}\t{a:.5f}\t{b:.5f}\t{s}\n' for k,a,b,s in out))
print(collections.Counter(x[0] for x in out),'하이패스 표시',len(HJ),'표시만 있고 요금소가 없는 묶음',sum(1 for r in mark if not nodes[r]&hp)); print([x for x in out if x[0]=='hpgate'][:40])
