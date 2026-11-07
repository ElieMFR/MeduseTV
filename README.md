# Jellyfin Web TV

L'interface web de Jellyfin sur Android TV, utilisable à la télécommande.

Cette appli reprend [Jellyfin pour Android](https://github.com/jellyfin/jellyfin-android) et l'adapte à la TV. Elle affiche
l'interface web du serveur, comme un navigateur : les plugins et thèmes qui modifient cette interface (carrousel, notifications,
thème…) y fonctionnent, contrairement à l'appli Jellyfin Android TV officielle.

## Ce que l'appli apporte sur une TV

- Interface en mode TV, affichée en 1920 pixels de large et mise à l'échelle de l'écran
- Navigation à la télécommande dans l'interface, lecteur vidéo compris
- Plugins du serveur activables ou désactivables pour chaque TV (réglage « Plugins sur cette TV »)
- Options inutiles sur une TV retirées (téléchargement, copie de l'URL du flux…)
- Images gardées en cache pour un affichage plus rapide
- Mises à jour proposées au démarrage

## Installer

1. Télécharger l'APK de la [dernière version](https://gitlab.bmeouchi.fr/Elie/jellyfin-web-tv/releases/latest).
2. L'installer sur la TV (Android 5.0 ou plus récent, WebView Android 80 ou plus récente), en autorisant une fois
   l'installation d'applis de sources inconnues.
3. Ouvrir l'appli et saisir l'adresse du serveur Jellyfin.

L'appli s'installe à côté des autres applis Jellyfin, sans les remplacer.
Les versions suivantes sont proposées directement sur la TV.

## Construire

Il faut le SDK Android et un JDK 21.

```sh
./gradlew assembleProprietaryDebug   # version de débogage
./gradlew installProprietaryDebug    # installation sur l'appareil branché (appli séparée, .debug)
```

Version publiée : `JELLYFIN_VERSION=X.Y.Z ./gradlew assembleProprietaryRelease`, signée avec les propriétés `keystore.file`,
`keystore.password`, `signing.key.alias` et `signing.key.password`. Sans elles, la construction s'arrête et indique les propriétés manquantes. Les mises à jour
exigent toujours la même clé. Joindre un seul APK par release.

## Licence

GPL 2.0, comme le projet d'origine (voir `LICENSE.md`).
