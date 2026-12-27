#!/usr/bin/env python3
"""Import the local novel collection into 月海阅海.

The script reads EPUB / AZW3 / TXT / PDF files from a source directory,
extracts clean, escaped reading HTML, stores small cover derivatives below
``<media-root>/books/covers``, extracts EPUB illustrations as content-addressed
WebP files below ``<media-root>/books/illustrations/<slug>`` and upserts
everything into PostgreSQL.

It is idempotent: books are keyed by a slug derived from the source filename
and chapters by ``(book_id, chapter_number)``. Re-running the importer never
touches users, playback data or existing reading progress.

Usage (from the repository root):
    python -m pip install -r scripts/requirements-reading.txt
    python scripts/import_novels.py
    python scripts/import_novels.py --dry-run --match 人类简史
    python scripts/import_novels.py --source "D:/小说" --dsn "postgresql://..."

The importer needs the V11 migration to be applied. It never reads or writes
the original ebook files; only derived chapter text, cover JPEGs and
illustration WebP derivatives are saved.
"""

from __future__ import annotations

import argparse
import hashlib
import html
import io
import json
import logging
import math
import os
import posixpath
import re
import shutil
import sys
import tempfile
import time
import unicodedata
import urllib.parse
import warnings
import zipfile
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable, Iterable, Iterator, Optional
from xml.etree import ElementTree as ET


REPO_ROOT = Path(__file__).resolve().parents[1]
LOCAL_DEPS = REPO_ROOT / ".cache" / "pydeps"
if LOCAL_DEPS.is_dir() and str(LOCAL_DEPS) not in sys.path:
    sys.path.insert(0, str(LOCAL_DEPS))

try:
    import pymupdf
except ImportError:  # pragma: no cover - only used for PDF inputs
    pymupdf = None

import psycopg
from bs4 import BeautifulSoup, NavigableString, Tag, XMLParsedAsHTMLWarning
from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageOps
from pypinyin import lazy_pinyin

warnings.filterwarnings("ignore", category=XMLParsedAsHTMLWarning)

try:
    import mobi  # type: ignore
except ImportError:  # pragma: no cover - AZW3 import needs this optional package
    mobi = None


LOGGER = logging.getLogger("lunarsea.novels")

DEFAULT_SOURCE = Path(os.environ.get("NOVEL_SOURCE", r"D:\小说"))
DEFAULT_MEDIA_ROOT = Path(os.environ.get("MEDIA_ROOT", r"E:\lunar-sea-media"))
DEFAULT_DSN = os.environ.get(
    "NOVEL_DSN", "postgresql://lunar_sea:lunar_sea@localhost:5432/lunar_sea"
)
DEFAULT_REPORT = REPO_ROOT / ".cache" / "reading_import_report.json"

SUPPORTED_EXTENSIONS = {".epub", ".txt", ".azw3", ".pdf"}

READING_CHARS_PER_MINUTE = 400
MAX_CHAPTER_CHARS = 36_000
CHUNK_TARGET_CHARS = 16_000

# EPUB illustrations are extracted as web-friendly WebP derivatives. They are
# written below <media-root>/books/illustrations/<slug>/ and referenced from
# chapter HTML through the reading image endpoint. Content-hash ids keep
# re-imports idempotent and make immutable caching safe.
IMAGE_URL_PLACEHOLDER = "{{LS_IMAGE_BASE}}"
IMAGE_MAX_SIDE = 1600
IMAGE_MIN_SIDE = 96
IMAGE_MIN_AREA = 30_000
IMAGE_MAX_ASPECT = 3.6
IMAGE_PLATE_TEXT_LIMIT = 700

CATEGORY_LABELS = {
    "literature": "文学",
    "scifi": "科幻",
    "science": "科普",
    "fantasy": "幻想",
    "romance": "言情",
    "lightnovel": "轻小说",
    "humanities": "人文",
    "business": "财经",
    "growth": "成长",
}

CATEGORY_BLURBS = {
    "literature": "从日常的缝隙里，打捞一束不动声色的光。",
    "scifi": "把想象力放到星海与人类之间，重新丈量世界的边界。",
    "science": "用好奇心拆开习以为常的世界，答案常常比问题更有趣。",
    "fantasy": "山河、道法与少年心气，在另一个世界里重新活一次。",
    "romance": "爱意有迹可循，每一次心动都落在字里行间。",
    "lightnovel": "异世界、青春与小小的奇迹，一页一页回到故事开始的地方。",
    "humanities": "从历史的潮汐看向当下，在人的故事里理解时代。",
    "business": "关于金钱、判断与长期主义，把复杂世界看得更清楚一点。",
    "growth": "把认知变成可以实践的行动，让改变从翻开这一页开始。",
}

# The featured order is also the curated order shown by the API. The first
# match becomes the large hero book on the 阅海 landing page.
FEATURED_TITLES = [
    "人类简史",
    "刘慈欣作品全集",
    "凡人修仙传合集",
    "FLIPPED 怦然心动（中英双语典藏版）",
    "置身事内",
    "穷查理宝典",
    "无职转生 ～到了异世界就拿出真本事～ 1",
    "认知觉醒",
    "诡秘之主",
]

FEATURED_MATCHERS = [
    ("人类简史", lambda title: "人类简史" in title),
    ("刘慈欣作品全集", lambda title: "刘慈欣作品全集" in title),
    ("凡人修仙传合集", lambda title: "凡人修仙传合集" in title),
    ("怦然心动", lambda title: "怦然心动" in title),
    ("置身事内", lambda title: "置身事内" in title),
    ("穷查理宝典", lambda title: "穷查理宝典" in title),
    ("无职转生第一卷", lambda title: "无职转生" in title and ("第1卷" in title or title.endswith("～ 1"))),
    ("认知觉醒", lambda title: "认知觉醒" in title),
    ("诡秘之主", lambda title: "诡秘之主" in title),
]

GENERIC_TITLES = {
    "封面",
    "封面页",
    "封底",
    "封底页",
    "扉页",
    "版权页",
    "版权信息",
    "版权信息页",
    "版权声明",
    "制作信息",
    "制作说明",
    "目录",
    "contents",
    "tableofcontents",
    "toc",
    "nav",
    "navigation",
    "彩页",
    "彩插",
    "插图",
    "插图页",
    "书名页",
    "titlepage",
    "copyright",
    "cover",
    "coverpage",
    "frontcover",
    "backcover",
    "书名",
    "出版信息",
    "图书在版编目",
    "cip",
    "无标题",
    "untitled",
    "分割页",
    "书籍信息",
    "bookcover",
    "ebookcover",
}

INTRO_TITLES = {
    "简介",
    "内容简介",
    "作品简介",
    "作品介绍",
    "内容介绍",
    "图书简介",
    "文本简介",
    "内容概述",
    "故事简介",
    "作品内容简介",
    "小说简介",
    "文案",
}

# Standalone illustration pages are folded into the surrounding chapter rather
# than becoming extra table-of-contents entries of their own.
ILLUSTRATION_TITLES = {
    "彩页",
    "彩插",
    "插图",
    "插图页",
    "插画",
    "彩图",
    "彩插页",
}

SKIP_TAGS = {
    "script",
    "style",
    "noscript",
    "svg",
    "head",
    "title",
    "template",
    "canvas",
    "video",
    "audio",
    "object",
    "embed",
    "iframe",
    "form",
    "input",
    "button",
    "select",
    "textarea",
    "nav",
    "rt",
    "rp",
}

LEAF_TAGS = {
    "p",
    "h1",
    "h2",
    "h3",
    "h4",
    "h5",
    "h6",
    "li",
    "blockquote",
    "pre",
    "dt",
    "dd",
    "figcaption",
    "tr",
    "hr",
}

HEADING_TAGS = {"h1", "h2", "h3", "h4", "h5", "h6"}
TEXT_CONTAINERS = {
    "html",
    "body",
    "div",
    "section",
    "article",
    "main",
    "aside",
    "figure",
    "center",
    "ul",
    "ol",
    "dl",
    "table",
    "thead",
    "tbody",
    "tfoot",
    "header",
    "footer",
    "details",
}

NOISE_PATTERNS = [
    (re.compile(r"(?i)z[\s\-_]?library(?:\.(?:sk|com))?"), ""),
    (re.compile(r"https?://[^\s\u3400-\u9fff<>\"']+"), ""),
    (re.compile(r"(?i)(?:www\.)?[a-z0-9-]+\.(?:com|net|org|cn|tw|sk)(?:/[^\s\u3400-\u9fff]*)?"), ""),
    (re.compile(r"UU小说\s*(?:www\.)?[A-Za-z0-9._-]+(?:\s*更新最快)?"), ""),
    (re.compile(r"我的妹妹来自日本最新章"), ""),
    (re.compile(r"更多电子书请访问[^\n]*"), ""),
    (re.compile(r"爱下电子书[^\n]*"), ""),
    (re.compile(r"(?i)ixdzs8(?:\.com|\.tw)?"), ""),
    (re.compile(r"严正声明[：:][^\n]*"), ""),
    (re.compile(r"在线阅读[：:][^\n]*"), ""),
    (re.compile(r"最新章"), ""),
    (re.compile(r"(?i)sobooks\.cc"), ""),
    (re.compile(r"章节错误/点此举报/投推荐票"), ""),
    (re.compile(r"仅供个人学习交流使用[，,]?禁作商业用途"), ""),
    (re.compile(r"下载后请在24小时内删除[，,]?本站不负担任何责任"), ""),
    (re.compile(r"哔哩轻小说\s*(?:www\.)?linovelib\.com"), ""),
    (re.compile(r"自动生成于[：:]\s*\S*"), ""),
]

BOILERPLATE_MARKERS = (
    "epubtemplate",
    "epubtemplate",
    "epubtemplate",
)

BOILERPLATE_PHRASES = (
    "仅供个人学习交流使用",
    "下载后请在24小时内删除",
    "自动生成于：",
    "自动生成于:",
    "哔哩轻小说",
    "linovelib.com",
    "轻之国度",
    "网译版 转自",
    "转载信息",
    "本文仅供学习交流",
)


@dataclass
class Block:
    tag: str
    text: str
    image: Optional[str] = None
    alt: str = ""
    width: int = 0
    height: int = 0
    plate: bool = False


@dataclass
class BookImage:
    id: str
    data: bytes
    width: int
    height: int


@dataclass
class Segment:
    labels: list[str]
    blocks: list[Block]
    title: Optional[str] = None


@dataclass
class Chapter:
    title: str
    html: str
    plain: str
    character_count: int
    image_count: int = 0


@dataclass
class ParsedBook:
    source: Path
    source_format: str
    title: str
    author: str
    description: str
    language: str = "zh"
    publisher: Optional[str] = None
    published_year: Optional[int] = None
    cover_bytes: Optional[bytes] = None
    chapters: list[Chapter] = field(default_factory=list)
    warnings: list[str] = field(default_factory=list)
    category: str = "literature"
    featured: bool = False
    sort_order: int = 0
    slug: str = ""
    source_index: int = 0
    cover_name: Optional[str] = None
    images: list[BookImage] = field(default_factory=list)


# ---------------------------------------------------------------------------
# Text helpers
# ---------------------------------------------------------------------------


def compact(value: str) -> str:
    """A whitespace/punctuation-insensitive comparison key."""
    return re.sub(r"[\s\u3000]+", "", value or "").lower()


def low_key(value: str) -> str:
    return re.sub(r"[\s\u3000：:。.!！?？、，,；;·\-—_（）()【】\[\]『』「」《》<>“”‘’\"']+", "", value or "").lower()


def strip_noise(value: str, *, txt: bool = False) -> str:
    """Remove site watermarks, URLs and stray HTML that leak into local files."""
    if not value:
        return ""
    text = unicodedata.normalize("NFC", value)
    text = text.replace("\u00ad", "").replace("\u200b", "").replace("\ufeff", "")
    if txt:
        text = html.unescape(text)
        text = re.sub(r"<[^>]{1,240}>", "", text)
        text = text.replace("\xa0", " ").replace("\u3000", " ").strip()
    for pattern, replacement in NOISE_PATTERNS:
        text = pattern.sub(replacement, text)
    text = re.sub(r"^\s*topimg\s*", "", text, flags=re.I)
    if txt:
        # Watermark headers in some TXT rips look like "VīρYZщ.COм 醒".
        text = re.sub(
            r"^([^\s\u3400-\u9fff]{4,})\s+(?=[\u3400-\u9fff0-9０-９])",
            lambda match: "" if ("." in match.group(1) or "。" in match.group(1)) else match.group(0),
            text,
        )
    return text


