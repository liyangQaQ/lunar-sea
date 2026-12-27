"""Generate the local-gallery seed migration and the frontend demo payload.

The single source of truth is database/seed/gallery.json, produced by
scripts/import_local_gallery.py from the local picture folder. Artwork files
live in frontend/public/gallery (display copies) and frontend/public/gallery/
thumbs (masonry thumbnails).

V9 / V10 remain the historical schema + placeholder exhibition. V12 is the
repeatable migration that replaces those placeholders with the imported library.

Run from the repository root:

    python scripts/import_local_gallery.py
    python scripts/generate_gallery_assets.py
"""

from __future__ import annotations

import argparse
import json
import sys
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SEED_FILE = ROOT / "database" / "seed" / "gallery.json"
MIGRATION_FILE = (
    ROOT
    / "backend"
    / "src"
    / "main"
    / "resources"
    / "db"
    / "migration"
    / "V12__import_local_gallery.sql"
)
MOCK_FILE = ROOT / "frontend" / "src" / "mocks" / "gallery.json"
ARTWORK_DIR = ROOT / "frontend" / "public" / "gallery"
THUMB_DIR = ARTWORK_DIR / "thumbs"


def sql_text(value: str) -> str:
    return "'" + str(value).replace("'", "''") + "'"


def sql_json(value: object) -> str:
    return sql_text(json.dumps(value, ensure_ascii=False, separators=(",", ":"))) + "::jsonb"


def orientation(width: int, height: int) -> str:
    if width == height:
        return "square"
    return "landscape" if width > height else "portrait"


def validate(seed: dict) -> None:
    categories = seed["categories"]
    images = seed["images"]
    category_slugs = [item["slug"] for item in categories]
    image_slugs = [item["slug"] for item in images]
    if len(category_slugs) != len(set(category_slugs)):
        raise ValueError("gallery category slugs must be unique")
    if len(image_slugs) != len(set(image_slugs)):
        raise ValueError("gallery image slugs must be unique")
    if sorted(item["sortOrder"] for item in images) != list(range(1, len(images) + 1)):
        raise ValueError("gallery image sortOrder values must be contiguous from 1")
    known = set(category_slugs)
    for item in images:
        slug = item["slug"]
        if item["category"] not in known:
            raise ValueError(f"unknown category {item['category']!r} on {slug}")
        for color in [*item["palette"], *[]]:
            if not (len(color) == 7 and color.startswith("#")):
                raise ValueError(f"invalid palette colour {color!r} on {slug}")
        if item["imageUrl"] != f"/gallery/{slug}.webp":
            raise ValueError(f"unexpected imageUrl on {slug}")
        if item["thumbnailUrl"] != f"/gallery/thumbs/{slug}.webp":
            raise ValueError(f"unexpected thumbnailUrl on {slug}")
        if item["width"] <= 0 or item["height"] <= 0:
            raise ValueError(f"invalid dimensions on {slug}")
        if item["fileFormat"] not in {"JPEG", "PNG", "GIF", "WEBP"}:
            raise ValueError(f"unexpected fileFormat on {slug}: {item['fileFormat']!r}")
        if not item["sourceFile"] or item["fileSize"] <= 0:
            raise ValueError(f"missing source metadata on {slug}")
        if item["sourcePage"] < 1 or item["sourcePage"] > item["sourcePages"]:
            raise ValueError(f"invalid source page on {slug}")
    featured = [item for item in images if item["featured"]]
    shapes = {orientation(item["width"], item["height"]) for item in featured}
    if not {"portrait", "landscape", "square"}.issubset(shapes):
        print(f"warning: featured set covers only {sorted(shapes)} orientations", file=sys.stderr)


