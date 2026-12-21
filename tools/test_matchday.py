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
