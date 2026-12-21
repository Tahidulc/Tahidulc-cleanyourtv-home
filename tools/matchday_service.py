"""Local, read-only Homefield artwork origin and studio job queue."""
import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import tempfile
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from matchday import LAYOUT, plan, publish, subjects

NAME = re.compile(r"[A-Za-z0-9_-]{1,240}")
KINDS = {"json": "application/json", "png": "image/png"}


def atomic_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, mode="w", encoding="utf8", delete=False) as tmp:
        json.dump(value, tmp, ensure_ascii=False)
    os.replace(tmp.name, path)


def seated_keys(fixture):
    # A different opponent, channel or kick-off does not change an individual seat.
    result = []
    for position, side in zip(("left", "right"), subjects(fixture)):
        body = json.dumps(["chesterfield-v1", fixture["sport"], fixture["season"],
                           position, side], sort_keys=True, ensure_ascii=False).encode()
        result.append(position + "-" + hashlib.sha256(body).hexdigest() + ".png")
    return result


def pair_seats(root, names, output):
    """Assemble matching full-height studio halves without mirroring kit lettering."""
    from PIL import Image
    import io
    sources = [root / "seats" / name for name in names]
    if not all(path.is_file() for path in sources):
        return False
    # Standard studio crop. Refuse incompatible framing rather than distort players.
    poster = Image.new("RGB", (1600, 2000))
    for i, path in enumerate(sources):
        with Image.open(io.BytesIO(read_file(path, 8 << 20))) as seat:
            if (seat.format != "PNG" or seat.mode != "RGB" or seat.size != (800, 2000)
                    or getattr(seat, "is_animated", False) or "transparency" in seat.info):
                raise ValueError("expected an opaque 800 x 2000 RGB seat PNG")
            poster.paste(seat, (800*i, 0))
    with tempfile.TemporaryDirectory(dir=output.parent) as work:
        draft = Path(work) / "pair.png"
        poster.save(draft)
        os.replace(draft, output)
    return True


def prepare(root, fixture, renderer=None):
    index, stem, meta, prompt, ratio = plan(fixture)
    if not NAME.fullmatch(stem) or len(index) > 200:
        raise ValueError("fixture name exceeds Android limits")
    signature = json.dumps([index, stem, meta["start"], prompt], ensure_ascii=False).encode()
    job = root / "studio" / hashlib.sha256(signature).hexdigest()
    # Withdraw obsolete packs before waiting for a replacement render or review.
    manifest = root / "published" / (index + ".json")
    if manifest.exists():
        prior = json.loads(manifest.read_text(encoding="utf8"))
        if prior.get("job") != job.name:
            (root / "retired").mkdir(parents=True, exist_ok=True)
            os.replace(manifest, root / "retired" / manifest.name)
    spec = job / "request.json"
    request = dict(index=index, stem=stem, ratio=ratio, prompt=prompt)
    request["sides"] = subjects(fixture)
    style = fixture.get("styleReferences", {}).get(fixture["theme"])
    if style:
        request["styleReference"] = style
    if fixture["theme"] in ("SPLIT_PANEL_CHIAROSCURO", "STADIUM_RIVALRY"):
        request["venueReference"] = fixture["venueReference"]
    if fixture["theme"] == "EDITORIAL_CHESTERFIELD":
        request["seats"] = seated_keys(fixture)
    if not spec.exists() or "sides" not in json.loads(spec.read_text()):
        atomic_json(spec, request)
    image, mark = job / "art.png", job / "emblem.png"
    if "seats" in request and not image.exists():
        pair_seats(root, request["seats"], image)
    if not image.is_file() and renderer:
        # The operator selects an executable. A fixture can supply data only.
        # Keep partial/failed renders private and avoid re-running a failed job every minute.
        failed = job / "renderer.failed"
        if failed.exists():
            return job, "renderer failed, inspect and clear renderer.failed to retry"
        try:
            with tempfile.TemporaryDirectory(dir=job) as work:
                result = Path(work) / "art.png"
                subprocess.run([str(renderer), str(spec.resolve()), str(result.resolve())],
                               cwd=work, timeout=900, check=True, stdin=subprocess.DEVNULL)
                if not result.is_file() or result.is_symlink() or result.stat().st_size > 16 << 20:
                    raise ValueError("missing or invalid artwork")
                os.replace(result, image)
        except (subprocess.SubprocessError, OSError, ValueError) as error:
            failed.write_text(type(error).__name__)
            return job, "renderer failed"
    if not image.is_file():
        return job, "awaiting artwork"
    approval = job / "approved.txt"
    digest = approval.read_text().strip() if approval.is_file() else None
    try:
        publish(fixture, root / "published", image, mark if mark.exists() else None, digest, job_id=job.name)
    except ValueError as error:
        return job, str(error)
    return job, "published"


