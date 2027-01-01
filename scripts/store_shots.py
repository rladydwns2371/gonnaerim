"""Play 스토어 휴대폰 스크린샷(1080x1920, 9:16)을 만든다: 앱 캡처 + 짧은 문구.
사용: python -X utf8 scripts/store_shots.py <PretendardVariable.ttf>   (Pillow 필요)

원본은 docs/screenshots/store_*.png(1080x2400, 한국어 기기). 앱 화면이 바뀌면 다시 찍고 이 스크립트를 돌린다.
색은 docs/DESIGN_SYSTEM.md를 따른다: 빨간 면은 알람 장면에만, 노란 면은 곧 내릴 장면에만 쓴다."""
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
SRC, OUT = ROOT / "docs/screenshots", ROOT / "docs/store/screenshots"
W, H = 1080, 1920
NAVY, YELLOW, RED, WHITE, INK = "#17283F", "#FFC52E", "#C22408", "#FFFFFF", "#15171C"
SHOTS = [  # (원본, 문구, 바탕, 글자)
    ("store_trip", "몇 역 남았는지\n바로 보여요", NAVY, WHITE),
    ("store_near", "다음에 내리면\n노랗게 바뀌어요", YELLOW, INK),
    ("store_ring", "내리기 직전에\n알람이 울려요", RED, WHITE),
    ("store_edit", "내릴 곳과 요일만\n정해 두세요", NAVY, WHITE),
    ("store_home", "매일 출발하면\n저절로 켜져요", NAVY, WHITE),
]


def rounded(size, r):
    """가장자리가 매끈하도록 4배로 그려 줄인다."""
    m = Image.new("L", (size[0] * 4, size[1] * 4))
    ImageDraw.Draw(m).rounded_rectangle((0, 0, size[0] * 4 - 1, size[1] * 4 - 1), r * 4, fill=255)
    return m.resize(size, Image.LANCZOS)


def main():
    font = ImageFont.truetype(sys.argv[1], 92)
    font.set_variation_by_axes([800])
    OUT.mkdir(parents=True, exist_ok=True)
    for n, (src, text, bg, fg) in enumerate(SHOTS, 1):
        page = Image.new("RGB", (W, H), bg)
        ImageDraw.Draw(page).multiline_text((84, 92), text, font=font, fill=fg, spacing=26)
        shot = Image.open(SRC / f"{src}.png").convert("RGB")
        w, bezel, top = 660, 18, 400
        h = round(shot.height * w / shot.width)
        x = (W - w) // 2
        frame = (w + bezel * 2, h + bezel * 2)
        # 바탕과 화면 색이 같아도 휴대폰이 보이도록 얇은 선을 한 겹 두른다
        page.paste("#5C7391" if bg == NAVY else "#0A0E14", (x - bezel - 3, top - 3), rounded((frame[0] + 6, frame[1] + 6), 81))
        page.paste("#0A0E14", (x - bezel, top), rounded(frame, 78))
        page.paste(shot.resize((w, h), Image.LANCZOS), (x, top + bezel), rounded((w, h), 60))
        page.save(OUT / f"{n}_{src.removeprefix('store_')}.png", optimize=True)


if __name__ == "__main__":
    main()
