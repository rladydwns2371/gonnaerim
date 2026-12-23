"""에뮬레이터 GPS를 번들 데이터의 역 좌표를 따라 이동시킨다.
사용: python -I -X utf8 sim_route.py <subway.json> <역1,역2,...> <m/s> <step초> [gap_from:gap_to (GPS 끊김 구간 역 이름)]
역 자리에 @위도;경도 를 쓰면 좌표 지점(버스·도보 구간 끝)으로 이동한다. 예: 강남,역삼,선릉,@37.4990;127.0600"""
import json, math, subprocess, sys, time
A = r"C:\Users\USER\Android\Sdk\platform-tools\adb.exe"
d = json.load(open(sys.argv[1], encoding="utf-8"))
names = sys.argv[2].split(",")
speed = float(sys.argv[3]); step = float(sys.argv[4])
gap = sys.argv[5].split(":") if len(sys.argv) > 5 else None
st = {}
for s in d["stations"]:
    if s["region"] == "수도권": st.setdefault(s["name"], s)
def pt(n):
    if n.startswith("@"):
        la, lo = n[1:].split(";"); return (float(la), float(lo), n)
    return (st[n]["lat"], st[n]["lon"], n)
pts = [pt(n) for n in names]
def dist(a, b):
    k = math.cos(math.radians(a[0])); return math.hypot((a[0]-b[0]) * 111320, (a[1]-b[1]) * 111320 * k)
in_gap = False
for i in range(len(pts) - 1):
    a, b = pts[i], pts[i + 1]
    if gap and a[2] == gap[0]: in_gap = True
    if gap and a[2] == gap[1]: in_gap = False
    L = dist(a, b); n = max(1, int(L / (speed * step)))
    for j in range(n):
        t0 = time.monotonic()
        r = j / n
        lat = a[0] + (b[0] - a[0]) * r; lon = a[1] + (b[1] - a[1]) * r
        if not in_gap:
            subprocess.run([A, "emu", "geo", "fix", f"{lon:.6f}", f"{lat:.6f}"], capture_output=True)
        print(f"{'GAP ' if in_gap else ''}{a[2]}->{b[2]} {r:.2f}", flush=True)
        time.sleep(max(0.0, step - (time.monotonic() - t0)))  # adb 호출 시간을 빼서 실제 속도를 맞춘다
subprocess.run([A, "emu", "geo", "fix", f"{pts[-1][1]:.6f}", f"{pts[-1][0]:.6f}"], capture_output=True)
print("arrived", pts[-1][2], flush=True)
