"""Generate the initial SQL seed, frontend mock data and poster artwork.

The single source of truth is database/seed/works.json.
Run from the repository root:

    python scripts/generate_content_assets.py
"""

from __future__ import annotations

import json
import math
import random
from pathlib import Path
from textwrap import dedent
from xml.sax.saxutils import escape

ROOT = Path(__file__).resolve().parent.parent
SEED_FILE = ROOT / "database" / "seed" / "works.json"
MIGRATION_FILE = ROOT / "backend" / "src" / "main" / "resources" / "db" / "migration" / "V2__seed_content.sql"
TV_MIGRATION_FILE = ROOT / "backend" / "src" / "main" / "resources" / "db" / "migration" / "V5__seed_tv_content.sql"
MOCK_FILE = ROOT / "frontend" / "src" / "mocks" / "works.json"
POSTER_DIR = ROOT / "frontend" / "public" / "posters"

TYPE_META = {
    "movie": {"label": "电影", "englishLabel": "FILM"},
    "novel": {"label": "小说", "englishLabel": "NOVEL"},
    "anime": {"label": "番剧", "englishLabel": "ANIME"},
    "manga": {"label": "漫画", "englishLabel": "COMICS"},
    "tv": {"label": "电视剧", "englishLabel": "TV SERIES"},
}

# V2 is an already-published migration: it only ever contains the works that
# shipped with it. New media types are appended through later migrations
# (V3__add_tv_type.sql + V5__seed_tv_content.sql), generated from the same JSON.
LEGACY_TYPES = {"movie", "novel", "anime", "manga"}
TV_TYPE = "tv"

SERIF = "'Noto Serif SC','Songti SC','STSong','SimSun',serif"
LATIN = "'Newsreader','Georgia','Times New Roman',serif"
SANS = "'Bahnschrift','DIN Alternate','Arial Narrow',sans-serif"


# ---------------------------------------------------------------------------
# Shared helpers
# ---------------------------------------------------------------------------


def esc(value: str) -> str:
    return escape(str(value), {'"': "&quot;"})


def status_label(work_type: str, status: str) -> str:
    labels = {
        "movie": {"completed": "已上映", "ongoing": "上映中", "upcoming": "待映"},
        "anime": {"completed": "已完结", "ongoing": "放送中", "upcoming": "即将开播"},
        "novel": {"completed": "已完结", "ongoing": "连载中", "upcoming": "即将上线"},
        "manga": {"completed": "已完结", "ongoing": "连载中", "upcoming": "即将上线"},
        "tv": {"completed": "已完结", "ongoing": "更新中", "upcoming": "即将开播"},
    }
    return labels[work_type][status]


def star_path(cx: float, cy: float, radius: float, points: int = 5, inner: float = 0.44, rotation: float = -90) -> str:
    coords = []
    for i in range(points * 2):
        angle = math.radians(rotation + i * (360 / (points * 2)))
        r = radius if i % 2 == 0 else radius * inner
        coords.append((cx + math.cos(angle) * r, cy + math.sin(angle) * r))
    return "M " + " L ".join(f"{x:.1f} {y:.1f}" for x, y in coords) + " Z"


def sparkle(cx: float, cy: float, radius: float, fill: str, opacity: float = 1.0) -> str:
    return (
        f'<path d="M {cx} {cy - radius} Q {cx} {cy} {cx + radius} {cy} '
        f'Q {cx} {cy} {cx} {cy + radius} Q {cx} {cy} {cx - radius} {cy} '
        f'Q {cx} {cy} {cx} {cy - radius} Z" fill="{fill}" opacity="{opacity}"/>'
    )