def build_mock(seed: dict) -> dict:
    categories_by_slug = {item["slug"]: item for item in seed["categories"]}
    totals: dict[str, int] = {}
    for item in seed["images"]:
        totals[item["category"]] = totals.get(item["category"], 0) + 1

    categories = [
        {**category, "total": totals.get(category["slug"], 0)}
        for category in sorted(seed["categories"], key=lambda item: item["sortOrder"])
    ]
    images = []
    for index, item in enumerate(seed["images"], start=1):
        category = categories_by_slug[item["category"]]
        images.append(
            {
                "id": index,
                "slug": item["slug"],
                "title": item["title"],
                "subtitle": item["subtitle"],
                "description": item["description"],
                "imageUrl": item["imageUrl"],
                "thumbnailUrl": item["thumbnailUrl"],
                "sourceFile": item["sourceFile"],
                "sourceId": item["sourceId"],
                "sourcePage": item["sourcePage"],
                "sourcePages": item["sourcePages"],
                "fileSize": item["fileSize"],
                "fileFormat": item["fileFormat"],
                "width": item["width"],
                "height": item["height"],
                "orientation": orientation(item["width"], item["height"]),
                "category": {
                    "slug": category["slug"],
                    "label": category["label"],
                    "englishLabel": category["englishLabel"],
                    "tone": category["tone"],
                    "tint": category["tint"],
                },
                "author": item["author"],
                "location": item["location"],
                "year": item["year"],
                "palette": item["palette"],
                "tags": item["tags"],
                "featured": item["featured"],
                "sortOrder": item["sortOrder"],
                "createdAt": item["createdAt"],
            }
        )
    return {"categories": categories, "images": images}


