#!/usr/bin/env python3
"""
Transcode Lunar Sea local videos into web-friendly 1080P H.264 + AAC HLS VOD
segments (6s .ts chunks + index.m3u8) without modifying any original files.

Outputs to:
    E:/lunar-sea-media/hls/<work-slug>/sXXeYY/{index.m3u8, seg_0000.ts, ...}

Also writes an idempotent SQL update script to:
    .cache/update_hls_videos.sql
"""

from __future__ import annotations

import argparse
from dataclasses import dataclass
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time

REPO_ROOT = Path(__file__).resolve().parent.parent
DEFAULT_MEDIA_ROOT = Path("E:/lunar-sea-media")
DEFAULT_FFMPEG = Path("D:/JianyingPro/11.6.0.14552/ffmpeg.exe")
DEFAULT_SQL_OUT = REPO_ROOT / ".cache" / "update_hls_videos.sql"


@dataclass(frozen=True)
class VideoJob:
    slug: str
    season: int
    episode: int
    source_rel: str

    @property
    def tag(self) -> str:
        return f"s{self.season:02d}e{self.episode:02d}"

    @property
    def hls_rel_dir(self) -> str:
        return f"hls/{self.slug}/{self.tag}"

    @property
    def hls_rel_playlist(self) -> str:
        return f"{self.hls_rel_dir}/index.m3u8"


JOBS: list[VideoJob] = [
    # Start with smaller anime episodes, then movies & TV/4K anime.
    *[
        VideoJob("makeine-too-many-losing-heroines", 1, ep, f"makeine/videos/ep{ep:02d}.mp4")
        for ep in range(1, 13)
    ],
    VideoJob("finding-nemo-2003", 1, 1, "library/movie/finding-nemo-2003/s01e01/video.mp4"),
    VideoJob("ratatouille-2007", 1, 1, "library/movie/ratatouille-2007/s01e01/video.mp4"),
    VideoJob("ipartment-season-5", 5, 1, "library/tv/ipartment-season-5/s05e01/video.mp4"),
    VideoJob("ipartment-season-5", 5, 2, "library/tv/ipartment-season-5/s05e02/video.mp4"),
    VideoJob("fog-hill-of-five-elements", 1, 1, "library/anime/fog-hill-of-five-elements/s01e01/video.mp4"),
    VideoJob("fog-hill-of-five-elements", 1, 2, "library/anime/fog-hill-of-five-elements/s01e02/video.mp4"),
    VideoJob("fog-hill-of-five-elements", 1, 3, "library/anime/fog-hill-of-five-elements/s01e03/video.mp4"),
]


def format_bytes(num_bytes: int) -> str:
    value = float(num_bytes)
    for unit in ("B", "KB", "MB", "GB", "TB"):
        if value < 1024.0 or unit == "TB":
            return f"{value:.2f} {unit}" if unit != "B" else f"{int(value)} B"
        value /= 1024.0
    return f"{num_bytes} B"


def is_hls_complete(out_dir: Path) -> bool:
    playlist = out_dir / "index.m3u8"
    if not playlist.is_file():
        return False
    text = playlist.read_text(encoding="utf-8", errors="ignore")
    if "#EXT-X-ENDLIST" not in text:
        return False
    return any(out_dir.glob("seg_*.ts"))


def probe_dimensions(ffmpeg: Path, media_file: Path) -> tuple[int, int]:
    proc = subprocess.run(
        [str(ffmpeg), "-hide_banner", "-i", str(media_file)],
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="ignore",
        check=False,
    )
    for line in proc.stderr.splitlines():
        if "Video:" in line:
            match = re.search(r"\b(\d{3,4})x(\d{3,4})\b", line)
            if match:
                return int(match.group(1)), int(match.group(2))
    return 1920, 1080


def folder_size(path: Path) -> int:
    return sum(p.stat().st_size for p in path.rglob("*") if p.is_file())


def detect_encoder(ffmpeg: Path, requested: str) -> str:
    if requested != "auto":
        return requested
    # Test NVENC quickly on a 1-frame null encode so we know RTX GPU is ready.
    test = subprocess.run(
        [
            str(ffmpeg),
            "-hide_banner",
            "-loglevel",
            "error",
            "-f",
            "lavfi",
            "-i",
            "color=c=black:s=256x256:d=0.1",
            "-c:v",
            "h264_nvenc",
            "-f",
            "null",
            "-",
        ],
        capture_output=True,
        check=False,
    )
    if test.returncode == 0:
        return "h264_nvenc"
    return "libx264"


