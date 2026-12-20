# Vérifier une version Android

Avant de distribuer une version, noter la révision Git, la version Android, l’architecture et le lecteur utilisé. Exécuter `bash scripts/verify.sh` sur une copie propre, puis faire les essais ci-dessous avec du contenu autorisé. Cette liste décrit les résultats attendus. Elle ne constitue pas un compte rendu de tests sur téléphone.

| Cas | Manipulation | Résultat à contrôler |
| --- | --- | --- |
| Titre SoundCloud | Partager un lien avec une image et des crédits connus | Un seul MP3 dans `Music/Mélodie`, image lisible dans un autre lecteur |
| Vidéo YouTube dans une liste | Essayer séparément les deux choix | La vidéo seule donne une piste, la liste conserve l’ordre et signale les refus |
| Playlist avec une piste inaccessible | Utiliser trois pistes dont la deuxième manque | Les positions 1 et 3 sont conservées et le bilan signale l’omission |
| Correction de crédits | Modifier titre et artiste, puis rouvrir le MP3 | Les champs modifiés persistent, la pochette et le son sont conservés |
| Annulation | Annuler pendant la deuxième piste | La première reste lisible et aucun MP3 partiel n’apparaît |
| Accès indisponible | Couper la connexion pendant l’import, puis réessayer | L’échec est signalé, une nouvelle tentative reste possible |

Pour un refus d’accès, noter le service et le type de lien sans partager d’URL signée. Ne jamais annoncer une plateforme comme validée sur la seule base d’une simulation.

En cas de distribution, contrôler aussi le numéro de version, la signature, les licences des dépendances et la présence de leurs mentions. Rédiger les notes de version à partir des changements réellement livrés, avec les limites connues et les architectures vérifiées.
