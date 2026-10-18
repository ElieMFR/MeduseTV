# Jellyfin Web TV — notes pour les prochains correctifs

Appli Jellyfin mobile (interface web) adaptée à Android TV. Code TV : `app/src/main/assets/native/tvfocus.js`
(navigation télécommande), `nativeshell.js` (mode TV, viewport 1920, profil audio), `update/TvUpdateChecker.kt`
(mises à jour depuis les releases Gitea).

## Méthode
1. **Liste de vérification avant de corriger** — tout parcourir à la télécommande :
   - accueil : bannière (gauche/droite), rangées, barre du haut ;
   - onglets : Favoris, Seerr, Requests, Calendar ;
   - recherche + clavier TV, bibliothèques, dossiers (première carte sélectionnée) ;
   - fiches : bouton ⋮, rangées Seerr + fenêtre « Demander » et ses listes déroulantes ;
   - lecteur : Pause au premier plan, Passer l'intro, sous-titres / audio, liste des épisodes, épisode suivant, Retour ;
   - musique + écran de lecture, TV en direct (guide, chaîne), Replay XFusion ;
   - panneaux : cloche NotifySync, flux actifs, Jellyfin Enhanced ;
   - paramètres du client + « Rechercher des mises à jour ».
2. **Une seule session à la fois sur une box de test** : la donner explicitement (« Freebox libre ») et attendre son « fini ».
3. **Corriger les plugins à la source** quand ce sont les nôtres (Media Carousel, NotifySync, thème ElegantFin,
   XFusion, OpEdSync). Garder `tvfocus.js` pour les plugins tiers (Jellyfin Enhanced, EditorsChoice,
   InPlayerEpisodePreview) et le revérifier après leurs mises à jour.
4. **Tester d'abord sur l'appareil le plus faible** (TCL Android TV 11), puis la Freebox Pop.
5. Pendant les tests, ne jamais valider d'action définitive (envoi d'une demande Seerr, suppression).

## Versions et publication
- Numérotation propre à l'appli : `X.Y.Z` (+ 4e chiffre optionnel), versions stables uniquement, à partir de 1.0.0.
  Ne plus changer de schéma (chaque changement impose désinstallation + reconnexion).
- Publier : compiler avec `JELLYFIN_VERSION=X.Y.Z`, tag `vX.Y.Z`, pousser sur `gitea`, release Gitea non
  « pré-version » avec l'APK en pièce jointe. Les appareils la proposent au démarrage (autorisation
  « applis inconnues » à donner une fois par appareil).

## Pistes
- Option « lecteur natif (ExoPlayer) pour la 4K / HDR » : passthrough audio, moins de transcodage, utile sur la TCL.
- Images de la bannière editor's choice demandées en taille originale (~12 Mo par accueil) : à alléger côté plugin.
- Limites connues : le panneau de réglages Jellyfin Enhanced se ferme tout seul à la 9e ligne des raccourcis ;
  cartes de Requests / Calendar non sélectionnables (plugin).

## État au 2026-10-19 (1.0.5)
- Publiée : 1.0.5 (interrupteurs « Plugins sur cette TV »). Pas de 1.0.6 prévue sans raison mesurable.
- Rustines de tvfocus.js à retirer quand l'amont corrige : écran de pause et cartes Seerr de Jellyfin Enhanced
  (n00bcodr/Jellyfin-Enhanced#967, #968). Cloche NotifySync : à revoir avec des notifications présentes.
- La Samsung (jellyfin-tizen) embarque Jellyfin web : JavaScript Injector ne l'atteint pas, seuls les plugins
  ajoutés par Samsung-Jellyfin-Installer y tournent. Corriger dans les plugins, pas dans un script serveur.
- Mesures Freebox : flou/ombres du thème sans effet ; aucun plugin n'est le goulot (accueil 6–7 s avec ou sans).
  Aperçus flous : réglage Jellyfin par appareil (Affichage), pas besoin de version.
