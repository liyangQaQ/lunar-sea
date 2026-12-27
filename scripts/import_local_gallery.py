"""Import the local illustration library into the lunar-sea gallery.

The source folder (default: C:/Users/liyang/Pictures/shaft, override with the
GALLERY_SOURCE_DIR environment variable or --source) is treated as read-only.
For every picture the script writes two WebP derivatives into
frontend/public/gallery and a metadata seed into database/seed/gallery.json:

* frontend/public/gallery/{slug}.webp        - display copy, long side <= 1800 px
* frontend/public/gallery/thumbs/{slug}.webp - masonry thumbnail, long side <= 520 px

Metadata is factual: titles come from the file name, the original file name,
size, format and dimensions are kept, and the palette / colour room is computed
from the pixels. Nothing is invented about authors or locations.

Run from the repository root:

    python scripts/import_local_gallery.py
    python scripts/import_local_gallery.py --source "D:/pictures/shaft" --workers 6
"""

from __future__ import annotations

import argparse
import colorsys
import hashlib
import json
import os
import re
import sys
import time
import warnings
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
from pathlib import Path

from PIL import Image, ImageOps

ROOT = Path(__file__).resolve().parent.parent
PUBLIC_DIR = ROOT / "frontend" / "public" / "gallery"
THUMB_DIR = PUBLIC_DIR / "thumbs"
BUILD_DIR = ROOT / ".cache" / "gallery-build"
FEATURES_FILE = BUILD_DIR / "features.json"
SEED_FILE = ROOT / "database" / "seed" / "gallery.json"
DEFAULT_SOURCE = Path(os.environ.get("GALLERY_SOURCE_DIR", r"C:\Users\liyang\Pictures\shaft"))

IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".gif", ".webp"}
DISPLAY_MAX_SIDE = 1800
THUMB_MAX_SIDE = 520
DISPLAY_QUALITY = 82
THUMB_QUALITY = 74
ANALYSIS_VERSION = 2

# Gallery folder -> the photos featured in the three hero prints. They are
# plain scenic / sky-leaning illustrations from the collection.
FEATURED_FILES = {
    "风景_108539003.png",
    "空へ_5290131.jpg",
    "Summer Night_119301060.png",
}

NAME_RE = re.compile(r"^(?P<prefix>.*)_(?P<source>\d{5,})(?:_p(?P<page>\d+))?$")

# The five colour rooms are assigned from the dominant chromatic hue of each
# picture. Order is warm -> cool -> neutral.
CATEGORY_DEFS = [
    {
        "slug": "crimson",
        "label": "绯红",
        "englishLabel": "CRIMSON",
        "description": "热烈的红、柔和的粉与品红，都在这一室。",
        "tone": "#b23a48",
        "tint": "#fbecee",
    },
    {
        "slug": "amber",
        "label": "琥珀",
        "englishLabel": "AMBER",
        "description": "暖橙、金与棕，像被夕阳照过的旧纸。",
        "tone": "#b35c22",
        "tint": "#fcf0e4",
    },
    {
        "slug": "verdant",
        "label": "青绿",
        "englishLabel": "VERDANT",
        "description": "绿意、青色与薄荷色的清凉角落。",
        "tone": "#2a7a72",
        "tint": "#e6f4f0",
    },
    {
        "slug": "indigo",
        "label": "靛蓝",
        "englishLabel": "INDIGO",
        "description": "从天空蓝到紫藤色，安静又辽阔。",
        "tone": "#3f55a8",
        "tint": "#ecf0fa",
    },
    {
        "slug": "mono",
        "label": "墨白",
        "englishLabel": "MONOCHROME",
        "description": "黑、白、灰与低饱和的那些画面。",
        "tone": "#5b6470",
        "tint": "#eef0f2",
    },
]

# Hue boundaries (degrees) for the four chromatic buckets, in the same order as
# the first four CATEGORY_DEFS. Hue < 15 or >= 290 folds into crimson.
HUE_BOUNDS = [15, 68, 198, 290]
HUE_BUCKET_SLUGS = ["crimson", "amber", "verdant", "indigo"]

# A picture becomes "墨白" when too few pixels carry a usable colour.
MONO_CHROMATIC_RATIO = 0.10
MONO_MEAN_WEIGHT = 0.035

