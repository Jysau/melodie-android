"""Contrôle du paquet construit, sans connexion aux plateformes."""

import os
from pathlib import Path
import sys
import zipfile


def check(path):
    with zipfile.ZipFile(path) as apk:
        if apk.testzip():
            raise SystemExit("Une entrée de l’APK est corrompue.")
        names = set(apk.namelist())
        required = {
            "classes.dex",
            "AndroidManifest.xml",
            "assets/modules.zip",
            "assets/importer.py",
        }
        for abi in os.environ.get("ABIS", "arm64-v8a armeabi-v7a x86_64").split():
            required.add(f"assets/{abi}.zip")
            for lib in ("melodie", "mp3lame", "python", "qjs"):
                required.add(f"lib/{abi}/lib{lib}.so")
        if not required <= names:
            raise SystemExit(f"Éléments absents {sorted(required - names)}")
        if any(
            Path(n).name == "pass" or n.endswith((".p12", ".keystore", ".jks", ".mp3"))
            for n in names
        ):
            raise SystemExit("Un fichier privé se trouve dans le paquet.")
        if apk.read("assets/importer.py") != Path("assets/importer.py").read_bytes():
            raise SystemExit("Le fichier importer.py de l’APK est obsolète.")
        print("APK vérifié.")


if __name__ == "__main__":
    check(sys.argv[1])
