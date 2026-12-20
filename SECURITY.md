# Signaler un problème de sécurité

Pour un problème pouvant exposer des données ou modifier des fichiers, privilégie **Security → Report a vulnerability** sur GitHub si cette option est disponible. Si elle est absente, ouvre un ticket intitulé « Demande de contact privé » sans décrire la faille. Attends qu’un canal privé soit convenu avant de donner des détails.

Dans le canal privé, indique la révision, la version d’Android, ce que tu as observé et la manière de reproduire le problème avec des données fictives. Retire les cookies, les jetons, les liens privés et les identifiants personnels.

La branche `main` sert de base pour vérifier les corrections. Le projet est en phase de test. Aucune ancienne version n’a de garantie de support.

## Données et compilation

- Les liens et les requêtes de médias transitent par les plateformes et leurs serveurs de distribution. L’encodage s’exécute sur l’appareil.
- Les MP3 exportés et leurs métadonnées sont lisibles depuis les autres applications qui ont accès à ces fichiers. Évite de saisir des informations confidentielles dans les crédits.
- Les tests utilisent des données synthétiques. Ne fournis aucune clé de publication à une compilation provenant d’une pull request.
- Les fichiers `out/identity.p12` et `out/pass` doivent rester privés. Toute distribution d’une mise à jour nécessite de vérifier son certificat de signature.

## Vérifier l’APK de la version 1.0.0

Télécharge l’APK et son fichier de contrôle depuis la [publication officielle](https://github.com/Jysau/melodie-android/releases/tag/v1.0.0). Sous Linux avec les outils de compilation Android dans le PATH, place les deux fichiers dans le même dossier puis lance les commandes suivantes.

```bash
sha256sum -c Melodie-v1.0.0.apk.sha256
apksigner verify --verbose --print-certs Melodie-v1.0.0.apk
```

La première commande contrôle le fichier. La seconde doit confirmer la validité de la signature et afficher cette empreinte SHA-256 du certificat de publication.

```text
72470c183a8b4b5043a771d1ebe960d58e2de13472f8eecdd895fa22ecece6f3
```

Un APK de test compilé dans GitHub Actions reçoit une signature temporaire. Si le certificat diffère, vérifie la provenance du fichier avant toute installation.
