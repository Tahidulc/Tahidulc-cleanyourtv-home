"""Prepare art jobs and publish visually approved PNGs for both apps. See --help."""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import re
import time
from PIL import Image

LAYOUT = {
    "STADIUM_RIVALRY": "Portrait 883:1152 cinematic football poster. Dark charcoal negative space over upper 29%. Dim left/right kit-colour bokeh, actual floodlit host stadium, stands behind shoulders at 50-74% height, dark pitch below. Two giant back-to-back three-quarter upper-body portraits facing slightly out, looking back at camera. Natural dramatic skin lighting and split rim highlights. Heads start at 31%, eyes at 45%, faces near x=20% and 80%, shoulders overlap near x=50% y=73%, bodies bleed through bottom. Leave x=44-56% clear from y=33-61% for native crest stack. No graphic elements.",
    "SPLIT_PANEL_CHIAROSCURO": "Upper 70% five equal vertical columns. Two eye-aligned half faces in each outer pair of columns, bronze skin midtones, directional chiaroscuro, diagonal streaks, light film grain. Empty middle fifth. White mist near 69%, actual host venue floodlit night aerial below.",
    "SPLIT_GRUNGE_PROFILE": "Cracked concrete split down exact centre, distressed peeling seam. Huge back-to-back profiles flush to seam, left faces LEFT, right faces RIGHT. Deep shadows, intense corresponding kit duotone including hair, skin and collar. Visors and visible eyes on helmets.",
    "MONOCHROME_FACEOFF": "Inward-facing giant profiles on edges. Monochrome charcoal, burnt amber rim, torn edges. Two smaller supporting teammates behind flanking centre gap, or octagon haze only for combat. Leave central tenth clear for overlay, lower third dark, no spine drawn.",
    "NEON_ENERGY_BEAM": "Two intense torso action poses flanking luminous vertical blended centre beam, angled metallic bars in side colours. Clear dark upper and lower margins.",
    "BOKEH_TIERED_COLLAGE": "Dual colour stadium bokeh, three tiers of three stars per side, leads largest, two teammates receding each side, quiet lower third.",
    "DIAGONAL_SIX_SLICE": "Six angled editorial slices, three players per side on team-tinted grounds, crisp white diagonal dividers, quiet lower third.",
    "ARENA_SPOTLIGHT_DUEL": "Moody arena, duel of two full-body opposing stars, overhead volumetric spotlights, hazy court reflections, quiet top and bottom.",
    "EDITORIAL_CHESTERFIELD": "Weathered off-white plaster wall with hairline cracks. Upper 48% empty. Two athletes seated on tufted leather Chesterfield split exactly in half by kit colours. Realistic shadows and feet.",
}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def token(value):
    require(re.fullmatch(r"[A-Za-z0-9_-]+", str(value)), "invalid identifier")
    return str(value)


def rgb(kit):
    require(re.fullmatch(r"#[a-fA-F0-9]{6}", kit["primary"]), "bad kit colour")
    return bytes.fromhex(kit["primary"][1:])


def clash(home, away):
    a, b = rgb(home), rgb(away)
    r, g, blue = (x-y for x, y in zip(a, b))
    mean = (a[0]+b[0])/2
    return (2+mean/256)*r*r + 4*g*g + (3-mean/256)*blue*blue < 14400