def build_ffmpeg_cmd(
    ffmpeg: Path,
    src: Path,
    out_dir: Path,
    encoder: str,
    cq: int,
    maxrate_kbps: int,
    hls_time: int,
) -> list[str]:
    vf = "scale='min(1920,iw)':'min(1080,ih)':force_original_aspect_ratio=decrease:force_divisible_by=2,format=yuv420p"
    cmd = [
        str(ffmpeg),
        "-hide_banner",
        "-loglevel",
        "warning",
        "-y",
    ]
    if encoder == "h264_nvenc":
        cmd.extend(["-hwaccel", "auto"])
    cmd.extend([
        "-i",
        str(src),
        "-map",
        "0:v:0",
        "-map",
        "0:a:0?",
        "-vf",
        vf,
    ])
    if encoder == "h264_nvenc":
        cmd.extend([
            "-c:v", "h264_nvenc",
            "-preset", "p4",
            "-rc", "vbr",
            "-cq", str(cq),
            "-b:v", "0",
            "-maxrate", f"{maxrate_kbps}k",
            "-bufsize", f"{maxrate_kbps * 2}k",
            "-profile:v", "high",
            "-level:v", "4.1",
            "-pix_fmt", "yuv420p",
            "-bf", "2",
        ])
    else:
        cmd.extend([
            "-c:v", "libx264",
            "-preset", "medium",
            "-crf", str(cq),
            "-maxrate", f"{maxrate_kbps}k",
            "-bufsize", f"{maxrate_kbps * 2}k",
            "-profile:v", "high",
            "-level:v", "4.1",
            "-pix_fmt", "yuv420p",
        ])

    cmd.extend([
        "-force_key_frames", f"expr:gte(t,n_forced*{hls_time})",
        "-c:a", "aac",
        "-b:a", "128k",
        "-ac", "2",
        "-ar", "48000",
        "-f", "hls",
        "-hls_time", str(hls_time),
        "-hls_playlist_type", "vod",
        "-hls_flags", "independent_segments",
        "-hls_segment_filename", str(out_dir / "seg_%04d.ts"),
        str(out_dir / "index.m3u8"),
    ])
    return cmd


