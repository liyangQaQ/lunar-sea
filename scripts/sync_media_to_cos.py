#!/usr/bin/env python3
"""
Incremental sync tool for Lunar Sea local media -> Tencent Cloud COS (S3 API).

Features:
- Reads S3_* settings from the project root `.env` (or environment variables).
- Direct connection by default: ignores Windows/env HTTP(S)_PROXY so uploads
  never burn VPN/proxy traffic (pass --use-proxy to opt back in).
- Maps local directories to the exact COS object keys expected by the backend:
    gallery    : frontend/public/gallery/**        -> gallery/**
    books      : E:/lunar-sea-media/books/**       -> books/**
    covers     : E:/lunar-sea-media/covers/**      -> covers/**
    thumbnails : E:/lunar-sea-media/thumbnails/**  -> thumbnails/**
                 E:/lunar-sea-media/makeine/thumbnails/** -> makeine/thumbnails/**
    subtitles  : E:/lunar-sea-media/subtitles/**   -> subtitles/**
                 E:/lunar-sea-media/makeine/subtitles/**  -> makeine/subtitles/**
    videos     : E:/lunar-sea-media/library/**     -> library/**
                 E:/lunar-sea-media/makeine/videos/**     -> makeine/videos/**
- Lists existing remote keys per prefix (1 API call per 1000 files) and skips
  files that already exist with the same byte size.
- Read-only against local files: never modifies or deletes anything locally.

Examples:
    python scripts/sync_media_to_cos.py --dry-run
    python scripts/sync_media_to_cos.py --only gallery,books,covers,thumbnails
    python scripts/sync_media_to_cos.py --only videos,subtitles
"""

from __future__ import annotations

import argparse
from concurrent.futures import ThreadPoolExecutor, as_completed
from dataclasses import dataclass
import inspect
import mimetypes
import os
from pathlib import Path
import sys
import threading
import time
import urllib.request

REPO_ROOT = Path(__file__).resolve().parent.parent
DEFAULT_ENV_FILE = REPO_ROOT / ".env"
DEFAULT_MEDIA_ROOT = Path("E:/lunar-sea-media")
DEFAULT_GALLERY_DIR = REPO_ROOT / "frontend" / "public" / "gallery"
PYDEPS_DIR = REPO_ROOT / ".cache" / "pydeps"
if PYDEPS_DIR.is_dir() and str(PYDEPS_DIR) not in sys.path:
    sys.path.insert(0, str(PYDEPS_DIR))

ALL_GROUPS = ("gallery", "books", "covers", "thumbnails", "subtitles", "hls", "videos")
IGNORED_FILENAMES = {".ds_store", "thumbs.db", "desktop.ini"}
IGNORED_SUFFIXES = {".qkdownloading", ".part", ".tmp", ".crdownload"}

CONTENT_TYPES = {
    ".webp": "image/webp",
    ".jpg": "image/jpeg",
    ".jpeg": "image/jpeg",
    ".png": "image/png",
    ".gif": "image/gif",
    ".svg": "image/svg+xml",
    ".mp4": "video/mp4",
    ".m4v": "video/mp4",
    ".webm": "video/webm",
    ".m3u8": "application/vnd.apple.mpegurl; charset=utf-8",
    ".ts": "video/mp2t",
    ".vtt": "text/vtt; charset=utf-8",
    ".srt": "text/plain; charset=utf-8",
    ".ass": "text/plain; charset=utf-8",
    ".ssa": "text/plain; charset=utf-8",
}

CACHE_CONTROL_BY_GROUP = {
    "gallery": "public, max-age=31536000, immutable",
    "books": "public, max-age=604800",
    "covers": "public, max-age=604800",
    "thumbnails": "public, max-age=604800",
    "subtitles": "public, max-age=86400",
    "hls": "public, max-age=31536000, immutable",
    "videos": "public, max-age=604800",
}


@dataclass(frozen=True)
class SyncItem:
    group: str
    local_path: Path
    object_key: str
    size: int
    content_type: str
    cache_control: str


def disable_system_proxies() -> None:
    """Force direct network connections, bypassing env and Windows system proxies."""
    for var in (
        "HTTP_PROXY",
        "HTTPS_PROXY",
        "ALL_PROXY",
        "http_proxy",
        "https_proxy",
        "all_proxy",
    ):
        os.environ.pop(var, None)
    os.environ["NO_PROXY"] = "*"
    os.environ["no_proxy"] = "*"
    # Also bypass Windows registry Internet Settings proxy lookup used by urllib/botocore.
    urllib.request.getproxies = lambda: {}  # type: ignore[assignment]