ORIENTATION_LABELS = {"portrait": "竖幅", "landscape": "横幅", "square": "方图"}
FORMAT_LABELS = {"JPEG": "JPEG", "PNG": "PNG", "GIF": "GIF", "WEBP": "WebP"}


def orientation_of(width: int, height: int) -> str:
    if width == height:
        return "square"
    return "landscape" if width > height else "portrait"


def human_title(stem: str, has_id: bool, prefix: str | None) -> str:
    if has_id and prefix and prefix.strip():
        return prefix.strip()
    if has_id:
        return "无题"
    text = stem.strip()
    if not text:
        return "无题"
    if re.fullmatch(r"\d{10,}", text):
        return "无题"
    if re.fullmatch(r"[0-9a-fA-F]{20,}(?:_raw)?", text):
        return "无题"
    if text.startswith("img-") and re.search(r"[0-9a-f]{24}", text):
        return "无题"
    return text


def parse_source(source: Path) -> list[dict]:
    entries: list[dict] = []
    hashes: dict[str, str] = {}
    for path in sorted(source.iterdir(), key=lambda item: item.name):
        if not path.is_file() or path.suffix.lower() not in IMAGE_EXTS:
            continue
        stat = path.stat()
        stem = path.stem
        match = NAME_RE.match(stem)
        source_id = match.group("source") if match else None
        prefix = match.group("prefix") if match else stem
        page = int(match.group("page") or 1) if match else 1
        if source_id:
            base = f"post-{source_id}"
            slug = base if page == 1 and not (match and match.group("page")) else f"{base}-p{page}"
            # A post id is unique, so slugs only collide on malformed duplicates.
            candidate = slug
            suffix = 1
            while any(entry["slug"] == candidate for entry in entries):
                suffix += 1
                candidate = f"{slug}-{suffix}"
            slug = candidate
        else:
            digest = hashlib.sha1(path.name.encode("utf-8")).hexdigest()[:10]
            while digest in hashes and hashes[digest] != path.name:
                digest = hashlib.sha1(digest.encode("ascii")).hexdigest()[:10]
            hashes[digest] = path.name
            slug = f"local-{digest}"
        entries.append(
            {
                "path": path,
                "file": path.name,
                "stem": stem,
                "ext": path.suffix.lower(),
                "slug": slug,
                "sourceId": source_id,
                "prefix": prefix,
                "title": human_title(stem, bool(source_id), prefix),
                "page": page,
                "bytes": stat.st_size,
                "mtimeNs": stat.st_mtime_ns,
                "mtime": stat.st_mtime,
            }
        )

    # Fill in group sizes for multi-page posts.
    pages_by_id: dict[str, int] = {}
    for entry in entries:
        if entry["sourceId"]:
            pages_by_id[entry["sourceId"]] = max(pages_by_id.get(entry["sourceId"], 1), entry["page"])
    for entry in entries:
        entry["pages"] = pages_by_id.get(entry["sourceId"], 1) if entry["sourceId"] else 1
    return entries


def rgb_to_hsv_array(rgb):
    """Vectorised RGB (0..1, HxWx3) -> hue degrees, saturation, value."""
    import numpy as np

    r, g, b = rgb[..., 0], rgb[..., 1], rgb[..., 2]
    mx = rgb.max(axis=-1)
    mn = rgb.min(axis=-1)
    delta = mx - mn
    safe_delta = np.where(delta > 1e-6, delta, 1.0)
    safe_mx = np.where(mx > 1e-6, mx, 1.0)
    sat = np.where(mx > 1e-6, delta / safe_mx, 0.0)
    hue = np.zeros_like(mx)
    rmax = (delta > 1e-6) & (mx == r)
    gmax = (delta > 1e-6) & (mx == g) & ~rmax
    bmax = (delta > 1e-6) & ~rmax & ~gmax
    hue = np.where(rmax, ((g - b) / safe_delta) % 6, hue)
    hue = np.where(gmax, (b - r) / safe_delta + 2, hue)
    hue = np.where(bmax, (r - g) / safe_delta + 4, hue)
    return hue * 60.0, sat, mx


