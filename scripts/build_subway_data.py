"""2단계: osm_extract_routes.py 결과를 앱 번들용 subway.json으로 변환한다.

사용: python -I scripts/build_subway_data.py <routes_raw.json> <out subway.json>

규칙
- 도시철도/수도권 전철 계열만 포함(KTX·일반열차·북한 노선 제외).
- 급행/직통 계통은 제외: 완행 기준으로 남은 역 수를 정확히 세기 위함.
- 노선 간 같은 역은 이름(정규화) + 700m 이내면 하나의 역으로 합친다(환승 판단).
데이터 © OpenStreetMap contributors, ODbL 1.0
"""
import json
import math
import re
import sys
from datetime import date

KEEP_NETWORK = re.compile(r"(수도권 전철|도시철도|자기부상|대경선)")
EXCLUDE_NAME = re.compile(r"((?<!광역)급행|특급|직통|셔틀|KTX|ITX|무궁화|새마을)")
REGIONS = [("부산", "부산"), ("대구", "대구"), ("대전", "대전"), ("광주", "광주"), ("대경", "대구")]


def region_of(network, name):
    for key, reg in REGIONS:
        if key in (network or "") or key in (name or ""):
            return reg
    return "수도권"


def dist(a, b):
    r = 6371000
    p1, p2 = math.radians(a[0]), math.radians(b[0])
    dp, dl = p2 - p1, math.radians(b[1] - a[1])
    h = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.asin(math.sqrt(h))


def clean_name(n):
    n = re.sub(r"\s*\(.*?\)\s*", "", n or "").strip()
    return n


def norm(n):
    n = clean_name(n).replace(" ", "")
    return n[:-1] if n.endswith("역") and len(n) > 2 else n


def short_line_name(name, ref):
    n = name or ref or "?"
    if "인천 도시철도" in n:
        return "인천" + re.sub(r"^.*인천 도시철도\s*", "", n)
    if "광역급행철도" in n:
        m = re.search(r"([A-Z])선", n)
        return f"GTX-{m.group(1)}" if m else "GTX"
    n = re.sub(r"^(수도권 전철|서울 지하철|부산 도시철도|대구 도시철도|대전 도시철도|광주 도시철도|인천 도시철도|수도권 광역급행철도)\s*", "", n)
    n = re.sub(r"\s*(노선|일반열차)$", "", n)
    n = n.split(":")[0].strip()
    if re.fullmatch(r"[0-9]+호선", n) or n.endswith("선") or "경전철" in n or "라인" in n:
        return n
    return n


def main(src, out):
    d = json.load(open(src, encoding="utf-8"))
    nodes = d["nodes"]
    routes = {r["id"]: r for r in d["routes"]}
    route_to_master = {}
    for m in d["masters"]:
        for rid in m["members"]:
            route_to_master[rid] = m

    lines = {}  # key -> {name,color,region,patterns}
    for r in d["routes"]:
        t = r["tags"]
        net = t.get("network", "")
        m = route_to_master.get(r["id"])
        mt = m["tags"] if m else {}
        full_name = mt.get("name") or t.get("name", "")
        if not (KEEP_NETWORK.search(net) or KEEP_NETWORK.search(mt.get("network", "")) or KEEP_NETWORK.search(full_name)):
            continue
        if t.get("route") == "train" and "전철" not in net and "도시철도" not in net and "대경" not in full_name:
            continue
        if EXCLUDE_NAME.search(t.get("name", "")) or EXCLUDE_NAME.search(t.get("service", "")):
            continue
        if "조선" in full_name:
            continue
        stops = []
        for typ, ref, role in r["members"]:
            if typ != "n" or not role.startswith("stop") and role not in ("forward_stop", "backward_stop"):
                continue
            n = nodes.get(str(ref))
            if not n or not n["tags"].get("name"):
                continue
            if not stops or stops[-1] != ref:
                stops.append(ref)
        if len(stops) < 2:
            continue
        key = ("m", m["id"]) if m else ("r", t.get("ref") or t.get("name"), net)
        region = region_of(mt.get("network") or net, full_name)
        line = lines.setdefault(key, {
            "name": short_line_name(mt.get("name") or t.get("name"), mt.get("ref") or t.get("ref")),
            "color": (mt.get("colour") or t.get("colour") or "#888888"),
            "region": region,
            "patterns": [],
        })
        line["patterns"].append(stops)

    # 역 병합: (지역, 정규화 이름) 그룹 안에서 700m 이내끼리
    stations = []  # {id,name,lat,lon,region}
    by_key = {}
    node_to_station = {}
    for line in lines.values():
        for pat in line["patterns"]:
            for ref in pat:
                if ref in node_to_station:
                    continue
                n = nodes[str(ref)]
                k = (line["region"], norm(n["tags"]["name"]))
                pos = (n["lat"], n["lon"])
                hit = None
                for s in by_key.get(k, []):
                    if dist(pos, (s["lat"], s["lon"])) < 700:
                        hit = s
                        break
                if hit is None:
                    hit = {"id": f"s{len(stations) + 1}", "name": clean_name(n["tags"]["name"]),
                           "lat": round(n["lat"], 6), "lon": round(n["lon"], 6), "region": line["region"],
                           "_n": 1}
                    stations.append(hit)
                    by_key.setdefault(k, []).append(hit)
                else:
                    # 좌표는 평균으로 보정(여러 승강장 정차 노드)
                    c = hit["_n"]
                    hit["lat"] = round((hit["lat"] * c + n["lat"]) / (c + 1), 6)
                    hit["lon"] = round((hit["lon"] * c + n["lon"]) / (c + 1), 6)
                    hit["_n"] = c + 1
                node_to_station[ref] = hit["id"]

    out_lines = []
    used_ids = set()
    for i, (key, line) in enumerate(sorted(lines.items(), key=lambda kv: (kv[1]["region"] != "수도권", kv[1]["region"], kv[1]["name"]))):
        pats = []
        seen = set()
        for pat in line["patterns"]:
            ids = []
            for ref in pat:
                sid = node_to_station[ref]
                if not ids or ids[-1] != sid:
                    ids.append(sid)
            t = tuple(ids)
            if len(ids) >= 2 and t not in seen and tuple(reversed(ids)) not in seen:
                seen.add(t)
                pats.append(ids)
        if not pats:
            continue
        color = line["color"] if line["color"].startswith("#") else "#888888"
        lid = f"L{i + 1}"
        name = line["name"]
        if line["region"] != "수도권" and not name.startswith(line["region"]):
            name = f"{line['region']} {name}"
        out_lines.append({"id": lid, "name": name, "color": color.upper(), "region": line["region"], "patterns": pats})
        for p in pats:
            used_ids.update(p)

    for s in stations:
        s.pop("_n", None)
    out_stations = [s for s in stations if s["id"] in used_ids]
    payload = {
        "version": date.today().isoformat(),
        "attribution": "© OpenStreetMap contributors (ODbL 1.0)",
        "stations": out_stations,
        "lines": out_lines,
    }
    with open(out, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, separators=(",", ":"))
    print(f"lines={len(out_lines)} stations={len(out_stations)}")
    for l in out_lines:
        print(f"  {l['region']} {l['name']} {l['color']} patterns={len(l['patterns'])} maxlen={max(len(p) for p in l['patterns'])}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