def normalize_inline_text(raw: str, *, title: bool = False) -> str:
    text = unicodedata.normalize("NFC", raw or "")
    text = text.replace("\u00ad", "").replace("\u200b", "").replace("\ufeff", "")
    text = text.replace("\xa0", " ").replace("\u3000", " ")
    text = text.replace("\r\n", "\n").replace("\r", "\n")
    lines = []
    for line in text.split("\n"):
        line = re.sub(r"[ \t\f\v]+", " ", line).strip()
        if not line:
            continue
        # Remove the spaces HTML often introduces around CJK punctuation
        # and between CJK characters broken by source formatting.
        line = re.sub(r"\s+([，。！？；：、）》」』】〕〉…])", r"\1", line)
        line = re.sub(r"([（《「『【〔〈])\s+", r"\1", line)
        if not title:
            line = re.sub(r"(?<=[\u3400-\u9fff])\s+(?=[\u3400-\u9fff])", "", line)
        lines.append(line)
    return "\n".join(lines)


def clean_title(value: str) -> str:
    text = strip_noise(html.unescape(value or ""), txt=False)
    text = normalize_inline_text(text, title=True).replace("\n", " ")
    text = re.sub(r"\s+", " ", text).strip(" \t\u3000")
    text = re.sub(r"^[\s•●◆◇■□·]+", "", text)
    if text.startswith("<") and text.endswith(">") and len(text) > 2:
        text = text[1:-1].strip()
    if text.startswith("《") and text.endswith("》") and text.count("《") == 1:
        text = text[1:-1].strip()
    return text[:480]


def is_generic_title(title: Optional[str]) -> bool:
    if not title:
        return False
    key = low_key(title)
    if key in GENERIC_TITLES:
        return True
    if re.fullmatch(r"(?:插图|彩页|彩插|彩图|人物介绍|内容简介|简介)\d*", key):
        return True
    if key.startswith(("图书在版编目", "版权声明", "版权所有", "cip数据")) or key.endswith(("官网", "官方网站")):
        return True
    if "whatsnextonyourreadinglist" in key or key in {"riverheadbooks", "penguinrandomhouse", "abouttheauthor"}:
        return True
    return False


def is_intro_title(title: Optional[str]) -> bool:
    if not title:
        return False
    return low_key(title) in {low_key(item) for item in INTRO_TITLES}


JUNK_READING_TITLES = {
    "intor",
    "intro",
    "introductionpage",
    "logo",
    "contents",
    "copyright",
    "cover",
    "title",
    "作者简介",
    "关于作者",
    "内容简介",
    "作品简介",
    "作品介绍",
}


def is_non_reading_chapter(chapter: Chapter, author: str = "", position: int = 0) -> bool:
    """Detect legal pages, book blurbs and table-of-contents dumps that some
    EPUB rips put into the spine as ordinary sections. These are not chapters."""
    title = chapter.title or ""
    key = low_key(title)
    if not key:
        return True
    if key in JUNK_READING_TITLES:
        return True
    if re.match(r"^(?:作者|插画|插图|译者|翻译|校对|录入|图源|制作|美工|美编)[：:]", title):
        return True
    author_names = [part.strip() for part in re.split(r"[/／;；]", author or "") if part.strip()]
    if chapter.character_count < 800 and any(key == low_key(name) for name in author_names):
        return True
    if (
        chapter.character_count < 260
        and re.match(r"^第[0-9零〇一二三四五六七八九十百千万两]{1,4}\s*(?:部分|篇|卷|部)(?:[\s　：:·].*)?$", title)
    ):
        return True
    # Content-based checks are only appropriate for the opening pages. A
    # later chapter may legitimately mention a publisher, a bibliography or
    # other books without itself being front matter.
    if position >= 4:
        return False

    plain = chapter.plain or ""
    if chapter.character_count < 1800 and any(
        marker in plain for marker in (
            "图书在版编目",
            "ISBN ",
            "ISBN：",
            "ISBN:",
            "版权所有",
            "All rights reserved",
            "幸福的味道",
            "加小编QQ",
            "免费得到全网电子书合集",
        )
    ):
        return True
    chapter_mentions = len(
        re.findall(r"第\s*[0-9零〇一二三四五六七八九十百千万两]+\s*[章节回话篇部]", plain)
    )
    if (
        chapter.character_count < 2300
        and chapter_mentions >= 8
        and re.search(r"目录|contents|content", plain[:1600], re.I)
    ):
        return True
    return False


def is_boilerplate(text: str) -> bool:
    key = compact(text)
    if key in {"epubtemplate", "epubtemplate制作信息", "制作信息"}:
        return True
    if len(text) > 180:
        return any(marker in text for marker in ("仅供个人学习交流使用", "下载后请在24小时内删除"))
    return any(phrase in text for phrase in BOILERPLATE_PHRASES)


AD_STRONG_RE = re.compile(
    r"加小编\s*QQ|公众号名称\s*[：:]\s*幸福的味道|【幸福的味道】|QQ号\s*[：:]\s*2338856113"
    r"|微信\s*[：:]\s*491256034|北寒仙域|阿笙书友群|如果你不知道读什么书"
    r"|免费得到全网电子书合集|本书仅作个人排版参考|制作说明[：:]\s*本书采用河洛中文社区"
    r"|版本编号[：:]\s*A-053|更多电子书请访问|爱下电子书TXT版阅读",
    re.I,
)
AD_BROAD_RE = re.compile(
    r"不知道读什么书|关注这个微信公众号|公众号内回复|微信公众号名称|免费.*(?:电子书|书单)"
    r"|书单|加小编|找书服务|QQ号|微信[：:]|幸福的味道|更多书单|关注.*公众号|阿笙|北寒仙域"
    r"|多看阅读|制作说明|版权声明|版本编号|阿笙书友群|wx微信公众号|天蚕土豆◎著|排版|topimg"
    r"|^[0-9]{1,2}[、.．]\s*",
    re.I,
)


def strip_advertising_blocks(blocks: list[Block]) -> list[Block]:
    """Remove the promotional paragraph runs some EPUB/TXT sources inject.

    Strong, spam-specific markers seed a run; nearby short paragraphs that
    still look like book-list promotion are absorbed into the run. Ordinary
    prose that merely mentions WeChat or a reading list is left untouched.
    """
    if not blocks:
        return blocks
    drop = [False] * len(blocks)
    for index, block in enumerate(blocks):
        if drop[index] or block.tag in {"hr", "img"} or not AD_STRONG_RE.search(block.text):
            continue
        left = index
        right = index
        while (
            left > 0
            and not drop[left - 1]
            and len(blocks[left - 1].text) <= 500
            and AD_BROAD_RE.search(blocks[left - 1].text)
        ):
            left -= 1
        while (
            right + 1 < len(blocks)
            and len(blocks[right + 1].text) <= 500
            and AD_BROAD_RE.search(blocks[right + 1].text)
        ):
            right += 1
        for position in range(left, right + 1):
            drop[position] = True
    return [block for index, block in enumerate(blocks) if not drop[index]]


def clean_blocks(blocks: list[Block], title_for_header: str = "") -> list[Block]:
    cleaned: list[Block] = []
    for block in blocks:
        if block.tag == "img":
            cleaned.append(block)
            continue
        if block.tag != "hr":
            text = strip_noise(block.text)
            if not text or not text.strip():
                continue
            if re.fullmatch(r"[\-—_=*~·─━═┄┅┈┉]{2,}", text.strip()):
                continue
            block = Block(block.tag, text)
        if (
            cleaned
            and cleaned[-1].tag != "img"
            and cleaned[-1].text == block.text
            and len(block.text) > 18
        ):
            continue
        cleaned.append(block)
    return strip_advertising_blocks(cleaned)


def trim_document_head(blocks: list[Block], titles: Iterable[str]) -> list[Block]:
    title_keys = {compact(title) for title in titles if title}
    result = list(blocks)
    removed = 0
    while result and removed < 18:
        block = result[0]
        if block.tag == "img":
            break
        text = block.text.strip()
        key = compact(text)
        if not text:
            result.pop(0)
            removed += 1
            continue
        if is_boilerplate(text):
            result.pop(0)
            removed += 1
            continue
        if key in title_keys or key in {"cover", "epubtemplate", "目录", "contents"}:
            result.pop(0)
            removed += 1
            continue
        if low_key(text) in {"版权信息", "制作信息", "自动生成于"}:
            result.pop(0)
            removed += 1
            continue
        break
    # Boilerplate lines sometimes sit between a heading and the first paragraph.
    result = [
        block
        for block in result
        if block.tag == "img"
        or not (block.tag != "hr" and (compact(block.text) == "epubtemplate" or is_boilerplate(block.text)))
    ]
    return result


def text_of_blocks(blocks: list[Block]) -> str:
    return "\n".join(block.text for block in blocks if block.tag not in {"hr", "img"})


def character_count(text: str) -> int:
    return len(re.sub(r"\s+", "", text or ""))


def blocks_character_count(blocks: list[Block]) -> int:
    return character_count(text_of_blocks(blocks))


def blocks_have_images(blocks: list[Block]) -> bool:
    return any(block.tag == "img" for block in blocks)


def _clean_image_alt(value: str) -> str:
    text = re.sub(r"\s+", " ", html.unescape(value or "")).strip()
    text = text.replace("\u200b", "").replace("\u00ad", "")
    return text[:200]


def _convert_epub_image(raw: bytes) -> Optional[BookImage]:
    """Turn one source-EPUB bitmap into a bounded, content-addressed WebP."""
    try:
        with Image.open(io.BytesIO(raw)) as source:
            source.load()
            source_width, source_height = source.size
            if min(source_width, source_height) < IMAGE_MIN_SIDE:
                return None
            if source_width * source_height < IMAGE_MIN_AREA:
                return None
            if max(source_width, source_height) / max(1, min(source_width, source_height)) > IMAGE_MAX_ASPECT:
                return None
            try:
                image = source.convert("RGBA")
                alpha_range = image.getchannel("A").getextrema()
                if alpha_range[0] >= 250:
                    image = image.convert("RGB")
            except Exception:
                image = source.convert("RGB")
            width, height = image.size
            scale = min(1.0, IMAGE_MAX_SIDE / max(width, height))
            if scale < 1.0:
                width = max(1, round(width * scale))
                height = max(1, round(height * scale))
                image = image.resize((width, height), Image.Resampling.LANCZOS)
            output = io.BytesIO()
            image.save(output, format="WEBP", quality=82, method=4)
            data = output.getvalue()
            return BookImage(
                id=hashlib.sha1(data).hexdigest()[:16],
                data=data,
                width=width,
                height=height,
            )
    except Exception:
        return None


# ---------------------------------------------------------------------------
# Chapter HTML construction
# ---------------------------------------------------------------------------


def _escaped(text: str) -> str:
    return html.escape(text, quote=False).replace("\n", "<br>")


def build_chapter_html(blocks: list[Block], title: str) -> str:
    """Render escaped, semantic HTML from the allowed block primitives."""
    title_key = compact(title)
    out: list[str] = []
    at_start = True
    for block in blocks:
        tag = block.tag.lower()
        if tag == "img":
            if block.image:
                classes = "ln-plate" if block.plate else "ln-inline"
                alt = html.escape(block.alt or "插图", quote=True)
                out.append(
                    f'<figure class="{classes}">'
                    f'<img src="{IMAGE_URL_PLACEHOLDER}/{block.image}.webp" alt="{alt}" '
                    f'width="{block.width}" height="{block.height}" loading="lazy" decoding="async">'
                    f"</figure>"
                )
            continue
        text = block.text.strip()
        if tag == "hr":
            out.append("<hr>")
            at_start = False
            continue
        if not text:
            continue
        key = compact(text)
        if at_start and not tag == "hr" and (
            key == title_key
            or (len(key) >= 4 and (key in title_key or title_key in key))
        ):
            continue
        at_start = False
        if tag in {"h1", "h2"}:
            out.append(f"<h2>{_escaped(text)}</h2>")
        elif tag in {"h3", "h4", "h5", "h6"}:
            out.append(f"<h3>{_escaped(text)}</h3>")
        elif tag == "li":
            out.append(f'<p class="book-li">{_escaped(text)}</p>')
        elif tag == "blockquote":
            inner = "<br>".join(_escaped(part) for part in text.split("\n") if part.strip())
            out.append(f"<blockquote>{inner}</blockquote>")
        elif tag == "pre":
            out.append(f"<pre>{html.escape(text, quote=False)}</pre>")
        elif tag in {"dt", "dd"}:
            out.append(f"<p>{_escaped(text)}</p>")
        elif tag == "tr":
            out.append(f'<p class="book-table">{_escaped(text.replace(chr(10), " ｜ "))}</p>')
        elif tag == "figcaption":
            out.append(f'<p class="book-caption">{_escaped(text)}</p>')
        else:
            parts = [part.strip() for part in text.split("\n") if part.strip()]
            if len(parts) > 1:
                out.append(f"<p>{'<br>'.join(_escaped(part) for part in parts)}</p>")
            else:
                out.append(f"<p>{_escaped(parts[0] if parts else text)}</p>")
    return "\n".join(out).strip()