def load_dotenv(env_path: Path) -> dict[str, str]:
    values: dict[str, str] = {}
    if not env_path.is_file():
        return values
    for raw_line in env_path.read_text(encoding="utf-8-sig").splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        key = key.strip()
        value = value.strip()
        if len(value) >= 2 and value[0] == value[-1] and value[0] in ("'", '"'):
            value = value[1:-1]
        if key:
            values[key] = value
    return values


def resolve_setting(name: str, dotenv: dict[str, str], default: str = "") -> str:
    env_val = os.environ.get(name)
    if env_val is not None and env_val.strip() != "":
        return env_val.strip()
    file_val = dotenv.get(name, "").strip()
    if file_val:
        return file_val
    return default


def guess_content_type(path: Path) -> str:
    ext = path.suffix.lower()
    if ext in CONTENT_TYPES:
        return CONTENT_TYPES[ext]
    guessed, _ = mimetypes.guess_type(str(path))
    return guessed or "application/octet-stream"


def should_include_file(path: Path) -> bool:
    name_lower = path.name.lower()
    if name_lower.startswith(".") or name_lower in IGNORED_FILENAMES:
        return False
    if path.suffix.lower() in IGNORED_SUFFIXES:
        return False
    return True


def build_group_mappings(media_root: Path, gallery_dir: Path) -> dict[str, list[tuple[Path, str]]]:
    return {
        "gallery": [
            (gallery_dir, "gallery"),
        ],
        "books": [
            (media_root / "books" / "covers", "books/covers"),
            (media_root / "books" / "illustrations", "books/illustrations"),
        ],
        "covers": [
            (media_root / "covers", "covers"),
        ],
        "thumbnails": [
            (media_root / "thumbnails", "thumbnails"),
            (media_root / "makeine" / "thumbnails", "makeine/thumbnails"),
        ],
        "subtitles": [
            (media_root / "subtitles", "subtitles"),
            (media_root / "makeine" / "subtitles", "makeine/subtitles"),
        ],
        "hls": [
            (media_root / "hls", "hls"),
        ],
        "videos": [
            (media_root / "library", "library"),
            (media_root / "makeine" / "videos", "makeine/videos"),
        ],
    }


def scan_items(
    selected_groups: list[str],
    media_root: Path,
    gallery_dir: Path,
) -> tuple[list[SyncItem], list[str]]:
    mappings = build_group_mappings(media_root, gallery_dir)
    items: list[SyncItem] = []
    prefixes: list[str] = []

    for group in selected_groups:
        for local_dir, remote_prefix in mappings[group]:
            prefixes.append(remote_prefix.rstrip("/") + "/")
            if not local_dir.is_dir():
                continue
            for file_path in sorted(local_dir.rglob("*")):
                if not file_path.is_file() or not should_include_file(file_path):
                    continue
                rel = file_path.relative_to(local_dir).as_posix()
                object_key = f"{remote_prefix.rstrip('/')}/{rel}"
                cache_control = CACHE_CONTROL_BY_GROUP[group]
                if group == "books" and object_key.startswith("books/illustrations/"):
                    cache_control = "public, max-age=31536000, immutable"
                elif group == "hls" and file_path.suffix.lower() == ".m3u8":
                    cache_control = "public, max-age=86400"
                items.append(
                    SyncItem(
                        group=group,
                        local_path=file_path,
                        object_key=object_key,
                        size=file_path.stat().st_size,
                        content_type=guess_content_type(file_path),
                        cache_control=cache_control,
                    )
                )

    return items, prefixes


def format_bytes(num_bytes: int) -> str:
    value = float(num_bytes)
    for unit in ("B", "KB", "MB", "GB", "TB"):
        if value < 1024.0 or unit == "TB":
            return f"{value:.2f} {unit}" if unit != "B" else f"{int(value)} B"
        value /= 1024.0
    return f"{num_bytes} B"


def print_scan_summary(items: list[SyncItem], selected_groups: list[str]) -> None:
    print("\n=== 本地资源扫描汇总 ===")
    by_group: dict[str, list[SyncItem]] = {g: [] for g in selected_groups}
    for item in items:
        by_group[item.group].append(item)

    total_count = 0
    total_bytes = 0
    for group in selected_groups:
        group_items = by_group[group]
        count = len(group_items)
        size = sum(i.size for i in group_items)
        total_count += count
        total_bytes += size
        sample = group_items[0].object_key if group_items else "(目录为空或不存在)"
        print(f"  - {group:<10} : {count:>5} 个文件 | {format_bytes(size):>10} | 示例: {sample}")

    print(f"  ------------------------------------------------------------------")
    print(f"  合计         : {total_count:>5} 个文件 | {format_bytes(total_bytes):>10}\n")


