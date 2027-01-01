#!/usr/bin/env python3
"""Checks the files of `discord-dm.sh send <text> [file...]` and copies them, ready to upload, into a folder (TLG-204).

    discord_files.py <out dir> <file>...

Prints one path per file: a copy under a safe name, so curl never sees the original's name. A JPEG or PNG over Discord's
limit is copied at most 2000 px wide; the original is never written. One refused file refuses them all: exit 2, no copy.
DISCORD_TOKEN, when set, is searched for in text files and never printed.
"""
import io
import os
import re
import sys
from pathlib import Path

MAX_FILES = 10
LIMIT = 10 * 1024 * 1024  # bytes per file that Discord takes from a bot
WIDTH = 2000
PICTURES = {".png", ".jpg", ".jpeg", ".gif", ".webp"}
VIDEOS = {".mp4", ".webm", ".mov"}
TEXTS = {".txt", ".md", ".log", ".csv", ".json"}
PRIVATE_DIRS = ("/home/alex/crashbang-refs", "/home/alex/skate-refs", "~/crashbang-refs", "~/skate-refs",
                "~/.config", "~/.ssh", "~/.gnupg", "~/.aws")
SECRET_NAME = re.compile(r"secret|credential|password|passwd|token|keystore|^\.env|\.env$|discord\.env|^id_(rsa|ed25519)", re.I)
SECRET_TEXT = re.compile(r"-----BEGIN [A-Z ]*PRIVATE KEY-----|\b(?:gh[pousr]_|github_pat_)\w{20,}|"
                         r"\b\w*(?:TOKEN|SECRET|PASSWORD|API_KEY)[\"']?\s*[=:]\s*[\"']?[\w.+/-]{16,}", re.I)


class Refused(Exception):
    pass


def content_kind(data: bytes) -> str:
    """What the bytes are, whatever the name says."""
    if data.startswith((b"\x89PNG\r\n\x1a\n", b"\xff\xd8\xff", b"GIF87a", b"GIF89a")) or (data[:4] == b"RIFF" and data[8:12] == b"WEBP"):
        return "picture"
    if data[4:8] == b"ftyp" or data.startswith(b"\x1a\x45\xdf\xa3"):
        return "video"
    try:
        return "other" if "\0" in data.decode("utf-8") else "text"
    except UnicodeDecodeError:
        return "other"


def shrink(data: bytes, limit: int) -> tuple[bytes, str]:
    """A JPEG or PNG as a smaller picture and its extension; a PNG that stays too large becomes a JPEG."""
    from PIL import Image, ImageOps
    with Image.open(io.BytesIO(data)) as source:
        png = source.format == "PNG"
        picture = ImageOps.exif_transpose(source)
    if picture.width > WIDTH:
        picture = picture.resize((WIDTH, max(1, round(picture.height * WIDTH / picture.width))), Image.Resampling.LANCZOS)
    out = io.BytesIO()
    if png:
        picture.save(out, "PNG", optimize=True)
        if out.tell() <= limit:
            return out.getvalue(), ".png"
        out = io.BytesIO()
    picture.convert("RGB").save(out, "JPEG", quality=88)
    return out.getvalue(), ".jpg"


def prepare(name: str, token: str = "", limit: int = LIMIT) -> tuple[str, bytes]:
    """The safe file name and the bytes to upload for [name]; raises Refused."""
    path = Path(os.path.realpath(name))
    if not path.is_file():
        raise Refused("no such file")
    for private in PRIVATE_DIRS:
        if path.is_relative_to(os.path.realpath(os.path.expanduser(private))):
            raise Refused(f"files of {private} are private")
    if SECRET_NAME.search(path.name) or SECRET_NAME.search(Path(name).name):
        raise Refused("the name is that of a secrets file")
    ext = path.suffix.lower()
    wanted = "picture" if ext in PICTURES else "video" if ext in VIDEOS else "text" if ext in TEXTS else ""
    if not wanted:
        raise Refused("not a picture, a short video or a text file")
    shrinks = ext in (".png", ".jpg", ".jpeg")
    if path.stat().st_size > limit and not shrinks:
        raise Refused(f"over Discord's limit of {limit} bytes")
    data = path.read_bytes()
    if not data:
        raise Refused("empty file")
    if content_kind(data) != wanted:
        raise Refused(f"its content is not a {wanted}")
    if wanted == "text":
        text = data.decode("utf-8")
        if (token and token in text) or SECRET_TEXT.search(text):
            raise Refused("it holds a secret")
    if len(data) > limit:
        data, ext = shrink(data, limit)
        if len(data) > limit:
            raise Refused(f"still over Discord's limit of {limit} bytes at {WIDTH} px wide")
    return (re.sub(r"[^A-Za-z0-9._-]", "_", path.stem).lstrip(".") or "file") + ext, data


def main(argv: list[str]) -> int:
    out, names = Path(argv[0]), argv[1:]
    if len(names) > MAX_FILES:
        print(f"refused: {len(names)} files, Discord takes at most {MAX_FILES}", file=sys.stderr)
        return 2
    ready = []
    for name in names:
        try:
            ready.append(prepare(name, os.environ.get("DISCORD_TOKEN", "")))
        except Refused as e:
            print(f"refused: {name}: {e}", file=sys.stderr)
            return 2
    for i, (safe, data) in enumerate(ready):
        folder = out / str(i)  # two files may share a name
        folder.mkdir(parents=True)
        (folder / safe).write_bytes(data)
        print(folder / safe)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
