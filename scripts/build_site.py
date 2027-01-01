"""홈페이지(site/)에서 다른 원본을 따라가는 파일을 만든다: 개인정보처리방침 페이지와 이미지.
사용: python -X utf8 scripts/build_site.py [PretendardVariable.ttf]   (Pillow 필요, 글꼴을 주면 fonttools·brotli도)

문구를 고쳐 새 글자가 생기면 글꼴도 다시 만든다. 원본: github.com/orioncactus/pretendard v1.3.9 (OFL).

방침의 원본은 docs/store/PRIVACY_POLICY.md 하나다. site/privacy.html은 직접 고치지 않는다."""
import html
import re
import sys
from itertools import groupby
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
SITE = ROOT / "site"
SHOTS = {"store_edit": "edit"}


def inline(s):
    s = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", html.escape(s, quote=False))
    return re.sub(r"[\w.]+@[\w.]+\w", lambda m: f'<a href="mailto:{m[0]}">{m[0]}</a>', s)


def cells(row):
    return [inline(c.strip()) for c in row.strip("|").split("|")]


def kind(line):
    return "" if not line.strip() else line[0] if line[0] in "#|-" else "p"


def render(md):
    """방침에 쓰는 문법만: 제목, 문단, 목록, 표."""
    out = []
    for k, group in groupby(md.strip().split("\n"), kind):
        lines = list(group)
        if k == "#":
            for x in lines:
                mark, text = x.split(" ", 1)
                anchor = ' id="join"' if "홈페이지에서 받는" in text else ""  # 신청 폼의 "자세히"가 여기로 온다
                out.append(f"<h{len(mark)}{anchor}>{inline(text)}</h{len(mark)}>")
        elif k == "|":
            head = cells(lines[0])
            out.append('<table role="table"><thead role="rowgroup"><tr role="row">' + "".join(f'<th scope="col" role="columnheader">{c}</th>' for c in head) + '</tr></thead><tbody role="rowgroup">')
            for r in lines[2:]:
                # 좁은 화면에서는 줄마다 항목 이름을 보여 준다. display를 바꾸면 표의 뜻이 사라져 role을 적는다
                out.append('<tr role="row">' + "".join(f'<td role="cell" data-label="{h}">{c}</td>' for h, c in zip(head, cells(r))) + "</tr>")
            out.append("</tbody></table>")
        elif k == "-":
            out.append("<ul>" + "".join(f"<li>{inline(x[2:])}</li>" for x in lines) + "</ul>")
        elif k == "p":
            out.append(f"<p>{inline(' '.join(lines))}</p>")
    return "\n".join(out)


def font(src):
    """홈페이지에 쓴 글자만 남긴다. OFL의 예약된 이름 조건 때문에 이름을 바꾼다."""
    from fontTools import subset
    from fontTools.ttLib import TTFont
    from fontTools.varLib.instancer import instantiateVariableFont
    used = {c for p in ("index.html", "privacy.html", "main.js") for c in (SITE / p).read_text(encoding="utf-8")}
    f = instantiateVariableFont(TTFont(src), {"wght": (400, 800)})
    opt = subset.Options(flavor="woff2", layout_features=["kern", "liga", "calt", "ccmp"])
    s = subset.Subsetter(opt)
    s.populate(unicodes={ord(c) for c in used} | set(range(0x20, 0x7F)))
    s.subset(f)
    for r in f["name"].names:
        if r.nameID in (1, 3, 4, 6, 16):
            r.string = "GonnaerimSans" if r.nameID in (3, 6) else "Gonnaerim Sans"
    f.flavor = "woff2"
    (SITE / "font").mkdir(exist_ok=True)
    f.save(SITE / "font/gonnaerim-sans.woff2")


def main():
    body = render((ROOT / "docs/store/PRIVACY_POLICY.md").read_text(encoding="utf-8"))
    (SITE / "privacy.html").write_text(f"""<!DOCTYPE html>
<html lang="ko">
<!-- scripts/build_site.py가 docs/store/PRIVACY_POLICY.md로 만든다. 직접 고치지 않는다 -->
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>곧내림 개인정보처리방침</title>
<meta name="description" content="곧내림 앱과 홈페이지가 위치와 메일 주소를 어떻게 다루는지 설명합니다">
<meta name="theme-color" content="#17283F">
<link rel="canonical" href="https://gonnaerim.web.app/privacy.html">
<link rel="icon" href="img/icon.png">
<link rel="stylesheet" href="style.css">
</head>
<body>
<a class="skip" href="#main">본문으로 건너뛰기</a>
<header class="bar"><nav aria-label="사이트"><a href="./">곧내림</a><a href="./">홈페이지로</a></nav></header>
<main class="doc" id="main">
{body}
</main>
</body>
</html>
""", encoding="utf-8", newline="\n")
    img = SITE / "img"
    img.mkdir(exist_ok=True)
    for src, name in SHOTS.items():
        s = Image.open(ROOT / f"docs/screenshots/{src}.png").convert("RGB")
        s.resize((720, round(s.height * 720 / s.width)), Image.LANCZOS).save(img / f"{name}.webp", quality=86)
    Image.open(ROOT / "docs/store/icon_512.png").resize((192, 192), Image.LANCZOS).save(img / "icon.png")
    Image.open(ROOT / "docs/store/feature_1024x500.png").save(img / "share.png")
    if len(sys.argv) > 1:
        font(sys.argv[1])


if __name__ == "__main__":
    main()
