#!/usr/bin/env python3
"""Export a cropped, ordered review of a Heartbeat UI recording."""

import argparse
import csv
import math
import re
import subprocess
import sys
import time
from pathlib import Path
from tempfile import TemporaryDirectory

try:
    from PIL import Image, ImageChops, ImageDraw, ImageOps
except ImportError:
    raise SystemExit("Install Pillow with: python3 -m pip install Pillow") from None


def rectangle(value):
    try:
        x, y, width, height = map(int, value.split(","))
    except ValueError:
        raise argparse.ArgumentTypeError("expected X,Y,WIDTH,HEIGHT") from None
    if min(x, y) < 0 or min(width, height) < 1:
        raise argparse.ArgumentTypeError("use a non-negative origin and positive dimensions")
    return x, y, width, height


def image_frames(directory):
    extensions = {".png", ".jpg", ".jpeg", ".webp"}
    images = (path for path in directory.iterdir() if path.is_file() and path.suffix.lower() in extensions)
    ordered = sorted(images, key=lambda path: ([
        int(part) if part.isdigit() else part.casefold()
        for part in re.split(r"([0-9]+)", path.name)
    ], path.name))
    for path in ordered:
        with Image.open(path) as image:
            yield ImageOps.exif_transpose(image).convert("RGB")


def video_frames(source, fps):
    command = [
        "ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-i", str(source),
        "-map", "0:v:0", "-vf", f"fps={fps}", "-f", "image2pipe", "-c:v", "ppm", "pipe:1",
    ]
    with subprocess.Popen(command, stdout=subprocess.PIPE) as process:
        try:
            while header := process.stdout.readline():
                if header != b"P6\n":
                    raise ValueError("Unexpected FFmpeg frame format")
                width, height = map(int, process.stdout.readline().split())
                if process.stdout.readline() != b"255\n":
                    raise ValueError("Expected 8-bit video")
                size = width * height * 3
                pixels = process.stdout.read(size)
                if len(pixels) != size:
                    raise ValueError("FFmpeg delivered an incomplete frame")
                yield Image.frombytes("RGB", (width, height), pixels)
            if process.wait():
                raise ValueError(f"FFmpeg could not read {source}")
        finally:
            if process.poll() is None:
                process.terminate()


def write_sheet(output, page, entries):
    columns = min(4, len(entries))
    rows = math.ceil(len(entries) / columns)
    tile_width, tile_height = 360, 190
    sheet = Image.new("RGB", (columns * tile_width, rows * tile_height), "#191c22")
    draw = ImageDraw.Draw(sheet)
    for index, (name, source_frame, seconds) in enumerate(entries):
        left = index % columns * tile_width
        top = index // columns * tile_height
        with Image.open(output / name) as frame:
            frame.thumbnail((tile_width - 16, tile_height - 32), Image.Resampling.LANCZOS)
            sheet.paste(frame, (left + (tile_width - frame.width) // 2, top + 8))
        draw.text((left + 8, top + tile_height - 19), f"{Path(name).stem}  +{seconds:.3f} s  [{source_frame}]",
                  fill="#edf0f6")
    sheet.save(output / f"sheet-{page:03d}.webp", lossless=True, method=6)


def export(frames, output, fps, region, tolerance, keep_duplicates):
    output.mkdir()
    (output / "frames").mkdir()
    previous = None
    source_size = None
    sampled = saved = 0
    page = 1
    entries = []
    with (output / "frames.csv").open("w", encoding="utf-8", newline="") as manifest:
        writer = csv.writer(manifest)
        writer.writerow(["file", "source_frame", "seconds"])
        for sampled, frame in enumerate(frames, start=1):
            if source_size is None:
                source_size = frame.size
            if frame.size != source_size:
                raise ValueError(f"Frame {sampled} has dimensions {frame.size}, expected {source_size}")
            if region:
                x, y, width, height = region
                if x + width > frame.width or y + height > frame.height:
                    raise ValueError(f"Crop {region} exceeds source dimensions {frame.size}")
                frame = frame.crop((x, y, x + width, y + height))
            if previous is not None and not keep_duplicates:
                difference = ImageChops.difference(previous, frame)
                if max(high for _, high in difference.getextrema()) <= tolerance:
                    continue
            previous = frame
            saved += 1
            name = f"frames/frame-{saved:05d}.webp"
            seconds = (sampled - 1) / fps
            frame.save(output / name, lossless=True, method=6)
            writer.writerow([name, sampled, f"{seconds:.6f}"])
            entries.append((name, sampled, seconds))
            if len(entries) == 24:
                write_sheet(output, page, entries)
                entries.clear()
                page += 1
    if not saved:
        raise ValueError("No frames found")
    if entries:
        write_sheet(output, page, entries)
    return saved, sampled


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--input", type=Path, help="video file or directory of numbered screenshots")
    source.add_argument("--record", type=int, metavar="SECONDS", help="record an area of the macOS desktop")
    parser.add_argument("--screen-region", type=rectangle, help="macOS screen rectangle in points for --record")
    parser.add_argument("--delay", type=int, default=3, help="seconds to switch to Heartbeat before recording")
    parser.add_argument("--region", type=rectangle, help="fixed crop X,Y,WIDTH,HEIGHT in source pixels")
    parser.add_argument("--fps", type=float, default=30, help="video sampling or screenshot source rate (default 30)")
    parser.add_argument("--tolerance", type=int, default=0, help="maximum per-channel delta to skip (default 0)")
    parser.add_argument("--keep-duplicates", action="store_true", help="export every frame")
    parser.add_argument("--output", type=Path, required=True, help="new directory for frames and review sheets")
    args = parser.parse_args()
    if not math.isfinite(args.fps) or args.fps <= 0 or not 0 <= args.tolerance <= 255:
        parser.error("FPS must be finite and positive, and tolerance must be 0–255")
    if args.record is not None and (sys.platform != "darwin" or args.record < 1 or not args.screen_region):
        parser.error("--record requires macOS, a positive duration and --screen-region")
    if args.delay < 0:
        parser.error("--delay must be non-negative")
    if args.record is None and args.screen_region:
        parser.error("--screen-region is only used with --record")
    if args.input is not None and not args.input.exists():
        parser.error(f"Source does not exist: {args.input}")
    output = args.output.absolute()
    if output.exists() or output.is_symlink():
        parser.error(f"Output already exists: {output}")
    try:
        output.parent.mkdir(parents=True, exist_ok=True)
        with TemporaryDirectory(prefix=".motion-review-", dir=output.parent) as directory:
            temporary = Path(directory)
            input_path = args.input
            if args.record is not None:
                input_path = temporary / "recording.mov"
                region = ",".join(map(str, args.screen_region))
                if args.delay:
                    print(f"Recording starts in {args.delay} s. Switch to Heartbeat.", flush=True)
                    time.sleep(args.delay)
                print(f"Recording for {args.record} s. Trigger the animation now.", flush=True)
                subprocess.run(["screencapture", "-x", "-v", f"-V{args.record}", f"-R{region}", str(input_path)],
                               check=True)
            staging = temporary / "review"
            frames = image_frames(input_path) if input_path.is_dir() else video_frames(input_path, args.fps)
            try:
                saved, sampled = export(frames, staging, args.fps, args.region, args.tolerance, args.keep_duplicates)
            finally:
                frames.close()
            staging.rename(output)
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        parser.exit(1, f"motion-review: {error}\n")
    print(f"Saved {saved}/{sampled} frames to {output}")


if __name__ == "__main__":
    main()
