"""Offline contract checks for the approved artwork worker."""
import time
import unittest
from matchday import LAYOUT, plan


def strip(key, colour):
    return {"id": key, "primary": colour, "season": "s1", "uniformReference": key + ".jpg",
            "branding": [{"name": key + " sponsor", "placement": "chest", "reference": key + ".svg"}]}


def side(key):
    return {"id": key, "name": key, "primary": strip(key, "#D00027"),
            "roster": [{"id": key + str(i), "season": "s1", "active": True,
                        "teamId": key, "role": "player"} for i in range(3)]}


class PosterJobs(unittest.TestCase):
    def test_visual_guide_and_separate_competition_credit(self):
        import json
        import tempfile
        from pathlib import Path
        from matchday_service import prepare
        from matchday_render import references
        self.fixture["styleReferences"] = {t: t+".jpg" for t in LAYOUT}
        self.fixture["competitionSponsors"] = ["Partner A", "Partner B"]
        for team in self.fixture["sides"]:
            for player in team["roster"]:
                player["reference"]=player["id"]+".png"
        with tempfile.TemporaryDirectory() as folder:
            for theme in LAYOUT:
                self.fixture["theme"]=theme
                _,_,meta,prompt,ratio=plan(self.fixture)
                job,_=prepare(Path(folder),self.fixture)
                spec=json.loads((job/"request.json").read_text())
                self.assertIn(theme+".jpg",[name for _,name in references(spec)])
                self.assertNotIn("Partner A",prompt)
                if theme=="MONOCHROME_FACEOFF":
                    self.assertEqual("Partner A • Partner B",meta["sponsorLine"])
                else:
                    self.assertNotIn("sponsorLine",meta)
                if theme=="EDITORIAL_CHESTERFIELD":
                    self.assertEqual((4,5),ratio)
                    self.assertIn("one sofa",prompt)
                    self.assertEqual([1,1],[len(x["subjects"]) for x in spec["sides"]])
        self.fixture["styleReferences"][theme]="../bad.png"
        with self.assertRaises(ValueError):
            plan(self.fixture)

    def setUp(self):
        now = int(time.time()*1000)
        self.a, self.b = side("left"), side("right")
        self.b["away"] = strip("alternate", "#DA291C")
        self.b["third"] = strip("third", "#1444DC")
        self.fixture = dict(sides=[self.a, self.b], season="s1", sport="football", id="17",
                            theme="EDITORIAL_CHESTERFIELD", start=now+3600000, verified=now-1000,
                            expires=now+7200000, venue="Arena", venueReference="arena.jpg")

    def test_all_styles_follow_the_selected_uniform(self):
        for theme in LAYOUT:
            self.fixture["theme"] = theme
            _, stem, meta, prompt, _ = plan(self.fixture)
            self.assertEqual(meta["awayKit"], "third")
            self.assertTrue(stem.endswith("_left_third"))
            self.assertIn("third sponsor", prompt)
            self.assertIn("third.svg", prompt)
            self.assertNotIn("alternate sponsor", prompt)
            self.assertNotIn("right sponsor", prompt)

    def test_missing_or_unverified_branding_fails_closed(self):
        for marks in (None, [], [{"name": "Unverified"}]):
            self.b["third"]["branding"] = marks
            with self.assertRaises(ValueError):
                plan(self.fixture)

    def test_scheduled_kit_and_active_player_only(self):
        self.b["scheduled"] = strip("scheduled", "#FFFFFF")
        self.b["roster"][0]["role"] = "manager"
        prompt = plan(self.fixture)[3]
        self.assertIn("scheduled sponsor", prompt)
        self.assertNotIn("third sponsor", prompt)
        self.assertNotIn("right0", prompt)

    def test_missing_season_and_expired_feed(self):
        self.b["third"]["season"] = "old"
        with self.assertRaises(ValueError):
            plan(self.fixture)
        self.b["third"]["season"] = "s1"
        self.fixture["expires"] = 1
        with self.assertRaises(ValueError):
            plan(self.fixture)

    def test_seated_pair_reuse_and_branding_change(self):
        import json
        import tempfile
        from pathlib import Path
        from PIL import Image
        from matchday_service import prepare, resolve, seated_keys

        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            seats = root / "seats"
            seats.mkdir()
            job, status = prepare(root, self.fixture)
            request = json.loads((job / "request.json").read_text())
            left, right = request["seats"]
            Image.new("RGB", (800, 2000), "red").save(seats / left)
            self.assertEqual("awaiting artwork", prepare(root, self.fixture)[1])
            Image.new("RGB", (800, 1999), "blue").save(seats / right)
            with self.assertRaises(ValueError):
                prepare(root, self.fixture)
            self.assertFalse((job / "art.png").exists())
            Image.new("RGB", (800, 2000), "blue").save(seats / right)
            _, status = prepare(root, self.fixture)
            self.assertIn("--approve ", status)
            self.assertIsNone(resolve(root / "published", request["index"] + ".json"))
            with Image.open(job / "art.png") as im:
                self.assertEqual((1600, 2000), im.size)
                self.assertEqual((255, 0, 0), im.getpixel((799, 1030)))
                self.assertEqual((0, 0, 255), im.getpixel((800, 1030)))
            self.fixture["id"] = "18"
            self.fixture["start"] += 40000
            self.assertEqual([left, right], seated_keys(self.fixture))
            self.assertIn("--approve ", prepare(root, self.fixture)[1])
            self.b["third"]["branding"][0]["reference"] = "new.svg"
            self.assertEqual(left, seated_keys(self.fixture)[0])
            self.assertNotEqual(right, seated_keys(self.fixture)[1])
            self.assertEqual("awaiting artwork", prepare(root, self.fixture)[1])

    def test_skip_stale_away_duplicate_and_inactive_records(self):
        from matchday import subjects
        self.b["away"].update(season="old", primary="#0000FF")
        self.fixture["theme"] = "DIAGONAL_SIX_SLICE"
        self.a["roster"][:0] = [dict(self.a["roster"][0], id="inactive", active="false"),
                                dict(self.a["roster"][0])]
        a, b = subjects(self.fixture)
        self.assertEqual(["left0","left1","left2"],[p["id"] for p in a["subjects"]])
        self.assertEqual("third",b["kit"]["id"])

    def test_sport_specific_subjects(self):
        for sport, role in (("f1","driver"), ("ufc","fighter")):
            self.fixture["sport"] = sport
            with self.assertRaises(ValueError):
                plan(self.fixture)
            for side_data in self.fixture["sides"]:
                side_data["roster"][0]["role"] = role
            self.assertIn(role, plan(self.fixture)[3])


