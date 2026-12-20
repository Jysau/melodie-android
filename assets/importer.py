"""One URL per process. Wait for each local MP3 before reusing storage."""

import sys
import re
import time
import json
from urllib.parse import urlsplit, parse_qs, urlencode
from pathlib import Path
import yt_dlp

MAX = 512 * 1024**2
YT = {
    "www.youtube.com",
    "youtube.com",
    "youtu.be",
    "m.youtube.com",
    "music.youtube.com",
}
SC = {
    "soundcloud.com",
    "m.soundcloud.com",
    "www.soundcloud.com",
    "on.soundcloud.com",
    "snd.sc",
}
SHORT = {"on.soundcloud.com", "snd.sc"}


def emit(event, **args):
    print(
        "MELO " + json.dumps(dict(event=event, **args), ensure_ascii=True), flush=True
    )


def clean(text):
    return " ".join(str(text or "").replace("\0", "").split())[:300]


def resolve(url, choice, y):
    p = urlsplit(url)
    if (
        p.scheme != "https"
        or p.netloc.lower() not in YT | SC
        or len(url) > 4096
        or "\\" in url
    ):
        raise ValueError("link")
    if p.hostname in SHORT:
        with y.urlopen(url) as r:
            p = urlsplit(r.url)
        if p.scheme != "https" or p.netloc.lower() not in SC - SHORT:
            raise ValueError("link")
    if p.hostname in SC:
        if not re.fullmatch(r"/[^/]+/(?:sets/[^/]+|[^/]+)(?:/s-[\w-]+)?/?", p.path):
            raise ValueError("link")
        return "https://soundcloud.com" + p.path
    q = parse_qs(p.query)
    video = (q.get("v") or [""])[0]
    playlist = (q.get("list") or [""])[0]
    path = p.path.strip("/").split("/")
    if p.hostname == "youtu.be":
        video = path[0]
    elif path[0] in ("shorts", "embed", "live", "v") and len(path) > 1:
        video = path[1]
    if playlist and (choice == "list" or not video):
        if not re.fullmatch(r"[\w-]{2,160}", playlist):
            raise ValueError("link")
        return "https://www.youtube.com/playlist?" + urlencode({"list": playlist})
    if not re.fullmatch("[a-zA-Z0-9_-]{11}", video):
        raise ValueError("link")
    return "https://www.youtube.com/watch?v=" + video


# Corrections confirmées, identifiées par plateforme et identifiant de piste.
CREDITS = {("soundcloud", "2390645754"): ("Bérizien", "75x9 feat Jaurès")}


def identify(info):
    correction = CREDITS.get(
        (info.get("extractor"), str(info.get("id")).split(":")[-1])
    )
    if correction:
        return (*correction, "confirmé")
    raw = clean(info.get("title"))
    track = clean(info.get("track"))
    if track == raw:
        track = ""
    artists = info.get("artists")
    artist = clean(info.get("artist"))
    if not artist and isinstance(artists, list):
        artist = clean(", ".join(a for a in artists if isinstance(a, str)))
    source = "crédits" if artist else ""
    if not artist:
        credit = re.search(
            r"(?im)^\s*(?:artiste?s?|interpr[eè]tes?|performed by|interprété par)\s*[:：]\s*([^\n\r]{1,140})",
            str(info.get("description") or ""),
        )
        if credit and "http" not in credit.group(1).lower():
            artist = clean(credit.group(1))
            source = "description"
    label = track or raw
    split = re.split(r"\s+[-–—|]\s+|\s*[–—]\s*", raw, maxsplit=1)
    if len(split) == 2 and all(split):
        left, right = map(clean, split)
        if artist:
            if right.casefold() == artist.casefold():
                label = track or left
            elif left.casefold() == artist.casefold():
                label = track or right
            elif left.casefold().startswith(artist.casefold() + " ") and re.search(
                r"(?i)\b(feat|ft|avec|x)\b", left
            ):
                artist = left
                label = track or right
        elif right.casefold() in {
            clean(info.get("uploader")).casefold(),
            clean(info.get("channel")).casefold(),
        }:
            label = track or raw
        elif len(left) <= 130 and not re.search(
            r"(?i)^(?:lyrics|paroles|clip officiel|official video|audio|prod\.?|remix|https?://)",
            left,
        ):
            artist = left
            label = track or right
            source = "titre"
    if not artist:
        by = re.fullmatch(r"(.+?)\s+(?:par|by)\s+([^|]{1,100})", raw, flags=re.I)
        if by:
            label = track or clean(by.group(1))
            artist = clean(by.group(2))
            source = "titre"
    if artist:
        label = re.sub(
            r"^" + re.escape(artist) + r"\s*[-–—|]\s*", "", label, flags=re.I
        )
    feat = re.fullmatch(r"(.+?)\s+(?:ft|feat|featuring)\.?\s+(.+)", artist, flags=re.I)
    if feat:
        artist = feat.group(1).strip()
        if feat.group(2).casefold() not in label.casefold():
            label += " feat " + feat.group(2)
    return artist, clean(label) or raw or "Sans titre", source