def make_chapter(title: str, blocks: list[Block]) -> Optional[Chapter]:
    blocks = clean_blocks(blocks)
    plain = text_of_blocks(blocks).strip()
    image_count = sum(1 for block in blocks if block.tag == "img" and block.image)
    if not plain and image_count == 0:
        return None
    html_text = build_chapter_html(blocks, title)
    if not html_text:
        return None
    return Chapter(
        title=title[:480],
        html=html_text,
        plain=plain,
        character_count=character_count(plain),
        image_count=image_count,
    )


# ---------------------------------------------------------------------------
# EPUB parsing
# ---------------------------------------------------------------------------


def _local(tag: str) -> str:
    return tag.rsplit("}", 1)[-1] if isinstance(tag, str) else ""


def _tags_by_local(root: Tag, name: str) -> list[Tag]:
    """Find OPF/XHTML elements regardless of whether a namespace prefix is used."""
    wanted = name.lower()
    return [
        element
        for element in root.find_all(True)
        if isinstance(element.name, str) and element.name.split(":")[-1].lower() == wanted
    ]


def _resolve_href(base: str, href: str) -> tuple[str, str]:
    path_part, _, fragment = href.partition("#")
    path_part = urllib.parse.unquote(path_part)
    if path_part:
        full = posixpath.normpath(posixpath.join(base, path_part))
    else:
        full = base
    return full.lstrip("/"), urllib.parse.unquote(fragment)


def _resolve_image_href(doc_path: str, src: str) -> Optional[str]:
    """Resolve an image src relative to the XHTML document, or skip externals."""
    part = urllib.parse.unquote(src.split("#", 1)[0].split("?", 1)[0]).strip()
    if not part or re.match(r"^[a-zA-Z][a-zA-Z0-9+.-]*:", part):
        return None
    full = posixpath.normpath(posixpath.join(posixpath.dirname(doc_path), part)).lstrip("/")
    if not full or full.startswith("../../"):
        return None
    return full


def _parse_opf_metadata(container_soup: BeautifulSoup, base_dir: str, source: Path) -> dict:
    meta = {
        "title": "",
        "creators": [],
        "description": "",
        "language": "",
        "publisher": "",
        "date": "",
        "subjects": [],
    }
    for element in container_soup.find_all(True):
        tag_name = (element.name or "").split(":")[-1].lower()
        if tag_name not in {"title", "creator", "description", "language", "publisher", "date", "subject"}:
            continue
        text = " ".join(element.get_text(" ", strip=True).split())
        if not text:
            continue
        if tag_name == "title" and not meta["title"]:
            meta["title"] = text
        elif tag_name == "creator":
            if text not in meta["creators"]:
                meta["creators"].append(text)
        elif tag_name == "description" and not meta["description"]:
            meta["description"] = text
        elif tag_name == "language" and not meta["language"]:
            meta["language"] = text
        elif tag_name == "publisher" and not meta["publisher"]:
            meta["publisher"] = text
        elif tag_name == "date" and not meta["date"]:
            meta["date"] = text
        elif tag_name == "subject":
            meta["subjects"].append(text)
    if not meta["title"]:
        meta["title"] = _fallback_title_from_filename(source)
    return meta


def _parse_nav_toc(soup: BeautifulSoup, nav_path: str) -> list[tuple[str, str, str]]:
    result: list[tuple[str, str, str]] = []
    base = posixpath.dirname(nav_path)
    for nav in _tags_by_local(soup, "nav"):
        typ = " ".join((nav.get("epub:type") or nav.get("type") or "").split())
        if "toc" not in typ.split():
            continue
        for anchor in nav.find_all("a", href=True):
            href = anchor.get("href", "")
            if re.match(r"^[a-zA-Z][a-zA-Z0-9+.-]*:", href):
                continue
            path, frag = _resolve_href(base, href)
            label = " ".join(anchor.get_text(" ", strip=True).split())
            result.append((path, frag, label))
        break
    return result


def _parse_ncx_toc(root: ET.Element, ncx_path: str) -> list[tuple[str, str, str]]:
    result: list[tuple[str, str, str]] = []
    base = posixpath.dirname(ncx_path)
    for point in root.iter():
        if _local(point.tag) != "navPoint":
            continue
        label = ""
        src = ""
        for child in list(point):
            if _local(child.tag) == "navLabel":
                label = " ".join(child.itertext()).strip()
            elif _local(child.tag) == "content":
                src = child.attrib.get("src", "")
        if not src:
            continue
        path, frag = _resolve_href(base, src)
        result.append((path, frag, label))
    return result


def _inline_text(node: Tag) -> str:
    chunks: list[str] = []

    def visit(current) -> None:
        if isinstance(current, NavigableString):
            chunks.append(str(current))
            return
        if not isinstance(current, Tag):
            return
        name = (current.name or "").lower()
        if name in SKIP_TAGS:
            return
        if name == "br":
            chunks.append("\n")
            return
        if name == "img":
            # Illustration credits are kept as a small text marker. The
            # original image files are not copied by this first importer.
            alt = (current.get("alt") or "").strip()
            if alt and len(alt) < 80:
                chunks.append(alt)
            return
        if name in {"p", "div", "section", "article", "li", "blockquote", "pre", "tr", "td", "th", "dt", "dd", "figcaption", "h1", "h2", "h3", "h4", "h5", "h6"}:
            chunks.append("\n")
        for child in current.children:
            visit(child)
        if name in {"p", "div", "section", "article", "li", "blockquote", "pre", "tr", "td", "th", "dt", "dd", "figcaption", "h1", "h2", "h3", "h4", "h5", "h6"}:
            chunks.append("\n")

    if node.name == "br":
        return "\n"
    for child in node.children:
        visit(child)
    raw = "".join(chunks)
    return normalize_inline_text(strip_noise(raw))


def _image_event_from_tag(tag: Tag) -> Optional[tuple[str, str, str]]:
    name = (tag.name or "").rsplit(":", 1)[-1].lower()
    if name == "img":
        src = tag.get("src") or tag.get("data-src") or tag.get("data-original") or ""
        alt = tag.get("alt") or tag.get("title") or ""
    elif name == "image":
        src = (
            tag.get("href")
            or tag.get("xlink:href")
            or tag.get("{http://www.w3.org/1999/xlink}href")
            or ""
        )
        alt = tag.get("alt") or tag.get("aria-label") or ""
    else:
        return None
    src = str(src).strip()
    if not src or src.lower().startswith("data:"):
        return None
    return ("image", src, _clean_image_alt(str(alt)))


def _inline_events(node: Tag) -> Iterator[tuple]:
    """Yield text runs and image markers in DOM order inside one text container."""
    chunks: list[str] = []

    def flush():
        if not chunks:
            return
        raw = "".join(chunks)
        chunks.clear()
        text = normalize_inline_text(strip_noise(raw))
        if text:
            yield ("text", text)

    def visit(current):
        if isinstance(current, NavigableString):
            chunks.append(str(current))
            return
        if not isinstance(current, Tag):
            return
        name = (current.name or "").rsplit(":", 1)[-1].lower()
        if name in {"img", "image"}:
            yield from flush()
            event = _image_event_from_tag(current)
            if event:
                yield event
            return
        if name == "svg":
            images = [
                child
                for child in current.find_all(True)
                if (child.name or "").rsplit(":", 1)[-1].lower() == "image"
            ]
            for image in images:
                yield from flush()
                event = _image_event_from_tag(image)
                if event:
                    yield event
            return
        if name in SKIP_TAGS:
            return
        if name == "br":
            chunks.append("\n")
            return
        breaks = name in {
            "p", "div", "section", "article", "li", "blockquote", "pre", "tr", "td", "th",
            "dt", "dd", "figcaption", "h1", "h2", "h3", "h4", "h5", "h6", "figure", "figcaption",
        }
        if breaks:
            chunks.append("\n")
        for child in current.children:
            yield from visit(child)
        if breaks:
            chunks.append("\n")

    for child in node.children:
        yield from visit(child)
    yield from flush()


def iter_document_tokens(soup: BeautifulSoup, wanted_anchors: set[str]) -> Iterator[tuple]:
    """Yield anchor markers and block tokens in DOM order."""
    root = soup.body or soup
    seen_markers: set[str] = set()

    def marker_attributes(tag: Tag) -> list[str]:
        found: list[str] = []
        for attr in ("id", "name"):
            value = tag.get(attr)
            if isinstance(value, str) and value in wanted_anchors and value not in seen_markers:
                seen_markers.add(value)
                found.append(value)
        return found

    def descendant_markers(node: Tag) -> list[str]:
        found: list[str] = []
        for desc in node.find_all(True):
            for attr in ("id", "name"):
                value = desc.get(attr)
                if isinstance(value, str) and value in wanted_anchors and value not in seen_markers:
                    seen_markers.add(value)
                    found.append(value)
        return found

    def walk(node: Tag) -> Iterator[tuple]:
        name = (node.name or "").rsplit(":", 1)[-1].lower()
        if name in {"img", "image"}:
            event = _image_event_from_tag(node)
            if event:
                yield event
            return
        if name == "svg":
            images = [
                child
                for child in node.find_all(True)
                if (child.name or "").rsplit(":", 1)[-1].lower() == "image"
            ]
            for image in images:
                event = _image_event_from_tag(image)
                if event:
                    yield event
            return
        if name in SKIP_TAGS:
            return
        for value in marker_attributes(node):
            yield ("marker", value)
        if name in LEAF_TAGS:
            for value in descendant_markers(node):
                yield ("marker", value)
            if name == "hr":
                yield ("block", "hr", "")
                return
            for event in _inline_events(node):
                if event[0] == "text":
                    if event[1]:
                        yield ("block", name, event[1])
                else:
                    yield event
            return
        leaf = node.find(list(LEAF_TAGS - {"hr"}))
        if leaf is None and name in TEXT_CONTAINERS:
            for value in descendant_markers(node):
                yield ("marker", value)
            for event in _inline_events(node):
                if event[0] == "text":
                    if event[1]:
                        yield ("block", "p", event[1])
                else:
                    yield event
            return
        for child in list(node.children):
            if isinstance(child, Tag):
                yield from walk(child)

    yield from walk(root)


def split_document_segments(
    soup: BeautifulSoup,
    wanted_anchors: set[str],
    resolve_image: Optional[Callable[[str], Optional[str]]] = None,
) -> list[dict]:
    segments: list[dict] = []
    current = {"anchors": {""}, "blocks": []}
    for token in iter_document_tokens(soup, wanted_anchors):
        if token[0] == "marker":
            fragment = token[1]
            if current["blocks"]:
                segments.append(current)
                current = {"anchors": set(), "blocks": []}
            current["anchors"].add(fragment)
        elif token[0] == "image":
            _, src, alt = token
            resolved = resolve_image(src) if resolve_image else src
            if resolved:
                current["blocks"].append(Block("img", "", image=resolved, alt=alt))
        else:
            _, tag, text = token
            if tag == "hr" or text.strip():
                current["blocks"].append(Block(tag, text))
    if current["blocks"] or current["anchors"] != {""}:
        segments.append(current)
    return [segment for segment in segments if segment["blocks"]]