def analyse_image(image: Image.Image) -> dict:
    """Compute a five-colour palette and a hue histogram from an RGB(A) image."""
    import numpy as np

    rgba = image.convert("RGBA")
    small = rgba.resize((128, 128), Image.Resampling.LANCZOS)
    alpha = np.asarray(small.getchannel("A"), dtype=np.float32) / 255.0
    rgb = np.asarray(small.convert("RGB"), dtype=np.float32) / 255.0
    # Transparent artwork is measured over a warm paper white.
    paper = np.array([0.965, 0.96, 0.945], dtype=np.float32)
    flat = rgb * alpha[..., None] + paper * (1.0 - alpha[..., None])
    flat_u8 = np.clip(flat * 255.0 + 0.5, 0, 255).astype(np.uint8)
    flat_image = Image.fromarray(flat_u8, "RGB")

    quantized = flat_image.quantize(colors=5, method=Image.Quantize.MEDIANCUT)
    palette_raw = quantized.getpalette() or []
    colours = quantized.getcolors(maxcolors=1 << 20) or []
    colours.sort(key=lambda pair: -pair[0])
    palette: list[str] = []
    for _, index in colours:
        rgb_tuple = tuple(palette_raw[index * 3 : index * 3 + 3])
        value = "#" + "".join(f"{channel:02x}" for channel in rgb_tuple).upper()
        if value not in palette:
            palette.append(value)
    # Extremely flat images can quantise to fewer than five colours; pad them
    # with deterministic tints so the UI always gets five distinct swatches.
    pad_index = 0
    while len(palette) < 5:
        base = tuple(palette_raw[:3]) if palette_raw else (128, 128, 128)
        shift = 18 + pad_index * 14
        padded = tuple(max(0, min(255, int(channel) + (shift if i % 2 == 0 else -shift))) for i, channel in enumerate(base))
        value = "#" + "".join(f"{channel:02x}" for channel in padded).upper()
        if value not in palette:
            palette.append(value)
        pad_index += 1

    hue, sat, val = rgb_to_hsv_array(flat)
    pixels = hue.size
    selected = (sat > 0.15) & (val > 0.12)
    weights = sat[selected] * val[selected]
    idx = np.digitize(hue[selected], HUE_BOUNDS, right=False)
    hist = np.bincount(idx, weights=weights, minlength=len(HUE_BOUNDS) + 1).astype(float)
    hist[0] += hist[len(HUE_BOUNDS)]
    hist = hist[: len(HUE_BUCKET_SLUGS)]
    return {
        "palette": palette,
        "hueWeights": [round(float(value), 6) for value in hist],
        "chromaticRatio": round(float(selected.mean()), 6),
        "meanWeight": round(float(weights.sum() / pixels), 6),
    }


def process_task(task: dict) -> dict:
    warnings.simplefilter("ignore")
    started = time.time()
    source = Path(task["path"])
    display_path = Path(task["displayPath"])
    thumb_path = Path(task["thumbPath"])
    try:
        with Image.open(source) as opened:
            fmt = (opened.format or "PNG").upper()
            frames = int(getattr(opened, "n_frames", 1) or 1)
            if getattr(opened, "is_animated", False):
                opened.seek(0)
            try:
                image = ImageOps.exif_transpose(opened)
            except Exception:
                image = opened.copy()
            if image is opened:
                image = image.copy()
            # Make the working copy independent of the file handle.
            image.load()

        has_alpha = image.mode in ("RGBA", "LA", "PA") or "transparency" in image.info
        if image.mode == "P":
            image = image.convert("RGBA" if has_alpha else "RGB")
        elif image.mode in ("LA",):
            image = image.convert("RGBA")
        elif image.mode in ("RGBA", "RGB"):
            pass
        elif image.mode in ("L", "1"):
            image = image.convert("RGB")
        elif image.mode.startswith("I"):
            # 16-bit grayscale is rare here; bring it into the 8-bit RGB world.
            image = image.point(lambda value: value / 256).convert("L").convert("RGB")
        else:
            image = image.convert("RGB")

        if image.mode == "RGBA":
            # Drop a fully opaque alpha channel: cheaper files and simpler WebP.
            if image.getchannel("A").getextrema() == (255, 255):
                image = image.convert("RGB")
        elif image.mode not in ("RGB", "RGBA"):
            image = image.convert("RGB")

        width, height = image.size
        if width < 1 or height < 1:
            raise ValueError("image has no pixels")

        # Display derivative.
        display = image.copy()
        if max(display.size) > DISPLAY_MAX_SIDE:
            ratio = DISPLAY_MAX_SIDE / max(display.size)
            size = (max(1, round(display.width * ratio)), max(1, round(display.height * ratio)))
            display = display.resize(size, Image.Resampling.LANCZOS)
        display_path.parent.mkdir(parents=True, exist_ok=True)
        temp_display = display_path.with_name(display_path.name + ".tmp")
        display.save(temp_display, format="WEBP", quality=DISPLAY_QUALITY, method=4)
        os.replace(temp_display, display_path)

        # Thumbnail derivative.
        thumb = image.copy()
        thumb.thumbnail((THUMB_MAX_SIDE, THUMB_MAX_SIDE), Image.Resampling.LANCZOS)
        thumb_path.parent.mkdir(parents=True, exist_ok=True)
        temp_thumb = thumb_path.with_name(thumb_path.name + ".tmp")
        thumb.save(temp_thumb, format="WEBP", quality=THUMB_QUALITY, method=4)
        os.replace(temp_thumb, thumb_path)

        analysis = analyse_image(thumb)
        result = {
            "ok": True,
            "analysisVersion": ANALYSIS_VERSION,
            "duration": round(time.time() - started, 2),
            "width": width,
            "height": height,
            "format": fmt,
            "frames": frames,
            "displayBytes": display_path.stat().st_size,
            "thumbBytes": thumb_path.stat().st_size,
            **analysis,
        }
        return {"slug": task["slug"], "result": result}
    except Exception as exc:  # noqa: BLE001 - reported to the caller
        return {"slug": task["slug"], "error": f"{type(exc).__name__}: {exc}"}


