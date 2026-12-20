"""Offline regression tests for attribution, URLs, artwork and playlist order."""

import json, io, os, sys, tempfile, unittest
from pathlib import Path
from unittest.mock import patch

root = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(root / "assets"))
import importer as w


class FakeYDL:
    def extract_info(self, url, download=False):
        return {
            "title": "Mon album",
            "_type": "playlist",
            "uploader": "Compte",
            "entries": [
                {
                    "id": str(i),
                    "ie_key": "Youtube",
                    "title": f"Artiste {i} - Chanson",
                    "extractor": "youtube",
                    "uploader": "Autre personne",
                    "thumbnail": "https://i.ytimg.com/cover.jpg",
                }
                for i in [1, 2, 3]
            ],
        }

    def process_ie_result(self, entry, download=False):
        if entry["id"] == "2":
            raise ValueError("private")
        return entry

    def process_info(self, job):
        path = Path("source.m4a")
        assert not path.exists()
        path.write_bytes(b"demo")
        job["filepath"] = str(path)

    def urlopen(self, url):
        return io.BytesIO(b"\xff\xd8\xff" + bytes(250))


class Cases(unittest.TestCase):
    def test_credit(self):
        song = dict(
            title="Jaures 75x9 ( Berizien )",
            id="2390645754",
            extractor="soundcloud",
            uploader="troprelou75",
        )
        tagged = w.metadata(song, None, 1, 1)
        self.assertEqual(
            (tagged["artist"], tagged["tag_title"]), ("Bérizien", "75x9 feat Jaurès")
        )
        self.assertNotIn("troprelou75", json.dumps(tagged))

    def test_no_uploader(self):
        for network in ["youtube", "soundcloud"]:
            info = {
                "uploader": "Le diffuseur",
                "creator": "Web TV",
                "title": "Étoile",
                "extractor": network,
            }
            self.assertEqual(w.identify(info)[0], "")
            info.update(artist="Élise")
            self.assertEqual(w.identify(info)[:2], ("Élise", "Étoile"))
            info.update(title="Élise ft. Alex - Étoile")
            self.assertEqual(w.identify(info)[:2], ("Élise", "Étoile feat Alex"))

    def test_channel(self):
        self.assertEqual(
            w.identify({"title": "Interview - Média", "channel": "Média"})[0], ""
        )

    def test_split(self):
        meta = w.metadata(
            {"title": "A — B", "track": "A — B", "uploader": "C"}, None, 1, 1
        )
        self.assertEqual(
            (meta["artist"], meta["title"], meta["tag_title"]), ("A", "B", "A — B")
        )
        self.assertEqual(
            w.identify({"title": "B", "description": "Artiste : A"})[:2], ("A", "B")
        )

    def test_link(self):
        u = "https://youtu.be/abcd1234XYZ?list=PLabc"
        self.assertEqual(
            w.resolve(u, "one", None), "https://www.youtube.com/watch?v=abcd1234XYZ"
        )
        self.assertEqual(
            w.resolve(u, "list", None), "https://www.youtube.com/playlist?list=PLabc"
        )
        self.assertEqual(
            w.resolve("https://soundcloud.com/a/sets/b?ref=123", "one", None),
            "https://soundcloud.com/a/sets/b",
        )
        for link in [
            "https://youtube.com@bad.org/watch?v=abcd1234XYZ",
            "https://tiktok.com/x",
            "https://youtube.com.evil.org/abc",
        ]:
            self.assertRaises(ValueError, w.resolve, link, "one", None)

    def test_playlist(self):
        old = Path.cwd()
        with tempfile.TemporaryDirectory() as d:
            try:
                os.chdir(d)
                events = []

                def observe(op, **kw):
                    if op == "ready":
                        self.assertTrue(
                            Path("track").is_file() and Path("art").is_file()
                        )
                    events.append((op, kw))

                with (
                    patch.object(w, "emit", observe),
                    patch.object(sys, "stdin", io.StringIO("next\nnext\n")),
                ):
                    w.run(FakeYDL(), "https://youtube.com/playlist?list=PLtest", "list")
                self.assertEqual(
                    [o["number"] for k, o in events if k == "ready"], ["1/3", "3/3"]
                )
                self.assertEqual(sum(k == "skip" for k, _ in events), 1)
                self.assertEqual(events[-1][0], "end")
                self.assertFalse(Path("track").exists())
            finally:
                os.chdir(old)


if __name__ == "__main__":
    unittest.main()
