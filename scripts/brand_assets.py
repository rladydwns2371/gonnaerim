"""브랜드 도형의 원본. 앱 벡터(res/drawable)와 스토어 이미지(docs/store)를 한 곳에서 만든다.
사용: python -X utf8 scripts/brand_assets.py   (Pillow 필요)

글자는 24칸 격자에 곧은 획만으로 그린다. "곧"의 ㅗ는 노선(가로선)과 그 위의 내 위치(점)다."""
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res/drawable"
STORE = ROOT / "docs/store"
NAVY, SIGNAL, WHITE, BLACK = "#17283F", "#FFC52E", "#FFFFFF", "#000000"

# 획 = (왼쪽, 위, 오른쪽, 아래)
GOT = [(5, 1.6, 19, 4.2), (16.4, 1.6, 19, 8.8),                       # ㄱ
       (1.8, 11.2, 22.2, 13.8),                                       # 노선
       (5, 15.6, 19, 18), (5, 15.6, 7.6, 22.4), (5, 20, 19, 22.4)]    # ㄷ
DOT = (12, 7.7, 2.3)                                                  # 내 위치 (x, y, 반지름)
NAE = [(2, 3.4, 4.6, 18), (2, 15.4, 11.4, 18),                        # ㄴ
       (13, 2.4, 15.6, 21.6), (13, 10.6, 21.6, 13.2), (19, 1.6, 21.6, 22.4)]  # ㅐ
RIM = [(2.4, 1.6, 14.6, 4), (12, 1.6, 14.6, 8.4), (2.4, 6, 14.6, 8.4), (2.4, 6, 5, 12.8), (2.4, 10.4, 15.4, 12.8),  # ㄹ
       (19, 1.6, 21.6, 13.6),                                         # ㅣ
       (5, 15.4, 21.6, 17.8), (5, 15.4, 7.6, 22.4), (19, 15.4, 21.6, 22.4), (5, 20, 21.6, 22.4)]  # ㅁ
STEP = 23.4                                                           # 글자 사이
WORD = GOT + [(a + STEP, b, c + STEP, d) for a, b, c, d in NAE] + [(a + 2 * STEP, b, c + 2 * STEP, d) for a, b, c, d in RIM]
WORD_W = 2 * STEP + 21.6 + 1.8


def n(v):
    return f"{v:.2f}".rstrip("0").rstrip(".")


def rects(strokes):
    return " ".join(f"M{n(a)},{n(b)}H{n(c)}V{n(d)}H{n(a)}z" for a, b, c, d in strokes)


def dot():
    x, y, r = DOT
    return f"M{n(x - r)},{n(y)}a{n(r)},{n(r)} 0,1 0,{n(2 * r)} 0a{n(r)},{n(r)} 0,1 0,{n(-2 * r)} 0z"


def vector(name, w, h, vw, vh, body):
    (RES / f"{name}.xml").write_text(
        f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="{n(w)}dp" android:height="{n(h)}dp" '
        f'android:viewportWidth="{n(vw)}" android:viewportHeight="{n(vh)}">\n'
        f'    <!-- scripts/brand_assets.py가 만든다. 직접 고치지 않는다 -->\n{body}</vector>\n', encoding="utf-8", newline="\n")


def path(color, data, pad="    "):
    return f'{pad}<path android:fillColor="#FF{color[1:]}" android:pathData="{data}"/>\n'


def launcher(ink, spot):
    # 108칸 중 가운데 66칸만 어떤 모양의 아이콘에서도 잘리지 않는다
    return ('    <group android:translateX="30" android:translateY="30" android:scaleX="2" android:scaleY="2">\n'
            + path(ink, rects(GOT), " " * 8) + path(spot, dot(), " " * 8) + "    </group>\n")


def paint(img, strokes, ox, oy, k, ink=WHITE):
    d = ImageDraw.Draw(img)
    for a, b, c, e in strokes:
        d.rectangle((ox + a * k, oy + b * k, ox + c * k - 1, oy + e * k - 1), fill=ink)
    x, y, r = DOT
    d.ellipse((ox + (x - r) * k, oy + (y - r) * k, ox + (x + r) * k, oy + (y + r) * k), fill=SIGNAL)


def main():
    vector("ic_launcher_background", 108, 108, 108, 108, path(NAVY, "M0,0h108v108h-108z"))
    vector("ic_launcher_foreground", 108, 108, 108, 108, launcher(WHITE, SIGNAL))
    vector("ic_launcher_monochrome", 108, 108, 108, 108, launcher(BLACK, BLACK))
    vector("ic_stat_gonnaerim", 24, 24, 24, 24, path(BLACK, rects(GOT)) + path(BLACK, dot()))
    # 안내판(네이비) 위에서만 쓰는 워드마크. 왼쪽 획이 글자 줄과 맞도록 여백을 뺀다
    vector("wordmark", WORD_W - 1.8, 24, WORD_W - 1.8, 24,
           '    <group android:translateX="-1.8">\n' + path(WHITE, rects(WORD), " " * 8) + path(SIGNAL, dot(), " " * 8) + "    </group>\n")

    s = 4  # 크게 그려 줄이면 원의 가장자리가 매끄럽다
    icon = Image.new("RGB", (512 * s, 512 * s), NAVY)
    k = 512 * s * 0.6 / 24
    paint(icon, GOT, 512 * s * 0.2, 512 * s * 0.2, k)
    icon.resize((512, 512), Image.LANCZOS).save(STORE / "icon_512.png")

    f = Image.new("RGB", (1024 * s, 500 * s), NAVY)
    k = 560 * s / WORD_W
    ox, oy = (1024 * s - WORD_W * k) / 2, (500 * s - 24 * k) / 2
    # "곧"의 노선이 화면 끝에서 들어온다
    ImageDraw.Draw(f).rectangle((0, oy + 11.2 * k, ox + 2 * k, oy + 13.8 * k - 1), fill=WHITE)
    paint(f, WORD, ox, oy, k)
    f.resize((1024, 500), Image.LANCZOS).save(STORE / "feature_1024x500.png")


if __name__ == "__main__":
    main()
