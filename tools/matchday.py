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
    "SPLIT_PANEL_CHIAROSCURO": "Upper 70% five equal vertical columns. Two eye-aligned half faces in each outer pair of columns, bronze skin midtones, directional chiaroscuro, diagonal streaks, light film grain. Empty middle fifth. Eyes align at 24% height, shoulders through 65%. White mist near 69%, actual host venue floodlit night aerial at 75-100%, dark bottom margin for labels.",
    "SPLIT_GRUNGE_PROFILE": "Cracked concrete split down exact centre, distressed peeling seam. Huge back-to-back profiles flush to seam, left faces LEFT, right faces RIGHT. Deep shadows, intense corresponding kit duotone including hair, skin and collar. Eyes level at 40%, hair starts near 14%, necks meet the seam, mouths near 54%. Leave the central lockup and footer to the app. Visors and visible eyes on helmets.",
    "MONOCHROME_FACEOFF": "Inward-facing giant profiles on edges. Monochrome charcoal, burnt amber rim, torn edges. Two smaller supporting teammates behind flanking centre gap, or octagon haze only for combat. Leave central tenth clear for overlay, eyes at 26%, noses terminate at x36% and x64%, supporting heads begin at y45%, lower third dark, no spine drawn.",
    "NEON_ENERGY_BEAM": "Two intense torso action poses flanking luminous vertical blended centre beam, angled metallic bars in side colours. Clear dark upper and lower margins.",
    "BOKEH_TIERED_COLLAGE": "Dual colour stadium bokeh, three tiers of three stars per side, leads largest, two teammates receding each side, quiet lower third.",
    "DIAGONAL_SIX_SLICE": "Single 4:5 editorial collage. Distressed off-white paper, subtle halftone and angled speed lines. White dividing seam rises from left y69% to right y31%. Above the seam the three home players have face centres (22%,20%), (46%,21%), (62%,11%), the largest shouting on the left. Below it the away trio have face centres (77%,34%), (44%,59%), (27%,65%), largest celebrating on the right. Two white down-right sloping dividers per side pass BEHIND heads and hands. Leave upper corners and bottom right clear for crests, fade the lower left to ivory paper at 91% height for the fixture block.",
    "ARENA_SPOTLIGHT_DUEL": "Moody arena, duel of two full-body opposing stars, overhead volumetric spotlights, hazy court reflections, quiet top and bottom.",
    "EDITORIAL_CHESTERFIELD": "Weathered off-white plaster wall with hairline cracks. Exactly ONE 4:5 poster, one continuous room, one sofa, two people. Never a triptych, contact sheet, or split into separate cards. Use just one pairing even when the style guide compares several. Upper 49% empty, heads begin at 51%, shoe soles at 92%, centre seam x50%, seat arms at x4% and x96%. Two athletes seated on tufted leather Chesterfield split exactly in half by kit colours. Realistic shadows and feet.",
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


def check_branding(kit, combat):
    # Attached to each strip rather than to a club. Switching to the third
    # strip can change sponsor, colourway, sleeve patches and manufacturer.
    reference = kit.get("uniformReference")
    require(isinstance(reference, str) and reference.strip(), "verified uniform or equipment reference required")
    marks = kit.get("branding")
    require(isinstance(marks, list), "supply the verified visible branding list")
    require(marks or combat or kit.get("unbranded") is True, "missing uniform branding")
    for mark in marks:
        require(isinstance(mark, dict) and all(isinstance(mark.get(k), str) and mark[k].strip()
                for k in ("name", "placement", "reference")), "each mark needs name, placement and reference")


def subjects(f):
    season, sport, theme = token(f["season"]), token(f["sport"]), f["theme"]
    left, right = f["sides"]
    home = left.get("scheduled") or left["primary"]
    away = right.get("scheduled") or right["primary"]
    if clash(home, away):
        away = next((kit for kit in (right.get("away"), right.get("third"))
                     if kit and kit.get("season") == season and not clash(home, kit)), None)
        require(away, "no verified contrasting strip")
    combat = sport in ("mma", "ufc", "fight", "boxing")
    n = 3 if theme in ("BOKEH_TIERED_COLLAGE", "DIAGONAL_SIX_SLICE") else (
        2 if theme in ("MONOCHROME_FACEOFF", "SPLIT_PANEL_CHIAROSCURO") and not combat else 1)
    desc = []
    for side, kit in ((left, home), (right, away)):
        require(kit["season"] == season, "stale strip")
        check_branding(kit, combat)
        role = "fighter" if combat else "driver" if sport in ("f1", "motogp", "motorsport") else "player"
        roster = {}
        for person in side["roster"]:
            if (person.get("active") is True and person.get("season") == season and
                    person.get("teamId") == side["id"] and person.get("role") == role):
                roster.setdefault(token(person["id"]), person)
        require(len(roster) >= n, "insufficient active athletes")
        desc.append(dict(side=side["name"], kit=kit, subjects=list(roster.values())[:n]))
    return desc