def derive_title_from_blocks(blocks: list[Block]) -> Optional[str]:
    """Find a heading for a document whose TOC anchor has no usable label."""
    meaningful = 0
    for index, block in enumerate(blocks[:16]):
        if block.tag == "img":
            continue
        text = block.text.strip()
        if not text:
            continue
        if is_boilerplate(text) or compact(text) in {"epubtemplate", "cover", "目录", "contents"}:
            continue
        title = clean_title(text)
        if not title or len(title) > 150:
            continue
        meaningful += 1
        if block.tag in HEADING_TAGS and not is_generic_title(title):
            return title
        if re.match(r"^第\s*[0-9零〇一二三四五六七八九十百千万两]+\s*[章节回话篇部].{0,80}$", title):
            return title
        if re.match(r"^(?:序章|楔子|引子|终章|尾声|后记|前言|番外|特典|间话|终曲)[\s　：:·「『（(].{0,60}$", title) and len(title) <= 90:
            return title
        if re.fullmatch(r"(?:p\d{1,4}|\d{1,4})", title, flags=re.I):
            continue
        if meaningful == 1 and 1 <= len(title) <= 34 and not re.search(r"[。！？.!?；;，,、…：:]$", title) and not title.startswith(("“", "「", "『", "（", "(")):
            # A short first line such as "领养" or "0～15".
            return title
        if meaningful >= 1 and block.tag not in HEADING_TAGS:
            # If the first substantive block is a normal paragraph, later
            # blocks are not trustworthy as a document title.
            if len(title) > 34 or re.search(r"[。！？.!?；;，,、…：:]$", title):
                break
    return None


def choose_segment_title(labels: list[str], blocks: list[Block]) -> tuple[Optional[str], bool]:
    """Return (title, came_from_toc_label)."""
    candidates = []
    for label in labels:
        title = clean_title(label)
        if title and title not in candidates:
            candidates.append(title)
    for title in candidates:
        if not is_generic_title(title):
            return title, True
    if candidates:
        # Keep a generic marker so the caller can deliberately drop cover/TOC
        # pages without mistaking them for a title-less content document.
        return candidates[0], True
    derived = derive_title_from_blocks(blocks)
    if derived and not is_generic_title(derived):
        return derived, False
    return None, False


def _fallback_title_from_filename(source: Path) -> str:
    return source.stem[:400]


def _clean_author(value: str) -> str:
    value = re.sub(r"\s+", " ", strip_noise(html.unescape(value or ""))).strip(" /;；,，")
    return value


def _author_from_filename(source: Path) -> Optional[str]:
    stem = re.sub(r"\s*\((?:z-library[^)]*|Z-Library[^)]*|z-library\.sk[^)]*)\)\s*$", "", source.stem, flags=re.I)
    groups = re.findall(r"\(([^()]*)\)", stem)
    groups += re.findall(r"（([^（）]*)）", stem)
    bad = re.compile(r"z-library|z-lib|完结|加料|精修|六改|福利|全集|番外|^[0-9vVhH\s]+$|精排版|台简|修订版|新版|典藏|双语|套装|共4册|系列|完结|校园|强制|高H|1[vV]\d|np", re.I)
    candidates: list[str] = []
    for group in groups:
        group = group.strip()
        if not group or bad.search(group):
            continue
        if len(group) <= 48 and not re.search(r"[，,。！？!?：:；;]", group):
            candidates.append(group)
    if candidates:
        return candidates[-1]
    return None


def _author_from_frontmatter(text: str) -> Optional[str]:
    head = text[:2500]
    match = re.search(r"作者\s*[：:/]\s*([^\n\r」』】]{1,40})", head)
    if match:
        author = match.group(1).strip(" /;；,，『』】）)")
        if author and len(author) <= 40:
            return author
    return None


def _clean_display_title(raw: str, *, source: Path, fmt: str) -> str:
    title = clean_title(raw)
    title = re.sub(r"\s+", " ", title)
    # Some metadata titles contain long marketing sentences in parentheses.
    if len(title) > 20:
        cut_positions = [pos for pos in (title.find("（"), title.find("【"), title.find(" (")) if pos >= 4]
        if cut_positions:
            title = title[: min(cut_positions)].strip()
    title = title.replace(":", "：")
    if len(title) > 60 and "第1卷至第" in title:
        title = title.split("第1卷至第")[0]
    if fmt == "txt":
        # TXT filenames often append tropes in parentheses: use the readable
        # title before them.
        raw_src = re.sub(r"\s*\((?:z-library[^)]*|Z-Library[^)]*)\)\s*$", "", source.stem, flags=re.I)
        raw_src = raw_src.strip().strip("《》")
        for separator in ("（", "(", " "):
            if separator in raw_src:
                prefix = raw_src.split(separator, 1)[0].strip(" 《》")
                if len(prefix) >= 2:
                    title = prefix
                    break
    if source.name.startswith("无职转生") and "番外." in source.name:
        tail = source.name.split("番外.", 1)[1].rsplit(".epub", 1)[0]
        title = "无职转生 番外：" + tail
    if source.name.startswith("无职转生"):
        stem = source.stem
        if stem.endswith(".web") or stem.endswith(" web") or title.endswith("WEB版"):
            title = "无职转生 WEB版"
        elif "第26卷" in stem or "第二十六卷" in title:
            title = "无职转生 第26卷"
        else:
            match = re.search(r"[. ](\d{1,2})$", stem)
            if match:
                title = f"无职转生 第{int(match.group(1))}卷"
    if title.startswith("FLIPPED 怦然心动"):
        title = title.strip()
    title = title.strip("《》").strip()
    return title[:400]


def _parse_language(raw: str) -> str:
    value = (raw or "").strip().lower()
    if value.startswith(("zh", "zho", "chi", "chinese")):
        return "zh"
    if value.startswith(("en", "eng")):
        return "en"
    if value.startswith(("ja", "jpn")):
        return "ja"
    if value.startswith(("ko", "kor")):
        return "ko"
    return "zh"


def _parse_year(raw: str) -> Optional[int]:
    match = re.search(r"(1[0-9]{3}|20[0-9]{2}|21[0-9]{2})", raw or "")
    if not match:
        return None
    year = int(match.group(1))
    return year if 1000 <= year <= 2200 else None


def _pick_description(meta_description: str, intros: list[str], fallback: str) -> str:
    candidate = _plain_description(meta_description)
    if _is_junk_description(candidate):
        candidate = ""
    if len(candidate) < 24:
        for intro_text in intros:
            intro_candidate = _plain_description(intro_text)
            if _is_junk_description(intro_candidate):
                continue
            candidate = intro_candidate
            if len(candidate) >= 24:
                break
    if len(candidate) < 24:
        candidate = fallback
    # Prefer not to slice a sentence in half; hard stop at 800 chars.
    if len(candidate) > 800:
        cut = candidate[:800]
        stop = max(cut.rfind("。"), cut.rfind("！"), cut.rfind("？"), cut.rfind("."))
        candidate = cut[: stop + 1] if stop > 420 else cut.rstrip() + "…"
    return candidate


def _is_junk_description(text: str) -> bool:
    low = (text or "").lower()
    return any(marker in low for marker in (
        "this template is meant as a starting point",
        "customise it!",
        "lorem ipsum dolor",
        "just another wordpress site",
    ))


def _plain_description(raw: str) -> str:
    if not raw:
        return ""
    if "<" in raw and ">" in raw:
        soup = BeautifulSoup(raw, "lxml")
        for tag in soup(["script", "style", "noscript"]):
            tag.decompose()
        raw = soup.get_text("\n", strip=True)
    raw = strip_noise(html.unescape(raw), txt=False)
    raw = normalize_inline_text(raw)
    lines = []
    for line in raw.split("\n"):
        line = line.strip()
        if not line:
            continue
        if re.fullmatch(r"[-—_=*~·\s]{3,}", line):
            continue
        lines.append(line)
    return " ".join(lines).strip()


def _fallback_description(title: str, author: str, category: str, chapter_count: int, chars: int) -> str:
    lead = CATEGORY_BLURBS.get(category, CATEGORY_BLURBS["literature"])
    amount = f"约 {max(1, round(chars / 10000))} 万字" if chars >= 10000 else f"约 {chars} 字"
    return f"{lead}《{title}》由{author}创作，共 {chapter_count} 章，{amount}。"


def _get_zip_lookup(zf: zipfile.ZipFile) -> dict[str, str]:
    lookup: dict[str, str] = {}
    for name in zf.namelist():
        lookup[name] = name
        lookup[name.lower()] = name
    return lookup


