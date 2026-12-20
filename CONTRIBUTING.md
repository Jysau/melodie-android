# Contribuer à Mélodie

Les contributions en français ou en anglais sont bienvenues. Pour discuter d’un changement, commence par chercher un [ticket existant](https://github.com/Jysau/melodie-android/issues). Décris le résultat attendu et un exemple qu’une autre personne peut reproduire.

## Une première contribution sans téléphone

- **Crédits**. Ajoute dans `tests/imports.py` un exemple fictif où le compte qui publie un titre diffère de l’artiste. Compare les champs `artist`, `title` et `tag_title`. La correction spécifique à Bérizien ne doit pas s’appliquer à d’autres morceaux.
- **Pochettes**. Vérifie le cas d’une image absente ou illisible. Pour tester la sélection de l’image, utilise une réponse simulée comme dans `FakeYDL` et un répertoire temporaire.
- **Métadonnées**. Le [module Rust](crates/melodie-id3/) se teste hors ligne, sans Android, LAME ou accès à une plateforme.

```bash
cargo test --manifest-path crates/melodie-id3/Cargo.toml --locked --offline
```

Pour le reste de l’application, consulte le [guide de compilation](docs/compilation.md). Les tests Python peuvent être lancés séparément avec Python 3.12 et le module `yt_dlp` installé ou, après compilation, avec la commande ci-dessous.

```bash
PYTHONDONTWRITEBYTECODE=1 PYTHONPATH=out/modules.zip python3 tests/imports.py -v
```

## Proposer une modification

1. Crée une branche dans ta copie du dépôt. Limite la modification à un problème identifiable.
2. Pour un bogue, ajoute d’abord un test qui le reproduit. Garde les tests indépendants des serveurs externes.
3. Vérifie les composants concernés. Pour un changement d’interface, précise la version d’Android, l’architecture et le résultat observé.
4. Décris dans la pull request les effets visibles, les tests exécutés et les limites restantes. Si une dépendance change, contrôle aussi son empreinte et sa licence.

Les exemples doivent pouvoir être publiés. Utilise des métadonnées inventées ou des contenus que tu es autorisé à partager. Les journaux, fichiers audio, liens signés et clés de signature restent hors du dépôt. Pour un signalement confidentiel, consulte [SECURITY.md](SECURITY.md).

## Examiner une contribution

Reproduire le problème avant de fusionner la correction. Vérifier la lisibilité des champs dans un autre lecteur et conserver la numérotation des playlists si une piste manque. Signaler les limites encore présentes dans le ticket. Lors d’une publication, suivre la [liste des vérifications sur appareil](docs/verification.md).

## Préparer une version

- Vérifier que le nom de version du manifeste correspond au tag Git sans le préfixe `v`. Pour une mise à jour, augmenter aussi le code de version.
- Compiler la révision retenue et vérifier la signature avec la clé de publication conservée hors de Git. Comparer le certificat à celui de la version précédente.
- Exécuter les [essais sur appareil](docs/verification.md) et noter ceux qui restent à faire. Préciser les limites connues dans les notes de version.
- Joindre l’APK signé et son fichier de contrôle SHA-256 à la publication. Retélécharger les fichiers et vérifier leur intégrité en suivant [SECURITY.md](SECURITY.md).