def metadata(info, album, index, total):
    artist, title, source = identify(info)
    name = clean((album or {}).get("title") or info.get("album"))
    year = clean(
        info.get("release_year") or info.get("release_date") or info.get("upload_date")
    )[:4]
    return dict(
        title=title,
        tag_title=title
        if not artist or source == "confirmé"
        else artist + " — " + title,
        artist=artist,
        album=name,
        author="",
        credit=source,
        year=year if year.isdigit() else "",
        number=f"{index}/{total}"
        if album is not None
        else clean(info.get("track_number")),
        index=index,
        total=total,
        collection=album is not None,
    )


def get_art(y, info, album):
    choices = []
    for src in (info, album or {}):
        options = list(reversed(src.get("thumbnails") or []))
        if (src.get("extractor") or "").startswith("soundcloud"):
            options.sort(
                key=lambda i: 0
                if i.get("id") in ("t500x500", "large", "t1080x1080")
                and (i.get("width") or 0) >= 500
                else 1
            )
        if not options and src.get("thumbnail"):
            options = [{"url": src["thumbnail"]}]
        for obj in options:
            url = obj.get("url") or ""
            if url not in choices and url.startswith("https://"):
                choices.append(url)
        if (
            src is info
            and info.get("extractor") == "youtube"
            and re.fullmatch(r"[\w-]{11}", info.get("id", ""))
        ):
            choices.insert(
                min(2, len(choices)),
                f"https://i.ytimg.com/vi/{info['id']}/hqdefault.jpg",
            )
    for url in choices[:8]:
        try:
            p = urlsplit(url)
            if not any(
                p.hostname == h or p.hostname.endswith("." + h)
                for h in (
                    "ytimg.com",
                    "sndcdn.com",
                    "googleusercontent.com",
                    "ggpht.com",
                    "youtube.com",
                    "soundcloud.com",
                )
            ):
                continue
            with y.urlopen(url) as r:
                body = r.read(8 * 1024**2 + 1)
            if 128 < len(body) <= 8 * 1024**2 and body.startswith(
                (b"\xff\xd8\xff", b"\x89PNG", b"RIFF")
            ):
                Path("art").write_bytes(body)
                return True
        except Exception:
            pass
    return False


def reason(exc):
    s = str(exc).lower()
    if "size" in s or "large" in s:
        return "Fichier trop volumineux"
    if "live" in s:
        return "Diffusion en direct"
    if "private" in s or "sign in" in s or "login" in s or "403" in s:
        return "Accès refusé par la plateforme"
    if "link" == s:
        return "Lien non reconnu"
    if "preview" in s or "drm" in s:
        return "Piste complète indisponible"
    if "network" in s or "timed out" in s or "ssl" in s:
        return "Connexion impossible"
    return "Média indisponible ou lien non pris en charge"


