// Touche Retour dans le client web (NavigationPlugin.js) : le fichier est évalué avec une fenêtre simulée, sans
// navigateur ni dépendance npm. Le lecteur de jellyfin-web écoute l'événement « command » et annule la commande
// « back » quand elle a seulement masqué ses commandes (apps/legacy/controllers/playback/video/index.js).
//
// Lancer :  node --test tests/client/navigation.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const chemin = fileURLToPath(new URL('../../app/src/main/assets/native/NavigationPlugin.js', import.meta.url));
const source = readFileSync(chemin, 'utf8').replace(/^export class /m, 'class ');

// `commandes` : les commandes du lecteur web sont affichées ; `fenetre` : tvfocus.js a une fenêtre à fermer
// `onglet` : onglet actif de l'accueil ; `historique` : il reste une page précédente
function monter({ page = '#/video', commandes = false, fenetre = false, onglet = null, historique = true } = {}) {
    const journal = [];
    const lecteur = { commandes };
    const actif = new EventTarget();
    actif.addEventListener('command', (e) => {
        journal.push(`commande ${e.detail.command}`);
        if (e.detail.command === 'back' && lecteur.commandes) {
            lecteur.commandes = false;
            e.preventDefault();
        }
    });
    const window = {
        TvFocus: {
            closeTopModal() {
                if (fenetre) journal.push('fenêtre fermée');
                return fenetre;
            },
        },
        Emby: { Page: { canGoBack: () => historique, back: () => journal.push('page précédente') } },
        NativeInterface: { exitApp: () => journal.push('sortie') },
    };
    const bouton = (index) => ({
        getAttribute: () => String(index),
        click: () => journal.push(`onglet ${index}`),
    });
    const document = {
        activeElement: actif,
        body: actif,
        querySelector(selecteur) {
            if (onglet === null) return null;
            if (selecteur === '.headerTabs .emby-tab-button-active') return bouton(onglet);
            if (selecteur === '.headerTabs .emby-tab-button[data-index="0"]') return bouton(0);
            return null;
        },
    };
    const NavigationPlugin = new Function('window', 'document', 'location', `${source}\nreturn NavigationPlugin;`)(
        window,
        document,
        { hash: page },
    );
    return { journal, plugin: new NavigationPlugin({ playbackManager: {} }) };
}

test('lecteur avec commandes affichées : Retour les masque sans quitter le film', () => {
    const { journal, plugin } = monter({ commandes: true });
    plugin.goBack();
    assert.deepEqual(journal, ['commande back']);
});

test('lecteur : le second Retour quitte le film', () => {
    const { journal, plugin } = monter({ commandes: true });
    plugin.goBack();
    plugin.goBack();
    assert.deepEqual(journal, ['commande back', 'commande back', 'page précédente']);
});

test('lecteur avec commandes masquées : Retour quitte le film', () => {
    const { journal, plugin } = monter();
    plugin.goBack();
    assert.equal(journal.at(-1), 'page précédente');
});

test('hors du lecteur : aucune commande envoyée, page précédente', () => {
    const { journal, plugin } = monter({ page: '#/home', commandes: true });
    plugin.goBack();
    assert.deepEqual(journal, ['page précédente']);
});

test('une fenêtre ouverte se ferme avant tout le reste', () => {
    const { journal, plugin } = monter({ commandes: true, fenetre: true });
    plugin.goBack();
    assert.deepEqual(journal, ['fenêtre fermée']);
});

test('accueil, onglet Favoris : Retour revient à l’onglet Accueil sans fermer l’appli', () => {
    const { journal, plugin } = monter({ page: '#/home?tab=1', onglet: 1, historique: false });
    plugin.goBack();
    assert.deepEqual(journal, ['onglet 0']);
});

test('accueil, premier onglet : Retour ferme l’appli', () => {
    const { journal, plugin } = monter({ page: '#/home', onglet: 0, historique: false });
    plugin.goBack();
    assert.deepEqual(journal, ['sortie']);
});

test('écran de connexion, sans onglet : Retour ferme l’appli', () => {
    const { journal, plugin } = monter({ page: '#/login', historique: false });
    plugin.goBack();
    assert.deepEqual(journal, ['sortie']);
});

// Commande envoyée par l'appli à la touche Retour, lue dans le code Kotlin
const canal = readFileSync(
    fileURLToPath(new URL('../../app/src/main/java/org/jellyfin/mobile/webapp/WebappFunctionChannel.kt', import.meta.url)),
    'utf8',
);
// Le texte peut être écrit en plusieurs chaînes mises bout à bout
const appel = /fun goBack\(\) = call\(([\s\S]*?)\n?\s*\)\r?\n/.exec(canal)[1];
const retour = [...appel.matchAll(/"([^"]*)"/g)].map((m) => m[1]).join('')
    .replaceAll('$NAVIGATION_HELPER', 'window.NavigationHelper');

// `aide` : la page a fini de démarrer (NavigationPlugin chargé)
function appuyerRetour({ fenetre = false, aide = true } = {}) {
    const journal = [];
    const window = {
        TvFocus: {
            closeTopModal() {
                if (fenetre) journal.push('fenêtre fermée');
                return fenetre;
            },
            closeHeaderPanel: () => false,
        },
        NativeInterface: { openServerSelection: () => journal.push('choix du serveur') },
        // Jellyfin Enhanced remplace goBack sur ses onglets et revient à l'Accueil
        NavigationHelper: aide ? { goBack: () => journal.push('retour de Jellyfin Enhanced') } : undefined,
    };
    new Function('window', retour)(window);
    return journal;
}

test('Retour, fenêtre ou panneau ouvert, onglet qui remplace le Retour : la fenêtre se ferme d’abord', () => {
    assert.deepEqual(appuyerRetour({ fenetre: true }), ['fenêtre fermée']);
});

test('Retour sans fenêtre ouverte : le Retour de la page', () => {
    assert.deepEqual(appuyerRetour(), ['retour de Jellyfin Enhanced']);
});

test('Retour avant la fin du démarrage de la page : choix du serveur', () => {
    assert.deepEqual(appuyerRetour({ aide: false }), ['choix du serveur']);
});
