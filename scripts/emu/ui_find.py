import sys, re
x = sys.stdin.buffer.read().decode("utf-8", "replace")
t = sys.argv[1]
for m in re.finditer(r'<node [^>]*>', x):
    n = m.group(0)
    mt = re.search(r' text="([^"]*)"', n); tx = mt.group(1) if mt else ""
    mc = re.search(r'content-desc="([^"]*)"', n); cd = mc.group(1) if mc else ""
    if t == tx or t == cd or (len(sys.argv) > 2 and t in tx):
        b = list(map(int, re.findall(r'\d+', re.search(r'bounds="([^"]*)"', n).group(1))))
        print((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
        break