def parse_epub(source: Path, cover_source: Optional[bytes] = None, fmt_override: Optional[str] = None) -> ParsedBook:
    fmt = fmt_override or "epub"
    intros: list[str] = []
    meta: dict = {}
    chapters: list[Chapter] = []
    warnings_list: list[str] = []
    cover_bytes: Optional[bytes] = cover_source

    with zipfile.ZipFile(source) as zf:
        lookup = _get_zip_lookup(zf)
        container_root = ET.fromstring(zf.read("META-INF/container.xml"))
        rootfile = next((e for e in container_root.iter() if _local(e.tag) == "rootfile"), None)
        if rootfile is None:
            raise ValueError("EPUB container.xml has no rootfile")
        opf_path = rootfile.attrib["full-path"].lstrip("/")
        opf_dir = posixpath.dirname(opf_path)
        opf_raw = zf.read(lookup.get(opf_path, opf_path))
        opf_soup = BeautifulSoup(opf_raw, "lxml")
        meta = _parse_opf_metadata(opf_soup, opf_dir, source)

        items: list[Tag] = _tags_by_local(opf_soup, "item")
        item_by_id = {item.get("id"): item for item in items if item.get("id")}
        manifest: dict[str, dict] = {}
        for item in items:
            href = item.get("href") or ""
            if not href:
                continue
            path, _ = _resolve_href(opf_dir, href)
            manifest[item.get("id") or path] = {
                "path": path,
                "media_type": (item.get("media-type") or "").lower(),
                "properties": item.get("properties") or "",
                "href": href,
            }

        spine: list[str] = []
        spine_element = next(iter(_tags_by_local(opf_soup, "spine")), None)
        for itemref in (_tags_by_local(spine_element, "itemref") if spine_element else []):
            if (itemref.get("linear") or "").lower() == "no":
                continue
            idref = itemref.get("idref")
            data = manifest.get(idref or "")
            if not data:
                continue
            path = data["path"]
            media_type = data["media_type"]
            if ("html" in media_type or media_type in {"text/x-oeb1-document", "application/x-dtbook+xml"}
                    or path.lower().endswith((".xhtml", ".html", ".htm"))):
                if path not in spine:
                    spine.append(path)

        off_toc: list[tuple[str, str, str]] = []
        nav_item = next((data for data in manifest.values() if "nav" in data["properties"].split()), None)
        if nav_item:
            nav_path = nav_item["path"]
            nav_zip_name = lookup.get(nav_path) or lookup.get(nav_path.lower())
            raw = zf.read(nav_zip_name) if nav_zip_name else None
            if raw is not None:
                off_toc = _parse_nav_toc(BeautifulSoup(raw, "lxml"), nav_path)
        if not off_toc:
            ncx_data = next((data for data in manifest.values() if data["media_type"] == "application/x-dtbncx+xml"), None)
            if ncx_data is None and spine_element is not None and spine_element.get("toc"):
                toc_item = item_by_id.get(spine_element.get("toc"))
                if toc_item is not None:
                    path, _ = _resolve_href(opf_dir, toc_item.get("href") or "")
                    ncx_data = {"path": path}
            if ncx_data:
                ncx_path = ncx_data["path"]
                raw = zf.read(lookup.get(ncx_path, ncx_path))
                off_toc = _parse_ncx_toc(ET.fromstring(raw), ncx_path)

        toc_by_path: dict[str, list[tuple[str, str]]] = {}
        for path, frag, label in off_toc:
            if path:
                toc_by_path.setdefault(path, []).append((frag, label))

        # Prefer a real cover image in the manifest. Nothing here assumes
        # that the first image in an EPUB is the cover.
        cover_meta = next(
            (tag.get("content") for tag in _tags_by_local(opf_soup, "meta") if (tag.get("name") or "").lower() == "cover"),
            None,
        )
        cover_item = None
        if cover_meta and cover_meta in item_by_id:
            cover_item = item_by_id[cover_meta]
        if cover_item is None:
            cover_item = next(
                (item for item in items if "cover-image" in (item.get("properties") or "").split()),
                None,
            )
        if cover_item is None:
            cover_item = next(
                (item for item in items
                 if (item.get("media-type") or "").startswith("image/")
                 and "cover" in ((item.get("id") or "") + " " + (item.get("href") or "")).lower()),
                None,
            )
        cover_image_path: Optional[str] = None
        if cover_item is not None:
            cover_href = cover_item.get("href") or ""
            cover_path, _ = _resolve_href(opf_dir, cover_href)
            cover_image_path = cover_path
            zip_name = lookup.get(cover_path) or lookup.get(cover_path.lower())
            if cover_bytes is None and zip_name:
                cover_bytes = zf.read(zip_name)

        images_by_id: dict[str, BookImage] = {}
        image_cache: dict[str, Optional[BookImage]] = {}

        def load_image(canonical_path: Optional[str]) -> Optional[BookImage]:
            if not canonical_path or canonical_path == cover_image_path:
                return None
            zip_name = lookup.get(canonical_path) or lookup.get(canonical_path.lower())
            if not zip_name:
                return None
            if zip_name in image_cache:
                return image_cache[zip_name]
            try:
                raw = zf.read(zip_name)
            except Exception:
                image_cache[zip_name] = None
                return None
            converted = _convert_epub_image(raw)
            image_cache[zip_name] = converted
            if converted is not None and converted.id not in images_by_id:
                images_by_id[converted.id] = converted
            return converted

        def load_and_resolve_images(blocks: list[Block]) -> list[Block]:
            resolved: list[Block] = []
            for block in blocks:
                if block.tag != "img":
                    resolved.append(block)
                    continue
                image = load_image(block.image)
                if image is None:
                    continue
                resolved.append(
                    Block(
                        "img",
                        "",
                        image=image.id,
                        alt=_clean_image_alt(block.alt),
                        width=image.width,
                        height=image.height,
                    )
                )
            if blocks_have_images(resolved):
                plate_mode = blocks_character_count(resolved) < IMAGE_PLATE_TEXT_LIMIT
                resolved = [
                    Block(b.tag, b.text, b.image, b.alt, b.width, b.height, plate_mode)
                    if b.tag == "img" else b
                    for b in resolved
                ]
            return resolved

        units: list[dict] = []
        book_title_candidates = {meta.get("title") or "", clean_title(meta.get("title") or "")}
        book_key = low_key(clean_title(meta.get("title") or ""))

        for doc_path in spine:
            zip_name = lookup.get(doc_path) or lookup.get(doc_path.lower())
            if not zip_name:
                continue
            try:
                soup = BeautifulSoup(zf.read(zip_name), "lxml")
            except Exception as exc:  # broken individual XHTML should not abort a book
                warnings_list.append(f"无法读取 {posixpath.basename(doc_path)}: {exc}")
                continue
            entries = toc_by_path.get(doc_path, [])
            wanted = {frag for frag, _ in entries if frag}
            segments = split_document_segments(
                soup,
                wanted,
                lambda src: _resolve_image_href(doc_path, src),
            )
            doc_has_units = False
            for segment_index, raw_segment in enumerate(segments):
                blocks = list(raw_segment["blocks"])
                if segment_index == 0:
                    blocks = trim_document_head(blocks, book_title_candidates)
                blocks = clean_blocks(blocks)
                blocks = load_and_resolve_images(blocks)
                if not blocks:
                    continue
                labels = [
                    label for frag, label in entries
                    if frag in raw_segment["anchors"] or (frag == "" and "" in raw_segment["anchors"])
                ]
                if not labels and entries and not wanted:
                    labels = [label for _, label in entries]
                title, from_toc = choose_segment_title(labels, blocks)
                plain_text = text_of_blocks(blocks)
                chars = character_count(plain_text)
                has_images = blocks_have_images(blocks)
                if chars == 0 and not has_images:
                    continue
                # A title page carrying the book's own name is not a chapter.
                # Keep its images as frontispiece plates for the next chapter.
                if (
                    title and has_images and chars < 800 and book_key and len(title) <= 46
                    and len(low_key(title)) >= 2
                    and (low_key(title) in book_key or book_key in low_key(title))
                ):
                    title = None
                if title and is_intro_title(title):
                    if plain_text.strip():
                        intros.append(plain_text)
                    continue
                # A derived micro-heading on a standalone illustration page
                # ("插图1", "彩页 02") is a description, not a TOC chapter.
                if title and has_images and not from_toc and chars <= 24:
                    title = None
                if title and is_generic_title(title):
                    if title in ILLUSTRATION_TITLES and has_images:
                        title = None
                    else:
                        continue
                if title and len(title) > 480:
                    title = title[:480]
                units.append(
                    {
                        "title": title,
                        "blocks": blocks,
                        "chars": chars,
                        "doc": posixpath.basename(doc_path),
                    }
                )
                doc_has_units = True
            if not doc_has_units:
                # A content document with no TOC mapping: combine its blocks
                # into one unit and infer a title from its own headings.
                raw_all = [block for seg in segments for block in seg["blocks"]]
                if doc_path == spine[0]:
                    raw_all = trim_document_head(raw_all, book_title_candidates)
                blocks_all = load_and_resolve_images(clean_blocks(raw_all))
                if blocks_all and (blocks_character_count(blocks_all) > 0 or blocks_have_images(blocks_all)):
                    derived = derive_title_from_blocks(blocks_all)
                    if derived and is_intro_title(derived):
                        intros.append(text_of_blocks(blocks_all))
                        continue
                    if derived and blocks_have_images(blocks_all) and blocks_character_count(blocks_all) <= 24:
                        derived = None
                    if derived and is_generic_title(derived):
                        continue
                    units.append(
                        {
                            "title": derived,
                            "blocks": blocks_all,
                            "chars": blocks_character_count(blocks_all),
                            "doc": posixpath.basename(doc_path),
                        }
                    )

    # Merge title-less continuation documents into the previous chapter.
    merged: list[dict] = []
    pending_prefix: list[Block] = []
    for unit in units:
        if unit["title"] is None:
            if merged:
                merged[-1]["blocks"].extend(unit["blocks"])
                merged[-1]["chars"] += unit["chars"]
            elif unit["chars"] >= 300 or blocks_have_images(unit["blocks"]):
                pending_prefix.extend(unit["blocks"])
            continue
        blocks = list(unit["blocks"])
        if pending_prefix:
            blocks = pending_prefix + blocks
            pending_prefix = []
        merged.append({"title": unit["title"], "blocks": blocks, "chars": unit["chars"]})
    if not merged and pending_prefix:
        merged.append({"title": "", "blocks": pending_prefix, "chars": blocks_character_count(pending_prefix)})

    split_units: list[dict] = []
    for unit in merged:
        if not unit["title"]:
            unit["title"] = "正文"
        split_units.extend(split_long_unit(unit))

    candidates: list[Chapter] = []
    for index, unit in enumerate(split_units, start=1):
        title = clean_title(unit["title"]) or f"第 {index} 章"
        if is_intro_title(title):
            continue
        if is_generic_title(title):
            continue
        chapter = make_chapter(title, unit["blocks"])
        if chapter is None or (chapter.character_count == 0 and chapter.image_count == 0):
            continue
        candidates.append(chapter)

    author = _author_from_epub_meta(meta.get("creators", []), source)
    book_key = low_key(clean_title(meta.get("title") or ""))
    filtered: list[Chapter] = []
    carried_figures: list[str] = []
    for chapter in candidates:
        chapter_key = low_key(chapter.title)
        if (
            book_key
            and len(chapter.title) <= 46
            and len(chapter_key) >= 2
            and (chapter_key in book_key or book_key in chapter_key)
            and chapter.character_count < 800
        ):
            # The title page is not a chapter, but its frontispiece plates
            # belong to the opening of the first real chapter.
            carried_figures.extend(
                re.findall(r'<figure class="ln-(?:plate|inline)">.*?</figure>', chapter.html, flags=re.S)
            )
            continue
        if is_non_reading_chapter(chapter, author, len(filtered)):
            continue
        if carried_figures:
            chapter.html = "".join(carried_figures) + chapter.html
            chapter.image_count += len(carried_figures)
            carried_figures = []
        filtered.append(chapter)
    if carried_figures and filtered:
        filtered[0].html = "".join(carried_figures) + filtered[0].html
        filtered[0].image_count += len(carried_figures)
        carried_figures = []
    if len(filtered) > 1:
        filtered = [
            chapter for chapter in filtered
            if chapter.character_count >= 22 or chapter.image_count > 0
        ]
    chapters = filtered or candidates

    if not chapters:
        # Last-resort fallback: keep every extracted segment in one chapter.
        all_blocks = [block for unit in merged for block in unit["blocks"]]
        title = clean_title(meta.get("title") or "") or _fallback_title_from_filename(source)
        chapter = make_chapter(title, all_blocks)
        if chapter is not None:
            chapters.append(chapter)

    # Some web-novel EPUB conversions paste a site logo / chapter-header art
    # into almost every chapter. Those are branding, not illustrations: a real
    # plate might be reused twice (e.g. an omnibus title page), but three or
    # more occurrences across final chapters is decoration. Remove those
    # figures, then drop chapters that were only empty logo pages.
    figure_marker = re.compile(
        r'<figure class="ln-(?:plate|inline)"><img src="\{\{LS_IMAGE_BASE\}\}/([0-9a-f]{16})\.webp" alt="([^"]*)"'
    )
    figure_counts: dict[str, int] = {}
    junk_image_ids: set[str] = set()
    junk_image_alts = {"logo", "topimg", "pp", "banner", "watermark", "site-logo", "booklogo"}
    for chapter in chapters:
        for image_id, alt in figure_marker.findall(chapter.html):
            figure_counts[image_id] = figure_counts.get(image_id, 0) + 1
            if html.unescape(alt).strip().lower() in junk_image_alts:
                junk_image_ids.add(image_id)
    decoration_ids = {
        image_id for image_id, count in figure_counts.items() if count >= 3
    } | junk_image_ids
    if decoration_ids:
        figure_block = re.compile(
            r'<figure class="ln-(?:plate|inline)"><img src="\{\{LS_IMAGE_BASE\}\}/([0-9a-f]{16})\.webp"[^>]*></figure>\s*'
        )
        retained: list[Chapter] = []
        for chapter in chapters:
            chapter.html = figure_block.sub(
                lambda match: "" if match.group(1) in decoration_ids else match.group(0),
                chapter.html,
            )
            chapter.image_count = sum(1 for _ in figure_marker.finditer(chapter.html))
            if not chapter.html.strip():
                continue
            if chapter.character_count == 0 and chapter.image_count == 0:
                continue
            retained.append(chapter)
        chapters = retained

    used_image_ids: set[str] = set()
    for chapter in chapters:
        used_image_ids.update(
            re.findall(r"\{\{LS_IMAGE_BASE\}\}/([0-9a-f]{16})\.webp", chapter.html)
        )
    used_images = [image for image_id, image in images_by_id.items() if image_id in used_image_ids]

    title = _clean_display_title(meta.get("title") or _fallback_title_from_filename(source), source=source, fmt=fmt)
    description = _pick_description(
        meta.get("description", ""),
        intros,
        "",
    )
    return ParsedBook(
        source=source,
        source_format=fmt,
        title=title,
        author=author,
        description=description,
        language=_parse_language(meta.get("language", "")),
        publisher=(strip_noise(meta.get("publisher", "")) or None),
        published_year=_parse_year(meta.get("date", "")),
        cover_bytes=cover_bytes,
        chapters=chapters,
        images=used_images,
        warnings=warnings_list,
    )


def _author_from_epub_meta(creators: list[str], source: Path) -> str:
    bad = {"sobooks.cc", "z-library", "z-lib", "z-library.sk", "未知", "unknown", "佚名"}
    authors: list[str] = []
    for creator in creators:
        cleaned = _clean_author(creator)
        if not cleaned or cleaned.lower() in bad:
            continue
        if cleaned not in authors:
            authors.append(cleaned)
    if authors:
        return " / ".join(authors[:3])[:400]
    from_filename = _author_from_filename(source)
    if from_filename:
        return from_filename[:400]
    if "无职转生" in source.name:
        return "理不尽な孙の手"
    return "佚名"


def split_long_unit(unit: dict) -> list[dict]:
    """Break exceptionally long merged groups at paragraph boundaries."""
    blocks: list[Block] = unit["blocks"]
    total = blocks_character_count(blocks)
    if total <= MAX_CHAPTER_CHARS:
        return [unit]
    chunks: list[list[Block]] = []
    current: list[Block] = []
    current_chars = 0
    for block in blocks:
        count = character_count(block.text) if block.tag != "hr" else 0
        if current and current_chars + count > CHUNK_TARGET_CHARS:
            chunks.append(current)
            current = []
            current_chars = 0
        current.append(block)
        current_chars += count
    if current:
        chunks.append(current)

    result: list[dict] = []
    base_title = unit["title"] or "正文"
    for index, chunk in enumerate(chunks):
        if index == 0:
            title = base_title
        else:
            candidate = derive_title_from_blocks(chunk)
            if candidate and not is_generic_title(candidate) and compact(candidate) != compact(base_title) and len(candidate) <= 70:
                title = candidate
            else:
                title = f"{base_title}（续 {index + 1}）"
        result.append({"title": title, "blocks": chunk})
    return result