def build_migration(seed: dict) -> str:
    lines = [
        "-- V12: replace the 24 placeholder artworks with the local shaft illustration library.",
        "-- Generated from database/seed/gallery.json by scripts/generate_gallery_assets.py.",
        "-- V9 / V10 stay untouched: this migration adds the file metadata columns, clears the",
        "-- placeholder exhibition and imports the factual library metadata.",
        "",
        "ALTER TABLE gallery_images",
        "    ADD COLUMN thumbnail_url TEXT,",
        "    ADD COLUMN source_file VARCHAR(255),",
        "    ADD COLUMN source_id VARCHAR(32),",
        "    ADD COLUMN source_page INTEGER NOT NULL DEFAULT 1,",
        "    ADD COLUMN source_pages INTEGER NOT NULL DEFAULT 1,",
        "    ADD COLUMN file_size BIGINT,",
        "    ADD COLUMN file_format VARCHAR(16);",
        "",
        "TRUNCATE TABLE gallery_images, gallery_categories RESTART IDENTITY;",
        "",
        "INSERT INTO gallery_categories (slug, label, english_label, description, tone, tint, sort_order) VALUES",
    ]
    category_rows = []
    for item in sorted(seed["categories"], key=lambda entry: entry["sortOrder"]):
        category_rows.append(
            "    ("
            + ", ".join(
                [
                    sql_text(item["slug"]),
                    sql_text(item["label"]),
                    sql_text(item["englishLabel"]),
                    sql_text(item["description"]),
                    sql_text(item["tone"]),
                    sql_text(item["tint"]),
                    str(int(item["sortOrder"])),
                ]
            )
            + ")"
        )
    lines.append(",\n".join(category_rows) + ";")
    lines.append("")
    lines.append(
        "INSERT INTO gallery_images "
        "(slug, title, subtitle, description, image_url, thumbnail_url, width, height, category_id, "
        "author, location, year, palette, tags, featured, sort_order, created_at, source_file, source_id, "
        "source_page, source_pages, file_size, file_format) VALUES"
    )
    image_rows = []
    for item in sorted(seed["images"], key=lambda entry: entry["sortOrder"]):
        created_at = datetime.fromisoformat(item["createdAt"].replace("Z", "+00:00")).astimezone(timezone.utc)
        source_id = "NULL" if item.get("sourceId") is None else sql_text(item["sourceId"])
        image_rows.append(
            "    ("
            + ", ".join(
                [
                    sql_text(item["slug"]),
                    sql_text(item["title"]),
                    sql_text(item["subtitle"]),
                    sql_text(item["description"]),
                    sql_text(item["imageUrl"]),
                    sql_text(item["thumbnailUrl"]),
                    str(int(item["width"])),
                    str(int(item["height"])),
                    f"(SELECT id FROM gallery_categories WHERE slug = {sql_text(item['category'])})",
                    sql_text(item["author"]),
                    sql_text(item["location"]),
                    str(int(item["year"])),
                    sql_json(item["palette"]),
                    sql_json(item["tags"]),
                    "TRUE" if item["featured"] else "FALSE",
                    str(int(item["sortOrder"])),
                    "TIMESTAMPTZ " + sql_text(created_at.strftime("%Y-%m-%dT%H:%M:%SZ")),
                    sql_text(item["sourceFile"]),
                    source_id,
                    str(int(item["sourcePage"])),
                    str(int(item["sourcePages"])),
                    str(int(item["fileSize"])),
                    sql_text(item["fileFormat"]),
                ]
            )
            + ")"
        )
    lines.append(",\n".join(image_rows) + ";")
    lines.append("")
    lines.extend(
        [
            "ALTER TABLE gallery_images",
            "    ALTER COLUMN thumbnail_url SET NOT NULL,",
            "    ALTER COLUMN source_file SET NOT NULL,",
            "    ALTER COLUMN file_size SET NOT NULL,",
            "    ALTER COLUMN file_format SET NOT NULL;",
            "",
            "COMMENT ON COLUMN gallery_images.thumbnail_url IS 'Masonry thumbnail (WebP, long side <= 520 px)';",
            "COMMENT ON COLUMN gallery_images.source_file IS 'Original file name inside the local gallery folder';",
            "COMMENT ON COLUMN gallery_images.source_id IS 'Source post id parsed from the file name (nullable)';",
            "COMMENT ON COLUMN gallery_images.source_page IS 'Page number inside a multi-page post';",
            "COMMENT ON COLUMN gallery_images.source_pages IS 'Total pages in the post';",
            "COMMENT ON COLUMN gallery_images.file_size IS 'Original file size in bytes';",
            "COMMENT ON COLUMN gallery_images.file_format IS 'Original image format: JPEG, PNG, GIF or WEBP';",
            "",
        ]
    )
    return "\n".join(lines)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--migration",
        type=Path,
        default=MIGRATION_FILE,
        help="target Flyway migration file (default: V12__import_local_gallery.sql)",
    )
    parser.add_argument(
        "--force",
        action="store_true",
        help="overwrite a differing already-generated migration (never use on an applied migration)",
    )
    args = parser.parse_args()
    migration_file = args.migration
    if not migration_file.is_absolute():
        migration_file = ROOT / migration_file

    seed = json.loads(SEED_FILE.read_text(encoding="utf-8"))
    validate(seed)

    missing = [
        item["slug"]
        for item in seed["images"]
        if not (ARTWORK_DIR / f"{item['slug']}.webp").exists()
        or not (THUMB_DIR / f"{item['slug']}.webp").exists()
    ]
    if missing:
        print(f"{len(missing)} pictures are missing WebP derivatives; run import_local_gallery.py first", file=sys.stderr)
        print("Missing (first 10):", ", ".join(missing[:10]), file=sys.stderr)
        return 1

    mock = build_mock(seed)
    migration = build_migration(seed)
    if migration_file.exists():
        previous = migration_file.read_text(encoding="utf-8")
        if previous != migration and not args.force:
            print(
                f"{migration_file} already exists with different content; refusing to rewrite it.\n"
                "V12 is likely already applied by Flyway. Importing more pictures now needs a new "
                "incremental V13+ migration (or pass --force for an explicitly unapplied baseline).",
                file=sys.stderr,
            )
            return 1
    MOCK_FILE.write_text(json.dumps(mock, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    migration_file.write_text(migration, encoding="utf-8")

    print(f"Wrote {MOCK_FILE.relative_to(ROOT)}")
    print(f"Wrote {migration_file.relative_to(ROOT)} ({migration_file.stat().st_size / 1024:.0f} KB)")
    print(f"Gallery: {len(seed['categories'])} colour rooms, {len(seed['images'])} pictures")
    return 0


if __name__ == "__main__":
    sys.exit(main())
