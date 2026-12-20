<p align="center"><img src="docs/icon.svg" width="94" alt="Icône de Mélodie"></p>

# Mélodie pour Android

Transforme un lien SoundCloud ou YouTube en MP3 avec sa pochette. Pour une playlist, Mélodie crée un fichier par morceau, dans l’ordre de la liste. L’encodage et la modification des métadonnées se font sur le téléphone.

**Android 10+** · **Java et Rust** · **Interface en français** · **ID3v2.3**

## Installer Mélodie

**[Télécharger Mélodie 1.0.0 pour Android](https://github.com/Jysau/melodie-android/releases/download/v1.0.0/Melodie-v1.0.0.apk)** · [Notes de version](https://github.com/Jysau/melodie-android/releases/tag/v1.0.0) · [Vérifier la signature](SECURITY.md)

Ouvre le fichier APK sur un appareil sous Android 10 ou plus récent. Si une ancienne version de test porte une autre signature, Android bloquera sa mise à jour directe. Sauvegarde tes MP3 et les données à conserver avant toute désinstallation.

L’import complet de certains liens YouTube reste à confirmer. Les tests automatisés utilisent des données synthétiques.

[Compiler](docs/compilation.md) · [Contribuer](CONTRIBUTING.md) · [Signaler un problème](https://github.com/Jysau/melodie-android/issues) · [Sécurité](SECURITY.md)

## Enregistrer et écouter de la musique

1. Choisis **Partager → Mélodie** depuis SoundCloud ou YouTube, ou colle un lien dans l’application.
2. Appuie sur **Créer les MP3**. Si le lien YouTube désigne une vidéo dans une playlist, choisis la vidéo seule ou la liste entière.
3. Retrouve les titres dans **Ma musique** et dans le dossier `Music/Mélodie`. Chaque playlist a son propre sous-dossier.
4. Appuie sur un titre pour l’écouter. Le menu **•••** permet de modifier les crédits, de partager le MP3 ou de l’ouvrir dans un autre lecteur.

Le lecteur intégré se met en pause en arrière-plan. Les morceaux déjà exportés restent disponibles si tu annules un import.

## Comment les crédits sont choisis

Mélodie privilégie les crédits musicaux, puis cherche des indications dans la description et dans le titre. Le compte qui a publié le contenu peut être différent de l’artiste. En cas d’information manquante, l’interface affiche **Artiste à préciser**. Toute déduction à partir du texte peut demander une correction.

La pochette est intégrée au fichier en JPEG, jusqu’à 1 200 pixels sur le plus grand côté. Si aucune image utilisable n’est disponible, le bilan le signale. L’éditeur modifie les champs du titre et de l’artiste dans le MP3 sans réencoder le son ni renommer le fichier.

## Réutiliser le module Rust

[melodie-id3](crates/melodie-id3/) permet à un autre projet Rust d’ajouter un titre, un interprète et une pochette JPEG à un flux MP3. Il fonctionne sans Android, sans LAME et sans dépendance externe. Le moteur de Mélodie utilise ce même module.

Pour essayer le module depuis la racine du dépôt, avec Rust installé, lance la commande suivante.

```bash
cargo test --manifest-path crates/melodie-id3/Cargo.toml --locked --offline
```

## Compiler

Les étapes détaillées figurent dans [le guide de compilation](docs/compilation.md). Avec le SDK Android, le NDK, le JDK, Rust, FFmpeg et LAME configurés, lance cette commande à la racine du dépôt sous Linux x86-64.

```bash
bash scripts/verify.sh
```

Cette commande teste le moteur Rust, produit `Melodie.apk`, exécute les tests d’import et contrôle le contenu, l’alignement et la signature de l’APK. Le [workflow GitHub Actions](.github/workflows/android.yml) reprend ces contrôles. Un lancement manuel depuis **Actions → Vérification Android → Run workflow** permet aussi de récupérer l’APK de test pendant sept jours.

**Signature.** La première compilation génère une clé locale. Le dépôt ne contient pas la clé qui a signé le premier APK distribué. Un APK signé avec une autre clé ne peut pas remplacer cette installation. Pour tester une nouvelle compilation, privilégie un émulateur ou un appareil de test.

## Compatibilité et limites

- Processeurs ARM 64 bits, ARM 32 bits et x86-64. Encodage local par LAME, à 192 kbit/s en stéréo ou 128 kbit/s en mono.
- Les plateformes et leurs serveurs de médias sont contactés directement. La disponibilité des téléchargements dépend des accès accordés et des formats proposés. Utilise des contenus que tu es autorisé à enregistrer.
- Les directs, les contenus protégés ou privés, les simples aperçus et les fichiers source de plus de 512 Mio peuvent être ignorés. Une piste absente conserve sa place dans la numérotation.
- Les tests automatiques fonctionnent hors ligne après installation des dépendances. Les essais initiaux ont permis de récupérer le son et l’image d’un titre SoundCloud. La lecture des listes YouTube a fonctionné, mais le serveur audio a renvoyé une erreur HTTP 403. La conversion YouTube de bout en bout reste à confirmer.

## Organisation du projet

| Chemin | Rôle |
| --- | --- |
| [src](src/) | Interface Android, lecture, stockage, import et édition des crédits |
| [engine](engine/) | Moteur Rust, liaison JNI et encodage par LAME |
| [crates/melodie-id3](crates/melodie-id3/) | Écriture des cadres ID3v2.3 et de la pochette JPEG |
| [assets/importer.py](assets/importer.py) | Analyse des liens et des playlists, recherche des crédits et des images |
| [res](res/) | Thème et icône adaptative, avec variante monochrome |
| [tests](tests/) | Cas de test des liens, des crédits et des playlists |
| [sources.json](sources.json) | Versions, adresses et empreintes des dépendances |
| [mentions](mentions/) | Avis et licences des composants tiers |

## Participer au projet

[Jysau assure la maintenance de Mélodie](https://github.com/Jysau). Le [guide de contribution](CONTRIBUTING.md) propose des essais hors ligne et explique comment envoyer une correction. Les priorités sont de vérifier l’import YouTube sur appareil, d’améliorer l’attribution des crédits et de tester la compatibilité des pochettes avec différents lecteurs.

## Licence

Le code original de Mélodie et de `melodie-id3` est distribué sous [licence MIT](LICENSE). Les composants tiers conservent leurs licences respectives, réunies dans [mentions](mentions/). La licence du code ne confère aucun droit sur les contenus importés.
