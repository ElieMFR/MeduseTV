<p align="center"><img src="art/entete.jpg" alt="Méduse TV" width="480"></p>

<p align="center">
  <b>Jellyfin on Android TV, with your server's plugins and theme.</b><br>
  <i>Jellyfin sur Android TV, avec les plugins et le thème de votre serveur.</i>
</p>

---

<p align="center">
  <b>🌐 Language / Langue</b><br>
  <a href="#english">English</a> | <a href="#français">Français</a>
</p>

---

<a name="english"></a>
# English

Méduse TV shows your server's web interface, like a browser, driven with the remote. The plugins and themes that change it (carousel, notifications, theme) work there, unlike in the official Jellyfin Android TV app. It is a fork of [Jellyfin for Android](https://github.com/jellyfin/jellyfin-android).

## ✨ What it brings

- TV interface, full remote navigation, video player included
- In the built-in player, change live channel and replay programme without leaving it
- Turn each plugin on or off per TV ("Plugins on this TV" setting)
- Options that make no sense on a TV are removed (download, copy stream URL)
- Images are cached for faster display
- Updates are offered each time you open the app

## 📦 Installation

1. Download the APK of the [latest version](https://gitlab.bmeouchi.fr/Elie/jellyfin-web-tv/releases/latest).
2. Install it on the TV (Android 7.0 or newer, Android WebView 80 or newer), allowing installation from unknown sources once.
3. Open the app and enter your server address.

It installs alongside other Jellyfin apps without replacing them. Later versions are offered on the TV.

## 🔧 Build

JDK 21 and the Android SDK. `./gradlew assembleProprietaryDebug` (debug), `./gradlew installProprietaryDebug` (connected device). The debug build installs as a separate app, with the `.debug` suffix.

Release build: `JELLYFIN_VERSION=X.Y.Z ./gradlew assembleProprietaryRelease`, signed with `keystore.file`, `keystore.password`, `signing.key.alias` and `signing.key.password` (the build stops if one is missing). Updates always require the same key. Attach a single APK to each release.

## 📄 License

GPL 2.0, like the original project (see `LICENSE.md`).

---

<a name="français"></a>
# Français

Méduse TV affiche l'interface web de votre serveur, comme un navigateur, à la télécommande. Les plugins et thèmes qui la modifient (carrousel, notifications, thème) y fonctionnent, contrairement à l'appli Jellyfin Android TV officielle. C'est un fork de [Jellyfin pour Android](https://github.com/jellyfin/jellyfin-android).

## ✨ Ce qu'elle apporte

- Interface en mode TV, navigation complète à la télécommande, lecteur vidéo compris
- Dans le lecteur intégré, changement de chaîne en direct et de programme en replay sans en sortir
- Plugins activables ou désactivables pour chaque TV (réglage « Plugins sur cette TV »)
- Options inutiles sur une TV retirées (téléchargement, copie de l'URL du flux)
- Images gardées en cache pour un affichage plus rapide
- Mises à jour proposées à chaque ouverture de l'appli

## 📦 Installer

1. Télécharger l'APK de la [dernière version](https://gitlab.bmeouchi.fr/Elie/jellyfin-web-tv/releases/latest).
2. L'installer sur la TV (Android 7.0 ou plus récent, WebView Android 80 ou plus récente), en autorisant une fois l'installation d'applis de sources inconnues.
3. Ouvrir l'appli et saisir l'adresse du serveur.

Elle s'installe à côté des autres applis Jellyfin, sans les remplacer. Les versions suivantes sont proposées sur la TV.

## 🔧 Construire

JDK 21 et SDK Android. `./gradlew assembleProprietaryDebug` (débogage), `./gradlew installProprietaryDebug` (appareil branché). La version de débogage s'installe comme appli séparée, avec le suffixe `.debug`.

Version publiée : `JELLYFIN_VERSION=X.Y.Z ./gradlew assembleProprietaryRelease`, signée avec `keystore.file`, `keystore.password`, `signing.key.alias` et `signing.key.password` (la construction s'arrête s'il en manque une). Les mises à jour exigent toujours la même clé. Joindre un seul APK à chaque version.

## 📄 Licence

GPL 2.0, comme le projet d'origine (voir `LICENSE.md`).

<!-- jf:texte version=1.5.8 -->
