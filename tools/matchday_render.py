#!/usr/bin/env python3
"""Opt-in, off-device photographic renderer for matchday_service.py."""
import base64
import http.client
import io
import json
import os
from pathlib import Path
import re
import secrets
import sys

from PIL import Image

# Request a multiple of 16. Only the stadium grid needs a small symmetric crop.
GRIDS = {(4, 5): (1280, 1600), (2, 3): (1024, 1536), (883, 1152): (1776, 2304)}


def references(job):
    for position, side in zip(("left", "right"), job["sides"], strict=True):
        for i, athlete in enumerate(side["subjects"], 1):
            yield f"{position} athlete {i}", athlete["reference"]
        yield position + " uniform", side["kit"]["uniformReference"]
        for mark in side["kit"]["branding"]:
            yield position + " " + mark["placement"] + " " + mark["name"], mark["reference"]
    if job.get("styleReference"):
        yield "composition guide only, exclude all overlays", job["styleReference"]
    if "venueReference" in job:
        yield "host venue", job["venueReference"]


def payload(job, directory):
    width, height = GRIDS[tuple(job["ratio"])]
    files, labels = {}, []
    total = 0
    for label, name in references(job):
        if not re.fullmatch(r"[A-Za-z0-9_-][A-Za-z0-9_.-]{0,140}\.(png|jpg|jpeg|webp)", name):
            raise ValueError("use local reference image filenames")
        if name not in files:
            path = directory / name
            if path.is_symlink() or not path.is_file() or len(files) >= 16:
                raise ValueError("missing or unsafe reference, or more than 16 images")
            total += path.stat().st_size
            if total > 40 << 20:
                raise ValueError("reference budget exceeded")
            data = path.read_bytes()
            with Image.open(io.BytesIO(data)) as im:
                if im.format not in ("JPEG", "PNG", "WEBP") or getattr(im, "is_animated", False):
                    raise ValueError("expected static reference photo")
                mime = Image.MIME[im.format]
                im.verify()
            files[name] = (len(files)+1, mime, data)
        labels.append(f"Image {files[name][0]} = {label} ({name})")
    boundary = secrets.token_hex(24)
    parts = []

    def part(field, value, extra=""):
        parts.extend([f'--{boundary}\r\nContent-Disposition: form-data; name="{field}"{extra}\r\n\r\n'.encode(),
                      value, b"\r\n"])

    fields = dict(model="gpt-image-2", size=f"{width}x{height}", quality="high",
                  output_format="png", n="1", prompt=job["prompt"]+"\n"+"\n".join(labels))
    for name, value in fields.items():
        part(name, value.encode())
    for name, (_, mime, data) in files.items():
        part("image[]", data, f'; filename="{name}"\r\nContent-Type: {mime}')
    parts.append(f"--{boundary}--\r\n".encode())
    return "multipart/form-data; boundary="+boundary, b"".join(parts)


def generate(content_type, body):
    client = http.client.HTTPSConnection("api.openai.com", timeout=720)
    try:
        client.request("POST", "/v1/images/edits", body, {
            "Authorization": "Bearer "+os.environ["OPENAI_API_KEY"], "Content-Type": content_type})
        response = client.getresponse()
        if response.status != 200:
            raise RuntimeError(f"image provider HTTP {response.status}")
        result = json.loads(response.read(32 << 20))
        return base64.b64decode(result["data"][0]["b64_json"], validate=True)
    finally:
        client.close()


def render(job, directory, output, provider=generate):
    data = provider(*payload(job, directory))
    grid = tuple(job["ratio"])
    with Image.open(io.BytesIO(data)) as image:
        if image.format != "PNG" or image.size != GRIDS[grid] or image.is_animated:
            raise ValueError("unexpected artwork format or composition")
        if grid == (883, 1152):
            image = image.crop((5, 0, 1771, 2304))
        image.convert("RGB").save(output, format="PNG")


if __name__ == "__main__":
    spec = Path(sys.argv[1])
    render(json.loads(spec.read_text(encoding="utf8")), spec.parents[2] / "references", Path(sys.argv[2]))