class ArtworkOrigin(unittest.TestCase):
    def test_queue_and_live_http_delivery(self):
        import json
        import tempfile
        import threading
        import urllib.request
        from pathlib import Path
        from PIL import Image
        from matchday_service import prepare, server, resolve

        now = int(time.time()*1000)
        a, b = side("one"), side("two")
        b["primary"]["primary"] = "#0033DD"
        f = dict(sides=[a, b], season="s1", sport="football", id="99",
                 theme="EDITORIAL_CHESTERFIELD", start=now+1000, verified=now-1000, expires=now+120000)
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            folder = root / "published"
            job, state = prepare(root, f)
            self.assertEqual("awaiting artwork", state)
            request = json.loads((job / "request.json").read_text())
            manifest = request["index"]+".json"
            photo = request["stem"]+".png"
            renderer = root / "fake_renderer"
            renderer.write_text("#!/usr/bin/env python3\nimport sys\nfrom PIL import Image\n"
                                "Image.new('RGB',(1000,1250)).save(sys.argv[2])\n")
            renderer.chmod(0o700)
            self.assertIn("--approve ",prepare(root, f, renderer)[1])
            self.assertIsNone(resolve(folder,manifest))
            Image.new("RGBA", (100,100)).save(job / "emblem.png")
            _, state = prepare(root, f)
            self.assertIn("--approve ", state)
            self.assertIsNone(resolve(folder, manifest))
            (job / "approved.txt").write_text(state.split("--approve ")[1])
            self.assertEqual("published", prepare(root, f)[1])
            with server(root, 0) as http:
                worker = threading.Thread(target=http.serve_forever, daemon=True)
                worker.start()
                try:
                    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
                    url = "http://127.0.0.1:%d/" % http.server_port
                    for name in (manifest, photo, request["stem"]+".mark.png"):
                        with opener.open(url+name, timeout=3) as reply:
                            self.assertEqual(reply.read(), (folder/name).read_bytes())
                finally:
                    http.shutdown()
                    worker.join()
            for name in ("../studio/request.json", "approved.txt", "art.png", "../"+photo):
                self.assertIsNone(resolve(folder,name))
            b["scheduled"] = strip("newkit", "#FFFFFF")
            self.assertEqual("awaiting artwork", prepare(root, f)[1])
            self.assertIsNone(resolve(folder, manifest))
            self.assertIsNone(resolve(folder, photo))
            del b["scheduled"]
            self.assertEqual("published", prepare(root, f)[1])
            (folder/photo).write_bytes(b"changed")
            self.assertIsNone(resolve(folder,photo))
            data = json.loads((folder/manifest).read_text())
            data["expires"] = 1
            (folder/manifest).write_text(json.dumps(data))
            self.assertIsNone(resolve(folder,manifest))
            self.assertIsNone(resolve(folder,request["stem"]+".mark.png"))
            b["primary"]["branding"][0]["reference"] = "different.svg"
            self.assertNotEqual(job, prepare(root,f)[0])


