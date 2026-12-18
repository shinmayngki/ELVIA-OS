"""PMTiles v3 파일 헤더와 메타데이터를 읽어 지도 타일이 정상인지 확인한다.
사용: python verify_pmtiles.py korea.pmtiles OUT_TXT
"""
import gzip, json, struct, sys

path, out = sys.argv[1], sys.argv[2]
with open(path, "rb") as fp:
    h = fp.read(127)
    assert h[:7] == b"PMTiles", "PMTiles 파일이 아님"
    ver = h[7]
    (root_off, root_len, meta_off, meta_len, leaf_off, leaf_len, data_off, data_len,
     n_addr, n_entries, n_contents) = struct.unpack_from("<11Q", h, 8)
    clustered, icomp, tcomp, ttype, minz, maxz = struct.unpack_from("<6B", h, 96)
    minlon, minlat, maxlon, maxlat = (v / 1e7 for v in struct.unpack_from("<4i", h, 102))
    fp.seek(meta_off)
    raw = fp.read(meta_len)
meta = json.loads(gzip.decompress(raw) if icomp == 2 else raw)
layers = [l["id"] for l in meta.get("vector_layers", [])]

checks = {
    "버전 3": ver == 3,
    "벡터 타일(MVT)": ttype == 1,
    "줌 0~14": minz == 0 and maxz == 14,
    "한국 범위 포함": minlon <= 126.5 and maxlon >= 129.5 and minlat <= 33.5 and maxlat >= 38.0,
    "타일 10만 개 이상": n_addr >= 100_000,
    "도로 레이어(transportation)": "transportation" in layers,
    "이름 레이어(transportation_name)": "transportation_name" in layers,
    "장소 레이어(place, poi)": "place" in layers and "poi" in layers,
}
lines = [f"파일 크기: {data_off + data_len:,} bytes",
         f"줌 {minz}~{maxz}, 범위 경도 {minlon:.3f}~{maxlon:.3f}, 위도 {minlat:.3f}~{maxlat:.3f}",
         f"타일 {n_addr:,}개 (고유 내용 {n_contents:,}개)",
         f"레이어: {', '.join(layers)}", ""] + [f"{'OK ' if v else 'BAD'} {k}" for k, v in checks.items()]
text = "\n".join(lines)
print(text)
open(out, "w", encoding="utf-8").write(text + "\n")
sys.exit(0 if all(checks.values()) else 1)