def scan(root, renderer=None):
    # Only locally provisioned snapshots can create jobs. The HTTP origin has no write endpoint.
    defaults = root / "styles.json"
    try:
        guides = json.loads(read_file(defaults, 16384)) if defaults.exists() else {}
        if not isinstance(guides, dict) or set(guides) - set(LAYOUT):
            raise ValueError("expected theme names in styles.json")
    except (OSError, ValueError) as error:
        print("styles.json", error, file=sys.stderr)
        return
    for path in sorted((root / "fixtures").glob("*.json")):
        try:
            fixture = json.loads(path.read_text(encoding="utf8"))
            if not isinstance(fixture, dict):
                raise ValueError("expected fixture object")
            fixture.setdefault("styleReferences", guides)
            styles = [fixture["theme"]] if "theme" in fixture else LAYOUT
            for style in styles:
                try:
                    job, status = prepare(root, dict(fixture, theme=style), renderer)
                    print(path.name, job.name, status, flush=True)
                except (ValueError, KeyError, TypeError, OSError) as error:
                    print(path.name, style, error, file=sys.stderr)
        except (ValueError, KeyError, TypeError, OSError) as error:
            print(path.name, error, file=sys.stderr)


def read_file(path, limit):
    if path.is_symlink() or not path.is_file() or path.stat().st_size > limit:
        raise ValueError("missing or oversized file")
    with path.open("rb") as stream:
        data = stream.read(limit+1)
    if len(data) > limit:
        raise ValueError("file changed during read")
    return data


def resolve(folder, name):
    # Never serve arbitrary files. An asset must belong to a live manifest.
    if not re.fullmatch(r"[A-Za-z0-9_-]{1,240}(?:\.json|(?:\.mark)?\.png)", name):
        return None
    if name.endswith(".json"):
        manifests = [folder / name]
    else:
        manifests = folder.glob("*.json")
    now = int(time.time()*1000)
    for path in manifests:
        index = path.stem
        if not any(index.startswith(style + "_") for style in LAYOUT):
            continue
        try:
            raw = read_file(path, 16384)
            data = json.loads(raw)
            if not now < data["expires"] <= now+86400000:
                continue
            stem = f'{data["season"]}_{index}_{data["homeKit"]}_{data["awayKit"]}'
            if not NAME.fullmatch(stem):
                continue
            allowed = {stem+".png": ("plateSha256", 16 << 20)}
            if data.get("hasMark"):
                allowed[stem+".mark.png"] = ("markSha256", 2 << 20)
            if name == path.name and all(re.fullmatch("[0-9a-f]{64}", data[k]) for k, _ in allowed.values()):
                return raw
            if name in allowed:
                field, limit = allowed[name]
                image = read_file(folder / name, limit)
                if hashlib.sha256(image).hexdigest() == data[field]:
                    return image
        except (OSError, ValueError, KeyError, TypeError):
            continue
    return None


class Origin(BaseHTTPRequestHandler):
    def do_GET(self):
        name = self.path[1:]
        payload = resolve(self.server.folder, name)
        if payload is None:
            self.send_error(404)
            return
        self.send_response(200)
        self.send_header("Content-Type", KINDS[name.rsplit(".", 1)[1]])
        self.send_header("Content-Length", str(len(payload)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(payload)


def server(root, port):
    http = ThreadingHTTPServer(("127.0.0.1", port), Origin)
    http.folder = root / "published"
    return http


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path)
    parser.add_argument("--port", type=int, default=8765)
    parser.add_argument("--renderer", type=Path, help="trusted local studio executable taking request.json and output.png")
    parser.add_argument("--once", action="store_true")
    args = parser.parse_args()
    renderer = args.renderer.resolve(strict=True) if args.renderer else None
    (args.root / "fixtures").mkdir(parents=True, exist_ok=True)
    scan(args.root, renderer)
    if args.once:
        return
    stop = threading.Event()

    def poll():
        while not stop.wait(60):
            scan(args.root, renderer)

    with server(args.root, args.port) as http:
        threading.Thread(target=poll, daemon=True).start()
        try:
            http.serve_forever()
        finally:
            stop.set()


if __name__ == "__main__":
    main()