def tiny_stars(seed: str, ink: str, accent: str, count: int = 55, y_max: int = 640) -> str:
    rng = random.Random(seed)
    parts = []
    for i in range(count):
        x = rng.uniform(18, 582)
        y = rng.uniform(96, y_max)
        radius = rng.choice([0.7, 0.9, 1.1, 1.4, 1.8, 2.4])
        opacity = rng.uniform(0.18, 0.7)
        color = accent if i % 9 == 0 else ink
        parts.append(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="{radius}" fill="{color}" opacity="{opacity:.2f}"/>')
    return "".join(parts)


def cubic_point(p0, p1, p2, p3, t):
    mt = 1 - t
    x = mt**3 * p0[0] + 3 * mt**2 * t * p1[0] + 3 * mt * t**2 * p2[0] + t**3 * p3[0]
    y = mt**3 * p0[1] + 3 * mt**2 * t * p1[1] + 3 * mt * t**2 * p2[1] + t**3 * p3[1]
    return x, y


def cubic_tangent(p0, p1, p2, p3, t):
    mt = 1 - t
    dx = 3 * mt**2 * (p1[0] - p0[0]) + 6 * mt * t * (p2[0] - p1[0]) + 3 * t**2 * (p3[0] - p2[0])
    dy = 3 * mt**2 * (p1[1] - p0[1]) + 6 * mt * t * (p2[1] - p1[1]) + 3 * t**2 * (p3[1] - p2[1])
    return math.degrees(math.atan2(dy, dx))


def pagoda(cx: float, base_y: float, tiers: int, width: float, fill: str, roof: str, light: str, accent: str) -> str:
    """A small, stylized tiered tower built from rectangles and curved roofs."""
    parts = [f'<rect x="{cx - width * 0.32}" y="{base_y - tiers * 88}" width="{width * 0.64}" height="{tiers * 88}" fill="{fill}"/>']
    for tier in range(tiers):
        top = base_y - tier * 88 - 128
        roof_top = top
        w = width * (1 - tier * 0.13)
        parts.append(
            f'<path d="M {cx - w / 2:.1f} {top + 64:.1f} Q {cx - w * 0.22:.1f} {top + 44:.1f} {cx:.1f} {roof_top:.1f} '
            f'Q {cx + w * 0.22:.1f} {top + 44:.1f} {cx + w / 2:.1f} {top + 64:.1f} '
            f'L {cx + w * 0.38:.1f} {top + 84:.1f} L {cx - w * 0.38:.1f} {top + 84:.1f} Z" fill="{roof}"/>'
        )
        # window glow on each storey
        parts.append(
            f'<rect x="{cx - 11:.1f}" y="{top + 108:.1f}" width="22" height="38" rx="2" fill="{light}" opacity=".72"/>'
        )
        # lantern pairs
        for side in (-1, 1):
            lx = cx + side * (w * 0.36)
            ly = top + 100
            parts.append(f'<line x1="{lx:.1f}" y1="{top + 80:.1f}" x2="{lx:.1f}" y2="{ly - 9:.1f}" stroke="{accent}" stroke-width="1" opacity=".6"/>')
            parts.append(f'<circle cx="{lx:.1f}" cy="{ly:.1f}" r="7" fill="{accent}" opacity=".9"/>')
    # spire
    spire_top = base_y - tiers * 88 - 165
    parts.append(f'<line x1="{cx}" y1="{spire_top}" x2="{cx}" y2="{base_y - tiers * 88 - 118}" stroke="{accent}" stroke-width="2"/>')
    parts.append(f'<circle cx="{cx}" cy="{spire_top}" r="4" fill="{accent}"/>')
    return "".join(parts)


# ---------------------------------------------------------------------------
# Poster motifs
# ---------------------------------------------------------------------------


def motif_waves(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [f'<circle cx="432" cy="245" r="145" fill="{accent}" opacity=".92"/>']
    parts.append(f'<circle cx="432" cy="245" r="175" fill="url(#glowAccent)" opacity=".35"/>')
    for i, (y, color, opacity, amp) in enumerate(
        [(372, accent2, ".22", 34), (432, deep, ".55", 30), (498, accent2, ".16", 32), (562, deep, ".6", 36)]
    ):
        parts.append(
            f'<path d="M -20 {y} C 100 {y - amp} 180 {y + amp} 300 {y - 4} '
            f'C 400 {y - amp * 0.8} 500 {y - amp * 0.2} 620 {y + 10} L 620 920 L -20 920 Z" '
            f'fill="{color}" opacity="{opacity}"/>'
        )
    parts.append(
        f'<g fill="none" stroke="{ink}" stroke-width="1" opacity=".32">'
        f'<path d="M -10 397 C 110 354 190 442 306 398 C 412 358 506 360 610 404"/>'
        f'<path d="M -10 468 C 120 430 210 504 330 468 C 432 438 524 444 610 482"/>'
        f'<path d="M -10 534 C 130 500 220 566 350 532 C 444 508 540 512 610 548"/>'
        f"</g>"
    )
    # an unsent letter caught in the tide
    parts.append(
        f'<g transform="rotate(-8 196 452)">'
        f'<rect x="140" y="414" width="112" height="72" rx="2" fill="{ink}" opacity=".94"/>'
        f'<path d="M 140 414 L 196 458 L 252 414" fill="none" stroke="{deep}" stroke-width="1.5" opacity=".55"/>'
        f'<circle cx="232" cy="430" r="5" fill="{accent}" opacity=".85"/>'
        f'<rect x="154" y="466" width="48" height="2" fill="{deep}" opacity=".3"/>'
        f"</g>"
    )
    parts.append(f'<circle cx="484" cy="405" r="5" fill="{ink}" opacity=".6"/>')
    parts.append(f'<circle cx="530" cy="438" r="2.5" fill="{ink}" opacity=".45"/>')
    return "".join(parts)


def motif_orb(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("moon", ink, accent, 60)]
    parts.append('<ellipse cx="330" cy="318" rx="306" ry="76" fill="none" stroke="%s" stroke-width="1.4" opacity=".65" transform="rotate(-16 330 318)"/>' % accent)
    parts.append(f'<circle cx="384" cy="276" r="178" fill="url(#moon)"/>')
    for cx, cy, r, o in [(318, 214, 32, ".11"), (430, 332, 46, ".12"), (476, 194, 18, ".14"), (350, 362, 16, ".12"), (280, 300, 12, ".14")]:
        parts.append(f'<circle cx="{cx}" cy="{cy}" r="{r}" fill="{deep}" opacity="{o}"/>')
    parts.append(f'<path d="M 206 276 A 178 178 0 0 1 384 98" fill="none" stroke="{ink}" stroke-width="1.2" opacity=".28"/>')
    parts.append(f'<circle cx="572" cy="242" r="7" fill="{accent}"/>')
    parts.append(f'<circle cx="566" cy="242" r="22" fill="none" stroke="{accent}" stroke-width="1" opacity=".45"/>')
    parts.append(f'<path d="M 0 620 C 120 570 220 590 330 600 C 440 610 520 580 600 545 L 600 920 L 0 920 Z" fill="{deep}" opacity=".72"/>')
    parts.append(f'<g fill="none" stroke="{ink}" stroke-width="1" opacity=".25"><path d="M 40 520 Q 250 550 560 480"/><path d="M 80 558 Q 300 584 530 530"/></g>')
    # tiny landing marker on the horizon
    parts.append(f'<g transform="translate(92 566)" stroke="{accent2}" stroke-width="1.4" fill="none" opacity=".7"><path d="M 0 24 V 2 M -9 2 H 9 L 0 -8 Z"/><circle cx="0" cy="2" r="3"/></g>')
    return "".join(parts)


def motif_neon(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = []
    parts.append(f'<rect x="0" y="585" width="600" height="315" fill="{deep}" opacity=".55"/>')
    parts.append(f'<g filter="url(#soft8)" opacity=".8"><circle cx="320" cy="300" r="126" fill="none" stroke="{accent}" stroke-width="18"/></g>')
    parts.append(f'<circle cx="320" cy="300" r="126" fill="none" stroke="{accent}" stroke-width="8"/>')
    parts.append(f'<circle cx="320" cy="300" r="102" fill="none" stroke="{ink}" stroke-width="1" opacity=".32"/>')
    parts.append(f'<circle cx="320" cy="300" r="148" fill="none" stroke="{accent2}" stroke-width="1" stroke-dasharray="2 12" opacity=".55"/>')
    # perspective lines of the pier
    parts.append(f'<g fill="none" stroke="{accent2}" stroke-width="1.2" opacity=".45"><path d="M 320 388 L 30 770"/><path d="M 320 388 L 570 770"/><path d="M 320 388 L 152 770" opacity=".55"/><path d="M 320 388 L 448 770" opacity=".55"/></g>')
    # city lights
    for side in (-1, 1):
        for i in range(8):
            x = 320 + side * (165 + i * 16)
            y = 230 + (i % 4) * 21
            width = 24 - (i % 3) * 4
            parts.append(f'<rect x="{x - width / 2:.1f}" y="{y}" width="{width}" height="3" fill="{accent2}" opacity="{0.35 + (i % 3) * 0.16:.2f}"/>')
    # short reflection strokes
    for i in range(9):
        y = 600 + i * 18
        width = 130 - i * 10
        parts.append(f'<rect x="{320 - width / 2}" y="{y}" width="{width}" height="2" fill="{accent}" opacity="{0.45 - i * 0.035:.2f}"/>')
    parts.append(f'<g fill="{ink}" opacity=".55"><circle cx="240" cy="449" r="2"/><circle cx="412" cy="460" r="2"/><circle cx="190" cy="520" r="1.5"/><circle cx="470" cy="533" r="1.5"/></g>')
    return "".join(parts)


def motif_arch(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [
        f'<path d="M 150 640 V 330 A 150 150 0 0 1 450 330 V 640 Z" fill="{accent2}" opacity=".94"/>',
        f'<g clip-path="url(#clipArch)">'
        f'<circle cx="300" cy="438" r="108" fill="{accent}"/>'
        f'<path d="M 80 650 L 410 330 L 520 330 L 520 490 L 250 700 L 80 700 Z" fill="{deep}" opacity=".35"/>'
        f'<rect x="150" y="180" width="300" height="90" fill="{deep}" opacity=".18"/>'
        f'<path d="M 300 180 V 640" stroke="{deep}" stroke-width="1" opacity=".25"/>'
        f"</g>",
        f'<path d="M 150 640 V 330 A 150 150 0 0 1 450 330 V 640 Z" fill="none" stroke="{ink}" stroke-width="1.6" opacity=".5"/>',
        f'<g stroke="{ink}" stroke-width="1" opacity=".25"><path d="M 150 640 H 450"/><path d="M 110 640 V 690 M 490 640 V 690"/><path d="M 60 690 H 540"/></g>',
        f'<g fill="none" stroke="{ink}" stroke-width="1.2" opacity=".55"><path d="M 98 286 q 9 -11 18 0 q 9 -11 18 0"/><path d="M 492 226 q 7 -9 14 0 q 7 -9 14 0"/></g>',
        f'<g fill="none" stroke="{ink}" opacity=".2"><circle cx="300" cy="438" r="158"/><circle cx="300" cy="438" r="208"/><path d="M 20 438 H 580"/></g>',
        f'<rect x="0" y="700" width="600" height="200" fill="{deep}" opacity=".52"/>',
    ]
    return "".join(parts)


def motif_pier(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [
        tiny_stars("pier", ink, accent2, 24, 420),
        f'<circle cx="452" cy="226" r="92" fill="{accent}" opacity=".82"/>',
        f'<g filter="url(#soft)" opacity=".28"><ellipse cx="180" cy="470" rx="200" ry="22" fill="{ink}"/><ellipse cx="430" cy="490" rx="220" ry="18" fill="{ink}"/></g>',
        f'<path d="M 0 520 H 600" stroke="{ink}" stroke-width="1" opacity=".25"/>',
        f'<path d="M 0 900 L 252 540 L 348 540 L 600 900 Z" fill="{deep}" opacity=".78"/>',
    ]
    # deck planks
    for i in range(1, 10):
        t = i / 10
        y = 540 + t**2 * 360
        x1 = 252 - t * 252
        x2 = 348 + t * 252
        parts.append(f'<path d="M {x1:.1f} {y:.1f} H {x2:.1f}" stroke="{ink}" stroke-width="1" opacity=".22"/>')
    # mooring posts
    for x, top, bottom, post_ink in [(214, 535, 635, ink), (376, 595, 742, ink), (120, 655, 820, ink), (498, 633, 792, ink)]:
        parts.append(f'<g stroke="{ink}" stroke-width="3" opacity=".55"><path d="M {x} {top} V {bottom}"/><path d="M {x - 8} {top + 3} H {x + 8}" stroke-width="2"/></g>')
    # warning beacon
    parts.append(f'<circle cx="214" cy="527" r="26" fill="url(#glowAccent)" opacity=".8"/>')
    parts.append(f'<circle cx="214" cy="527" r="7" fill="{accent}"/>')
    # horizon ferry
    parts.append(f'<g transform="translate(70 486)" fill="{deep}" stroke="{accent2}" stroke-width="1" opacity=".85"><path d="M 0 22 H 96 L 80 38 H 18 Z"/><rect x="24" y="6" width="42" height="16"/><path d="M 38 6 V 0 H 56 V 6"/></g>')
    parts.append(f'<g fill="none" stroke="{accent2}" stroke-width="1" opacity=".25"><path d="M 510 450 q 20 -8 40 0"/><path d="M 480 462 q 26 -10 52 0"/></g>')
    return "".join(parts)


def motif_shop(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [
        f'<circle cx="300" cy="360" r="215" fill="url(#glowAccent)" opacity=".5"/>',
        f'<path d="M 176 632 V 318 A 124 124 0 0 1 424 318 V 632 Z" fill="{accent}" opacity=".78"/>',
        f'<g clip-path="url(#clipShop)">'
        f'<circle cx="300" cy="430" r="84" fill="{ink}" opacity=".2"/>'
        f'<rect x="176" y="536" width="248" height="96" fill="{deep}" opacity=".4"/>'
        f'<path d="M 176 390 L 424 336" stroke="{deep}" stroke-width="1" opacity=".35"/>'
        f'<path d="M 300 194 V 632" stroke="{deep}" stroke-width="1" opacity=".3"/>'
        f"</g>",
        f'<path d="M 176 632 V 318 A 124 124 0 0 1 424 318 V 632 Z" fill="none" stroke="{ink}" stroke-width="1.7" opacity=".55"/>',
        # wind chime in the window
        f'<g stroke="{ink}" opacity=".65" fill="none"><path d="M 300 238 V 300"/><circle cx="300" cy="310" r="11"/><path d="M 300 321 V 390" stroke-dasharray="2 6"/><path d="M 288 390 H 312"/></g>',
        f'<g fill="{accent2}" stroke="{accent2}" stroke-width="1"><circle cx="300" cy="346" r="4"/><path d="M 300 350 V 362"/></g>',
        # waves of wind
        f'<g fill="none" stroke="{ink}" stroke-width="1.6" opacity=".38" stroke-linecap="round">'
        f'<path d="M 24 286 C 80 250 112 314 160 280 C 190 258 208 270 224 284"/>'
        f'<path d="M 38 338 C 92 308 118 356 166 326 C 190 311 206 318 220 330"/>'
        f'<path d="M 404 500 C 444 474 470 510 506 486 C 530 471 550 480 570 494"/>'
        f"</g>",
        f'<g fill="{ink}" opacity=".7"><circle cx="472" cy="246" r="3"/><circle cx="498" cy="280" r="2"/></g>',
        f'<rect x="0" y="632" width="600" height="70" fill="{deep}" opacity=".55"/>',
        f'<g stroke="{ink}" opacity=".28"><path d="M 44 668 H 556"/><path d="M 130 632 V 668 M 470 632 V 668"/></g>',
    ]
    return "".join(parts)


def motif_mountain(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [
        tiny_stars("mountain", ink, accent, 26, 380),
        f'<circle cx="452" cy="224" r="102" fill="{ink}" opacity=".92"/>',
        f'<circle cx="452" cy="224" r="146" fill="none" stroke="{ink}" stroke-width="1" opacity=".18"/>',
        f'<path d="M -20 588 L 108 420 L 192 522 L 286 366 L 374 510 L 448 422 L 620 588 V 920 H -20 Z" fill="{accent2}" opacity=".26"/>',
        f'<path d="M -20 672 L 138 478 L 226 562 L 334 438 L 430 586 L 530 470 L 620 560 V 920 H -20 Z" fill="{deep}" opacity=".64"/>',
        f'<path d="M -20 760 L 170 574 L 292 668 L 394 566 L 620 720 V 920 H -20 Z" fill="{deep}"/>',
        # snow caps and contour lines
        f'<g fill="none" stroke="{ink}" stroke-width="1" opacity=".45"><path d="M 79 466 L 108 438 L 134 462"/><path d="M 252 410 L 286 386 L 318 420"/><path d="M 424 454 L 448 438 L 470 454"/></g>',
        f'<g fill="none" stroke="{ink}" stroke-width="1" opacity=".2"><path d="M 60 520 Q 210 480 360 530"/><path d="M 180 600 Q 330 560 500 620"/><path d="M 30 640 Q 240 592 560 660"/></g>',
        f'<g filter="url(#soft)" opacity=".22"><rect x="150" y="580" width="420" height="34" rx="17" fill="{ink}"/></g>',
        f'<g fill="{accent2}" opacity=".55"><circle cx="486" cy="406" r="2"/><circle cx="508" cy="390" r="1.5"/><circle cx="532" cy="410" r="1.8"/></g>',
    ]
    return "".join(parts)


def motif_stars(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("stars", ink, accent, 45, 520)]
    parts.append(f'<g fill="none" stroke="{ink}" stroke-width="1.3" opacity=".45"><path d="M 34 318 C 170 356 372 262 566 208"/></g>')
    parts.append(f'<circle cx="498" cy="162" r="49" fill="{ink}" opacity=".88"/><circle cx="520" cy="148" r="43" fill="{c["bg"]}"/>')
    hung = [(92, 326, 8, accent), (168, 328, 9, ink), (244, 305, 13, accent2), (322, 271, 10, accent), (398, 241, 14, ink), (468, 221, 9, accent)]
    for x, y, size, color in hung:
        parts.append(f'<line x1="{x}" y1="{y}" x2="{x}" y2="{y + 48}" stroke="{ink}" stroke-width="1" opacity=".38"/>')
        parts.append(f'<path d="{star_path(x, y + 58, size, 5, .45)}" fill="{color}" opacity=".92"/>')
    parts.append(f'<path d="M 0 590 C 130 560 230 598 330 580 C 440 560 520 572 600 596 V 920 H 0 Z" fill="{deep}" opacity=".7"/>')
    parts.append(f'<g fill="none" stroke="{accent2}" stroke-width="1" opacity=".24"><path d="M 30 610 q 30 -12 60 0 t 60 0 t 60 0"/><path d="M 390 635 q 30 -12 60 0 t 60 0 t 60 0"/></g>')
    parts.append(sparkle(410, 145, 8, accent, .9) + sparkle(140, 236, 5, ink, .65))
    return "".join(parts)


def motif_snow(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [
        f'<circle cx="452" cy="242" r="130" fill="#f6faf5" opacity=".85"/>',
        f'<circle cx="452" cy="242" r="182" fill="none" stroke="{ink}" stroke-width="1" opacity=".16"/>',
        f'<path d="M -20 560 Q 120 500 260 548 T 620 548 V 920 H -20 Z" fill="{accent2}" opacity=".28"/>',
        f'<path d="M -20 620 Q 160 570 330 612 T 640 600 V 920 H -20 Z" fill="{deep}" opacity=".55"/>',
        # village roofs
        f'<path d="M 70 640 V 556 L 184 466 L 300 556 V 640 Z" fill="{ink}" opacity=".92"/>',
        f'<path d="M 346 640 V 572 L 430 512 L 516 572 V 640 Z" fill="{ink}" opacity=".82"/>',
        f'<path d="M 70 556 L 184 466 L 300 556" fill="none" stroke="#f7fbf7" stroke-width="8" opacity=".9"/>',
        f'<path d="M 346 572 L 430 512 L 516 572" fill="none" stroke="#f7fbf7" stroke-width="6" opacity=".9"/>',
        f'<rect x="168" y="566" width="34" height="74" fill="{accent}"/>',
        f'<rect x="406" y="590" width="28" height="26" fill="{accent2}" opacity=".9"/>',
        f'<rect x="406" y="590" width="28" height="26" fill="none" stroke="{ink}" stroke-width="3"/>',
        f'<path d="M 0 640 H 600" stroke="{ink}" stroke-width="1.2" opacity=".3"/>',
        f'<g fill="none" stroke="{ink}" stroke-width="1" opacity=".25"><path d="M 52 508 V 410 M 36 448 L 52 420 L 68 448 M 38 478 L 52 458 L 66 478"/><path d="M 548 574 V 476 M 532 512 L 548 484 L 564 512"/></g>',
    ]
    rng = random.Random("snow")
    for _ in range(120):
        x, y = rng.uniform(20, 580), rng.uniform(100, 700)
        r = rng.choice([1.2, 1.8, 2.4, 3.2, 4.2])
        parts.append(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="{r}" fill="#ffffff" opacity="{rng.uniform(.45, .95):.2f}"/>')
    parts.append(f'<g fill="{accent2}" opacity=".55"><circle cx="94" cy="684" r="3"/><circle cx="136" cy="700" r="2.4"/><circle cx="76" cy="716" r="2"/></g>')
    return "".join(parts)


def motif_whale(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("whale", ink, accent, 28, 250)]
    # descending light shafts
    parts.append(f'<g opacity=".14" fill="{accent2}"><path d="M 140 80 L 230 80 L 430 640 L 290 640 Z"/><path d="M 310 80 L 360 80 L 520 600 L 430 600 Z"/><path d="M 40 80 L 70 80 L 240 560 L 190 560 Z"/></g>')
    parts.append(f'<g filter="url(#soft8)" opacity=".3"><circle cx="290" cy="340" r="150" fill="{accent2}"/></g>')
    # whale silhouette
    parts.append(
        f'<g transform="rotate(-10 300 330)">'
        f'<path d="M 122 322 C 152 256 242 224 334 234 C 414 242 486 286 532 344 C 480 364 440 392 382 402 C 286 418 186 394 132 360 Z" fill="{deep}" opacity=".92" stroke="{ink}" stroke-width="1.4" stroke-opacity=".42"/>'
        f'<path d="M 128 322 C 94 286 56 268 26 244 C 64 242 102 270 126 294 C 121 265 116 237 118 208 C 138 236 148 280 142 318 Z" fill="{deep}" opacity=".92" stroke="{ink}" stroke-width="1.2" stroke-opacity=".42"/>'
        f'<path d="M 302 402 C 314 444 350 460 390 462 C 364 432 342 410 342 398 Z" fill="{deep}" opacity=".92" stroke="{ink}" stroke-width="1.2" stroke-opacity=".35"/>'
        f'<path d="M 158 330 C 212 354 288 366 378 348 C 424 336 460 320 494 312" fill="none" stroke="{accent2}" stroke-width="2" opacity=".35"/>'
        f'<circle cx="478" cy="322" r="3.6" fill="{ink}" opacity=".85"/>'
        f'<g fill="none" stroke="{ink}" stroke-width="1" opacity=".18"><path d="M 190 282 C 240 262 300 266 346 280"/><path d="M 210 300 C 260 284 320 288 370 300"/></g>'
        f"</g>"
    )
    # falling motes and contour lines
    rng = random.Random("whale-motes")
    for _ in range(34):
        x, y = rng.uniform(60, 540), rng.uniform(430, 650)
        r = rng.choice([1, 1.5, 2, 3])
        parts.append(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="{r}" fill="{accent}" opacity="{rng.uniform(.15, .65):.2f}"/>')
    parts.append(f'<g fill="none" stroke="{accent2}" stroke-width="1" opacity=".2"><path d="M 0 520 C 120 496 200 536 320 512 C 440 488 520 516 600 496"/><path d="M 20 560 C 150 538 250 574 370 550 C 460 532 540 548 610 534"/><path d="M 50 610 C 170 590 260 622 390 600 C 470 586 540 594 600 584"/></g>')
    parts.append(f'<path d="M 0 720 C 120 680 220 720 330 700 C 440 680 520 700 600 674 V 920 H 0 Z" fill="{deep}" opacity=".7"/>')
    return "".join(parts)


def motif_changan(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("changan", ink, accent2, 40, 420)]
    parts.append(f'<circle cx="410" cy="250" r="122" fill="{accent2}" opacity=".92"/>')
    parts.append(f'<circle cx="410" cy="250" r="158" fill="none" stroke="{accent2}" stroke-width="1" opacity=".2"/>')
    parts.append(f'<path d="M 0 650 H 600 V 920 H 0 Z" fill="{deep}" opacity=".7"/>')
    parts.append(pagoda(126, 678, 3, 172, deep, ink, accent, accent))
    parts.append(pagoda(474, 694, 4, 152, deep, ink, accent, accent))
    # city wall between the towers
    parts.append(f'<g fill="{deep}" stroke="{ink}" stroke-width="1" opacity=".55"><rect x="214" y="594" width="170" height="86"/><path d="M 214 594 H 384 M 214 610 H 384"/><path d="M 282 680 V 616 Q 300 596 318 616 V 680" fill="{ink}" fill-opacity=".1"/></g>')
    # roofline spikes
    for x in range(226, 384, 26):
        parts.append(f'<path d="M {x} 594 V 580 H {x + 12} V 594" fill="{ink}" opacity=".4"/>')
    # lanterns along the wall
    for x in (238, 266, 334, 362):
        parts.append(f'<circle cx="{x}" cy="604" r="5" fill="{accent}" opacity=".9"/>')
    # bridge / foreground steps
    parts.append(f'<path d="M 0 760 Q 300 718 600 760 V 920 H 0 Z" fill="{deep}"/>')
    parts.append(f'<g fill="none" stroke="{ink}" opacity=".18"><path d="M 90 706 Q 300 672 510 706"/><path d="M 130 724 Q 300 696 470 724"/></g>')
    parts.append(f'<g fill="{accent}" opacity=".45"><circle cx="86" cy="548" r="2.4"/><circle cx="530" cy="520" r="2"/><circle cx="554" cy="558" r="1.6"/></g>')
    return "".join(parts)


def motif_islands(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("islands", ink, accent2, 32, 260)]
    # contour water lines
    parts.append(f'<g fill="none" stroke="{ink}" stroke-width="1" opacity=".16"><path d="M -10 220 Q 220 190 610 228"/><path d="M -10 520 Q 220 550 610 512"/><path d="M -10 650 Q 260 680 610 640"/><path d="M 60 400 Q 290 380 550 408"/></g>')
    # dashed journey line
    parts.append(f'<path d="M 78 512 C 160 452 208 360 286 330 C 370 298 422 360 474 320 C 512 292 546 276 562 240" fill="none" stroke="{accent2}" stroke-width="2" stroke-dasharray="3 11" opacity=".8"/>')
    # islands as blobs
    islands = [
        ("M 92 556 C 122 520 186 524 210 556 C 238 594 192 626 148 616 C 114 608 72 588 92 556 Z", accent, ".88"),
        ("M 260 300 C 300 264 362 274 386 306 C 412 342 370 372 328 364 C 290 356 234 332 260 300 Z", ink, ".86"),
        ("M 456 492 C 488 462 542 470 560 500 C 580 534 542 558 504 548 C 470 540 430 518 456 492 Z", accent2, ".9"),
        ("M 360 420 C 382 398 420 402 432 424 C 446 450 418 468 392 462 C 370 456 342 440 360 420 Z", ink, ".45"),
        ("M 146 250 C 162 230 198 234 208 254 C 220 278 194 294 170 286 C 150 280 132 266 146 250 Z", accent2, ".5"),
    ]
    for d, fill, opacity in islands:
        parts.append(f'<path d="{d}" fill="{fill}" opacity="{opacity}"/>')
    # island shore contours and tiny trees
    parts.append(f'<g fill="none" stroke="{ink}" stroke-width="1" opacity=".3"><path d="M 110 568 C 140 548 180 554 194 570"/><path d="M 278 312 C 306 290 348 294 368 316"/><path d="M 470 504 C 496 484 530 490 544 508"/></g>')
    parts.append(f'<g stroke="{ink}" stroke-width="1.5" opacity=".65"><path d="M 150 556 V 532 M 140 540 L 150 528 L 160 540"/><path d="M 304 300 V 276 M 294 284 L 304 272 L 314 284"/><path d="M 512 494 V 472 M 503 480 L 512 468 L 521 480"/></g>')
    # envelope / letter
    parts.append(f'<g transform="rotate(9 392 550)"><rect x="352" y="528" width="82" height="54" rx="2" fill="{ink}" opacity=".92"/><path d="M 352 528 L 393 560 L 434 528" fill="none" stroke="{deep}" stroke-width="1.2" opacity=".5"/></g>')
    # compass
    parts.append(f'<g transform="translate(500 196)"><circle r="42" fill="none" stroke="{ink}" stroke-width="1" opacity=".28"/><circle r="33" fill="none" stroke="{ink}" stroke-width="1" stroke-dasharray="1 7" opacity=".35"/><path d="M 0 -34 L 8 0 L 0 34 L -8 0 Z" fill="{accent}"/><path d="M -34 0 L 0 -8 L 34 0 L 0 8 Z" fill="{ink}" opacity=".6"/></g>')
    return "".join(parts)


def motif_rail(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("rail", ink, accent, 70, 600)]
    parts.append(f'<circle cx="452" cy="208" r="94" fill="{accent2}" opacity=".9"/>')
    parts.append(f'<circle cx="452" cy="208" r="94" fill="none" stroke="{deep}" stroke-width="1" opacity=".2"/>')
    parts.append(f'<ellipse cx="452" cy="208" rx="170" ry="38" fill="none" stroke="{accent}" stroke-width="2" opacity=".75" transform="rotate(-18 452 208)"/>')
    parts.append(f'<circle cx="488" cy="180" r="17" fill="{accent}" opacity=".18"/>')
    # curving track to the stars
    p0, p1, p2, p3 = (30, 720), (160, 560), (330, 360), (586, 180)
    parts.append(f'<path d="M {p0[0]} {p0[1]} C {p1[0]} {p1[1]} {p2[0]} {p2[1]} {p3[0]} {p3[1]}" fill="none" stroke="{ink}" stroke-width="2" opacity=".55"/>')
    parts.append(f'<path d="M {p0[0] + 10} {p0[1] + 2} C {p1[0] + 10} {p1[1] + 2} {p2[0] + 10} {p2[1] + 2} {p3[0] + 10} {p3[1] + 2}" fill="none" stroke="{ink}" stroke-width="1" opacity=".28"/>')
    for i in range(26):
        t = i / 25
        x, y = cubic_point(p0, p1, p2, p3, t)
        angle = math.radians(cubic_tangent(p0, p1, p2, p3, t) + 90)
        length = 16 - 10 * t
        dx, dy = math.cos(angle) * length, math.sin(angle) * length
        parts.append(f'<line x1="{x - dx:.1f}" y1="{y - dy:.1f}" x2="{x + dx:.1f}" y2="{y + dy:.1f}" stroke="{ink}" stroke-width="1.2" opacity=".33"/>')
    parts.append(f'<path d="M 70 704 C 190 560 350 370 600 196" fill="none" stroke="{accent}" stroke-width="1" stroke-dasharray="1 13" opacity=".85"/>')
    # glass train car gliding along the track
    t = 0.23
    x, y = cubic_point(p0, p1, p2, p3, t)
    angle = cubic_tangent(p0, p1, p2, p3, t)
    parts.append(
        f'<g transform="translate({x:.1f} {y:.1f}) rotate({angle:.1f})">'
        f'<rect x="-58" y="-22" width="116" height="42" rx="14" fill="{deep}" stroke="{ink}" stroke-width="1.8" opacity=".96"/>'
        f'<rect x="-44" y="-12" width="20" height="19" rx="3" fill="{accent}" opacity=".92"/>'
        f'<rect x="-17" y="-12" width="20" height="19" rx="3" fill="{accent}" opacity=".72"/>'
        f'<rect x="10" y="-12" width="20" height="19" rx="3" fill="{accent}" opacity=".92"/>'
        f'<circle cx="42" cy="0" r="10" fill="{accent2}" opacity=".85"/>'
        f'<rect x="-78" y="18" width="150" height="2" fill="{accent}" opacity=".35"/>'
        f'<line x1="-66" y1="24" x2="-96" y2="32" stroke="{accent}" stroke-width="2" opacity=".6"/>'
        f"</g>"
    )
    parts.append(f'<g fill="none" stroke="{accent}" opacity=".3"><circle cx="118" cy="258" r="4"/><circle cx="118" cy="258" r="15"/><circle cx="118" cy="258" r="28"/></g>')
    parts.append(sparkle(332, 330, 8, ink, .8) + sparkle(170, 520, 6, accent, .7) + sparkle(552, 190, 10, ink, .9))
    return "".join(parts)


def motif_fog(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [
        f'<circle cx="300" cy="320" r="155" fill="{deep}" opacity=".55"/>',
        f'<g filter="url(#soft)" opacity=".3"><ellipse cx="150" cy="240" rx="220" ry="42" fill="{accent2}"/><ellipse cx="470" cy="350" rx="230" ry="38" fill="{ink}"/><ellipse cx="220" cy="470" rx="240" ry="46" fill="{accent2}"/><ellipse cx="470" cy="560" rx="220" ry="35" fill="{accent}"/></g>',
    ]
    # clock / ledger ring
    parts.append(f'<circle cx="300" cy="320" r="165" fill="none" stroke="{ink}" stroke-width="2" opacity=".55"/>')
    parts.append(f'<circle cx="300" cy="320" r="145" fill="none" stroke="{ink}" stroke-width="1" opacity=".24"/>')
    parts.append(f'<circle cx="300" cy="320" r="112" fill="none" stroke="{accent}" stroke-width="1" stroke-dasharray="1 10" opacity=".45"/>')
    for i in range(60):
        angle = math.radians(i * 6)
        r1 = 138 if i % 5 == 0 else 145
        r2 = 152
        parts.append(f'<line x1="{300 + math.cos(angle) * r1:.1f}" y1="{320 + math.sin(angle) * r1:.1f}" x2="{300 + math.cos(angle) * r2:.1f}" y2="{320 + math.sin(angle) * r2:.1f}" stroke="{ink}" stroke-width="{2 if i % 5 == 0 else 1}" opacity=".55"/>')
    # clock hands
    parts.append(f'<g stroke-linecap="round"><line x1="300" y1="320" x2="300" y2="206" stroke="{ink}" stroke-width="3" opacity=".75"/><line x1="300" y1="320" x2="378" y2="352" stroke="{accent}" stroke-width="5" opacity=".95"/></g>')
    parts.append(f'<circle cx="300" cy="320" r="13" fill="{deep}" stroke="{ink}" stroke-width="2" opacity=".85"/>')
    # ledger lines hanging like fog strips
    parts.append(f'<g fill="none" stroke="{ink}" stroke-width="1" opacity=".4"><path d="M 188 490 H 412"/><path d="M 206 510 H 394"/><path d="M 226 530 H 374"/></g>')
    parts.append(f'<g fill="{ink}" opacity=".5"><circle cx="208" cy="500" r="2"/><circle cx="394" cy="500" r="2"/><circle cx="328" cy="520" r="2"/></g>')
    # tower silhouette
    parts.append(f'<path d="M 260 640 V 560 L 282 528 L 318 528 L 340 560 V 640 Z" fill="{deep}" opacity=".7" stroke="{ink}" stroke-width="1"/>')
    parts.append(f'<rect x="286" y="560" width="28" height="34" fill="{accent}" opacity=".55"/>')
    return "".join(parts)


def motif_summer(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [
        f'<circle cx="300" cy="316" r="122" fill="{accent}" opacity=".95"/>',
        f'<g fill="none" stroke="{ink}" opacity=".18"><circle cx="300" cy="316" r="188"/><circle cx="300" cy="316" r="254"/><circle cx="300" cy="316" r="320"/></g>',
        f'<g fill="none" stroke="{accent}" opacity=".4"><circle cx="300" cy="316" r="156" stroke-width="1.5" stroke-dasharray="5 13"/></g>',
        f'<path d="M 0 528 H 600 V 920 H 0 Z" fill="{deep}" opacity=".58"/>',
        f'<path d="M 0 528 H 600" stroke="{ink}" stroke-width="1" opacity=".35"/>',
    ]
    # sun reflection on water
    for i in range(12):
        y = 550 + i * 17
        width = 230 - i * 14
        if width <= 0:
            break
        parts.append(f'<rect x="{300 - width / 2}" y="{y}" width="{width}" height="3" fill="{accent}" opacity="{0.6 - i * 0.038:.2f}"/>')
    # radio mast and two small silhouettes
    parts.append(f'<g stroke="{ink}" opacity=".7" fill="none"><path d="M 500 528 V 392"/><path d="M 486 432 L 514 432 M 490 474 L 510 474"/></g>')
    parts.append(f'<g fill="none" stroke="{accent2}" opacity=".65"><path d="M 488 392 Q 500 378 512 392"/><path d="M 476 392 Q 500 362 524 392" stroke-width="1"/></g>')
    parts.append(f'<circle cx="502" cy="373" r="7" fill="{accent2}" opacity=".9"/>')
    # two seated figures
    parts.append(f'<g fill="{deep}" stroke="{ink}" stroke-width="1" opacity=".8"><circle cx="238" cy="504" r="11"/><path d="M 218 530 Q 220 510 238 512 Q 260 512 262 530 Z"/><circle cx="286" cy="500" r="10"/><path d="M 268 530 Q 270 510 286 508 Q 306 510 308 530 Z"/></g>')
    parts.append(f'<g fill="{ink}" opacity=".5"><circle cx="138" cy="474" r="2"/><circle cx="166" cy="462" r="1.5"/><circle cx="398" cy="468" r="2"/></g>')
    return "".join(parts)


def motif_gear(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [f'<circle cx="300" cy="330" r="230" fill="url(#glowAccent)" opacity=".3"/>']
    parts.append("".join(
        f'<rect x="288" y="84" width="24" height="42" rx="4" fill="{accent2}" opacity=".28" transform="rotate({i * 15} 300 330)"/>' for i in range(24)
    ))
    parts.extend([
        f'<circle cx="300" cy="330" r="204" fill="none" stroke="{accent2}" stroke-width="2" opacity=".28"/>',
        f'<circle cx="300" cy="330" r="170" fill="none" stroke="{ink}" stroke-width="1" opacity=".22"/>',
        f'<circle cx="300" cy="330" r="110" fill="none" stroke="{ink}" stroke-width="1" stroke-dasharray="3 12" opacity=".3"/>',
        f'<g fill="none" stroke="{ink}" opacity=".22"><path d="M 300 126 V 534"/><path d="M 96 330 H 504"/><path d="M 156 186 L 444 474"/><path d="M 444 186 L 156 474"/></g>',
        # heart
        f'<path d="M 300 442 C 252 390 194 356 194 296 C 194 242 250 220 300 264 C 350 220 406 242 406 296 C 406 356 348 390 300 442 Z" fill="{deep}" fill-opacity=".55" stroke="{accent}" stroke-width="14" stroke-linejoin="round"/>',
        f'<path d="M 300 398 C 266 362 230 338 230 300 C 230 268 262 254 300 282 C 338 254 370 268 370 300 C 370 338 334 362 300 398 Z" fill="none" stroke="{ink}" stroke-width="2" opacity=".5"/>',
        # circuit nodes
        f'<g stroke="{accent2}" stroke-width="2" opacity=".65" fill="none"><path d="M 300 442 V 520"/><path d="M 220 340 H 154"/><path d="M 380 340 H 446"/><path d="M 255 442 L 220 478"/><path d="M 345 442 L 380 478"/></g>',
        f'<g fill="{accent2}"><circle cx="300" cy="520" r="6"/><circle cx="154" cy="340" r="6"/><circle cx="446" cy="340" r="6"/><circle cx="220" cy="478" r="5"/><circle cx="380" cy="478" r="5"/></g>',
        f'<circle cx="300" cy="330" r="7" fill="{accent}"/>',
    ])
    return "".join(parts)


def motif_cat(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [
        f'<circle cx="300" cy="322" r="188" fill="{accent}" opacity=".28"/>',
        f'<circle cx="300" cy="322" r="188" fill="none" stroke="{ink}" stroke-width="1.5" opacity=".36"/>',
        f'<g stroke="{ink}" stroke-width="1" opacity=".25"><path d="M 300 134 V 510"/><path d="M 112 322 H 488"/></g>',
    ]
    # window panes
    parts.append(f'<g stroke="{ink}" stroke-width="1" opacity=".2"><path d="M 204 188 L 396 456"/><path d="M 396 188 L 204 456"/></g>')
    # book stack
    books = [
        (154, 648, 302, 34, accent, 0.95),
        (188, 614, 252, 28, ink, 0.88),
        (168, 582, 252, 28, accent2, 0.85),
        (208, 552, 214, 26, accent, 0.8),
        (186, 524, 200, 24, ink, 0.9),
    ]
    for x, y, w, h, color, opacity in books:
        parts.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="3" fill="{color}" opacity="{opacity}"/>')
        parts.append(f'<rect x="{x + 18}" y="{y + h * 0.28:.1f}" width="{w * 0.34:.1f}" height="2" fill="{deep}" opacity=".35"/>')
        parts.append(f'<path d="M {x + w - 16} {y + 3} V {y + h - 3}" stroke="{deep}" stroke-width="1.4" opacity=".35"/>')
    # cat sitting on the books
    parts.extend([
        f'<g transform="translate(0 -66)">'
        f'<path d="M 318 610 C 310 552 338 514 386 510 C 436 508 466 552 456 610 Z" fill="{deep}" stroke="{ink}" stroke-width="1.2" stroke-opacity=".35"/>'
        f'<circle cx="378" cy="484" r="43" fill="{deep}" stroke="{ink}" stroke-width="1.2" stroke-opacity=".35"/>'
        f'<path d="M 344 468 L 334 420 L 371 448 Z" fill="{deep}" stroke="{ink}" stroke-width="1" stroke-opacity=".3"/>'
        f'<path d="M 412 468 L 424 420 L 386 448 Z" fill="{deep}" stroke="{ink}" stroke-width="1" stroke-opacity=".3"/>'
        f'<path d="M 358 486 q 5 -6 10 0" fill="none" stroke="{accent}" stroke-width="2.4" stroke-linecap="round"/>'
        f'<path d="M 388 486 q 5 -6 10 0" fill="none" stroke="{accent}" stroke-width="2.4" stroke-linecap="round"/>'
        f'<path d="M 378 497 l -3 4 h 6 Z" fill="{ink}" opacity=".7"/>'
        f'<path d="M 456 594 C 500 590 510 536 486 514" fill="none" stroke="{deep}" stroke-width="16" stroke-linecap="round"/>'
        f'<path d="M 456 594 C 500 590 510 536 486 514" fill="none" stroke="{ink}" stroke-width="1" stroke-opacity=".22"/>'
        f'<g fill="{ink}" opacity=".55"><circle cx="352" cy="532" r="3"/><circle cx="426" cy="562" r="2.4"/><circle cx="398" cy="576" r="2"/></g>'
        f"</g>"
    ])
    parts.append(f'<g fill="none" stroke="{ink}" stroke-width="1.2" opacity=".3"><path d="M 64 384 q 12 -10 24 0"/><path d="M 512 286 q 12 -10 24 0"/></g>')
    return "".join(parts)


def motif_sky(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("sky", ink, accent, 36, 320)]
    # vault arcs
    for r in (250, 330, 410, 490):
        parts.append(f'<path d="M {300 - r} 700 A {r} {r} 0 0 1 {300 + r} 700" fill="none" stroke="{ink}" stroke-width="1" opacity="{0.3 - (r - 250) / 2400:.2f}"/>')
    # crack of light
    parts.append(f'<g filter="url(#soft8)" opacity=".7"><path d="M 300 118 L 286 246 L 308 332 L 288 430 L 302 532 L 292 650" fill="none" stroke="{accent}" stroke-width="8"/></g>')
    parts.append(f'<path d="M 300 118 L 286 246 L 308 332 L 288 430 L 302 532 L 292 650" fill="none" stroke="{ink}" stroke-width="1.4" opacity=".8"/>')
    # tower silhouette and lamp
    parts.append(f'<path d="M 262 700 V 606 L 280 572 L 320 572 L 338 606 V 700 Z" fill="{deep}" opacity=".92" stroke="{ink}" stroke-width="1" stroke-opacity=".4"/>')
    parts.append(f'<g stroke="{ink}" opacity=".35"><path d="M 286 620 H 314 M 282 646 H 318 M 278 672 H 322"/></g>')
    parts.append(f'<line x1="300" y1="572" x2="300" y2="548" stroke="{accent}" stroke-width="2"/>')
    parts.append(f'<circle cx="300" cy="542" r="22" fill="url(#glowAccent)" opacity=".95"/>')
    parts.append(f'<circle cx="300" cy="542" r="8" fill="{accent}"/>')
    # floating islands / distant land
    parts.append(f'<path d="M 0 704 Q 150 668 300 700 T 600 692 V 920 H 0 Z" fill="{deep}" opacity=".9"/>')
    parts.append(f'<g fill="{accent2}" opacity=".5"><circle cx="190" cy="270" r="2.5"/><circle cx="410" cy="220" r="2"/><circle cx="230" cy="190" r="1.5"/><circle cx="390" cy="330" r="1.8"/></g>')
    return "".join(parts)


def motif_ship(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("ship", ink, accent2, 45, 500)]
    cx, cy = 300, 318
    parts.append(f'<circle cx="{cx}" cy="{cy}" r="156" fill="none" stroke="{ink}" stroke-width="1.2" opacity=".25"/>')
    parts.append(f'<circle cx="{cx}" cy="{cy}" r="206" fill="none" stroke="{ink}" stroke-width="1" opacity=".18"/>')
    for i in range(8):
        a = math.radians(i * 45 + 22.5)
        if i % 2 == 0:
            x1, y1 = cx + math.cos(a) * 56, cy + math.sin(a) * 56
            x2, y2 = cx + math.cos(a) * 196, cy + math.sin(a) * 196
            parts.append(f'<line x1="{x1:.1f}" y1="{y1:.1f}" x2="{x2:.1f}" y2="{y2:.1f}" stroke="{ink}" stroke-width="4" opacity=".75" stroke-linecap="round"/>')
        hx, hy = cx + math.cos(a) * 228, cy + math.sin(a) * 228
        parts.append(f'<line x1="{cx + math.cos(a) * 196:.1f}" y1="{cy + math.sin(a) * 196:.1f}" x2="{hx:.1f}" y2="{hy:.1f}" stroke="{accent}" stroke-width="7" stroke-linecap="round"/>')
        parts.append(f'<circle cx="{hx:.1f}" cy="{hy:.1f}" r="11" fill="{deep}" stroke="{accent}" stroke-width="3"/>')
    parts.append(f'<circle cx="{cx}" cy="{cy}" r="162" fill="none" stroke="{accent}" stroke-width="2" opacity=".45"/>')
    parts.append(f'<circle cx="{cx}" cy="{cy}" r="58" fill="{deep}" stroke="{ink}" stroke-width="5"/>')
    parts.append(f'<circle cx="{cx}" cy="{cy}" r="20" fill="{accent}" opacity=".9"/>')
    parts.append(f'<path d="M {cx} {cy - 100} L {cx + 19} {cy} L {cx} {cy + 100} L {cx - 19} {cy} Z" fill="none" stroke="{accent2}" stroke-width="1.4" opacity=".55"/>')
    # waves and distant sail
    parts.append(f'<path d="M 0 602 C 100 566 190 622 300 590 C 410 558 500 598 600 574 V 920 H 0 Z" fill="{deep}" opacity=".72"/>')
    parts.append(f'<g fill="none" stroke="{ink}" stroke-width="1" opacity=".26"><path d="M 0 634 C 120 600 220 646 330 618 C 440 590 520 612 610 598"/><path d="M 0 680 C 140 646 240 690 360 662 C 460 640 540 654 610 640"/></g>')
    parts.append(f'<g transform="translate(484 510)" fill="{deep}" stroke="{ink}" stroke-width="1" opacity=".75"><path d="M 0 42 H 64 L 54 54 H 10 Z"/><path d="M 30 0 V 40"/><path d="M 30 4 L 56 34 H 30 Z" fill="{ink}" fill-opacity=".2"/></g>')
    return "".join(parts)


def motif_planet(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("planet", ink, accent, 62, 560)]
    # back half of the ring
    parts.append(f'<ellipse cx="300" cy="338" rx="266" ry="72" fill="none" stroke="{accent2}" stroke-width="16" opacity=".62" transform="rotate(-18 300 338)"/>')
    parts.append(f'<ellipse cx="300" cy="338" rx="278" ry="80" fill="none" stroke="{ink}" stroke-width="1" opacity=".3" transform="rotate(-18 300 338)"/>')
    parts.append(f'<circle cx="300" cy="330" r="158" fill="{ink}"/>')
    parts.append(f'<g clip-path="url(#clipPlanet)">')
    parts.append(f'<rect x="140" y="160" width="170" height="360" fill="{accent}" opacity=".92"/>')
    parts.append(f'<path d="M 300 170 V 490" stroke="{deep}" stroke-width="1.5" opacity=".16"/>')
    # sugar crystals on the pink half
    rng = random.Random("sugar")
    for _ in range(24):
        x, y = rng.uniform(150, 290), rng.uniform(185, 475)
        r = rng.choice([2, 3, 4, 5])
        parts.append(f'<rect x="{x:.1f}" y="{y:.1f}" width="{r}" height="{r}" fill="{ink}" opacity="{rng.uniform(.35, .8):.2f}" transform="rotate(45 {x:.1f} {y:.1f})"/>')
    # gentle orbit lines
    parts.append(f'<g fill="none" stroke="{deep}" stroke-width="1" opacity=".15"><path d="M 170 250 Q 300 220 430 250"/><path d="M 145 330 Q 300 300 455 330"/><path d="M 160 410 Q 300 380 440 410"/></g>')
    parts.append('</g>')
    # front half of the ring
    parts.append(f'<path d="M 38 414 A 266 72 0 0 0 562 262" fill="none" stroke="{accent2}" stroke-width="16" opacity=".9" transform="rotate(-18 300 338)"/>')
    parts.append(f'<circle cx="106" cy="446" r="14" fill="{accent2}" opacity=".9"/>')
    parts.append(f'<circle cx="500" cy="160" r="9" fill="{accent}" opacity=".85"/>')
    parts.append(sparkle(160, 200, 8, ink, .8) + sparkle(472, 470, 7, accent, .75) + sparkle(366, 132, 5, ink, .65))
    return "".join(parts)


def motif_store(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("store", ink, accent, 40, 380)]
    # ghost behind the roof
    parts.append(f'<path d="M 356 344 C 356 274 412 232 460 258 C 502 280 512 346 500 402 L 478 420 L 466 398 L 438 418 L 420 392 L 390 406 Z" fill="{ink}" opacity=".12"/>')
    parts.append(f'<g fill="{accent}" opacity=".55"><circle cx="360" cy="310" r="9"/><circle cx="398" cy="306" r="9"/></g>')
    # store front
    parts.append(f'<rect x="140" y="372" width="320" height="280" fill="{deep}" stroke="{ink}" stroke-width="2" opacity=".95"/>')
    parts.append(f'<rect x="200" y="286" width="200" height="64" rx="4" fill="{deep}" stroke="{accent}" stroke-width="2"/>')
    parts.append(f'<text x="300" y="330" text-anchor="middle" font-family="{LATIN}" font-size="34" font-style="italic" fill="{accent}">24</text>')
    parts.append(f'<path d="M 140 372 L 168 328 H 432 L 460 372 Z" fill="{deep}" stroke="{ink}" stroke-width="1.5"/>')
    # awning stripes
    for i in range(9):
        x = 168 + i * 29.3
        parts.append(f'<path d="M {x:.1f} 330 L {x + 16:.1f} 330 L {x + 4:.1f} 370 L {x - 12:.1f} 370 Z" fill="{accent}" opacity="{0.55 if i % 2 == 0 else 0.16}"/>')
    # glowing window and door
    parts.append(f'<rect x="168" y="418" width="114" height="156" fill="{accent}" opacity=".22" stroke="{accent}" stroke-width="1.2"/>')
    parts.append(f'<rect x="304" y="418" width="100" height="234" fill="{accent}" opacity=".13" stroke="{ink}" stroke-width="1" stroke-opacity=".45"/>')
    # two watching eyes in the window
    parts.append(f'<g fill="{accent}"><ellipse cx="212" cy="490" rx="13" ry="17"/><ellipse cx="250" cy="490" rx="13" ry="17"/></g><g fill="{deep}"><ellipse cx="212" cy="490" rx="4" ry="12"/><ellipse cx="250" cy="490" rx="4" ry="12"/></g>')
    # shelves and goods
    parts.append(f'<g fill="none" stroke="{ink}" opacity=".35"><path d="M 180 540 H 272"/><path d="M 316 466 H 392"/><path d="M 316 506 H 392"/></g>')
    for x in (188, 208, 230, 252):
        parts.append(f'<rect x="{x}" y="526" width="12" height="14" fill="{ink}" opacity=".3"/>')
    for x in (326, 344, 362, 380):
        parts.append(f'<rect x="{x}" y="448" width="10" height="18" fill="{accent}" opacity=".45"/>')
    # ground and reflection
    parts.append(f'<path d="M 0 652 H 600" stroke="{ink}" stroke-width="1" opacity=".25"/>')
    parts.append(f'<rect x="160" y="668" width="290" height="3" fill="{accent}" opacity=".25"/>')
    parts.append(f'<g fill="{ink}" opacity=".45"><circle cx="90" cy="560" r="2"/><circle cx="520" cy="520" r="2"/><circle cx="546" cy="600" r="1.5"/></g>')
    return "".join(parts)


def motif_blade(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("blade", ink, accent2, 32, 400)]
    parts.append(f'<circle cx="430" cy="244" r="122" fill="{accent}" opacity=".9"/>')
    parts.append(f'<circle cx="430" cy="244" r="156" fill="none" stroke="{accent}" stroke-width="1" opacity=".28"/>')
    # arc motion
    parts.append(f'<path d="M 34 630 C 190 520 330 380 566 168" fill="none" stroke="{ink}" stroke-width="1" opacity=".18"/>')
    parts.append(f'<path d="M 58 664 C 214 546 354 404 588 200" fill="none" stroke="{accent2}" stroke-width="1" stroke-dasharray="1 9" opacity=".45"/>')
    # sword
    parts.append(
        f'<g transform="rotate(-42 300 390)">'
        f'<path d="M 28 390 L 462 378 L 492 390 L 462 402 L 28 390 Z" fill="{ink}" opacity=".94"/>'
        f'<path d="M 48 392 H 458" stroke="{deep}" stroke-width="2" opacity=".28"/>'
        f'<rect x="472" y="372" width="28" height="36" rx="8" fill="{accent2}"/>'
        f'<rect x="500" y="382" width="84" height="16" rx="8" fill="{deep}" stroke="{ink}" stroke-width="1.4" stroke-opacity=".5"/>'
        f'<circle cx="590" cy="390" r="8" fill="{accent}"/>'
        f'<path d="M 28 390 L 8 390" stroke="{ink}" stroke-width="2" opacity=".7"/>'
        f"</g>"
    )
    # salt crystals
    rng = random.Random("salt")
    for _ in range(40):
        x, y = rng.uniform(60, 560), rng.uniform(420, 670)
        s = rng.choice([4, 6, 8, 10, 13])
        parts.append(f'<rect x="{x:.1f}" y="{y:.1f}" width="{s}" height="{s}" fill="{accent2}" opacity="{rng.uniform(.25, .8):.2f}" transform="rotate({rng.choice([20, 35, 45, 60])} {x:.1f} {y:.1f})"/>')
    # foreground hills
    parts.append(f'<path d="M 0 700 C 130 650 240 700 350 676 C 460 652 530 660 600 684 V 920 H 0 Z" fill="{deep}" opacity=".72"/>')
    parts.append(f'<g fill="none" stroke="{ink}" opacity=".2"><path d="M 24 716 Q 180 676 340 704"/><path d="M 260 740 Q 430 706 580 728"/></g>')
    return "".join(parts)


def motif_flower(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [
        f'<g stroke="{ink}" stroke-width="1" opacity=".16"><path d="M 0 174 H 600"/><path d="M 0 334 H 600"/><path d="M 0 494 H 600"/><path d="M 150 0 V 720"/><path d="M 300 0 V 720"/><path d="M 450 0 V 720"/></g>',
        f'<circle cx="440" cy="232" r="150" fill="{deep}" opacity=".25"/>',
    ]
    # big botanical flower
    cx, cy = 302, 314
    for i in range(7):
        angle = i * (360 / 7) - 90
        parts.append(
            f'<ellipse cx="{cx}" cy="{cy - 86}" rx="55" ry="96" fill="{accent}" opacity="{0.84 if i % 2 == 0 else 0.62}" '
            f'transform="rotate({angle} {cx} {cy})"/>'
        )
    parts.append(f'<circle cx="{cx}" cy="{cy}" r="50" fill="{deep}" opacity=".9"/>')
    parts.append(f'<circle cx="{cx}" cy="{cy}" r="26" fill="{accent2}" opacity=".88"/>')
    # stems and leaves
    parts.append(f'<path d="M 302 314 C 296 440 316 536 280 676" fill="none" stroke="{ink}" stroke-width="4" opacity=".65"/>')
    parts.append(f'<path d="M 300 456 C 350 430 392 452 402 490 C 360 500 324 490 300 456 Z" fill="{accent2}" opacity=".7"/>')
    parts.append(f'<path d="M 300 552 C 252 530 208 548 196 586 C 240 598 278 586 300 552 Z" fill="{accent2}" opacity=".55"/>')
    parts.append(f'<path d="M 300 456 C 342 446 382 456 400 490 M 300 552 C 256 548 220 564 198 584" fill="none" stroke="{ink}" stroke-width="1" opacity=".3"/>')
    # falling petals and pollen
    for x, y, rot in [(150, 470, -25), (430, 540, 34), (112, 270, 15), (480, 390, -40), (226, 164, 55)]:
        parts.append(f'<ellipse cx="{x}" cy="{y}" rx="14" ry="26" fill="{accent}" opacity=".72" transform="rotate({rot} {x} {y})"/>')
    parts.append(f'<g fill="{accent2}" opacity=".75"><circle cx="160" cy="400" r="5"/><circle cx="420" cy="420" r="4"/><circle cx="500" cy="300" r="3"/><circle cx="110" cy="520" r="4"/></g>')
    parts.append(f'<g fill="none" stroke="{ink}" stroke-width="1.2" opacity=".35"><path d="M 60 620 C 150 560 180 610 232 594"/><path d="M 390 640 C 450 590 492 624 548 598"/></g>')
    return "".join(parts)


def motif_jelly(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("jelly", ink, accent, 58, 610)]
    parts.append(f'<circle cx="300" cy="318" r="230" fill="url(#glowAccent)" opacity=".32"/>')
    # jellyfish bell
    parts.append(f'<path d="M 168 344 C 168 244 228 166 300 166 C 372 166 432 244 432 344 C 396 366 364 318 300 334 C 236 318 204 366 168 344 Z" fill="{accent}" opacity=".32" stroke="{ink}" stroke-width="1.5" stroke-opacity=".62"/>')
    parts.append(f'<path d="M 198 330 C 204 250 246 194 300 194 C 354 194 398 250 404 330 C 370 342 340 306 300 318 C 260 306 230 342 198 330 Z" fill="{ink}" opacity=".1"/>')
    parts.append(f'<path d="M 232 292 C 246 234 270 210 300 204 M 368 292 C 354 234 330 210 300 204" fill="none" stroke="{ink}" stroke-width="1" opacity=".28"/>')
    # tentacles
    tentacles = [
        ("M 198 340 C 182 416 218 468 192 552 C 180 592 196 620 186 650", accent, 1.4),
        ("M 238 326 C 226 402 260 462 240 536 C 232 574 246 602 234 638", ink, 1.2),
        ("M 278 334 C 270 412 300 474 282 548 C 274 588 288 616 276 654", accent2, 1.4),
        ("M 318 332 C 316 426 340 466 326 548 C 320 586 336 608 324 646", accent, 1.4),
        ("M 360 334 C 360 412 390 468 370 542 C 362 578 378 606 366 636", ink, 1.2),
        ("M 400 342 C 406 406 430 458 420 524 C 414 566 434 594 422 626", accent, 1.3),
    ]
    for d, color, width in tentacles:
        parts.append(f'<path d="{d}" fill="none" stroke="{color}" stroke-width="{width}" stroke-linecap="round" opacity=".66"/>')
    # lower contour rings
    parts.append(f'<g fill="none" stroke="{accent2}" stroke-width="1" opacity=".2"><path d="M 20 600 C 140 570 210 622 340 592 C 450 566 530 596 600 574"/><path d="M 40 640 C 160 610 250 660 370 632 C 470 610 540 630 600 614"/></g>')
    parts.append(sparkle(160, 240, 6, accent, .8) + sparkle(478, 206, 7, ink, .75) + sparkle(524, 390, 5, accent2, .7))
    parts.append(f'<g fill="none" stroke="{accent}" opacity=".35"><circle cx="140" cy="420" r="9"/><circle cx="468" cy="486" r="6"/><circle cx="486" cy="508" r="3"/></g>')
    return "".join(parts)


def motif_clinic(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("clinic", ink, accent2, 42, 260)]
    parts.append(f'<circle cx="452" cy="212" r="96" fill="{accent}" opacity=".88"/>')
    parts.append(f'<circle cx="452" cy="212" r="132" fill="none" stroke="{ink}" stroke-width="1" opacity=".2"/>')
    # clinic building
    parts.append(f'<rect x="176" y="330" width="248" height="306" fill="{deep}" stroke="{ink}" stroke-width="1.6" opacity=".96"/>')
    parts.append(f'<path d="M 148 330 L 300 236 L 452 330 Z" fill="{accent2}" opacity=".9"/>')
    parts.append(f'<path d="M 148 330 L 300 236 L 452 330" fill="none" stroke="{ink}" stroke-width="1.5" opacity=".6"/>')
    # glowing cross sign
    parts.append(f'<circle cx="300" cy="392" r="34" fill="{accent}" opacity=".95"/>')
    parts.append(f'<g fill="{ink}"><rect x="293" y="372" width="14" height="40" rx="2"/><rect x="280" y="385" width="40" height="14" rx="2"/></g>')
    # windows
    for x in (198, 248, 330, 380):
        parts.append(f'<rect x="{x}" y="452" width="38" height="58" fill="{accent2}" opacity=".72"/>')
        parts.append(f'<rect x="{x}" y="452" width="38" height="58" fill="none" stroke="{ink}" stroke-width="1" opacity=".4"/>')
        parts.append(f'<path d="M {x + 19} 452 V 510" stroke="{ink}" stroke-width="1" opacity=".35"/>')
    # door and light
    parts.append(f'<rect x="272" y="540" width="56" height="96" fill="{accent}" opacity=".32" stroke="{ink}" stroke-width="1.2"/>')
    parts.append(f'<circle cx="300" cy="564" r="30" fill="url(#glowAccent)" opacity=".55"/>')
    parts.append(f'<text x="300" y="530" text-anchor="middle" font-family="{SANS}" font-size="13" letter-spacing="4" fill="{ink}" opacity=".7">24H</text>')
    # tide in front
    parts.append(f'<path d="M -20 654 C 110 620 200 676 320 648 C 430 622 520 656 620 634 V 920 H -20 Z" fill="{deep}" opacity=".86"/>')
    parts.append(f'<g fill="none" stroke="{ink}" stroke-width="1" opacity=".24"><path d="M -10 692 C 120 660 220 706 340 678 C 450 652 540 674 610 662"/><path d="M -10 736 C 140 706 240 748 360 722 C 470 698 550 714 610 704"/></g>')
    # buoy light on the water
    parts.append(f'<g><line x1="500" y1="628" x2="500" y2="682" stroke="{ink}" stroke-width="2" opacity=".6"/><circle cx="500" cy="620" r="8" fill="{accent}"/><circle cx="500" cy="620" r="24" fill="none" stroke="{accent}" stroke-width="1" opacity=".45"/></g>')
    parts.append(sparkle(120, 176, 6, accent2, .8) + sparkle(540, 300, 5, ink, .6))
    return "".join(parts)


def motif_witness(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("witness", ink, accent2, 36, 460)]
    parts.append(f'<circle cx="300" cy="330" r="238" fill="url(#glowAccent)" opacity=".22"/>')
    # evidence board with seven pins
    parts.append(f'<rect x="108" y="150" width="384" height="320" rx="3" fill="{deep}" stroke="{ink}" stroke-width="1.6" opacity=".92"/>')
    parts.append(f'<rect x="124" y="166" width="352" height="288" rx="2" fill="none" stroke="{ink}" stroke-width="1" opacity=".28"/>')
    pins = [(176, 232), (272, 198), (356, 244), (438, 214), (206, 340), (318, 372), (432, 344)]
    links = [(0, 1), (1, 2), (2, 3), (0, 4), (4, 5), (5, 6), (6, 3), (2, 5), (1, 4)]
    for a, b in links:
        x1, y1 = pins[a]
        x2, y2 = pins[b]
        parts.append(f'<line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="{accent2}" stroke-width="1.2" opacity=".45"/>')
    for i, (x, y) in enumerate(pins):
        if i == 6:
            parts.append(f'<circle cx="{x}" cy="{y}" r="19" fill="none" stroke="{accent}" stroke-width="1.6"/>')
            parts.append(f'<circle cx="{x}" cy="{y}" r="10" fill="{accent}"/>')
        else:
            parts.append(f'<circle cx="{x}" cy="{y}" r="7" fill="{ink}" opacity=".82"/>')
    parts.append(f'<text x="300" y="456" text-anchor="middle" font-family="{SANS}" font-size="12" letter-spacing="5" fill="{ink}" opacity=".55">CASE 07</text>')
    # street lamp
    parts.append(f'<g stroke="{ink}" fill="none" opacity=".7"><path d="M 76 660 V 420 Q 76 392 104 392 H 134" stroke-width="2.4"/><path d="M 134 392 V 408" stroke-width="1.4"/></g>')
    parts.append(f'<circle cx="134" cy="418" r="9" fill="{accent2}"/><circle cx="134" cy="418" r="30" fill="url(#glowAccent2)" opacity=".6"/>')
    # detective silhouette
    parts.append(f'<g transform="translate(470 560)" fill="{deep}" stroke="{ink}" stroke-width="1.2" stroke-opacity=".45"><ellipse cx="0" cy="96" rx="58" ry="14" opacity=".35" fill="{ink}" stroke="none"/><path d="M -44 92 C -44 44 -28 20 0 20 C 28 20 44 44 44 92 Z"/><circle cx="0" cy="-10" r="26"/><path d="M -42 -22 H 42 L 28 -40 H -28 Z"/><path d="M -28 -40 V -52 Q 0 -64 28 -52 V -40" fill="none"/></g>')
    # magnifying glass
    parts.append(f'<g><circle cx="164" cy="532" r="60" fill="{accent2}" opacity=".12"/><circle cx="164" cy="532" r="60" fill="none" stroke="{ink}" stroke-width="2.4" opacity=".7"/><path d="M 208 578 L 268 646" stroke="{ink}" stroke-width="7" stroke-linecap="round" opacity=".7"/><path d="M 134 508 Q 146 486 170 480" fill="none" stroke="{ink}" stroke-width="2" opacity=".4"/></g>')
    parts.append(f'<path d="M -20 690 C 120 656 230 700 350 674 C 460 650 540 668 620 652 V 920 H -20 Z" fill="{deep}" opacity=".82"/>')
    return "".join(parts)


def motif_palace(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("palace", ink, accent2, 46, 360)]
    parts.append(f'<circle cx="424" cy="198" r="104" fill="{ink}" opacity=".92"/>')
    parts.append(f'<circle cx="424" cy="198" r="140" fill="none" stroke="{ink}" stroke-width="1" opacity=".2"/>')
    parts.append(f'<g fill="none" stroke="{ink}" stroke-width="1.2" opacity=".25"><path d="M 40 250 Q 140 226 236 252"/><path d="M 250 300 Q 360 276 470 302"/></g>')
    # distant city wall
    parts.append(f'<path d="M -20 596 H 620 V 920 H -20 Z" fill="{deep}" opacity=".72"/>')
    # palace body and columns
    parts.append(f'<rect x="158" y="430" width="284" height="138" fill="{deep}" stroke="{ink}" stroke-width="1.5" opacity=".96"/>')
    for x in (196, 246, 300, 354, 404):
        parts.append(f'<path d="M {x} 430 V 568" stroke="{accent}" stroke-width="4" opacity=".55"/>')
    parts.append(f'<path d="M 266 568 V 506 Q 300 478 334 506 V 568 Z" fill="{accent2}" opacity=".72"/>')
    # double-eave roof
    parts.append(f'<path d="M 92 506 Q 158 476 180 430 L 420 430 Q 442 476 508 506 Z" fill="{accent}" opacity=".94"/>')
    parts.append(f'<path d="M 92 506 Q 158 476 180 430 L 420 430 Q 442 476 508 506" fill="none" stroke="{ink}" stroke-width="1.6" opacity=".55"/>')
    parts.append(f'<path d="M 146 422 Q 194 400 212 358 L 388 358 Q 406 400 454 422 Z" fill="{accent}" opacity=".78"/>')
    parts.append(f'<path d="M 146 422 Q 194 400 212 358 L 388 358 Q 406 400 454 422" fill="none" stroke="{ink}" stroke-width="1.4" opacity=".5"/>')
    parts.append(f'<path d="M 212 358 H 388" stroke="{ink}" stroke-width="2" opacity=".45"/>')
    parts.append(f'<path d="M 206 358 L 200 344 L 224 352 M 394 358 L 400 344 L 376 352" fill="{accent2}" opacity=".9"/>')
    # platform and steps
    parts.append(f'<rect x="126" y="568" width="348" height="16" fill="{deep}" stroke="{ink}" stroke-width="1.2" opacity=".9"/>')
    parts.append(f'<path d="M 232 584 H 368 V 606 H 210 V 624 H 390" fill="none" stroke="{ink}" opacity=".3"/>')
    # lanterns
    for x, y in [(118, 520), (180, 524), (420, 524), (482, 520)]:
        parts.append(f'<line x1="{x}" y1="{y - 22}" x2="{x}" y2="{y}" stroke="{ink}" stroke-width="1.2" opacity=".5"/>')
        parts.append(f'<circle cx="{x}" cy="{y + 8}" r="11" fill="{accent2}" opacity=".95"/>')
        parts.append(f'<circle cx="{x}" cy="{y + 8}" r="28" fill="url(#glowAccent2)" opacity=".5"/>')
    parts.append(f'<g fill="none" stroke="{ink}" stroke-width="1" opacity=".3"><path d="M 40 668 Q 220 640 360 668 T 588 656"/><path d="M 20 704 Q 200 680 380 704 T 600 694"/></g>')
    parts.append(sparkle(500, 320, 7, accent2, .8) + sparkle(96, 300, 5, ink, .65))
    return "".join(parts)


def motif_cafe(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = []
    # sun and soft rings
    parts.append(f'<circle cx="452" cy="218" r="104" fill="{accent}" opacity=".9"/>')
    parts.append(f'<g fill="none" stroke="{ink}" stroke-width="1" opacity=".2"><circle cx="452" cy="218" r="140"/><circle cx="452" cy="218" r="178"/></g>')
    # checkered table cloth
    parts.append(f'<rect x="60" y="596" width="480" height="210" fill="{deep}" opacity=".72"/>')
    for i in range(1, 8):
        parts.append(f'<path d="M {60 + i * 60} 596 V 806" stroke="{ink}" stroke-width="1" opacity=".16"/>')
    parts.append(f'<path d="M 60 660 H 540 M 60 724 H 540 M 60 788 H 540" stroke="{ink}" stroke-width="1" opacity=".16"/>')
    # awning
    parts.append(f'<path d="M 40 120 H 560 V 132 L 540 166 H 60 L 40 132 Z" fill="{accent}" opacity=".82"/>')
    for i in range(1, 9):
        parts.append(f'<rect x="{40 + i * 58}" y="120" width="29" height="46" fill="{ink}" opacity=".12"/>')
    parts.append(f'<path d="M 40 120 H 560 V 132 L 540 166 H 60 L 40 132 Z" fill="none" stroke="{ink}" stroke-width="1.2" opacity=".45"/>')
    # cafe table
    parts.append(f'<ellipse cx="300" cy="566" rx="176" ry="34" fill="{ink}" opacity=".72"/>')
    parts.append(f'<ellipse cx="300" cy="552" rx="176" ry="34" fill="{ink}" opacity=".92"/>')
    parts.append(f'<path d="M 300 586 V 700" stroke="{ink}" stroke-width="6" opacity=".72"/>')
    parts.append(f'<path d="M 236 700 H 364" stroke="{ink}" stroke-width="5" opacity=".72"/>')
    # cake plate
    parts.append(f'<ellipse cx="382" cy="548" rx="52" ry="14" fill="{deep}" stroke="{ink}" stroke-width="1.2" opacity=".9"/>')
    parts.append(f'<path d="M 352 538 L 358 498 H 406 L 412 538 Z" fill="{accent}" opacity=".95"/>')
    parts.append(f'<path d="M 352 514 H 412" stroke="{ink}" stroke-width="1.6" opacity=".4"/>')
    parts.append(f'<path d="M 360 498 Q 370 470 382 486 Q 394 470 404 498" fill="none" stroke="{accent2}" stroke-width="2.6" opacity=".85"/>')
    parts.append(f'<circle cx="382" cy="478" r="8" fill="{accent2}" opacity=".95"/>')
    # two cups
    for x in (228, 290):
        parts.append(f'<ellipse cx="{x}" cy="556" rx="31" ry="9" fill="{deep}" stroke="{ink}" stroke-width="1" opacity=".75"/>')
        parts.append(f'<path d="M {x - 19} 520 H {x + 19} L {x + 14} 552 H {x - 14} Z" fill="{ink}" opacity=".86"/>')
        parts.append(f'<path d="M {x + 19} 526 Q {x + 38} 528 {x + 34} 542 Q {x + 28} 552 {x + 15} 548" fill="none" stroke="{ink}" stroke-width="3" opacity=".86"/>')
        parts.append(f'<path d="M {x - 10} 506 Q {x - 16} 494 {x - 8} 484 M {x + 8} 506 Q {x + 2} 494 {x + 10} 484" fill="none" stroke="{ink}" stroke-width="1.4" opacity=".35"/>')
    # sugar cubes and sparkles
    parts.append(f'<g fill="{deep}" stroke="{ink}" stroke-width="1" opacity=".8"><rect x="320" y="574" width="15" height="15" rx="1.5" transform="rotate(12 327 581)"/><rect x="338" y="580" width="14" height="14" rx="1.5" transform="rotate(-8 345 587)"/></g>')
    parts.append(sparkle(132, 272, 8, accent2, .8) + sparkle(498, 386, 6, accent, .8))
    return "".join(parts)


def motif_station(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = [tiny_stars("station", ink, accent2, 70, 560)]
    # distant planet horizon
    parts.append(f'<circle cx="300" cy="880" r="330" fill="{deep}" stroke="{accent2}" stroke-width="1.2" stroke-opacity=".5"/>')
    parts.append(f'<path d="M -10 690 Q 300 620 610 690" fill="none" stroke="{accent2}" stroke-width="1" opacity=".4"/>')
    # orbital ring station
    cx, cy = 300, 300
    parts.append(f'<circle cx="{cx}" cy="{cy}" r="172" fill="none" stroke="{ink}" stroke-width="18" opacity=".18"/>')
    parts.append(f'<circle cx="{cx}" cy="{cy}" r="172" fill="none" stroke="{ink}" stroke-width="7" opacity=".86"/>')
    parts.append(f'<circle cx="{cx}" cy="{cy}" r="146" fill="none" stroke="{accent2}" stroke-width="1.4" stroke-dasharray="2 10" opacity=".7"/>')
    parts.append(f'<circle cx="{cx}" cy="{cy}" r="88" fill="{deep}" stroke="{accent}" stroke-width="2.6"/>')
    parts.append(f'<circle cx="{cx}" cy="{cy}" r="58" fill="none" stroke="{ink}" stroke-width="1" opacity=".35"/>')
    for i in range(6):
        a = math.radians(i * 60 + 30)
        x1, y1 = cx + math.cos(a) * 88, cy + math.sin(a) * 88
        x2, y2 = cx + math.cos(a) * 162, cy + math.sin(a) * 162
        parts.append(f'<line x1="{x1:.1f}" y1="{y1:.1f}" x2="{x2:.1f}" y2="{y2:.1f}" stroke="{ink}" stroke-width="4" opacity=".55"/>')
        px, py = cx + math.cos(a) * 172, cy + math.sin(a) * 172
        parts.append(f'<circle cx="{px:.1f}" cy="{py:.1f}" r="13" fill="{deep}" stroke="{accent}" stroke-width="2.4"/>')
        parts.append(f'<circle cx="{px:.1f}" cy="{py:.1f}" r="4" fill="{accent}"/>')
    # dock spire and beacon
    parts.append(f'<path d="M {cx} {cy - 88} V 72" stroke="{ink}" stroke-width="2" opacity=".7"/>')
    parts.append(f'<circle cx="{cx}" cy="72" r="7" fill="{accent}" opacity=".95"/>')
    parts.append(f'<circle cx="{cx}" cy="72" r="26" fill="none" stroke="{accent}" stroke-width="1" opacity=".45"/>')
    parts.append(f'<circle cx="{cx}" cy="72" r="46" fill="none" stroke="{accent}" stroke-width="1" opacity=".2"/>')
    parts.append(f'<circle cx="{cx}" cy="{cy}" r="22" fill="{accent}" opacity=".92"/>')
    # shuttles
    parts.append(f'<g transform="translate(486 208) rotate(24)"><path d="M 0 0 L 42 14 L 0 28 L 8 14 Z" fill="{ink}" opacity=".9"/><path d="M -6 14 L -48 14" stroke="{accent}" stroke-width="2" stroke-dasharray="3 7" opacity=".8"/></g>')
    parts.append(f'<g transform="translate(92 436) rotate(-16)" opacity=".75"><path d="M 0 0 L 30 10 L 0 20 L 6 10 Z" fill="{ink}"/></g>')
    parts.append(sparkle(478, 420, 9, accent, .9) + sparkle(126, 160, 7, accent2, .8) + sparkle(540, 520, 5, ink, .7))
    return "".join(parts)


def motif_alley(c: dict) -> str:
    ink, accent, accent2, deep = c["ink"], c["accent"], c["accent2"], c["deep"]
    parts = []
    # bright end of the alley
    parts.append(f'<circle cx="300" cy="356" r="82" fill="{accent}" opacity=".9"/>')
    parts.append(f'<circle cx="300" cy="356" r="120" fill="none" stroke="{ink}" stroke-width="1" opacity=".16"/>')
    # walls in perspective
    parts.append(f'<path d="M 0 120 L 236 300 V 640 L 0 900 Z" fill="{deep}" opacity=".86"/>')
    parts.append(f'<path d="M 600 120 L 364 300 V 640 L 600 900 Z" fill="{deep}" opacity=".7"/>')
    parts.append(f'<path d="M 0 120 L 236 300 V 640 L 0 900 Z" fill="none" stroke="{ink}" stroke-width="1.5" opacity=".45"/>')
    parts.append(f'<path d="M 600 120 L 364 300 V 640 L 600 900 Z" fill="none" stroke="{ink}" stroke-width="1.5" opacity=".45"/>')
    # ground
    parts.append(f'<path d="M 236 640 H 364 L 600 900 H 0 Z" fill="{deep}" opacity=".65"/>')
    parts.append(f'<path d="M 236 640 H 364 L 470 770 H 130 Z" fill="{ink}" opacity=".08"/>')
    # windows and doors
    parts.append(f'<g fill="{accent2}" opacity=".55" stroke="{ink}" stroke-width="1" stroke-opacity=".35"><path d="M 62 330 L 120 356 V 434 L 62 446 Z"/><path d="M 144 384 L 190 404 V 462 L 144 470 Z"/></g>')
    parts.append(f'<g fill="{ink}" opacity=".2"><path d="M 60 560 L 132 536 V 656 L 60 716 Z"/><path d="M 160 512 L 204 492 V 592 L 160 612 Z"/></g>')
    parts.append(f'<g fill="{accent2}" opacity=".45" stroke="{ink}" stroke-width="1" stroke-opacity=".35"><path d="M 538 330 L 480 356 V 434 L 538 446 Z"/><path d="M 456 384 L 410 404 V 462 L 456 470 Z"/></g>')
    # clotheslines and flags
    parts.append(f'<g fill="none" stroke="{ink}" stroke-width="1.2" opacity=".5"><path d="M 60 240 Q 300 300 540 240"/><path d="M 130 286 Q 300 330 470 286"/></g>')
    for x, y, color in [(150, 268, accent), (222, 288, accent2), (300, 296, accent), (378, 288, accent2), (450, 268, accent)]:
        parts.append(f'<path d="M {x} {y} l 0 34 l 16 -8 l 0 -26 Z" fill="{color}" opacity=".9"/>')
    # spring blossom branch
    parts.append(f'<g fill="none" stroke="{ink}" stroke-width="2.2" opacity=".7"><path d="M 600 186 C 520 196 470 226 428 268"/><path d="M 510 208 C 492 190 484 174 484 158"/><path d="M 462 238 C 442 240 424 234 410 222"/></g>')
    for x, y, r, color in [(484, 152, 8, accent), (452, 190, 7, accent2), (424, 224, 6, accent), (500, 214, 6, accent), (436, 262, 7, accent2), (412, 216, 5, accent)]:
        parts.append(f'<circle cx="{x}" cy="{y}" r="{r}" fill="{color}" opacity=".92"/>')
    # potted plants
    for x, base, scale in [(92, 742, 1.0), (170, 700, 0.78), (500, 760, 1.05)]:
        parts.append(f'<g transform="translate({x} {base}) scale({scale})"><path d="M -26 0 H 26 L 20 46 H -20 Z" fill="{accent}" opacity=".88"/><path d="M -30 0 H 30 V 10 H -30 Z" fill="{ink}" opacity=".55"/><g fill="{accent2}" opacity=".86"><ellipse cx="-16" cy="-24" rx="10" ry="24" transform="rotate(-24 -16 -24)"/><ellipse cx="0" cy="-34" rx="10" ry="28"/><ellipse cx="16" cy="-22" rx="10" ry="22" transform="rotate(24 16 -22)"/></g></g>')
    # birds and a cat on the wall
    parts.append(f'<g fill="none" stroke="{ink}" stroke-width="1.5" opacity=".55"><path d="M 184 150 q 8 -9 16 0 q 8 -9 16 0"/><path d="M 246 124 q 7 -8 14 0 q 7 -8 14 0"/></g>')
    parts.append(f'<g transform="translate(468 566)" fill="{ink}" opacity=".75"><path d="M 0 34 C 0 14 12 4 28 4 C 44 4 56 14 56 34 Z"/><circle cx="40" cy="0" r="12"/><path d="M 32 -8 L 29 -24 L 42 -14 Z M 46 -8 L 53 -23 L 54 -7 Z"/><path d="M 56 30 C 82 26 86 6 72 -4" fill="none" stroke="{ink}" stroke-width="7" stroke-linecap="round"/></g>')
    parts.append(sparkle(348, 196, 6, accent, .8) + sparkle(520, 362, 5, accent2, .75))
    return "".join(parts)


MOTIFS = {
    "waves": motif_waves,
    "orb": motif_orb,
    "neon": motif_neon,
    "arch": motif_arch,
    "pier": motif_pier,
    "shop": motif_shop,
    "mountain": motif_mountain,
    "stars": motif_stars,
    "snow": motif_snow,
    "whale": motif_whale,
    "changan": motif_changan,
    "islands": motif_islands,
    "rail": motif_rail,
    "fog": motif_fog,
    "summer": motif_summer,
    "gear": motif_gear,
    "cat": motif_cat,
    "sky": motif_sky,
    "ship": motif_ship,
    "planet": motif_planet,
    "store": motif_store,
    "blade": motif_blade,
    "flower": motif_flower,
    "jelly": motif_jelly,
    "clinic": motif_clinic,
    "witness": motif_witness,
    "palace": motif_palace,
    "cafe": motif_cafe,
    "station": motif_station,
    "alley": motif_alley,
}


# ---------------------------------------------------------------------------
# Poster assembly
# ---------------------------------------------------------------------------


def build_poster(work: dict) -> str:
    art = work["art"]
    motif = art["motif"]
    c = art
    ink, accent, accent2, deep, bg = c["ink"], c["accent"], c["accent2"], c["deep"], c["bg"]
    title = work["title"]
    title_size = {7: 56, 6: 61, 5: 67}.get(len(title), 74)
    fade_color = deep if not c["light"] else bg
    type_en = TYPE_META[work["type"]]["englishLabel"]
    idx = work["id"]
    creator = work["creator"]
    year = work["releaseYear"]
    region = work["region"]

    defs = dedent(
        f"""
        <defs>
          <linearGradient id="bg" x1="0" y1="0" x2="0.45" y2="1">
            <stop offset="0" stop-color="{bg}"/>
            <stop offset="1" stop-color="{deep}"/>
          </linearGradient>
          <radialGradient id="glowAccent" cx="50%" cy="50%" r="50%">
            <stop offset="0" stop-color="{accent}" stop-opacity=".55"/>
            <stop offset="1" stop-color="{accent}" stop-opacity="0"/>
          </radialGradient>
          <radialGradient id="glowAccent2" cx="50%" cy="50%" r="50%">
            <stop offset="0" stop-color="{accent2}" stop-opacity=".45"/>
            <stop offset="1" stop-color="{accent2}" stop-opacity="0"/>
          </radialGradient>
          <radialGradient id="moon" cx="32%" cy="28%" r="78%">
            <stop offset="0" stop-color="{ink}"/>
            <stop offset=".7" stop-color="{ink}"/>
            <stop offset="1" stop-color="{accent2}"/>
          </radialGradient>
          <linearGradient id="fade" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0" stop-color="{fade_color}" stop-opacity="0"/>
            <stop offset="1" stop-color="{fade_color}" stop-opacity=".97"/>
          </linearGradient>
          <filter id="grain" x="0" y="0" width="100%" height="100%">
            <feTurbulence type="fractalNoise" baseFrequency="0.82" numOctaves="3" seed="7" stitchTiles="stitch" result="noise"/>
            <feColorMatrix in="noise" type="saturate" values="0" result="mono"/>
            <feComponentTransfer in="mono"><feFuncA type="linear" slope=".5"/></feComponentTransfer>
          </filter>
          <filter id="soft" x="-30%" y="-30%" width="160%" height="160%">
            <feGaussianBlur stdDeviation="22"/>
          </filter>
          <filter id="soft8" x="-40%" y="-40%" width="180%" height="180%">
            <feGaussianBlur stdDeviation="8"/>
          </filter>
          <clipPath id="clip"><rect width="600" height="900"/></clipPath>
          <clipPath id="clipArch"><path d="M 150 640 V 330 A 150 150 0 0 1 450 330 V 640 Z"/></clipPath>
          <clipPath id="clipShop"><path d="M 176 632 V 318 A 124 124 0 0 1 424 318 V 632 Z"/></clipPath>
          <clipPath id="clipPlanet"><circle cx="300" cy="330" r="158"/></clipPath>
        </defs>
        """
    ).strip()

    body = MOTIFS[motif](c)

    header = dedent(
        f"""
        <rect x="44" y="45" width="8" height="8" fill="{accent}"/>
        <text x="62" y="55" font-family="{SANS}" font-size="13" letter-spacing="3" fill="{ink}" opacity=".8">月海 · LUNAR SEA</text>
        <text x="556" y="55" text-anchor="end" font-family="{SANS}" font-size="13" letter-spacing="3" fill="{ink}" opacity=".8">{type_en} — {idx:02d}</text>
        <line x1="44" y1="76" x2="556" y2="76" stroke="{ink}" stroke-width="1" opacity=".26"/>
        """
    ).strip()

    footer = dedent(
        f"""
        <rect x="0" y="544" width="600" height="356" fill="url(#fade)"/>
        <text x="44" y="744" font-family="{SERIF}" font-size="{title_size}" font-weight="700" letter-spacing="1.5" fill="{ink}">{esc(title)}</text>
        <text x="44" y="785" font-family="{LATIN}" font-size="19" font-style="italic" letter-spacing=".3" fill="{ink}" opacity=".64">{esc(work['originalTitle'])}</text>
        <line x1="44" y1="812" x2="556" y2="812" stroke="{ink}" stroke-width="1" opacity=".24"/>
        <text x="44" y="845" font-family="{SANS}" font-size="12" letter-spacing="1.6" fill="{ink}" opacity=".74">{esc(creator)} 作品 · {esc(region)}</text>
        <text x="556" y="845" text-anchor="end" font-family="{LATIN}" font-size="19" fill="{ink}" opacity=".78">{year}</text>
        """
    ).strip()

    grain = f'<rect width="600" height="900" filter="url(#grain)" opacity=".2" style="mix-blend-mode:soft-light"/>'

    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" width="600" height="900" viewBox="0 0 600 900" role="img" aria-labelledby="poster-title poster-desc">\n'
        f'<title id="poster-title">{esc(title)} 封面</title>\n'
        f'<desc id="poster-desc">{esc(title)}，{esc(work["creator"])}作品，{year}年。</desc>\n'
        f"{defs}\n"
        f'<rect width="600" height="900" fill="url(#bg)"/>\n'
        f'<g clip-path="url(#clip)">\n{body}\n</g>\n'
        f"{footer}\n{header}\n{grain}\n"
        f"</svg>\n"
    )


# ---------------------------------------------------------------------------
# Seed SQL + mock data
# ---------------------------------------------------------------------------


def sql_text(value: str) -> str:
    return "'" + str(value).replace("'", "''") + "'"


def sql_json(value) -> str:
    return sql_text(json.dumps(value, ensure_ascii=False, separators=(",", ":"))) + "::jsonb"


WORK_COLUMNS = [
    "id", "slug", "type", "title", "original_title", "tagline", "summary", "cover_url",
    "release_year", "status", "rating", "rating_count", "creator", "region", "metadata",
    "featured", "created_at", "updated_at",
]


def work_value_rows(works: list[dict]) -> list[str]:
    rows = []
    for work in works:
        values = [
            str(work["id"]),
            sql_text(work["slug"]),
            sql_text(work["type"]),
            sql_text(work["title"]),
            sql_text(work["originalTitle"]),
            sql_text(work["tagline"]),
            sql_text(work["summary"]),
            sql_text(f"/posters/{work['slug']}.svg"),
            str(work["releaseYear"]),
            sql_text(work["status"]),
            f"{work['rating']:.1f}",
            str(work["ratingCount"]),
            sql_text(work["creator"]),
            sql_text(work["region"]),
            sql_json(work["metadata"]),
            "TRUE" if work["featured"] else "FALSE",
            f"{sql_text(work['createdAt'])}::timestamptz",
            f"{sql_text(work['createdAt'])}::timestamptz",
        ]
        rows.append("  (" + ", ".join(values) + ")")
    return rows


def work_genre_mapping_lines(works: list[dict]) -> list[str]:
    mapping_rows = []
    for work in works:
        for genre_slug in work["genres"]:
            mapping_rows.append(f"  ({work['id']}, {sql_text(genre_slug)})")
    return [
        "INSERT INTO work_genres (work_id, genre_id)",
        "SELECT m.work_id, g.id",
        "FROM (VALUES",
        ",\n".join(mapping_rows),
        ") AS m(work_id, genre_slug)",
        "JOIN works w ON w.id = m.work_id",
        "JOIN genres g ON g.slug = m.genre_slug;",
    ]


def build_seed_sql(data: dict) -> str:
    genres = data["genres"]
    # V2 is frozen: it only contains the media types that existed when it
    # shipped. Later types are emitted by build_tv_seed_sql (V4).
    works = [w for w in data["works"] if w["type"] in LEGACY_TYPES]
    lines = [
        "-- Generated by scripts/generate_content_assets.py from database/seed/works.json.",
        "-- Do not edit by hand; adjust the JSON source and regenerate instead.",
        "",
        "INSERT INTO genres (id, slug, name) VALUES",
    ]
    genre_rows = []
    for i, genre in enumerate(genres, start=1):
        genre_rows.append(f"  ({i}, {sql_text(genre['slug'])}, {sql_text(genre['name'])})")
    lines.append(",\n".join(genre_rows) + ";")
    lines.append("")
    lines.append("INSERT INTO works (" + ", ".join(WORK_COLUMNS) + ") VALUES")
    lines.append(",\n".join(work_value_rows(works)) + ";")
    lines.append("")
    lines.extend(work_genre_mapping_lines(works))
    lines.append("")
    lines.append("SELECT setval(pg_get_serial_sequence('genres', 'id'), (SELECT MAX(id) FROM genres));")
    lines.append("SELECT setval(pg_get_serial_sequence('works', 'id'), (SELECT MAX(id) FROM works));")
    lines.append("")
    return "\n".join(lines)


def build_tv_seed_sql(data: dict) -> str:
    works = [w for w in data["works"] if w["type"] == TV_TYPE]
    if not works:
        return ""
    lines = [
        "-- Generated by scripts/generate_content_assets.py from database/seed/works.json.",
        "-- Seed rows for the tv (电视剧) media type; runs after V3__add_tv_type.sql.",
        "-- Do not edit by hand; adjust the JSON source and regenerate instead.",
        "",
        "INSERT INTO works (" + ", ".join(WORK_COLUMNS) + ") VALUES",
    ]
    lines.append(",\n".join(work_value_rows(works)) + ";")
    lines.append("")
    lines.extend(work_genre_mapping_lines(works))
    lines.append("")
    lines.append("SELECT setval(pg_get_serial_sequence('works', 'id'), (SELECT MAX(id) FROM works));")
    lines.append("")
    return "\n".join(lines)


def build_mock(data: dict) -> list[dict]:
    genre_names = {g["slug"]: g["name"] for g in data["genres"]}
    mock = []
    for work in data["works"]:
        mock.append(
            {
                "id": work["id"],
                "slug": work["slug"],
                "type": work["type"],
                "typeLabel": TYPE_META[work["type"]]["label"],
                "title": work["title"],
                "originalTitle": work["originalTitle"],
                "tagline": work["tagline"],
                "summary": work["summary"],
                "coverUrl": f"/posters/{work['slug']}.svg",
                "releaseYear": work["releaseYear"],
                "status": work["status"],
                "statusLabel": status_label(work["type"], work["status"]),
                "rating": work["rating"],
                "ratingCount": work["ratingCount"],
                "creator": work["creator"],
                "region": work["region"],
                "featured": work["featured"],
                "genres": [{"slug": slug, "name": genre_names[slug]} for slug in work["genres"]],
                "metadata": work["metadata"],
                "createdAt": work["createdAt"],
            }
        )
    return mock


def main() -> None:
    data = json.loads(SEED_FILE.read_text(encoding="utf-8"))
    POSTER_DIR.mkdir(parents=True, exist_ok=True)
    MOCK_FILE.parent.mkdir(parents=True, exist_ok=True)
    MIGRATION_FILE.parent.mkdir(parents=True, exist_ok=True)

    for work in data["works"]:
        if work["type"] not in TYPE_META:
            raise ValueError(f"Unknown type: {work['type']}")
        if work["art"]["motif"] not in MOTIFS:
            raise ValueError(f"Unknown motif: {work['art']['motif']}")

    MIGRATION_FILE.write_text(build_seed_sql(data), encoding="utf-8")
    tv_sql = build_tv_seed_sql(data)
    if tv_sql:
        TV_MIGRATION_FILE.write_text(tv_sql, encoding="utf-8")
    elif TV_MIGRATION_FILE.exists():
        TV_MIGRATION_FILE.unlink()
    MOCK_FILE.write_text(json.dumps(build_mock(data), ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    for work in data["works"]:
        poster_path = POSTER_DIR / f"{work['slug']}.svg"
        poster_path.write_text(build_poster(work), encoding="utf-8")

    print(f"Generated {len(data['works'])} posters, mock data and seed SQL.")
    print(f"  {MIGRATION_FILE.relative_to(ROOT)}")
    if tv_sql:
        print(f"  {TV_MIGRATION_FILE.relative_to(ROOT)}")
    print(f"  {MOCK_FILE.relative_to(ROOT)}")
    print(f"  {POSTER_DIR.relative_to(ROOT)}/")


if __name__ == "__main__":
    main()