def create_s3_client(
    endpoint: str,
    region: str,
    access_key: str,
    secret_key: str,
    workers: int,
    use_proxy: bool,
):
    try:
        import boto3
        from botocore.config import Config
    except ModuleNotFoundError:
        print(
            "[错误] 未安装 boto3。请先运行以下命令安装后再同步：\n"
            "    pip install boto3",
            file=sys.stderr,
        )
        sys.exit(2)

    config_kwargs: dict[str, object] = {
        "signature_version": "s3v4",
        "s3": {"addressing_style": "virtual"},
        "max_pool_connections": max(16, workers * 2),
        "connect_timeout": 30,
        "read_timeout": 180,
        "retries": {"max_attempts": 8, "mode": "standard"},
    }
    if not use_proxy:
        config_kwargs["proxies"] = {}

    # botocore >= 1.36 defaults to flexible CRC32 checksums which can fail on COS/OSS.
    config_params = inspect.signature(Config.__init__).parameters
    if "request_checksum_calculation" in config_params:
        config_kwargs["request_checksum_calculation"] = "when_required"
    if "response_checksum_validation" in config_params:
        config_kwargs["response_checksum_validation"] = "when_required"

    return boto3.client(
        "s3",
        endpoint_url=endpoint,
        region_name=region,
        aws_access_key_id=access_key,
        aws_secret_access_key=secret_key,
        config=Config(**config_kwargs),
    )


def fetch_remote_sizes(client, bucket: str, prefixes: list[str]) -> dict[str, int]:
    remote_sizes: dict[str, int] = {}
    paginator = client.get_paginator("list_objects_v2")
    for prefix in sorted(set(prefixes)):
        for page in paginator.paginate(Bucket=bucket, Prefix=prefix):
            for obj in page.get("Contents", []):
                key = obj.get("Key")
                size = obj.get("Size")
                if key is not None and size is not None:
                    remote_sizes[key] = int(size)
    return remote_sizes


def parse_groups(raw: str) -> list[str]:
    if not raw or raw.strip().lower() == "all":
        return list(ALL_GROUPS)
    selected: list[str] = []
    for part in raw.split(","):
        group = part.strip().lower()
        if not group:
            continue
        if group not in ALL_GROUPS:
            raise argparse.ArgumentTypeError(
                f"不支持的分组 '{group}'，可选值：{', '.join(ALL_GROUPS)} 或 all"
            )
        if group not in selected:
            selected.append(group)
    if not selected:
        raise argparse.ArgumentTypeError("请至少指定一个资源分组")
    return selected


