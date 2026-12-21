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
