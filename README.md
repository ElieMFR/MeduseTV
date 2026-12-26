<p align="center"><img src="art/entete.jpg" alt="Méduse TV" width="640"></p>

<p align="center">
  <img src="https://img.shields.io/github/v/release/ElieMFR/MeduseTV?label=version&color=blue&cacheSeconds=3600" alt="Version">
  <img src="https://img.shields.io/badge/Android_TV-7.0%2B-3DDC84" alt="Android TV 7.0+">
  <img src="https://img.shields.io/badge/Jellyfin-12.x-blueviolet" alt="Jellyfin 12.x">
  <img src="https://img.shields.io/badge/license-GPL_2.0-green" alt="GPL 2.0">
  <img src="https://img.shields.io/github/stars/ElieMFR/MeduseTV?style=flat&color=yellow&cacheSeconds=3600" alt="GitHub stars">
  <img src="https://img.shields.io/github/downloads/ElieMFR/MeduseTV/total?color=brightgreen&cacheSeconds=3600" alt="Downloads">
  <img src="https://img.shields.io/github/release-date/ElieMFR/MeduseTV?color=orange&cacheSeconds=3600" alt="Last release">
</p>

<p align="center">
  <b>Your Jellyfin, on the TV, exactly as you set it up.</b><br>
  <i>Votre Jellyfin sur la télé, tel que vous l'avez réglé.</i>
</p>

---

<p align="center">
  <b>🌐 Language / Langue</b><br>
  <a href="#english">English</a> | <a href="#français">Français</a>
</p>

---

<a name="english"></a>
# English

Méduse TV brings your server's web interface to Android TV, driven with the remote. Your theme, your home page and your plugins come with it, which the official Jellyfin Android TV app does not offer. Videos open in a built-in player made for the TV.