def main() -> int:
    parser = argparse.ArgumentParser(
        description="增量同步 Lunar Sea 本机图片、书封、插图、字幕与片源到腾讯云 COS（默认直连，忽略系统代理）"
    )
    parser.add_argument(
        "--only",
        type=parse_groups,
        default=list(ALL_GROUPS),
        help="只同步指定分组，逗号分隔：gallery,books,covers,thumbnails,subtitles,videos（默认全部）",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="仅扫描本地文件并输出汇总，不实际连接或上传到 COS",
    )
    parser.add_argument(
        "--force",
        action="store_true",
        help="忽略远端已存在的同名同大小文件，强制重新上传",
    )
    parser.add_argument(
        "--workers",
        type=int,
        default=8,
        help="并发上传文件数（默认 8；传大视频建议设为 1）",
    )
    parser.add_argument(
        "--part-concurrency",
        type=int,
        default=2,
        help="单文件分片并发数（默认 2；上行宽带 <= 2MB/s 建议设为 1 防止分片超时）",
    )
    parser.add_argument(
        "--chunk-mb",
        type=int,
        default=8,
        help="分片大小 MB（默认 8，最小 5；慢速上行建议设为 5）",
    )
    parser.add_argument(
        "--smallest-first",
        action="store_true",
        help="按文件从小到大排序上传（优先传完小体积剧集）",
    )
    parser.add_argument(
        "--env-file",
        type=Path,
        default=DEFAULT_ENV_FILE,
        help=f".env 配置文件路径（默认 {DEFAULT_ENV_FILE}）",
    )
    parser.add_argument(
        "--media-root",
        type=Path,
        default=None,
        help=f"本机媒体根目录（默认读 .env 的 MEDIA_ROOT 或 {DEFAULT_MEDIA_ROOT}）",
    )
    parser.add_argument(
        "--gallery-dir",
        type=Path,
        default=None,
        help=f"本机图库展示目录（默认 {DEFAULT_GALLERY_DIR}）",
    )
    parser.add_argument(
        "--use-proxy",
        action="store_true",
        help="允许使用系统代理/梯子（默认关闭，强制走国内宽带直连）",
    )
    args = parser.parse_args()

    if not args.use_proxy:
        disable_system_proxies()
        print("[网络] 已启用直连模式（已忽略系统代理/HTTP_PROXY；如代理软件开了 TUN 虚拟网卡，传大视频建议先关掉 TUN）")
    else:
        print("[网络] 使用系统代理模式（--use-proxy）")

    dotenv = load_dotenv(args.env_file)
    media_root = args.media_root or Path(resolve_setting("MEDIA_ROOT", dotenv, str(DEFAULT_MEDIA_ROOT)))
    gallery_dir = args.gallery_dir or Path(
        resolve_setting("GALLERY_PUBLIC_DIR", dotenv, str(DEFAULT_GALLERY_DIR))
    )

    items, prefixes = scan_items(args.only, media_root, gallery_dir)
    print_scan_summary(items, args.only)

    if args.dry_run:
        print("[dry-run] 预览结束，未执行任何上传。")
        return 0

    if not items:
        print("没有找到需要同步的文件。")
        return 0

    endpoint = resolve_setting("S3_ENDPOINT", dotenv)
    region = resolve_setting("S3_REGION", dotenv, "ap-guangzhou")
    bucket = resolve_setting("S3_BUCKET", dotenv)
    access_key = resolve_setting("S3_ACCESS_KEY", dotenv)
    secret_key = resolve_setting("S3_SECRET_KEY", dotenv)

    missing = [
        name
        for name, val in (
            ("S3_ENDPOINT", endpoint),
            ("S3_BUCKET", bucket),
            ("S3_ACCESS_KEY", access_key),
            ("S3_SECRET_KEY", secret_key),
        )
        if not val
    ]
    if missing:
        print(
            f"[错误] 缺少配置项：{', '.join(missing)}\n"
            f"请先在 {args.env_file} 中填好腾讯云 COS 的连接参数（参考 .env.example）。",
            file=sys.stderr,
        )
        return 2

    workers = max(1, min(args.workers, 32))
    part_concurrency = max(1, min(args.part_concurrency, 8))
    chunk_bytes = max(5, args.chunk_mb) * 1024 * 1024
    client = create_s3_client(endpoint, region, access_key, secret_key, workers, args.use_proxy)

    from boto3.s3.transfer import TransferConfig

    transfer_config = TransferConfig(
        multipart_threshold=chunk_bytes,
        multipart_chunksize=chunk_bytes,
        max_concurrency=part_concurrency,
        use_threads=part_concurrency > 1,
    )

    remote_sizes: dict[str, int] = {}
    if not args.force:
        print(f"正在检查存储桶 {bucket} 中已存在的文件...")
        remote_sizes = fetch_remote_sizes(client, bucket, prefixes)
        print(f"远端匹配前缀下已存在 {len(remote_sizes)} 个对象。")

    to_upload: list[SyncItem] = []
    skipped_count = 0
    skipped_bytes = 0
    for item in items:
        if not args.force and remote_sizes.get(item.object_key) == item.size:
            skipped_count += 1
            skipped_bytes += item.size
        else:
            to_upload.append(item)

    if args.smallest_first:
        to_upload.sort(key=lambda item: (item.size, item.object_key))

    upload_total_bytes = sum(i.size for i in to_upload)
    print(
        f"准备上传 {len(to_upload)} 个文件（{format_bytes(upload_total_bytes)}），"
        f"跳过已同步 {skipped_count} 个文件（{format_bytes(skipped_bytes)}）。"
    )
    if not to_upload:
        print("全部文件已是最新，无需上传。")
        return 0

    lock = threading.Lock()
    done_count = 0
    uploaded_bytes = 0
    failed: list[tuple[str, str]] = []
    started_at = time.monotonic()

    def upload_file_direct(item: SyncItem) -> None:
        """Upload using explicit PutObject or Multipart Upload with exact Content-Length.

        Avoids boto3/s3transfer >= 1.36 chunked-stream MissingContentLength errors on
        Tencent Cloud COS, and retries individual parts on transient network glitches.
        """
        file_started = time.monotonic()
        file_sent = 0
        next_report = 50 * 1024 * 1024

        def report_progress(delta: int) -> None:
            nonlocal file_sent, next_report
            file_sent += delta
            if item.size >= 50 * 1024 * 1024 and file_sent >= next_report:
                next_report += 50 * 1024 * 1024
                dt = max(0.001, time.monotonic() - file_started)
                pct = min(100.0, file_sent * 100.0 / item.size)
                spd = (file_sent / (1024 * 1024)) / dt
                print(
                    f"  [进度] {item.object_key}: {format_bytes(file_sent)} / "
                    f"{format_bytes(item.size)} ({pct:.1f}%, {spd:.2f} MB/s)"
                )

        if item.size <= chunk_bytes:
            data = item.local_path.read_bytes()
            client.put_object(
                Bucket=bucket,
                Key=item.object_key,
                Body=data,
                ContentLength=len(data),
                ContentType=item.content_type,
                CacheControl=item.cache_control,
            )
            return

        mpu = client.create_multipart_upload(
            Bucket=bucket,
            Key=item.object_key,
            ContentType=item.content_type,
            CacheControl=item.cache_control,
        )
        upload_id = mpu["UploadId"]
        parts: list[dict[str, object]] = []
        try:
            with item.local_path.open("rb") as fh:
                part_num = 0
                while True:
                    chunk = fh.read(chunk_bytes)
                    if not chunk:
                        break
                    part_num += 1
                    last_exc: Exception | None = None
                    for attempt in range(1, 7):
                        try:
                            resp = client.upload_part(
                                Bucket=bucket,
                                Key=item.object_key,
                                UploadId=upload_id,
                                PartNumber=part_num,
                                Body=chunk,
                                ContentLength=len(chunk),
                            )
                            parts.append({"PartNumber": part_num, "ETag": resp["ETag"]})
                            report_progress(len(chunk))
                            last_exc = None
                            break
                        except Exception as exc:  # noqa: BLE001
                            last_exc = exc
                            if attempt < 6:
                                time.sleep(min(15, attempt * 2))
                    if last_exc is not None:
                        raise last_exc

            client.complete_multipart_upload(
                Bucket=bucket,
                Key=item.object_key,
                UploadId=upload_id,
                MultipartUpload={"Parts": parts},
            )
        except Exception:
            try:
                client.abort_multipart_upload(
                    Bucket=bucket,
                    Key=item.object_key,
                    UploadId=upload_id,
                )
            except Exception:  # noqa: BLE001
                pass
            raise

    def upload_one(item: SyncItem) -> None:
        nonlocal done_count, uploaded_bytes
        upload_file_direct(item)
        with lock:
            done_count += 1
            uploaded_bytes += item.size
            elapsed = max(0.001, time.monotonic() - started_at)
            speed_mb = (uploaded_bytes / (1024 * 1024)) / elapsed
            if done_count == len(to_upload) or done_count % 25 == 0 or item.size >= 10 * 1024 * 1024:
                print(
                    f"[{done_count}/{len(to_upload)}] 已传 {format_bytes(uploaded_bytes)} / "
                    f"{format_bytes(upload_total_bytes)} ({speed_mb:.2f} MB/s) -> {item.object_key}"
                )

    try:
        with ThreadPoolExecutor(max_workers=workers) as executor:
            futures = {executor.submit(upload_one, item): item for item in to_upload}
            for future in as_completed(futures):
                item = futures[future]
                try:
                    future.result()
                except Exception as exc:  # noqa: BLE001
                    with lock:
                        failed.append((item.object_key, str(exc)))
                        print(f"[失败] {item.object_key}: {exc}", file=sys.stderr)
    except KeyboardInterrupt:
        print("\n[已中断] 已上传的文件会保留在 COS 中，下次重新运行会自动跳过。", file=sys.stderr)
        return 130

    elapsed_total = max(0.001, time.monotonic() - started_at)
    avg_speed = (uploaded_bytes / (1024 * 1024)) / elapsed_total
    print("\n=== 同步完成 ===")
    print(
        f"成功上传: {done_count} 个（{format_bytes(uploaded_bytes)}），"
        f"跳过: {skipped_count} 个，失败: {len(failed)} 个，"
        f"耗时: {elapsed_total:.1f}s（均速 {avg_speed:.2f} MB/s）"
    )
    if failed:
        print("失败列表（可重新运行命令自动补传）：", file=sys.stderr)
        for key, err in failed[:20]:
            print(f"  - {key}: {err}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