class Logger:
    def debug(self, *a, **kw):
        pass

    warning = error = debug


def options(qjs):
    last = [0]

    def progress(d):
        n = d.get("downloaded_bytes") or 0
        if n > MAX:
            raise ValueError("size")
        if time.monotonic() - last[0] < 0.45:
            return
        last[0] = time.monotonic()
        size = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
        emit("progress", percent=min(99, int(100 * n / size)) if size else -1)

    return dict(
        quiet=True,
        logger=Logger(),
        noprogress=True,
        cachedir=False,
        js_runtimes={"quickjs": {"path": qjs}} if qjs else {},
        noplaylist=False,
        extract_flat="in_playlist",
        skip_playlist_after_errors=10,
        allowed_extractors=[
            "youtube",
            "youtube:tab",
            "youtube:playlist",
            "soundcloud",
            "soundcloud:set",
            "soundcloud:playlist",
        ],
        retries=2,
        extractor_retries=1,
        fragment_retries=2,
        socket_timeout=18,
        concurrent_fragment_downloads=3,
        skip_unavailable_fragments=False,
        fixup="never",
        overwrites=True,
        continuedl=False,
        max_filesize=MAX,
        updatetime=False,
        progress_hooks=[progress],
        format="ba[ext=m4a]/ba[ext=mp3]/ba[ext=webm]/b[ext=mp4]/ba/b",
        outtmpl="source.%(ext)s",
    )


def cleanup():
    for path in [Path("art"), Path("track"), *Path(".").glob("source.*")]:
        if path.is_file():
            path.unlink()


def run(y, url, choice):
    url = resolve(url, choice, y)
    root = y.extract_info(url, download=False)
    if not root:
        raise ValueError("missing")
    album = root if root.get("_type") in ("playlist", "multi_video") else None
    rows = list(root.get("entries") or []) if album else [root]
    if not rows:
        raise ValueError("empty")
    count = len(rows)
    emit("list", name=clean(root.get("title")), count=count)
    for i, entry in enumerate(rows, 1):
        cleanup()
        title = clean((entry or {}).get("title")) or f"Piste {i}"
        emit("item", title=title, index=i, total=count)
        try:
            if not entry:
                raise ValueError("missing")
            if album:
                if entry.get("ie_key") not in ("Youtube", "Soundcloud", None):
                    raise ValueError("link")
                info = y.process_ie_result(dict(entry), download=False)
            else:
                info = root
            if (
                not info
                or info.get("_type") not in (None, "video")
                or info.get("extractor") not in ("youtube", "soundcloud")
            ):
                raise ValueError("missing")
            if info.get("is_live") or info.get("live_status") in (
                "is_live",
                "is_upcoming",
            ):
                raise ValueError("live")
            if "preview" in str(info.get("format_id")) or info.get("has_drm"):
                raise ValueError("preview")
            if (info.get("filesize") or 0) > MAX:
                raise ValueError("size")
            fields = metadata(info, album, i, count)
            title = fields["title"]
            emit("item", title=title, index=i, total=count)
            job = dict(info)
            y.process_info(job)
            f = Path(job.get("filepath") or y.prepare_filename(job))
            if not f.is_file() or f.stat().st_size == 0 or f.stat().st_size > MAX:
                raise ValueError("size")
            f.replace("track")
            emit("picture")
            ok = get_art(y, info, album)
            emit("ready", art=ok, **fields)
            if sys.stdin.readline().strip() != "next":
                return
        except (BrokenPipeError, KeyboardInterrupt):
            raise
        except Exception as e:
            emit("skip", title=title, reason=reason(e))
        finally:
            cleanup()
    emit("end")


if __name__ == "__main__":
    try:
        with yt_dlp.YoutubeDL(options(sys.argv[3])) as y:
            run(y, sys.argv[1], sys.argv[2])
    except Exception as e:
        emit("error", reason=reason(e))