def classify(feature: dict) -> str:
    ratio = float(feature.get("chromaticRatio", 0))
    mean_weight = float(feature.get("meanWeight", 0))
    if ratio < MONO_CHROMATIC_RATIO or mean_weight < MONO_MEAN_WEIGHT:
        return "mono"
    weights = feature.get("hueWeights") or [0] * len(HUE_BUCKET_SLUGS)
    best = max(range(len(weights)), key=lambda index: weights[index])
    if weights[best] <= 0:
        return "mono"
    return HUE_BUCKET_SLUGS[best]


def file_format_label(raw: str) -> str:
    return FORMAT_LABELS.get(raw.upper(), raw.upper())


def size_text(byte_count: int) -> str:
    if byte_count >= 1024 * 1024:
        return f"{byte_count / 1024 / 1024:.1f} MB"
    return f"{max(1, round(byte_count / 1024))} KB"


def build_seed(entries: list[dict], features: dict[str, dict]) -> dict:
    images: list[dict] = []
    for entry in entries:
        feature = features[entry["slug"]]
        slug = entry["slug"]
        width = int(feature["width"])
        height = int(feature["height"])
        fmt = str(feature["format"]).upper()
        fmt_label = file_format_label(fmt)
        orientation = orientation_of(width, height)
        category = classify(feature)
        pages = int(entry["pages"])
        page = int(entry["page"])
        source_id = entry["sourceId"]
        filename = entry["file"]

        if source_id:
            subtitle = f"SHAFT · No. {source_id}"
            if pages > 1:
                subtitle += f" · {page:02d}/{pages:02d}"
        else:
            subtitle = "SHAFT · 本地收藏"
        description = (
            f"本地图库 shaft 收藏的原图，{fmt_label} 格式，{size_text(int(entry['bytes']))}，"
            f"{width} × {height} 像素。"
        )
        if pages > 1:
            description += f"同一投稿的第 {page} 幅，共 {pages} 幅。"
        description += f"原文件名：{filename}。"

        tags = [ORIENTATION_LABELS[orientation], fmt_label]
        if pages > 1:
            tags.append(f"组图 {page}/{pages}")
        if int(feature.get("frames", 1)) > 1:
            tags.append("动图")
        if max(width, height) >= 4000:
            tags.append("高清")

        created = datetime.fromtimestamp(entry["mtime"], tz=timezone.utc)
        year = datetime.fromtimestamp(entry["mtime"]).year
        images.append(
            {
                "slug": slug,
                "title": entry["title"],
                "subtitle": subtitle,
                "description": description,
                "category": category,
                "imageUrl": f"/gallery/{slug}.webp",
                "thumbnailUrl": f"/gallery/thumbs/{slug}.webp",
                "width": width,
                "height": height,
                "author": "未署名",
                "location": "shaft",
                "year": year,
                "palette": feature["palette"],
                "tags": tags,
                "featured": filename in FEATURED_FILES,
                "sortOrder": 0,
                "createdAt": created.strftime("%Y-%m-%dT%H:%M:%SZ"),
                "sourceFile": filename,
                "sourceId": source_id,
                "sourcePage": page,
                "sourcePages": pages,
                "fileSize": int(entry["bytes"]),
                "fileFormat": fmt,
            }
        )

    # Curated default order: round-robin through the colour rooms, newest post
    # first inside each room, so the first wall is varied instead of clustered.
    by_category: dict[str, list[dict]] = {}
    for image in images:
        by_category.setdefault(image["category"], []).append(image)
    for group in by_category.values():
        group.sort(
            key=lambda item: (
                -int(item["sourceId"]) if item["sourceId"] else 0,
                item["title"].lower(),
                item["slug"],
            )
        )
    ordered: list[dict] = []
    room_order = [definition["slug"] for definition in CATEGORY_DEFS]
    while any(by_category.get(room) for room in room_order):
        for room in room_order:
            group = by_category.get(room)
            if group:
                ordered.append(group.pop(0))
    for index, image in enumerate(ordered, start=1):
        image["sortOrder"] = index
    images = ordered

    counts: dict[str, int] = {}
    for image in images:
        counts[image["category"]] = counts.get(image["category"], 0) + 1
    categories = []
    for index, definition in enumerate(CATEGORY_DEFS, start=1):
        if counts.get(definition["slug"], 0) == 0:
            continue
        categories.append({**definition, "sortOrder": len(categories) + 1})
    if len(categories) < len(CATEGORY_DEFS):
        # Keep every definition even if a colour is temporarily empty: the UI
        # simply shows a room with zero pieces, which is a useful signal when
        # tuning the classifier.
        present = {category["slug"] for category in categories}
        for definition in CATEGORY_DEFS:
            if definition["slug"] not in present:
                categories.append({**definition, "sortOrder": len(categories) + 1})
        categories.sort(key=lambda item: item["sortOrder"])

    return {
        "source": {
            "folder": DEFAULT_SOURCE.name,
            "imageCount": len(images),
            "colorRooms": len(categories),
        },
        "categories": categories,
        "images": images,
    }


