"""전국 버스정류장 CSV를 앱 번들용 busstops.bin으로 변환한다.

사용: python -I -X utf8 scripts/build_bus_stops.py <stationYYYYMMDD.csv> <out busstops.bin>
원본: 국토교통부_전국 버스정류장 위치정보(https://www.data.go.kr/data/15067528/fileData.do, 이용허락범위 제한 없음, 연 1회 갱신)

같은 정류장이 관리 지자체(서울BIS·경기BIS…)마다 따로 들어 있어 합친다.
- 정류장 번호가 같고 100m 이내, 또는 이름이 같고 12m 이내면 같은 정류장. 길 건너편은 번호가 다르므로 합쳐지지 않는다.
- 버스가 서지 않는 지점(이름에 미정차·무정차·가상)은 뺀다.
- 이름·좌표는 그 지역을 직접 관리하는 기관의 것을 우선한다.

형식(정수는 모두 LEB128 varint, 문자열은 길이+UTF-8):
"GBS1" · 기준일 · 지역 수 · 지역들 · 이름 수 · 이름들 · 정류장 수 ·
정류장마다 [위도 차이, 경도 차이(1e-5도, zigzag)] [이름 번호] [지역 번호] [정류장 번호: 앞자리 0을 지키려고 "1"을 앞에 붙인 수, 없으면 0]
"""
import csv
import math
import sys
from collections import Counter, defaultdict

# 버스가 지나가기만 하거나 시스템상으로만 있는 지점. 골라도 내릴 수 없다
NOT_A_STOP = ("미정차", "무정차", "가상")


def varint(n):
    out = bytearray()
    while True:
        b = n & 0x7F
        n >>= 7
        if n:
            out.append(b | 0x80)
        else:
            out.append(b)
            return bytes(out)


def zigzag(n):
    return varint(n * 2 if n >= 0 else -n * 2 - 1)


def text(s):
    b = s.encode("utf-8")
    return varint(len(b)) + b


def dist(a, b):
    k = math.cos(math.radians(a["lat"]))
    return math.hypot((a["lat"] - b["lat"]) * 111320, (a["lon"] - b["lon"]) * 111320 * k)


def load(path):
    rows = []
    with open(path, encoding="cp949", errors="strict") as f:
        for r in csv.DictReader(f):
            name = " ".join(r["정류장명"].split())
            try:
                lat, lon = float(r["위도"]), float(r["경도"])
            except ValueError:
                continue
            if any(k in name for k in NOT_A_STOP) or not name or not (33 <= lat <= 39 and 124 <= lon <= 132):
                continue
            no = r["모바일단축번호"].strip()
            region, bis = r["도시명"].strip(), r["관리도시명"].replace("BIS", "").strip()
            rows.append({"name": name, "lat": lat, "lon": lon, "no": no if no.isdigit() and len(no) <= 8 and int(no) else "",
                         "region": region, "bis": bis, "date": r["정보수집일"]})
    return rows


def fix_regions(rows):
    """원본의 도시명은 자료를 올린 기관 기준이라 서울 정류장이 인천광역시로도 적혀 있다. 주변(약 3km) 다수의 지역을 따른다."""
    cell = 0.01
    votes = defaultdict(Counter)
    for r in rows:
        votes[(int(r["lat"] / cell), int(r["lon"] / cell))][r["region"]] += 1
    area = {}
    for (y, x) in votes:
        total = Counter()
        for dy in (-1, 0, 1):
            for dx in (-1, 0, 1):
                w = 3 if dy == dx == 0 else 1
                for k, n in votes.get((y + dy, x + dx), {}).items():
                    total[k] += n * w
        area[(y, x)] = total
    changed = 0
    for r in rows:
        total = area[(int(r["lat"] / cell), int(r["lon"] / cell))]
        best, n = total.most_common(1)[0]
        # 경계 근처에서는 원래 값을 믿고, 뚜렷한 소수일 때만 바꾼다
        if best != r["region"] and total[r["region"]] * 3 < n:
            r["region"] = best
            changed += 1
        r["local"] = bool(r["bis"]) and r["bis"] in r["region"]
    print(f"regions fixed={changed}")


def merge(rows):
    rows.sort(key=lambda r: (not r["local"], r["lat"], r["lon"], r["name"]))
    cell = 0.001  # 약 100m
    grid = defaultdict(list)
    kept = []
    for r in rows:
        cy, cx = int(r["lat"] / cell), int(r["lon"] / cell)
        same = False
        for y in range(cy - 1, cy + 2):
            for x in range(cx - 2, cx + 3):
                for o in grid[(y, x)]:
                    if r["no"] and r["no"] == o["no"]:
                        same = dist(r, o) <= 100
                    elif r["name"] == o["name"] and not (r["no"] and o["no"]):
                        same = dist(r, o) <= 12
                    if same:
                        break
                if same:
                    break
            if same:
                break
        if not same:
            grid[(cy, cx)].append(r)
            kept.append(r)
    return kept


def main(src, out):
    rows = load(src)
    fix_regions(rows)
    stops = merge(rows)
    names = sorted({s["name"] for s in stops})
    regions = sorted({s["region"] for s in stops})
    ni = {n: i for i, n in enumerate(names)}
    ri = {n: i for i, n in enumerate(regions)}
    # 가까운 것끼리 붙여 차이를 작게 만든다
    stops.sort(key=lambda s: (int(s["lat"] * 50), int(s["lon"] * 50), s["lat"], s["lon"]))
    b = bytearray(b"GBS1") + text(max(r["date"] for r in rows))
    b += varint(len(regions)) + b"".join(map(text, regions))
    b += varint(len(names)) + b"".join(map(text, names))
    b += varint(len(stops))
    pa = po = 0
    for s in stops:
        a, o = round(s["lat"] * 1e5), round(s["lon"] * 1e5)
        b += zigzag(a - pa) + zigzag(o - po) + varint(ni[s["name"]]) + varint(ri[s["region"]]) + varint(int("1" + s["no"]) if s["no"] else 0)
        pa, po = a, o
    with open(out, "wb") as f:
        f.write(b)
    print(f"rows={len(rows)} stops={len(stops)} names={len(names)} regions={len(regions)} bytes={len(b)}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