# ---------------------------------------------------------------------------
# TXT parsing
# ---------------------------------------------------------------------------


STD_CHAPTER_RE = re.compile(r"^第\s*[0-9零〇一二三四五六七八九十百千万两]+\s*[章回节话篇]\s*.*$")
NUMBERED_HEADING_RE = re.compile(r"^(\d{1,3})[.、]\s*(.*)$")
VOLUME_ONLY_RE = re.compile(r"^第\s*[0-9零〇一二三四五六七八九十百千万两]+\s*[卷部集]\s*.*$")
RULE_LINE_RE = re.compile(r"^[\-—_=*~·─━═┄┅┈┉]{2,}$")


def _decode_txt(raw: bytes) -> str:
    if raw.startswith((b"\xff\xfe", b"\xfe\xff")):
        return raw.decode("utf-16")
    for encoding in ("utf-8-sig", "gb18030", "big5"):
        try:
            return raw.decode(encoding)
        except UnicodeDecodeError:
            continue
    return raw.decode("utf-8", errors="replace")


def _txt_clean_lines(raw_text: str, *, keep_rules: bool = False) -> list[str]:
    text = raw_text.replace("\r\n", "\n").replace("\r", "\n")
    lines: list[str] = []
    for raw_line in text.split("\n"):
        line = strip_noise(raw_line, txt=True)
        line = line.replace("\ufeff", "").replace("\u200b", "").replace("\u00ad", "")
        line = line.replace("\xa0", " ").replace("\u3000", " ").strip()
        if not line:
            continue
        if RULE_LINE_RE.fullmatch(line) and not keep_rules:
            continue
        if re.fullmatch(r"[-—_=*~]+(?:章节内容开始|章节内容结束|正文开始|正文结束|章节开始|章节结束)[-—_=*~]*", line):
            continue
        if any(marker in line for marker in ("章节错误/点此举报", "章节内容还在处理中", "请稍后重")):
            continue
        if re.fullmatch(r"=+已完结=+|已完结|全书完|完本感言.*", line):
            continue
        if line in {"...", "……", "…"}:
            continue
        line = re.sub(r"[ \t]+", " ", line).strip()
        if line:
            lines.append(line)
    return lines


def _txt_heading_title(line: str) -> str:
    title = clean_title(strip_noise(line, txt=True))
    title = re.sub(r"\s+", " ", title).strip()
    return title


def _find_txt_headings(lines: list[str]) -> tuple[list[tuple[int, str]], str]:
    standard: list[tuple[int, str]] = []
    for index, line in enumerate(lines):
        stripped = line.strip()
        if len(stripped) <= 100 and (STD_CHAPTER_RE.match(stripped) or VOLUME_ONLY_RE.match(stripped)):
            standard.append((index, _txt_heading_title(stripped)))
    if len(standard) >= 2:
        return standard, "chapter"

    numbered: list[tuple[int, str]] = []
    expected = 1
    for index, line in enumerate(lines):
        stripped = line.strip()
        match = NUMBERED_HEADING_RE.match(stripped)
        pure_number = False
        if not match:
            match = re.fullmatch(r"(\d{1,3})", stripped)
            pure_number = match is not None
        if not match or len(stripped) > 48:
            continue
        number = int(match.group(1))
        remainder = "" if pure_number else match.group(2).strip()
        if remainder and re.search(r"[。！？.!?；;…：:]$", remainder):
            continue
        if number < expected or number > expected + 1:
            continue
        if not numbered and number != 1:
            continue
        numbered.append((index, _txt_heading_title(stripped)))
        expected = number + 1
    if len(numbered) >= 3 and numbered[0][0] <= 20:
        return numbered, "numbered"

    # Some TXT rips mark chapter titles with a separator followed by a short
    # line, e.g. "--" / "梦（h）". These are still real chapters.
    separator = [index for index, line in enumerate(lines) if RULE_LINE_RE.fullmatch(line.strip())]
    headings: list[tuple[int, str]] = []
    for sep_index in separator:
        next_index = sep_index + 1
        while next_index < len(lines) and (not lines[next_index].strip() or RULE_LINE_RE.fullmatch(lines[next_index].strip())):
            next_index += 1
        if next_index >= len(lines):
            continue
        candidate = lines[next_index].strip()
        if 1 <= len(candidate) <= 26 and not re.search(r"[，。！？；：、,.!?;:…：]$", candidate):
            if not candidate.startswith(("《", "『")):
                if not headings or abs(next_index - headings[-1][0]) > 2:
                    headings.append((next_index, _txt_heading_title(candidate)))
    if len(headings) >= 2:
        # The first chapter often sits before the first separator.
        first_sep = separator[0] if separator else len(lines)
        for index in range(0, min(first_sep, 18)):
            candidate = lines[index].strip()
            if 1 <= len(candidate) <= 26 and not re.search(r"[，。！？；：、,.!?;:…：]$", candidate):
                if candidate.startswith(("《", "『")) or candidate.startswith("作者"):
                    continue
                if index > 0 and (not headings or index < headings[0][0] - 2):
                    headings.insert(0, (index, _txt_heading_title(candidate)))
                break
        return headings, "separator"
    return [], "none"


def _txt_intro_description(frontmatter: list[str]) -> str:
    joined = "\n".join(frontmatter)
    if not joined.strip():
        return ""
    joined = strip_noise(joined, txt=True)
    # Prefer text explicitly labelled as a synopsis.
    match = re.search(r"(?:内容简介|故事简介|作品简介|图书简介|简介)\s*[：:]\s*(.+)", joined, re.S)
    if match:
        candidate = _plain_description(match.group(1))
        if len(candidate) >= 24:
            return candidate
    # Drop obvious title/author/status lines from the front matter.
    kept: list[str] = []
    for line in frontmatter:
        stripped = line.strip()
        if not stripped:
            continue
        if stripped.startswith(("《", "『")) and len(stripped) < 100:
            continue
        if re.match(r"^(?:作者|状态|字数|更新时间|最新章节|类别|分类)\s*[：:]", stripped):
            continue
        if "作者:" in stripped or "作者：" in stripped:
            continue
        if len(stripped) > 60 and ("uu小说" in stripped.lower() or "www." in stripped.lower()):
            continue
        kept.append(stripped)
    return _plain_description(" ".join(kept))


def _chunk_txt(lines: list[str]) -> list[Chapter]:
    """Fallback for files with no usable chapter headings."""
    paragraphs: list[str] = []
    chunks: list[list[str]] = []
    current_chars = 0
    current: list[str] = []
    for line in lines:
        stripped = line.strip()
        if not stripped:
            continue
        if RULE_LINE_RE.fullmatch(stripped):
            continue
        stripped = re.sub(r"^[ \t\u3000]+", "", stripped)
        if not re.search(r"[。！？.!?”』」）)]$", stripped) and current and len(stripped) >= 12:
            # Join hard-wrapped TXT lines that are clearly a continuation.
            current[-1] = current[-1] + stripped
            current_chars += len(stripped)
        else:
            current.append(stripped)
            current_chars += len(stripped)
        if current_chars >= CHUNK_TARGET_CHARS:
            chunks.append(current)
            current = []
            current_chars = 0
    if current:
        chunks.append(current)
    if not chunks:
        return []
    chapters: list[Chapter] = []
    for index, chunk in enumerate(chunks, start=1):
        title = "正文" if len(chunks) == 1 else f"第 {index} 章"
        chapter = make_chapter(title, [Block("p", text) for text in chunk])
        if chapter:
            chapters.append(chapter)
    return chapters


def _author_from_txt(source: Path, frontmatter: list[str]) -> str:
    author = _author_from_frontmatter("\n".join(frontmatter))
    if author:
        return author[:400]
    for line in frontmatter[:12]:
        match = re.search(r"作者\s*[：:/]\s*([^\s/『』」』】]{1,30})", line)
        if match:
            return match.group(1).strip()[:400]
    from_filename = _author_from_filename(source)
    if from_filename:
        return from_filename[:400]
    return "佚名"


def parse_txt(source: Path) -> ParsedBook:
    text = _decode_txt(source.read_bytes())
    lines = _txt_clean_lines(text, keep_rules=True)
    heading_positions, mode = _find_txt_headings(lines)
    title = _clean_display_title(_fallback_title_from_filename(source), source=source, fmt="txt")

    frontmatter: list[str] = []
    chapters: list[Chapter] = []
    if heading_positions:
        first_heading = heading_positions[0][0]
        frontmatter = lines[:first_heading]
        for idx, (line_index, raw_title) in enumerate(heading_positions):
            end = heading_positions[idx + 1][0] if idx + 1 < len(heading_positions) else len(lines)
            body_lines = lines[line_index + 1:end]
            blocks: list[Block] = []
            for body_line in body_lines:
                stripped = body_line.strip()
                if RULE_LINE_RE.fullmatch(stripped):
                    continue
                if mode == "chapter" and VOLUME_ONLY_RE.match(stripped) and len(stripped) <= 60:
                    continue
                blocks.append(Block("p", stripped))
            chapter_title = raw_title
            number_match = re.fullmatch(r"(\d{1,3})[.、]?", chapter_title)
            if number_match:
                chapter_title = f"第 {int(number_match.group(1))} 章"
            elif mode == "numbered":
                chapter_title = re.sub(r"^(\d{1,3})[.、]\s*", r"\1. ", chapter_title)
            if not chapter_title:
                chapter_title = f"第 {idx + 1} 章"
            chapter = make_chapter(chapter_title, blocks)
            if chapter and chapter.character_count >= (22 if len(heading_positions) > 1 else 1):
                chapters.append(chapter)
    else:
        # No headings: use the first lines as front matter and chunk the rest.
        frontmatter = lines[:8]
        chapters = _chunk_txt(lines)

    if not chapters:
        chapters = _chunk_txt(lines)
    if not chapters:
        raise ValueError("TXT 中没有可读取的正文")

    author = _author_from_txt(source, frontmatter)
    description = _pick_description("", [_txt_intro_description(frontmatter)], "")
    publisher = None
    published_year = None
    return ParsedBook(
        source=source,
        source_format="txt",
        title=title,
        author=author,
        description=description,
        language="zh",
        publisher=publisher,
        published_year=published_year,
        cover_bytes=None,
        chapters=chapters,
    )


# ---------------------------------------------------------------------------
# PDF parsing
# ---------------------------------------------------------------------------


