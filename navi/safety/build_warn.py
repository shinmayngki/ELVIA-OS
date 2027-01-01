"""OSM에서 과속방지턱·철길 건널목 → kr-warn.tsv   (0.2.45)

줄 형식: 종류(bump/rail) \t 위도 \t 경도.  자동차가 다니는 길 위에 있고, 건널목은 지금 열차가 다니는 철길인 것만.
OSM에 등록된 것만 나온다(실제보다 훨씬 적음). 출처: © OpenStreetMap contributors (ODbL)

사용: python build_warn.py south-korea-latest.osm.pbf OUT.tsv
"""
import osmium,collections,sys
D={'motorway','trunk','primary','secondary','tertiary','unclassified','residential','motorway_link','trunk_link','primary_link','secondary_link','tertiary_link','living_street'}
B={'hump','bump','table','cushion','speed_bump','mini_bumps','yes'}
C=collections.Counter(); N={}
for o in osmium.FileProcessor(sys.argv[1],osmium.osm.NODE).with_filter(osmium.filter.KeyFilter('traffic_calming','railway')):
    k='bump' if o.tags.get('traffic_calming') in B else 'rail' if o.tags.get('railway')=='level_crossing' else None
    if k: N[o.id]=(k,o.location.lat,o.location.lon)
road={};rails=set(); dead=set()
for w in osmium.FileProcessor(sys.argv[1],osmium.osm.WAY).with_filter(osmium.filter.KeyFilter('highway','railway')):
    h=w.tags.get('highway'); r=w.tags.get('railway')
    for n in w.nodes:
        if n.ref in N:
            if h in D and w.tags.get('access') not in('private','no'): road[n.ref]=h
            if r in('rail','light_rail','narrow_gauge','tram'): rails.add(n.ref)
            elif r in('disused','abandoned','razed'): dead.add(n.ref)
out=[]
for i,(k,a,b) in N.items():
    if i not in road: C[k,'차도 아님']+=1; continue
    if k=='rail' and i not in rails: C[k,'운행 안 함/철길 없음']+=1; continue
    C[k,'사용']+=1; C[k,road[i]]+=1; out.append((k,round(a,5),round(b,5)))
out.sort(); open(sys.argv[2],'w').write(''.join(f'{k}\t{a:.5f}\t{b:.5f}\n' for k,a,b in out))
for x in C.most_common(): print(x)