def write_sql(sql_path: Path, results: list[tuple[VideoJob, int, int, int]]) -> None:
    sql_path.parent.mkdir(parents=True, exist_ok=True)
    lines = [
        "-- Generated by scripts/transcode_hls.py",
        "BEGIN;",
        "",
    ]
    for job, width, height, total_bytes in results:
        lines.append(
            f"UPDATE episode_videos v\n"
            f"SET file_path = '{job.hls_rel_playlist}',\n"
            f"    mime_type = 'application/vnd.apple.mpegurl',\n"
            f"    label = '1080P HLS',\n"
            f"    width = {width},\n"
            f"    height = {height},\n"
            f"    video_codec = 'h264',\n"
            f"    audio_codec = 'aac',\n"
            f"    file_size = {total_bytes}\n"
            f"FROM work_episodes e\n"
            f"JOIN works w ON w.id = e.work_id\n"
            f"WHERE v.episode_id = e.id\n"
            f"  AND w.slug = '{job.slug}'\n"
            f"  AND e.season_number = {job.season}\n"
            f"  AND e.episode_number = {job.episode};\n"
        )
    lines.append("COMMIT;\n")
    sql_path.write_text("\n".join(lines), encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser(description="Transcode Lunar Sea videos to 1080P H.264 HLS")
    parser.add_argument("--media-root", type=Path, default=DEFAULT_MEDIA_ROOT)
    parser.add_argument("--ffmpeg", type=Path, default=DEFAULT_FFMPEG)
    parser.add_argument("--encoder", choices=("auto", "h264_nvenc", "libx264"), default="auto")
    parser.add_argument("--cq", type=int, default=30, help="Quality level (NVENC CQ / x264 CRF, default 30)")
    parser.add_argument("--maxrate", type=int, default=2000, help="Max video bitrate in kbps (default 2000)")
    parser.add_argument("--hls-time", type=int, default=6, help="Segment duration in seconds (default 6)")
    parser.add_argument("--slug", type=str, default="", help="Only transcode matching work slug substring")
    parser.add_argument("--force", action="store_true", help="Re-encode even if index.m3u8 is already complete")
    parser.add_argument("--sql-out", type=Path, default=DEFAULT_SQL_OUT)
    args = parser.parse_args()

    if not args.ffmpeg.is_file():
        print(f"[错误] 找不到 ffmpeg: {args.ffmpeg}", file=sys.stderr)
        return 2

    encoder = detect_encoder(args.ffmpeg, args.encoder)
    print(f"[编码器] {encoder} | 目标: 1080P H.264 + AAC 128k + HLS {args.hls_time}s (CQ={args.cq}, maxrate={args.maxrate}k)")

    selected = [j for j in JOBS if not args.slug or args.slug in j.slug]
    results: list[tuple[VideoJob, int, int, int]] = []
    started_all = time.monotonic()

    for idx, job in enumerate(selected, 1):
        src = args.media_root / job.source_rel
        if not src.is_file():
            print(f"[{idx}/{len(selected)}] [跳过] 源文件不存在: {src}")
            continue
        out_dir = args.media_root / job.hls_rel_dir
        src_size = src.stat().st_size

        if not args.force and is_hls_complete(out_dir):
            first_ts = next(iter(sorted(out_dir.glob("seg_*.ts"))), None)
            w, h = probe_dimensions(args.ffmpeg, first_ts) if first_ts else (1920, 1080)
            out_size = folder_size(out_dir)
            print(f"[{idx}/{len(selected)}] [已存在] {job.hls_rel_playlist} ({w}x{h}, {format_bytes(out_size)})")
            results.append((job, w, h, out_size))
            continue

        tmp_dir = args.media_root / ".hls-tmp" / f"{job.slug}_{job.tag}"
        if tmp_dir.exists():
            shutil.rmtree(tmp_dir)
        tmp_dir.mkdir(parents=True, exist_ok=True)

        print(f"[{idx}/{len(selected)}] 开始压制 {job.slug} {job.tag} (源 {format_bytes(src_size)}) ...")
        t0 = time.monotonic()
        cmd = build_ffmpeg_cmd(args.ffmpeg, src, tmp_dir, encoder, args.cq, args.maxrate, args.hls_time)
        proc = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="ignore", check=False)
        if proc.returncode != 0:
            print(f"[失败] {job.slug} {job.tag}: {proc.stderr[-600:]}", file=sys.stderr)
            shutil.rmtree(tmp_dir, ignore_errors=True)
            return 1

        if out_dir.exists():
            shutil.rmtree(out_dir)
        out_dir.parent.mkdir(parents=True, exist_ok=True)
        shutil.move(str(tmp_dir), str(out_dir))

        first_ts = next(iter(sorted(out_dir.glob("seg_*.ts"))), None)
        w, h = probe_dimensions(args.ffmpeg, first_ts) if first_ts else (1920, 1080)
        out_size = folder_size(out_dir)
        seg_count = len(list(out_dir.glob("seg_*.ts")))
        dt = time.monotonic() - t0
        ratio = out_size * 100.0 / max(1, src_size)
        print(
            f"  [完成] {job.hls_rel_playlist} | {w}x{h} | {seg_count} 切片 | "
            f"{format_bytes(src_size)} -> {format_bytes(out_size)} ({ratio:.1f}%) | 用时 {dt:.1f}s"
        )
        results.append((job, w, h, out_size))

    # Build SQL for ALL completed HLS jobs (even when running with --slug)
    all_completed: list[tuple[VideoJob, int, int, int]] = []
    for job in JOBS:
        out_dir = args.media_root / job.hls_rel_dir
        if is_hls_complete(out_dir):
            first_ts = next(iter(sorted(out_dir.glob("seg_*.ts"))), None)
            w, h = probe_dimensions(args.ffmpeg, first_ts) if first_ts else (1920, 1080)
            all_completed.append((job, w, h, folder_size(out_dir)))

    if all_completed:
        write_sql(args.sql_out, all_completed)
        total_out = sum(r[3] for r in all_completed)
        print(
            f"\n=== 全部完成: {len(all_completed)}/{len(JOBS)} 集 HLS | "
            f"总大小 {format_bytes(total_out)} | 总耗时 {time.monotonic() - started_all:.1f}s ==="
        )
        print(f"SQL 已生成: {args.sql_out}")

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
