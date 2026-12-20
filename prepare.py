"""Reproducible inputs for the private Android runtime."""

from pathlib import Path
import io, hashlib, zipfile, subprocess, sys, json, tempfile

D = Path("dependencies")
D.mkdir(exist_ok=True)


def fetch(name, url, sha):
    p = D / name
    def verify(path):
        with path.open("rb") as stream:
            digest = hashlib.file_digest(stream, "sha256").hexdigest()
        if digest != sha:
            raise ValueError(f"Empreinte invalide {name}")

    if p.exists():
        verify(p)
    else:
        # Keep a partial download out of the verified dependency cache.
        with tempfile.TemporaryDirectory(dir=D) as tmp:
            candidate = Path(tmp) / name
            subprocess.run(
                ["curl", "-fsSL", "--retry", "2", url, "-o", str(candidate)], check=True
            )
            verify(candidate)
            candidate.replace(p)
    return zipfile.ZipFile(p)


library, ff, *wheels = [fetch(*s) for s in json.loads(Path("sources.json").read_text())]
out = Path("out")
out.mkdir(exist_ok=True)
with zipfile.ZipFile(out / "modules.zip", "w", zipfile.ZIP_DEFLATED) as z:
    for wheel in wheels:
        for key in wheel.namelist():
            if not key.endswith("/"):
                z.writestr(key, wheel.read(key))
                if key.lower().endswith("/license"):
                    (Path("mentions") / (key.split("-")[0] + ".txt")).write_bytes(
                        wheel.read(key)
                    )
for abi in sys.argv[1:]:
    target = out / "lib" / abi
    target.mkdir(parents=True, exist_ok=True)
    for name in ["libpython.so", "libqjs.so"]:
        (target / name).write_bytes(library.read("jni/" + abi + "/" + name))
    lame = zipfile.ZipFile(io.BytesIO(ff.read("jni/" + abi + "/libffmpeg.zip.so")))
    (target / "libmp3lame.so").write_bytes(lame.read("usr/lib/libmp3lame.so"))
    dep = zipfile.ZipFile(io.BytesIO(library.read("jni/" + abi + "/libpython.zip.so")))
    with zipfile.ZipFile(out / (abi + ".zip"), "w", zipfile.ZIP_DEFLATED) as z:
        for i in dep.infolist():
            name = i.filename
            if (
                i.is_dir()
                or "site-packages/mutagen" in name
                or "/quickjs/" in name
                or "lib-dynload/_test" in name
            ):
                continue
            if any(
                k in name
                for k in [
                    "readline",
                    "libhistory",
                    "gdbm",
                    "libmenu",
                    "libpanel",
                    "libform",
                    "ncurses",
                    "libcurses",
                    "libtermcap",
                    "libtic.",
                    "libtinfo",
                ]
            ):
                continue
            data = dep.read(i)
            if (i.external_attr >> 16) & 0o170000 == 0o120000:
                if not name.endswith((".so.1", ".so.0", ".so.5", ".so.1.0")):
                    continue
                data = dep.read(str(Path(name).parent / data.decode()))
            z.writestr(name, data)
