<img src="art/entete.jpg" alt="Méduse TV" width="480">

Méduse TV est Jellyfin sur Android TV, à la télécommande, avec les plugins et le thème du serveur.

L'appli affiche l'interface web de votre serveur, comme un navigateur. Les plugins et thèmes qui la modifient (carrousel,
notifications, thème…) y fonctionnent, contrairement à l'appli Jellyfin Android TV officielle. C'est un fork de
[Jellyfin pour Android](https://github.com/jellyfin/jellyfin-android).

## Ce qu'elle apporte

- Interface en mode TV, navigation complète à la télécommande, lecteur vidéo compris
- Dans le lecteur intégré, changement de chaîne en direct et de programme en replay
- Plugins activables ou désactivables pour chaque TV (réglage « Plugins sur cette TV »)
- Options inutiles sur une TV retirées (téléchargement, copie de l'URL du flux…)
- Images gardées en cache pour un affichage plus rapide
- Mises à jour proposées au démarrage

## Installer

1. Télécharger l'APK de la [dernière version](https://gitlab.bmeouchi.fr/Elie/jellyfin-web-tv/releases/latest).
2. L'installer sur la TV (Android 7.0 ou plus récent, WebView Android 80 ou plus récente), en autorisant une fois
   l'installation d'applis de sources inconnues.
3. Ouvrir l'appli et saisir l'adresse du serveur.

Elle s'installe à côté des autres applis Jellyfin, sans les remplacer. Les versions suivantes sont proposées sur la TV.

## Construire

JDK 21 et SDK Android. `./gradlew assembleProprietaryDebug` (débogage), `./gradlew installProprietaryDebug` (appareil branché). Cette version s'installe comme appli séparée, avec le suffixe `.debug`.
Version publiée : `JELLYFIN_VERSION=X.Y.Z ./gradlew assembleProprietaryRelease`, signée avec `keystore.file`, `keystore.password`,
`signing.key.alias` et `signing.key.password` (la construction indique celles qui manquent). Les mises à jour exigent toujours
la même clé . Joindre un seul APK à chaque release.

## Licence

GPL 2.0, comme le projet d'origine (voir `LICENSE.md`).