def parse_pdf(source: Path) -> ParsedBook:
    if pymupdf is None:
        raise RuntimeError("需要安装 PyMuPDF 才能导入 PDF")
    document = pymupdf.open(source)
    try:
        metadata = document.metadata or {}
        title = _clean_display_title(metadata.get("title") or _fallback_title_from_filename(source), source=source, fmt="pdf")
        author = _clean_author(metadata.get("author") or "") or _author_from_filename(source) or "佚名"
        if author.lower() in {"unknown", "佚名"}:
            author = _author_from_filename(source) or "佚名"
        pages = [document[index] for index in range(document.page_count)]

        # Render the first page as the cover if it is mostly image / has art.
        cover_bytes: Optional[bytes] = None
        if pages:
            try:
                pixmap = pages[0].get_pixmap(matrix=pymupdf.Matrix(1.35, 1.35), alpha=False)
                cover_bytes = pixmap.tobytes("png")
            except Exception:
                cover_bytes = None

        # Cache normalised text blocks per page.
        page_blocks: list[list[str]] = []
        for page in pages:
            blocks_here: list[str] = []
            for raw_block in page.get_text("blocks", sort=True):
                if len(raw_block) >= 7 and raw_block[6] != 0:
                    continue
                text = normalize_inline_text(raw_block[4] if len(raw_block) > 4 else "")
                if not text:
                    continue
                if re.fullmatch(r"[-—\s]*\d{1,4}[-—\s]*", text):
                    continue
                blocks_here.append(text)
            page_blocks.append(blocks_here)

        # Strip invariant running headers/footers (very common in converted
        # PDFs). Only consider the first/last block and require repetition.
        from collections import Counter
        first_counts = Counter(blocks[0] for blocks in page_blocks if blocks)
        last_counts = Counter(blocks[-1] for blocks in page_blocks if blocks)
        threshold = max(4, int(len(pages) * 0.35))
        repeated_first = {text for text, count in first_counts.items() if count >= threshold and len(text) < 90}
        repeated_last = {text for text, count in last_counts.items() if count >= threshold and len(text) < 90}

        toc_entries: list[tuple[int, str]] = []
        if document.get_toc(simple=True):
            by_page: dict[int, list[tuple[int, str]]] = {}
            for level, toc_title, page_number in document.get_toc(simple=True):
                if page_number < 1 or page_number > len(pages):
                    continue
                by_page.setdefault(page_number, []).append((level, toc_title))
            for page_number in sorted(by_page):
                labels = [clean_title(item[1]) for item in by_page[page_number]]
                labels = [label for label in labels if label]
                if not labels:
                    continue
                # Prefer the most specific (deepest) label on a shared page,
                # falling back to the first non-generic label.
                non_generic = [label for label in labels if not is_generic_title(label)]
                toc_entries.append((page_number, (non_generic or labels)[-1]))

        chapters: list[Chapter] = []
        intros: list[str] = []
        if toc_entries:
            for idx, (start_page, label) in enumerate(toc_entries):
                end_page = toc_entries[idx + 1][0] - 1 if idx + 1 < len(toc_entries) else len(pages)
                if end_page < start_page:
                    continue
                chapter_blocks: list[Block] = []
                for page_number in range(start_page, end_page + 1):
                    for text in page_blocks[page_number - 1]:
                        if text in repeated_first or text in repeated_last:
                            continue
                        chapter_blocks.append(Block("p", text))
                if not chapter_blocks:
                    continue
                plain = text_of_blocks(chapter_blocks)
                if is_intro_title(label):
                    intros.append(plain)
                    continue
                if is_generic_title(label):
                    continue
                chapter_blocks = clean_blocks(chapter_blocks)
                # Remove the duplicated chapter heading at the top of the page.
                chapter_blocks = [
                    block for block in chapter_blocks
                    if compact(block.text) != compact(label)
                ]
                chap = make_chapter(label, chapter_blocks)
                if chap and chap.character_count > 0:
                    chapters.append(chap)
        if not chapters:
            all_lines = [
                text
                for page in page_blocks
                for text in page
                if text not in repeated_first and text not in repeated_last
            ]
            chapters = _chunk_txt(all_lines)

        if not chapters:
            raise ValueError("PDF 中没有可读取的正文")
        description = _pick_description("", intros, "")
        return ParsedBook(
            source=source,
            source_format="pdf",
            title=title,
            author=author,
            description=description,
            language="zh",
            publisher=None,
            published_year=None,
            cover_bytes=cover_bytes,
            chapters=chapters,
        )
    finally:
        document.close()


# ---------------------------------------------------------------------------
# AZW3 parsing
# ---------------------------------------------------------------------------


def parse_azw3(source: Path, media_root: Path) -> ParsedBook:
    if mobi is None:
        raise RuntimeError("需要安装 mobi 才能导入 AZW3")
    temp_dir, epub_path = mobi.extract(str(source))
    try:
        parsed = parse_epub(Path(epub_path), fmt_override="azw3")
        parsed.source = source
        parsed.source_format = "azw3"
        # Prefer metadata embedded in the original filename when the kindle
        # conversion produced a truncated or templated title.
        if not parsed.title or len(parsed.title) < 2 or parsed.title.lower() == "epub template":
            parsed.title = _clean_display_title(_fallback_title_from_filename(source), source=source, fmt="azw3")
        return parsed
    finally:
        shutil.rmtree(temp_dir, ignore_errors=True)


# ---------------------------------------------------------------------------
# Classification, covers and slug
# ---------------------------------------------------------------------------


def classify_book(title: str) -> str:
    t = title or ""
    if any(keyword in t for keyword in (
        "无职转生", "败犬女主", "妹妹人生", "青春恋爱物语", "玩乐关系", "通往夏天的隧道", "我的妹妹来自日本", "女子学院的男生"
    )):
        return "lightnovel"
    if "刘慈欣" in t or t.startswith("What If"):
        return "scifi"
    if "那些古怪" in t or "What If" in t:
        return "science"
    if any(keyword in t for keyword in (
        "巴菲特", "富爸爸", "穷查理", "纳瓦尔", "聪明的投资者", "手把手教你读财报",
        "日本蜡烛图", "笑傲牛熊", "原则"
    )):
        return "business"
    if any(keyword in t for keyword in (
        "认知觉醒", "认知驱动", "学会闲聊", "幽默感", "总有话说", "好好说话", "金字塔原理"
    )):
        return "growth"
    if any(keyword in t for keyword in (
        "人类简史", "乔布斯传", "时势", "置身事内", "魔鬼经济学", "影响力", "拯救华尔街", "大而不倒"
    )):
        return "humanities"
    if any(keyword in t for keyword in (
        "万相之王", "佛本是道", "凡人修仙传", "元尊", "大主宰", "斗破苍穹", "武动乾坤", "遮天",
        "许仙志", "娱乐春秋", "极品家丁", "回到明朝", "问道红尘", "隐杀", "诡秘之主", "梦幻香江"
    )):
        return "fantasy"
    if "怦然心动" in t:
        return "literature"
    return "romance"


def make_slug(source: Path) -> str:
    stem = re.sub(r"\s*\((?:z-library[^)]*|Z-Library[^)]*)\)\s*$", "", source.stem, flags=re.I)
    tokens = lazy_pinyin(stem[:42], errors=lambda value: list(value))
    joined = "-".join(part for part in tokens if part)
    ascii_part = re.sub(r"[^a-z0-9]+", "-", joined.lower()).strip("-")[:70].strip("-")
    if not ascii_part:
        ascii_part = "book"
    digest = hashlib.sha1(source.name.encode("utf-8")).hexdigest()[:8]
    return f"{ascii_part}-{digest}"[:120]


COVER_PALETTES = {
    "literature": ("#1f3b36", "#f2e7ce", "#d89f5c"),
    "scifi": ("#0d2b3b", "#e6f2f0", "#6bc5c1"),
    "science": ("#22394a", "#f3eadb", "#dfb365"),
    "fantasy": ("#182b42", "#e9e2d2", "#cfa56a"),
    "romance": ("#512f38", "#faeadc", "#e2ac8c"),
    "lightnovel": ("#2d3d6b", "#f4eddf", "#f1b68a"),
    "humanities": ("#473d2f", "#f3ead9", "#d1a35e"),
    "business": ("#283c30", "#f1ead8", "#cdb378"),
    "growth": ("#3a4a43", "#f3ebd9", "#e0b081"),
}


def _hex_to_rgb(value: str) -> tuple[int, int, int]:
    value = value.lstrip("#")
    return tuple(int(value[i:i + 2], 16) for i in (0, 2, 4))


def _wrap_cover_title(text: str, font: ImageFont.ImageFont, max_width: int, max_lines: int = 4) -> list[str]:
    lines: list[str] = []
    current = ""
    for char in text:
        if char == "\n":
            if current:
                lines.append(current)
                current = ""
            continue
        candidate = current + char
        width = font.getlength(candidate) if hasattr(font, "getlength") else font.getsize(candidate)[0]
        if width > max_width and current:
            lines.append(current)
            current = char
        else:
            current = candidate
    if current:
        lines.append(current)
    return lines[:max_lines]


def generate_cover_image(title: str, author: str, category: str, source_index: int) -> Image.Image:
    background, foreground, accent = COVER_PALETTES.get(category, COVER_PALETTES["literature"])
    bg_rgb = _hex_to_rgb(background)
    accent_rgb = _hex_to_rgb(accent)
    fg_rgb = _hex_to_rgb(foreground)
    width, height = 480, 720

    # Vertical gradient, slightly lighter near the top.
    image = Image.new("RGB", (width, height), bg_rgb)
    draw = ImageDraw.Draw(image)
    for y in range(height):
        t = y / max(1, height - 1)
        delta = (1 - t) * 0.13
        color = tuple(min(255, int(channel + (255 - channel) * delta)) for channel in bg_rgb)
        draw.line([(0, y), (width, y)], fill=color)

    # A quiet moon disc and rings: each fallback is a different volume of the
    # same paper-and-ink series rather than a generic gradient placeholder.
    overlay = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    odraw = ImageDraw.Draw(overlay)
    moon_x = 330 + (source_index % 3) * 25
    moon_y = 132 + (source_index % 4) * 10
    odraw.ellipse((moon_x - 86, moon_y - 86, moon_x + 86, moon_y + 86), fill=(*accent_rgb, 55))
    odraw.ellipse((moon_x - 62, moon_y - 62, moon_x + 62, moon_y + 62), fill=(*accent_rgb, 150))
    odraw.ellipse((moon_x - 46, moon_y - 46, moon_x + 46, moon_y + 46), fill=(*bg_rgb, 170))
    for ring in range(3):
        radius = 118 + ring * 26
        odraw.arc((moon_x - radius, moon_y - radius, moon_x + radius, moon_y + radius), 195, 320, fill=(*fg_rgb, 39), width=1)
    image = Image.alpha_composite(image.convert("RGBA"), overlay).convert("RGB")
    draw = ImageDraw.Draw(image)

    serif_path = Path(r"C:\Windows\Fonts\NotoSerifSC-VF.ttf")
    sans_path = Path(r"C:\Windows\Fonts\NotoSansSC-VF.ttf")
    if not serif_path.exists():
        serif_path = Path(r"C:\Windows\Fonts\simsun.ttc")
    if not sans_path.exists():
        sans_path = Path(r"C:\Windows\Fonts\msyh.ttc")

    # Small imprint at the top.
    imprint_font = ImageFont.truetype(str(sans_path), 13)
    draw.text((46, 42), "月海阅海", font=imprint_font, fill=fg_rgb)
    draw.text((46, 63), "LUNAR SEA  /  READING ROOM", font=ImageFont.truetype(str(sans_path), 9), fill=accent_rgb)
    draw.line((46, 90, 142, 90), fill=accent_rgb, width=1)

    # Main title. Shrink the type to fit long titles.
    title = title.strip()
    title_font_size = 62
    while title_font_size >= 32:
        title_font = ImageFont.truetype(str(serif_path), title_font_size)
        lines = _wrap_cover_title(title, title_font, 386, max_lines=4)
        if len(lines) <= 4 and all(title_font.getlength(line) <= 388 for line in lines):
            break
        title_font_size -= 2
    title_font = ImageFont.truetype(str(serif_path), title_font_size)
    lines = _wrap_cover_title(title, title_font, 386, max_lines=4) or [title[:8]]
    title_top = 236 if len(lines) <= 2 else 184
    line_height = int(title_font_size * 1.34)
    for i, line in enumerate(lines):
        draw.text((46, title_top + i * line_height), line, font=title_font, fill=fg_rgb)

    author_font = ImageFont.truetype(str(sans_path), 20)
    author_text = author if len(author) <= 24 else author[:23] + "…"
    draw.text((46, 604), author_text, font=author_font, fill=accent_rgb)
    draw.line((46, 640, 110, 640), fill=accent_rgb, width=1)
    small_font = ImageFont.truetype(str(sans_path), 11)
    draw.text((46, 659), f"月海藏书  /  {source_index:03d}", font=small_font, fill=fg_rgb)
    draw.text((334, 659), "LUNAR SEA", font=small_font, fill=accent_rgb)
    return image


def write_cover(parsed: ParsedBook, media_root: Path) -> Optional[str]:
    slug = parsed.slug
    target_dir = media_root / "books" / "covers"
    target_dir.mkdir(parents=True, exist_ok=True)
    target = target_dir / f"{slug}.jpg"
    width, height = 480, 720
    try:
        if parsed.cover_bytes:
            image = Image.open(io.BytesIO(parsed.cover_bytes))
            image.load()
            image = image.convert("RGB")
            ratio = image.width / max(1, image.height)
            if 0.58 <= ratio <= 0.82:
                result = ImageOps.fit(image, (width, height), method=Image.Resampling.LANCZOS, centering=(0.5, 0.5))
            else:
                backdrop = ImageOps.fit(image, (width, height), method=Image.Resampling.LANCZOS, centering=(0.5, 0.5))
                backdrop = backdrop.filter(ImageFilter.GaussianBlur(22))
                # darken the backdrop so a wide or unusually narrow cover
                # still reads as a deliberate, legible object.
                backdrop = Image.eval(backdrop, lambda value: int(value * 0.66))
                foreground = ImageOps.contain(image, (width, height), method=Image.Resampling.LANCZOS)
                x = (width - foreground.width) // 2
                y = (height - foreground.height) // 2
                backdrop.paste(foreground, (x, y))
                result = backdrop
        else:
            result = generate_cover_image(parsed.title, parsed.author, parsed.category, parsed.source_index)
        if result.size != (width, height):
            result = ImageOps.fit(result, (width, height), method=Image.Resampling.LANCZOS)
        result.save(target, format="JPEG", quality=87, optimize=True, progressive=True)
        parsed.cover_name = f"books/covers/{slug}.jpg"
        return parsed.cover_name
    except Exception as exc:
        parsed.warnings.append(f"封面处理失败: {exc}")
        LOGGER.warning("cover failed for %s: %s", parsed.title, exc)
        return None