def cleanup_stale(entries: list[dict]) -> None:
    valid = {entry["slug"] for entry in entries}
    if not PUBLIC_DIR.exists():
        return
    for child in PUBLIC_DIR.iterdir():
        if child.is_file() and child.suffix.lower() == ".webp" and child.stem not in valid:
            child.unlink()
    if THUMB_DIR.exists():
        for child in THUMB_DIR.iterdir():
            if child.is_file() and (child.suffix.lower() == ".webp" or child.name.endswith(".tmp")) and child.stem not in valid:
                child.unlink()
    for child in PUBLIC_DIR.glob("*.tmp"):
        child.unlink(missing_ok=True)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=DEFAULT_SOURCE)
    parser.add_argument("--workers", type=int, default=min(8, max(2, (os.cpu_count() or 4) - 2)))
    parser.add_argument("--force", action="store_true", help="re-encode every picture even if cached")
    parser.add_argument("--no-assets", action="store_true", help="only rebuild the seed from cached features")
    args = parser.parse_args()

    if not args.source.is_dir():
        print(f"source folder not found: {args.source}", file=sys.stderr)
        return 2
    PUBLIC_DIR.mkdir(parents=True, exist_ok=True)
    THUMB_DIR.mkdir(parents=True, exist_ok=True)
    BUILD_DIR.mkdir(parents=True, exist_ok=True)

    print(f"Scanning {args.source} ...", flush=True)
    entries = parse_source(args.source)
    if not entries:
        print("no pictures found", file=sys.stderr)
        return 2
    print(f"Found {len(entries)} pictures ({sum(entry['bytes'] for entry in entries) / 1024 / 1024:.1f} MB)", flush=True)
    cleanup_stale(entries)

    features: dict[str, dict] = {}
    if FEATURES_FILE.exists():
        try:
            cached = json.loads(FEATURES_FILE.read_text(encoding="utf-8"))
            features = cached.get("features", {})
        except (ValueError, OSError):
            features = {}

    tasks: list[dict] = []
    for entry in entries:
        slug = entry["slug"]
        display_path = PUBLIC_DIR / f"{slug}.webp"
        thumb_path = THUMB_DIR / f"{slug}.webp"
        old = features.get(slug)
        cache_valid = (
            isinstance(old, dict)
            and old.get("analysisVersion") == ANALYSIS_VERSION
            and old.get("sourceMtimeNs") == entry["mtimeNs"]
            and old.get("sourceBytes") == entry["bytes"]
            and display_path.exists()
            and thumb_path.exists()
            and display_path.stat().st_mtime_ns >= entry["mtimeNs"]
            and thumb_path.exists()
        )
        if not args.force and not args.no_assets and cache_valid:
            continue
        if args.no_assets:
            continue
        tasks.append(
            {
                "slug": slug,
                "path": str(entry["path"]),
                "displayPath": str(display_path),
                "thumbPath": str(thumb_path),
            }
        )

    if tasks:
        # Threads (not processes): Pillow's decode / resize / WebP encoder all
        # release the GIL, and threads avoid multiprocessing pipe creation that
        # is unavailable in some restricted Windows environments.
        print(f"Rendering {len(tasks)} pictures with {args.workers} workers ...", flush=True)
        started = time.time()
        completed = 0
        errors: list[tuple[str, str]] = []
        with ThreadPoolExecutor(max_workers=max(1, args.workers)) as pool:
            futures = {pool.submit(process_task, task): task for task in tasks}
            for future in as_completed(futures):
                task = futures[future]
                entry = next(item for item in entries if item["slug"] == task["slug"])
                try:
                    outcome = future.result()
                except Exception as exc:  # noqa: BLE001
                    outcome = {"slug": task["slug"], "error": f"{type(exc).__name__}: {exc}"}
                if outcome.get("error"):
                    errors.append((task["slug"], outcome["error"]))
                else:
                    record = dict(outcome["result"])
                    record["sourceFile"] = entry["file"]
                    record["sourceMtimeNs"] = entry["mtimeNs"]
                    record["sourceBytes"] = entry["bytes"]
                    features[task["slug"]] = record
                completed += 1
                if completed % 20 == 0 or completed == len(tasks):
                    elapsed = time.time() - started
                    print(f"  {completed}/{len(tasks)} done in {elapsed:.0f}s ({elapsed / completed:.2f}s each)", flush=True)
                    FEATURES_FILE.write_text(
                        json.dumps({"features": features}, ensure_ascii=False), encoding="utf-8"
                    )
        if errors:
            print("Some pictures failed:", file=sys.stderr, flush=True)
            for slug, message in errors:
                print(f"  {slug}: {message}", file=sys.stderr)
            return 1
    else:
        print("All derivatives are up to date.", flush=True)

    missing = [entry["slug"] for entry in entries if entry["slug"] not in features]
    if missing:
        print(f"{len(missing)} pictures have no computed features yet: {missing[:5]}", file=sys.stderr)
        return 1

    FEATURES_FILE.write_text(json.dumps({"features": features}, ensure_ascii=False), encoding="utf-8")
    seed = build_seed(entries, features)
    existing = json.loads(SEED_FILE.read_text(encoding="utf-8")) if SEED_FILE.exists() else None
    SEED_FILE.write_text(json.dumps(seed, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")

    counts: dict[str, int] = {}
    for image in seed["images"]:
        counts[image["category"]] = counts.get(image["category"], 0) + 1
    print(f"Wrote {SEED_FILE.relative_to(ROOT)}: {len(seed['categories'])} colour rooms, {len(seed['images'])} pictures", flush=True)
    for category in seed["categories"]:
        print(f"  {category['label']:<4} {category['slug']:<8} {counts.get(category['slug'], 0):>4}")
    featured = [image["sourceFile"] for image in seed["images"] if image["featured"]]
    print(f"Featured: {', '.join(featured) or '(none)'}")
    if existing and existing.get("images") and len(existing["images"]) != len(seed["images"]):
        print(f"Replaced legacy seed with {len(existing['images'])} pictures")
    total_display = sum(feature.get("displayBytes", 0) for feature in features.values())
    total_thumb = sum(feature.get("thumbBytes", 0) for feature in features.values())
    print(f"Derivatives: display {total_display / 1024 / 1024:.1f} MB, thumbs {total_thumb / 1024 / 1024:.1f} MB")
    return 0


if __name__ == "__main__":
    sys.exit(main())
