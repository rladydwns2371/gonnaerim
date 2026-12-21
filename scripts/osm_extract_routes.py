"""1단계: 한국 OSM 추출본에서 철도 노선 relation과 정차 노드를 뽑아 중간 JSON으로 저장한다.

사용: python -I scripts/osm_extract_routes.py <kr.osm.pbf> <out.json>
데이터 © OpenStreetMap contributors, ODbL 1.0
"""
import json
import sys

import osmium

ROUTE_TYPES = {"subway", "light_rail", "monorail", "train", "tram"}
STOP_ROLES = {"stop", "stop_entry_only", "stop_exit_only", "forward_stop", "backward_stop"}


class RelHandler(osmium.SimpleHandler):
    def __init__(self):
        super().__init__()
        self.routes = []
        self.masters = []

    def relation(self, r):
        t = r.tags
        if t.get("type") == "route" and t.get("route") in ROUTE_TYPES:
            self.routes.append({
                "id": r.id,
                "tags": {k.k: k.v for k in t},
                "members": [(m.type, m.ref, m.role) for m in r.members],
            })
        elif t.get("type") == "route_master" and t.get("route_master") in ROUTE_TYPES:
            self.masters.append({
                "id": r.id,
                "tags": {k.k: k.v for k in t},
                "members": [m.ref for m in r.members if m.type == "r"],
            })


class NodeHandler(osmium.SimpleHandler):
    def __init__(self, wanted):
        super().__init__()
        self.wanted = wanted
        self.nodes = {}

    def node(self, n):
        if n.id in self.wanted:
            self.nodes[n.id] = {
                "lat": n.location.lat,
                "lon": n.location.lon,
                "tags": {k.k: k.v for k in n.tags},
            }


def main(pbf, out):
    rh = RelHandler()
    rh.apply_file(pbf)
    wanted = set()
    for r in rh.routes:
        for typ, ref, role in r["members"]:
            if typ == "n" and (role in STOP_ROLES or role.startswith("stop")):
                wanted.add(ref)
    nh = NodeHandler(wanted)
    nh.apply_file(pbf)
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"routes": rh.routes, "masters": rh.masters,
                   "nodes": {str(k): v for k, v in nh.nodes.items()}}, f, ensure_ascii=False)
    print(f"routes={len(rh.routes)} masters={len(rh.masters)} stop_nodes={len(nh.nodes)}/{len(wanted)}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