def finalize_parsed(parsed: ParsedBook, source_index: int, original_index: int) -> None:
    parsed.source_index = source_index
    parsed.title = (parsed.title or _fallback_title_from_filename(parsed.source)).strip()[:400] or "未命名"
    parsed.author = (parsed.author or "佚名").strip()[:400] or "佚名"
    parsed.category = classify_book(parsed.title)
    parsed.slug = make_slug(parsed.source)
    parsed.featured = False
    featured_rank = None
    for rank, (_, matcher) in enumerate(FEATURED_MATCHERS):
        try:
            if matcher(parsed.title):
                parsed.featured = True
                featured_rank = rank
                break
        except Exception:
            continue
    parsed.sort_order = featured_rank if featured_rank is not None else 1000 + original_index
    parsed.source_index = source_index
    image_base = f"/api/v1/reading/books/{parsed.slug}/images"
    for chapter in parsed.chapters:
        chapter.html = chapter.html.replace(IMAGE_URL_PLACEHOLDER, image_base)
    total_chars = sum(chapter.character_count for chapter in parsed.chapters)
    if not parsed.description or len(parsed.description.strip()) < 24:
        parsed.description = _fallback_description(
            parsed.title, parsed.author, parsed.category, len(parsed.chapters), total_chars
        )
    parsed.description = parsed.description.strip()[:1000]


def write_illustrations(parsed: ParsedBook, media_root: Path) -> int:
    """Persist content-addressed WebP illustrations below the media root."""
    folder = media_root / "books" / "illustrations" / parsed.slug
    if not parsed.images:
        if folder.exists():
            shutil.rmtree(folder, ignore_errors=True)
        return 0
    folder.mkdir(parents=True, exist_ok=True)
    expected: set[str] = set()
    for image in parsed.images:
        name = f"{image.id}.webp"
        expected.add(name)
        target = folder / name
        if not target.exists() or target.stat().st_size != len(image.data):
            target.write_bytes(image.data)
    for child in folder.iterdir():
        if child.is_file() and child.name not in expected:
            try:
                child.unlink()
            except OSError:
                pass
    return len(parsed.images)


# ---------------------------------------------------------------------------
# Database write
# ---------------------------------------------------------------------------


BOOK_UPSERT = """
    INSERT INTO books (
        slug, title, author, description, category, cover_path, language,
        publisher, published_year, source_format, source_filename,
        chapter_count, character_count, reading_minutes, featured, sort_order,
        created_at, updated_at
    ) VALUES (
        %s, %s, %s, %s, %s, %s, %s,
        %s, %s, %s, %s,
        %s, %s, %s, %s, %s,
        NOW(), NOW()
    )
    ON CONFLICT (slug) DO UPDATE SET
        title = EXCLUDED.title,
        author = EXCLUDED.author,
        description = EXCLUDED.description,
        category = EXCLUDED.category,
        cover_path = EXCLUDED.cover_path,
        language = EXCLUDED.language,
        publisher = EXCLUDED.publisher,
        published_year = EXCLUDED.published_year,
        source_format = EXCLUDED.source_format,
        source_filename = EXCLUDED.source_filename,
        chapter_count = EXCLUDED.chapter_count,
        character_count = EXCLUDED.character_count,
        reading_minutes = EXCLUDED.reading_minutes,
        featured = EXCLUDED.featured,
        sort_order = EXCLUDED.sort_order,
        updated_at = NOW()
    RETURNING id
"""

CHAPTER_UPSERT = """
    INSERT INTO book_chapters (
        book_id, chapter_number, title, content_html, character_count, created_at, updated_at
    ) VALUES (%s, %s, %s, %s, %s, NOW(), NOW())
    ON CONFLICT (book_id, chapter_number) DO UPDATE SET
        title = EXCLUDED.title,
        content_html = EXCLUDED.content_html,
        character_count = EXCLUDED.character_count,
        updated_at = NOW()
"""


def write_book(conn: psycopg.Connection, parsed: ParsedBook, media_root: Path) -> int:
    total_chars = sum(chapter.character_count for chapter in parsed.chapters)
    minutes = max(1, math.ceil(total_chars / READING_CHARS_PER_MINUTE))
    with conn.transaction():
        row = conn.execute(
            BOOK_UPSERT,
            (
                parsed.slug,
                parsed.title,
                parsed.author,
                parsed.description,
                parsed.category,
                parsed.cover_name,
                parsed.language or "zh",
                parsed.publisher,
                parsed.published_year,
                parsed.source_format,
                parsed.source.name,
                len(parsed.chapters),
                total_chars,
                minutes,
                parsed.featured,
                parsed.sort_order,
            ),
        ).fetchone()
        book_id = int(row[0])
        rows = [
            (book_id, i, chapter.title, chapter.html, chapter.character_count)
            for i, chapter in enumerate(parsed.chapters, start=1)
        ]
        with conn.cursor() as cursor:
            if rows:
                cursor.executemany(CHAPTER_UPSERT, rows)
            cursor.execute(
                "DELETE FROM book_chapters WHERE book_id = %s AND chapter_number > %s",
                (book_id, len(parsed.chapters)),
            )
        return book_id


# ---------------------------------------------------------------------------
# CLI orchestration
# ---------------------------------------------------------------------------


def parse_book(path: Path, media_root: Path) -> ParsedBook:
    suffix = path.suffix.lower()
    if suffix == ".epub":
        return parse_epub(path)
    if suffix == ".txt":
        return parse_txt(path)
    if suffix == ".pdf":
        return parse_pdf(path)
    if suffix == ".azw3":
        return parse_azw3(path, media_root)
    raise ValueError(f"不支持的文件类型: {suffix}")


def _configure_output() -> None:
    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
        sys.stderr.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass


def main(argv: Optional[list[str]] = None) -> int:
    _configure_output()
    parser = argparse.ArgumentParser(description="导入本地小说到月海阅海")
    parser.add_argument("--source", type=Path, default=DEFAULT_SOURCE, help="小说文件夹")
    parser.add_argument("--media-root", type=Path, default=DEFAULT_MEDIA_ROOT, help="媒体根目录（封面写入其 books/covers）")
    parser.add_argument("--dsn", default=DEFAULT_DSN, help="PostgreSQL 连接串")
    parser.add_argument("--dry-run", action="store_true", help="只解析并打印统计，不写数据库和封面文件")
    parser.add_argument("--match", default="", help="只处理文件名包含该字样的书")
    parser.add_argument("--limit", type=int, default=0, help="只处理前 N 个匹配文件（调试用）")
    parser.add_argument("--report", type=Path, default=DEFAULT_REPORT, help="导入报告 JSON 路径")
    parser.add_argument("--verbose", action="store_true")
    args = parser.parse_args(argv)
    logging.basicConfig(level=logging.DEBUG if args.verbose else logging.INFO, format="%(levelname)s %(message)s")

    if not args.source.is_dir():
        print(f"找不到小说文件夹: {args.source}", file=sys.stderr)
        return 2
    all_files = sorted(
        [path for path in args.source.iterdir() if path.is_file() and path.suffix.lower() in SUPPORTED_EXTENSIONS],
        key=lambda path: path.name.lower(),
    )
    indexed_files = [(index, path) for index, path in enumerate(all_files)]
    selected = indexed_files
    if args.match:
        needle = args.match.lower()
        selected = [(index, path) for index, path in selected if needle in path.name.lower()]
    if args.limit and args.limit > 0:
        selected = selected[: args.limit]
    if not selected:
        print("没有匹配的小说文件。", file=sys.stderr)
        return 2

    print(f"月海阅海 · 小说导入")
    print(f"来源: {args.source}")
    print(f"匹配文件: {len(selected)} / {len(all_files)}  ·  模式: {'DRY RUN' if args.dry_run else '写入 PostgreSQL'}")
    print("-" * 72)

    conn: Optional[psycopg.Connection] = None
    if not args.dry_run:
        try:
            conn = psycopg.connect(args.dsn, connect_timeout=8)
            with conn.cursor() as cursor:
                cursor.execute("SELECT to_regclass('public.books') IS NOT NULL")
                if not cursor.fetchone()[0]:
                    print("数据库还没有 books 表：请先应用 V11 迁移并启动新版后端。", file=sys.stderr)
                    conn.close()
                    return 2
        except Exception as exc:
            print(f"无法连接数据库: {exc}", file=sys.stderr)
            return 2

    started = time.time()
    report_items: list[dict] = []
    failures: list[dict] = []
    total_chapters = 0
    total_chars = 0
    category_counts: dict[str, int] = {}
    try:
        for seq, (original_index, path) in enumerate(selected, start=1):
            start_one = time.time()
            try:
                parsed = parse_book(path, args.media_root)
                if not parsed.chapters:
                    raise ValueError("没有提取到章节")
                finalize_parsed(parsed, seq, original_index)
                if not args.dry_run:
                    write_cover(parsed, args.media_root)
                    write_illustrations(parsed, args.media_root)
                    assert conn is not None
                    write_book(conn, parsed, args.media_root)
                total_chapters += len(parsed.chapters)
                total_chars += sum(chapter.character_count for chapter in parsed.chapters)
                category_counts[parsed.category] = category_counts.get(parsed.category, 0) + 1
                minutes = max(1, math.ceil(sum(c.character_count for c in parsed.chapters) / READING_CHARS_PER_MINUTE))
                item = {
                    "index": seq,
                    "source_index": original_index,
                    "source": path.name,
                    "format": parsed.source_format,
                    "slug": parsed.slug,
                    "title": parsed.title,
                    "author": parsed.author,
                    "category": parsed.category,
                    "featured": parsed.featured,
                    "chapters": len(parsed.chapters),
                    "characters": sum(c.character_count for c in parsed.chapters),
                    "illustrations": len(parsed.images),
                    "reading_minutes": minutes,
                    "description_length": len(parsed.description),
                    "cover": parsed.cover_name,
                    "warnings": parsed.warnings,
                    "seconds": round(time.time() - start_one, 2),
                }
                report_items.append(item)
                print(
                    f"[{seq:3}/{len(selected)}] {parsed.source_format.upper():5} "
                    f"{len(parsed.chapters):4} 章  {len(parsed.images):3} 图  "
                    f"{item['characters'] / 10000:7.1f} 万字  "
                    f"{minutes:6} 分钟  {parsed.title[:44]}",
                    flush=True,
                )
                if parsed.warnings:
                    for warning in parsed.warnings[:3]:
                        print(f"         ! {warning[:140]}", flush=True)
            except Exception as exc:
                failures.append({"source": path.name, "error": f"{type(exc).__name__}: {exc}"})
                print(f"[{seq:3}/{len(selected)}] FAILED {path.name}: {type(exc).__name__}: {exc}", flush=True)
                LOGGER.debug("Book import failed", exc_info=True)
        if conn is not None:
            conn.commit()
    finally:
        if conn is not None:
            conn.close()

    elapsed = time.time() - started
    print("-" * 72)
    print(
        f"完成: {len(report_items)} 成功 / {len(failures)} 失败  ·  "
        f"{total_chapters} 章  ·  {total_chars / 10000:.1f} 万字  ·  用时 {elapsed:.1f}s"
    )
    print("分类:", "  ".join(f"{CATEGORY_LABELS.get(k, k)} {v}" for k, v in sorted(category_counts.items())))
    if failures:
        print("失败文件:")
        for failure in failures:
            print(f"  - {failure['source']}: {failure['error']}")
    report = {
        "generated_at": time.strftime("%Y-%m-%dT%H:%M:%S%z"),
        "source": str(args.source),
        "mode": "dry-run" if args.dry_run else "write",
        "files_total": len(all_files),
        "files_selected": len(selected),
        "imported": len(report_items),
        "failed": failures,
        "chapters": total_chapters,
        "characters": total_chars,
        "seconds": round(elapsed, 2),
        "categories": category_counts,
        "items": report_items,
    }
    try:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"报告: {args.report}")
    except Exception as exc:
        print(f"报告写入失败: {exc}", file=sys.stderr)
    return 0 if report_items else 1


if __name__ == "__main__":
    raise SystemExit(main())