> 📖 **Version history:** see [CHANGELOG.md](CHANGELOG.md#english) for what's new in each major version.

## 📑 Table of Contents

- [✨ Key features](#-key-features)
- [📦 Installation](#-installation)
- [⚙️ Settings](#️-settings)
- [❓ Troubleshooting](#-troubleshooting)
- [🔔 My other Jellyfin projects](#-my-other-jellyfin-projects)
- [👥 Authors and Credits](#-authors-and-credits)

## ✨ Key features

*   **Your server, unchanged**: theme, home page and plugin pages show on the TV, from Media Carousel and NotifySync to Seerr requests.
*   **All with the remote**: menus, cards, search, calendar and player. No mouse, no phone.
*   **Built-in player**: skip intro and credits (recap too, once turned on in the playback settings), next episode card, episode list by season, thumbnails while you move forward or back.
*   **Sound and subtitles**: tracks listed by language name, and your choice is kept from one episode to the next.
*   **Live TV and replay**: change channel or programme without leaving the player.
*   **Resume where you were**: playback starts again a few seconds earlier, and the app asks if you are still watching after three episodes in a row without touching the remote.
*   **Plugins per TV**: turn off the ones a modest TV does not need.
*   **Updates on the TV**: a new version is offered when you open the app, with its notes.
*   **Two languages**: English and French.

## 📦 Installation

> [!IMPORTANT]
> **Requirements:**
> * Android TV **7.0** or newer, with Android WebView **80** or newer
> * A Jellyfin **12.x** server

1.  Download the APK of the [latest version](https://github.com/ElieMFR/MeduseTV/releases/latest).
2.  Install it on the TV, allowing installation from unknown sources once.
3.  Open Méduse TV and enter your server address.

It installs alongside other Jellyfin apps without replacing them.

| Tested on | Android |
|---|---|
| Freebox Pop | 10 |
| Philips TV | 8 |
| Amazon Fire TV Stick 4K | Fire OS |

Not for Samsung (Tizen) or LG (webOS) TVs, which do not run Android apps.

## ⚙️ Settings

On the TV, open your profile, then **Client Settings**.

| Setting | What it does |
|---|---|
| **Check for updates** | Looks for a new version right away and shows the installed one. |
| **Plugins on this TV** | Turns each plugin on or off for this TV only. |
| **Allow SSA/ASS subtitles in direct play** | Plays these subtitles without converting the video, with a simpler style. |
| **Playback buffer size** | A larger buffer may help on an unsteady connection. |
| **Customize subtitle style** | Opens the Android subtitle settings. |

## ❓ Troubleshooting

| Issue | Solution |
|---|---|
| **The keyboard does not show in search** | Select the search field and press OK. |
| **No update offered** | Close and reopen the app, or use **Check for updates** in the client settings. |
| **The TV is slow** | Turn off some plugins under **Plugins on this TV**, in the client settings. |
| **In a SyncPlay group, the player looks different** | Normal: group viewing goes through the web player. |

## 🔔 My other Jellyfin projects

| Project | What it brings |
|---|---|
| [**ElegantFin Cinema Edition**](https://github.com/ElieMFR/ElegantFin) | A streaming-inspired theme for PC, phone and TV (Jellyfin 12) |
| [**NotifySync**](https://github.com/ElieMFR/NotifySync) | A notification bell for the latest additions |
| [**Media Carousel**](https://github.com/peterdu1109/MediaCarousel) | Ranked rows on the home page, such as a Top 10 of what your users watch |
| [**OpEdSync**](https://github.com/ElieMFR/OpEdSync) | The opening of your favourite anime, as soon as you open its page |

## 👥 Authors and Credits

Méduse TV is maintained by **[ElieMFR](https://github.com/ElieMFR)**.

It is based on [Jellyfin for Android](https://github.com/jellyfin/jellyfin-android) by the **[Jellyfin](https://github.com/jellyfin)** project.

Bug reports and feature requests are welcome on [GitHub](https://github.com/ElieMFR/MeduseTV/issues), with your TV model, its Android version, and your Méduse TV and Jellyfin versions.

Released under the [GPL-2.0 License](./LICENSE.md).

---

<a name="français"></a>
# Français

Méduse TV amène l'interface web de votre serveur sur Android TV, à la télécommande. Votre thème, votre page d'accueil et vos plugins suivent, ce que l'appli Jellyfin Android TV officielle ne propose pas. Les vidéos s'ouvrent dans un lecteur intégré pensé pour la télé.

> 📖 **Historique des versions :** les nouveautés de chaque grande version sont dans [CHANGELOG.md](CHANGELOG.md#français).

## 📑 Sommaire

- [✨ Fonctions principales](#-fonctions-principales)
- [📦 Installer](#-installer)
- [⚙️ Réglages](#️-réglages)
- [❓ En cas de problème](#-en-cas-de-problème)
- [🔔 Mes autres projets Jellyfin](#-mes-autres-projets-jellyfin)
- [👥 Auteurs et crédits](#-auteurs-et-crédits)

## ✨ Fonctions principales

*   **Votre serveur, tel quel** : thème, page d'accueil et pages des plugins s'affichent sur la télé, de Media Carousel et NotifySync aux demandes Seerr.
*   **Tout à la télécommande** : menus, vignettes, recherche, calendrier et lecteur. Ni souris, ni téléphone.
*   **Lecteur intégré** : passer l'intro et le générique (le résumé aussi, une fois activé dans les réglages de lecture), carte de l'épisode suivant, liste des épisodes par saison, vignettes pendant qu'on avance ou recule.
*   **Son et sous-titres** : pistes nommées par leur langue, et votre choix est gardé d'un épisode à l'autre.
*   **Direct et replay** : changez de chaîne ou de programme sans quitter le lecteur.
*   **Reprise au bon endroit** : la lecture repart quelques secondes avant, et l'appli demande si vous regardez toujours après trois épisodes d'affilée sans toucher à la télécommande.
*   **Plugins par télé** : coupez ceux dont une télé modeste n'a pas besoin.
*   **Mises à jour sur la télé** : une nouvelle version est proposée à l'ouverture de l'appli, avec ses notes.
*   **Deux langues** : français et anglais.

## 📦 Installer

> [!IMPORTANT]
> **Prérequis :**
> * Android TV **7.0** ou plus récent, avec Android WebView **80** ou plus récente
> * Un serveur Jellyfin **12.x**

1.  Télécharger l'APK de la [dernière version](https://github.com/ElieMFR/MeduseTV/releases/latest).
2.  L'installer sur la télé, en autorisant une fois l'installation d'applis de sources inconnues.
3.  Ouvrir Méduse TV et saisir l'adresse du serveur.

Elle s'installe à côté des autres applis Jellyfin, sans les remplacer.

| Essayée sur | Android |
|---|---|
| Freebox Pop | 10 |
| Télé Philips | 8 |
| Amazon Fire TV Stick 4K | Fire OS |

Elle ne s'installe pas sur les télés Samsung (Tizen) ou LG (webOS), qui ne lancent pas les applis Android.

## ⚙️ Réglages

Sur la télé, ouvrez votre profil, puis **Paramètres du client**.

| Réglage | Ce qu'il fait |
|---|---|
| **Rechercher des mises à jour** | Cherche tout de suite une nouvelle version et indique celle installée. |
| **Plugins sur cette TV** | Active ou coupe chaque plugin, pour cette télé seulement. |
| **Autoriser les sous-titres SSA/ASS en lecture directe** | Lit ces sous-titres sans convertir la vidéo, avec un style plus simple. |
| **Taille du tampon de lecture** | Un tampon plus grand peut aider avec une connexion instable. |
| **Personnaliser le style des sous-titres** | Ouvre les réglages de sous-titres d'Android. |

## ❓ En cas de problème

| Problème | Solution |
|---|---|
| **Le clavier n'apparaît pas dans la recherche** | Sélectionner le champ de recherche et appuyer sur OK. |
| **Aucune mise à jour proposée** | Fermer et rouvrir l'appli, ou **Rechercher des mises à jour** dans les paramètres du client. |
| **La télé est lente** | Couper des plugins dans **Plugins sur cette TV**, dans les paramètres du client. |
| **En groupe SyncPlay, le lecteur est différent** | Normal : le visionnage en groupe passe par le lecteur web. |

## 🔔 Mes autres projets Jellyfin

| Projet | Ce qu'il apporte |
|---|---|
| [**ElegantFin Cinema Edition**](https://github.com/ElieMFR/ElegantFin) | Un thème inspiré des plateformes de streaming pour PC, téléphone et télé (Jellyfin 12) |
| [**NotifySync**](https://github.com/ElieMFR/NotifySync) | Une cloche de notifications pour les derniers ajouts |
| [**Media Carousel**](https://github.com/peterdu1109/MediaCarousel) | Des rangées classées sur l'accueil, comme un Top 10 de ce que regardent vos utilisateurs |
| [**OpEdSync**](https://github.com/ElieMFR/OpEdSync) | Le générique d'ouverture de votre anime préféré, dès l'ouverture de sa fiche |

## 👥 Auteurs et crédits

Méduse TV est maintenue par **[ElieMFR](https://github.com/ElieMFR)**.

Elle est basée sur [Jellyfin pour Android](https://github.com/jellyfin/jellyfin-android) du projet **[Jellyfin](https://github.com/jellyfin)**.

Rapports de bugs et demandes de fonctionnalités sont les bienvenus sur [GitHub](https://github.com/ElieMFR/MeduseTV/issues), avec le modèle de la télé, sa version d'Android, et vos versions de Méduse TV et de Jellyfin.

Publiée sous [licence GPL-2.0](./LICENSE.md).

<!-- jf:texte version=1.6.2 -->