def plan(f):
    season, sport, event = (token(f[k]) for k in ("season", "sport", "id"))
    theme = f["theme"]
    now = int(time.time()*1000)
    require(f["verified"] <= now < f["expires"] <= f["verified"]+86400000, "refresh provider snapshot")
    require(f["start"] > 0, "start must be a UTC epoch in milliseconds")
    left, right = f["sides"]
    home = left.get("scheduled") or left["primary"]
    away = right.get("scheduled") or right["primary"]
    if clash(home, away):
        away = next((kit for kit in (right.get("away"), right.get("third"))
                     if kit and not clash(home, kit)), None)
        require(away, "no verified contrasting strip")
    combat = sport in ("mma", "ufc", "fight", "boxing")
    n = 3 if theme in ("BOKEH_TIERED_COLLAGE", "DIAGONAL_SIX_SLICE") else (
        2 if theme in ("MONOCHROME_FACEOFF", "SPLIT_PANEL_CHIAROSCURO") and not combat else 1)
    desc = []
    for side, kit in ((left, home), (right, away)):
        require(kit["season"] == season, "stale strip")
        roster = [p for p in side["roster"] if p["active"] and p["season"] == season
                  and p["teamId"] == side["id"] and p["role"] in ("player", "driver", "fighter")]
        require(len({p["id"] for p in roster[:n]}) == n, "insufficient active athletes")
        desc.append(dict(side=side["name"], kit=kit, subjects=roster[:n]))
    if theme in ("SPLIT_PANEL_CHIAROSCURO", "STADIUM_RIVALRY"):
        require(f.get("venue") and f.get("venueReference"), "verified host venue image required")
    ratio = (883, 1152) if theme == "STADIUM_RIVALRY" else (
        (2, 3) if theme == "MONOCHROME_FACEOFF" else (4, 5))
    prompt = (f"Static {ratio[0]}:{ratio[1]} sports photograph, {season}. " + LAYOUT[theme]
              + " Use current season likenesses, hairstyles and uniform cuts from supplied references."
              + " NFL helmets with eyes visible. For motorsport grunge use outward-facing helmets."
              + " No lettering, numbers, marks, sponsors, crests, logos, trophies, badges, watermarks or UI anywhere."
              + " Respect these left and right references: " + json.dumps(desc, sort_keys=True, ensure_ascii=False))
    if theme in ("SPLIT_PANEL_CHIAROSCURO", "STADIUM_RIVALRY"):
        prompt += " Venue: " + f["venue"] + " " + f["venueReference"]
    meta = {k: f.get(k, "") for k in ("city", "venue", "round", "title", "start", "expires")}
    meta.update(season=season, left=left["name"], right=right["name"],
                homeKit=token(home["id"]), awayKit=token(away["id"]),
                home=home["primary"], away=away["primary"])
    index = f"{theme}_{sport}_{event}"
    stem = f"{season}_{index}_{meta['homeKit']}_{meta['awayKit']}"
    return index, stem, meta, prompt, ratio


def publish(f, out, png, mark, approval):
    index, stem, meta, prompt, ratio = plan(f)
    plate = png.read_bytes()
    badge = mark.read_bytes() if mark else None
    review = hashlib.sha256(prompt.encode() + plate)
    if badge is not None:
        review.update(hashlib.sha256(badge).digest())
    digest = review.hexdigest()
    if approval != digest:
        raise ValueError(f"Check the art, identity, kit and absence of text/logos. Then pass --approve {digest}")
    with Image.open(io.BytesIO(plate)) as im:
        require(im.format == "PNG" and im.width >= 1000 and im.height <= 8192, "PNG dimensions")
        require(im.width*ratio[1] == im.height*ratio[0], "wrong aspect ratio")
        im.verify()
    if badge is not None:
        with Image.open(io.BytesIO(badge)) as im:
            require(im.format == "PNG" and max(im.size) <= 8192, "invalid badge PNG")
            im.verify()
    out.mkdir(parents=True, exist_ok=True)
    for data, suffix in ((plate, ".png"), (badge, ".mark.png")):
        if data is not None:
            tmp = out / (stem + suffix + ".tmp")
            tmp.write_bytes(data)
            os.replace(tmp, out / (stem+suffix))
        else:
            (out / (stem+suffix)).unlink(missing_ok=True)
    meta["hasMark"] = badge is not None
    tmp = out / (index+".json.tmp")
    tmp.write_text(json.dumps(meta), encoding="utf8")
    os.replace(tmp, out / (index+".json"))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("fixture", type=Path, help="verified JSON, timestamps in UTC milliseconds")
    parser.add_argument("--out", type=Path, default=Path("matchday"))
    parser.add_argument("--png", type=Path, help="approved text-free plate from an external studio")
    parser.add_argument("--mark", type=Path, help="separate competition badge PNG")
    parser.add_argument("--approve", help="review digest for this exact art and prompt")
    args = parser.parse_args()
    fixture = json.loads(args.fixture.read_text(encoding="utf8"))
    if args.png:
        publish(fixture, args.out, args.png, args.mark, args.approve)
    else:
        print(plan(fixture)[3])