class PhotoRenderer(unittest.TestCase):
    def test_multipart_selected_references_and_all_output_grids(self):
        from email.parser import BytesParser
        from email.policy import default
        import io
        import json
        from pathlib import Path
        import tempfile
        from PIL import Image
        from matchday_service import prepare
        from matchday_render import GRIDS, render

        case = PosterJobs()
        case.setUp()
        fixture = case.fixture
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            refs = root / "references"
            refs.mkdir()
            for team in fixture["sides"]:
                for player in team["roster"]:
                    player["reference"] = player["id"]+".png"
                    Image.new("RGB", (20,20)).save(refs/player["reference"])
            for kit in (case.a["primary"], case.b["third"]):
                kit["branding"][0]["reference"] = kit["id"]+"-brand.png"
                Image.new("RGB", (20,20)).save(refs/kit["uniformReference"])
                Image.new("RGB", (20,20)).save(refs/kit["branding"][0]["reference"])
            Image.new("RGB", (20,20)).save(refs/"arena.jpg")

            def fake(kind, body):
                message = BytesParser(policy=default).parsebytes(
                    ("Content-Type: "+kind+"\r\n\r\n").encode()+body)
                parts = list(message.iter_parts())
                fields = {x.get_param("name", header="content-disposition"): x.get_payload(decode=True)
                          for x in parts if not x.get_filename()}
                names = [x.get_filename() for x in parts if x.get_filename()]
                self.assertIn("third.jpg", names)
                self.assertNotIn("right.jpg", names)
                self.assertIn("left0.png", names)
                self.assertEqual("arena.jpg" in names, theme in ("STADIUM_RIVALRY","SPLIT_PANEL_CHIAROSCURO"))
                self.assertIn(b"Image 1 = left athlete 1", fields["prompt"])
                size = GRIDS[tuple(job["ratio"])]
                self.assertEqual(fields["size"], ("%dx%d" % size).encode())
                buf = io.BytesIO()
                Image.new("RGB",size).save(buf, format="PNG")
                return buf.getvalue()

            for theme in LAYOUT:
                fixture["theme"] = theme
                path, _ = prepare(root, fixture)
                job = json.loads((path/"request.json").read_text())
                render(job, refs, path/"art.png", fake)
                with Image.open(path/"art.png") as im:
                    w,h = job["ratio"]
                    self.assertEqual(im.width*h, im.height*w)
                self.assertIn("--approve", prepare(root,fixture)[1])
                self.assertFalse((root/"published").exists())
            job["sides"][0]["subjects"][0]["reference"] = "../private.png"
            with self.assertRaises(ValueError):
                render(job, refs, root/"rejected.png", fake)
