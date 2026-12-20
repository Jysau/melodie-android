"""Use independent readers to verify locally encoded audio, credits and cover."""

import json
from pathlib import Path
import subprocess
import sys


def output(*args):
    return subprocess.check_output(args)


def check(folder, cover):
    jpeg = Path(cover).read_bytes()
    for channels in (1, 2):
        path = Path(folder) / f"test{channels}.mp3"
        info = json.loads(output(
            "ffprobe", "-v", "error", "-show_format", "-show_streams", "-of", "json", path
        ))
        audio, = (s for s in info["streams"] if s["codec_type"] == "audio")
        image, = (s for s in info["streams"] if s["disposition"]["attached_pic"])
        if audio["codec_name"] != "mp3" or audio["channels"] != channels:
            raise ValueError(f"{path} / audio")
        if abs(float(info["format"]["duration"]) - 3) > 0.1:
            raise ValueError(f"{path} / duration")
        tags = info["format"]["tags"]
        for key, value in {
            "title": "Été à Paris 🎶", "artist": "Mélodie", "track": "2/3",
            "album": "Soleil", "date": "2026", "album_artist": "Artistes",
        }.items():
            if tags.get(key) != value:
                raise ValueError(f"{path} / {key} / {tags.get(key)!r}")
        restored = output(
            "ffmpeg", "-v", "error", "-i", path, "-map", f"0:{image['index']}",
            "-c", "copy", "-f", "image2pipe", "-"
        )
        if restored != jpeg:
            raise ValueError(f"{path} / cover")
        print(f"{path.name} OK — audio, six champs ID3 et pochette JPEG identique")


if __name__ == "__main__":
    check(*sys.argv[1:])