def plan(f):
    season, sport, event = (token(f[k]) for k in ("season", "sport", "id"))
    theme = f["theme"]
    now = int(time.time()*1000)
    require(f["verified"] <= now < f["expires"] <= f["verified"]+86400000, "refresh provider snapshot")
    require(f["start"] > 0, "start must be a UTC epoch in milliseconds")
    desc = subjects(f)
    left, right = f["sides"]
    home, away = (entry["kit"] for entry in desc)
    if theme in ("SPLIT_PANEL_CHIAROSCURO", "STADIUM_RIVALRY"):
        require(f.get("venue") and f.get("venueReference"), "verified host venue image required")
    ratio = (883, 1152) if theme == "STADIUM_RIVALRY" else (
        (2, 3) if theme == "MONOCHROME_FACEOFF" else (4, 5))
    prompt = (f"Static {ratio[0]}:{ratio[1]} sports photograph, {season}. " + LAYOUT[theme]
              + " Use current season likenesses, hairstyles and uniform cuts from supplied references."
              + " NFL helmets with eyes visible. For motorsport grunge use outward-facing helmets."
              + " Match each selected uniformReference exactly. Reproduce every visible original team crest,"
              + " kit maker, shirt and sleeve sponsor, league patch, player name, number, helmet or race-suit"
              + " partner from that side's verified branding and subject references at its real placement."
              + " Preserve letterforms, proportions, colourway, fabric folds, lighting and occlusion."
              + " Grade the marks with the garment. Never move hidden logos into view or invent sponsors."
              + " Bare skin stays unbranded. No floating sponsor credits, corner graphics, watermarks,"
              + " competition lockups, broadcaster overlays, scores, dates, fixture titles or UI."
              + " Respect these left and right references: " + json.dumps(desc, sort_keys=True, ensure_ascii=False))
    if theme in ("SPLIT_PANEL_CHIAROSCURO", "STADIUM_RIVALRY"):
        prompt += " Venue: " + f["venue"] + " " + f["venueReference"]
    guides = f.get("styleReferences", {})
    require(isinstance(guides, dict), "expected styleReferences object")
    style = guides.get(theme)
    if style:
        require(isinstance(style,str) and re.fullmatch(r"[A-Za-z0-9_-][A-Za-z0-9_.-]{0,140}\.(png|jpg|jpeg|webp)",style), "invalid style reference")
        prompt += (" Layout guide " + style + " controls lighting, framing, pose and negative space only. "
                   "Replace every pictured subject, kit and venue using the selected fixture inputs. "
                   "Do not reproduce the guide's lettering, free-standing emblems, central graphics, "
                   "scores, captions or channel badges. Render exactly one full-bleed artwork plate.")
    credits = f.get("competitionSponsors", []) if theme=="MONOCHROME_FACEOFF" else []
    require(isinstance(credits,list) and len(credits)<=4 and all(
        isinstance(x,str) and x.isprintable() and 0<len(x.strip())<=40 for x in credits),
        "expected a verified list of competition sponsors")
    meta = {k: f.get(k, "") for k in ("city", "venue", "round", "title", "start", "expires")}
    if credits:
        meta["sponsorLine"] = " • ".join(dict.fromkeys(x.strip() for x in credits))
    meta.update(season=season, left=left["name"], right=right["name"],
                homeKit=token(home["id"]), awayKit=token(away["id"]),
                home=home["primary"], away=away["primary"])
    index = f"{theme}_{sport}_{event}"
    stem = f"{season}_{index}_{meta['homeKit']}_{meta['awayKit']}"
    return index, stem, meta, prompt, ratio


def publish(f, out, png, mark, approval, *, job_id=None):
    index, stem, meta, prompt, ratio = plan(f)
    plate = png.read_bytes()
    badge = mark.read_bytes() if mark else None
    # A review covers a particular fixture, kit, artwork and competition mark.
    review = hashlib.sha256(json.dumps([index, stem, meta["start"], prompt],
                                      ensure_ascii=False).encode() + plate)
    if badge is not None:
        review.update(hashlib.sha256(badge).digest())
    digest = review.hexdigest()
    if approval != digest:
        raise ValueError(f"Compare every visible sponsor, crest, number and patch with both selected kit references. Reject misspellings, missing marks and baked-in overlays. Then pass --approve {digest}")
    require(len(plate) <= 16 << 20 and (badge is None or len(badge) <= 2 << 20), "asset exceeds app download limit")
    with Image.open(io.BytesIO(plate)) as im:
        require(im.format == "PNG" and im.width >= 1000 and im.height <= 8192, "PNG dimensions")
        require(abs(im.width*ratio[1] - im.height*ratio[0]) < 2*ratio[0], "wrong aspect ratio")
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
    if job_id:
        meta["job"] = job_id
    meta["hasMark"] = badge is not None
    meta["plateSha256"] = hashlib.sha256(plate).hexdigest()
    if badge:
        meta["markSha256"] = hashlib.sha256(badge).hexdigest()
    tmp = out / (index+".json.tmp")
    tmp.write_text(json.dumps(meta), encoding="utf8")
    os.replace(tmp, out / (index+".json"))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("fixture", type=Path, help="verified JSON, timestamps in UTC milliseconds")
    parser.add_argument("--out", type=Path, default=Path("matchday"))
    parser.add_argument("--png", type=Path, help="approved branded athlete photo without UI overlays")
    parser.add_argument("--mark", type=Path, help="separate competition badge PNG")
    parser.add_argument("--approve", help="review digest for this exact art and prompt")
    args = parser.parse_args()
    fixture = json.loads(args.fixture.read_text(encoding="utf8"))
    if args.png:
        publish(fixture, args.out, args.png, args.mark, args.approve)
    else:
        print(plan(fixture)[3])
