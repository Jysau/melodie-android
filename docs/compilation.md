# Compiler et tester Mélodie

## Outils

La compilation cible Linux x86-64 avec Bash, JDK 21, Python 3.12, FFmpeg (dont FFprobe), curl, OpenSSL, Rust 1.90.0 et les outils Android. Les tests natifs sur l’ordinateur utilisent la bibliothèque de développement LAME. Sur Ubuntu, le paquet s’appelle `libmp3lame-dev`.

Adapte le chemin du SDK Android à ton installation. Le gestionnaire Android `sdkmanager` doit être installé.

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.2.12479018"
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install \
  "platforms;android-35" "build-tools;35.0.0" "ndk;27.2.12479018"
rustup toolchain install 1.90.0 --profile minimal
rustup override set 1.90.0
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
```

## Vérifications

Depuis la racine du dépôt, exécute la commande suivante.

```bash
bash scripts/verify.sh
```

Le premier lancement télécharge les dépendances depuis Maven Central, PyPI et crates.io. Le script `prepare.py` vérifie les empreintes des archives indiquées dans `sources.json`. Cargo utilise le fichier de verrouillage du moteur. La compilation se fait directement avec les outils Android, sans Gradle.

Pour produire uniquement l’APK, utilise `bash build.sh`. Pour une seule architecture, utilise par exemple `ABIS=arm64-v8a bash build.sh`. Après avoir construit le paquet, tu peux relancer les tests séparément.

```bash
cargo test --manifest-path engine/Cargo.toml --locked
PYTHONDONTWRITEBYTECODE=1 PYTHONPATH=out/modules.zip python3 tests/imports.py -v
python3 scripts/check_package.py Melodie.apk
```

Le script produit une image de test locale avec FFmpeg, puis vérifie deux MP3 synthétiques avec FFprobe. Il compare les six champs ID3 et les octets de la pochette extraite à ceux du JPEG initial. La variable `TEST_COVER` permet de choisir un JPEG local en fournissant un chemin absolu.

Les tests couvrent les cadres ID3, les deux modes audio, les liens, l’attribution des titres et le cas d’une piste privée au milieu d’une liste. Pour un essai sur appareil, utilise un titre autorisé avec pochette et une playlist courte. Contrôle le dossier de destination, la numérotation et les champs dans un autre lecteur, puis vérifie la correction des crédits depuis le menu **•••**.

Consulte aussi les [essais sur appareil](verification.md).

## Signature et mises à jour

La clé locale se trouve dans `out/identity.p12` et son mot de passe dans `out/pass`. Garde une sauvegarde privée de ces deux fichiers si tu souhaites signer tes prochaines mises à jour. Le dossier `out/` est exclu de Git. Ne le supprime pas sans avoir sauvegardé la clé.

Chaque exécution hébergée de GitHub Actions génère sa propre signature temporaire. Son APK est destiné aux essais. Pour mettre à jour une application déjà installée, il faut la clé de la version installée et un code de version adapté.

## Dépendances

Les modules Python sont fournis par [yt-dlp](https://github.com/yt-dlp/yt-dlp), [yt-dlp-ejs](https://github.com/yt-dlp/ejs) et [certifi](https://github.com/certifi/python-certifi). Les paquets de [youtubedl-android](https://github.com/yausername/youtubedl-android) fournissent les exécutables Python, QuickJS et la bibliothèque dynamique [LAME](https://lame.sourceforge.io/). Seule la bibliothèque LAME est extraite du paquet FFmpeg.

Les autres composants incluent [CPython](https://github.com/python/cpython/tree/3.12), [QuickJS](https://bellard.org/quickjs/), [OpenSSL](https://github.com/openssl/openssl) et [PyCryptodome](https://github.com/Legrandin/pycryptodome). Pour mettre à jour les modules embarqués, actualise les empreintes dans `sources.json`, renouvelle les archives de `dependencies/` et change le nom de dossier `runtime1` dans `src/RuntimeFiles.java` pour redéployer les fichiers sur téléphone.
