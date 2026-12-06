// Choix du lecteur (ExoPlayerPlugin.js) : avec le lecteur web choisi, une vidéo 4K lancée depuis une fiche part sur
// le lecteur intégré. Chargé dans un `window` simulé, sans navigateur ni dépendance npm.
//
// Lancer :  node --test tests/client/lecteur-4k.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';

const chemin = fileURLToPath(new URL('../../app/src/main/assets/native/ExoPlayerPlugin.js', import.meta.url));
const source = readFileSync(chemin, 'utf8').replace('export class', 'class') + '\nwindow.Plugin = ExoPlayerPlugin;';

function creer({ integre = false, auto4k = true, syncPlay = false } = {}) {
    const fenetre = {
        NativePlayer: { isEnabled: () => integre, handlesUltraHd: () => auto4k },
    };
    fenetre.window = fenetre;
    vm.runInNewContext(source, fenetre);
    return new fenetre.Plugin({ playbackManager: { syncPlayEnabled: syncPlay } });
}

function video(largeur, hauteur, id = 'a') {
    return { Id: id, MediaStreams: [{ Type: 'Audio' }, { Type: 'Video', Width: largeur, Height: hauteur }] };
}

const film = (...sources) => ({ Type: 'Movie', MediaType: 'Video', MediaSources: sources });
const lancement = (item, extra = {}) => ({ fullscreen: true, items: [item], ...extra });
const choisi = (lecteur, item, options = lancement(item)) => Boolean(lecteur.canPlayItem(item, options));

test('une vidéo 4K lancée va sur le lecteur intégré, en 16/9, en scope et en 4/3', () => {
    for (const [l, h] of [[3840, 2160], [4096, 1716], [3840, 1600], [2880, 2160]]) {
        assert.equal(choisi(creer(), film(video(l, h))), true, `${l}x${h}`);
    }
});

test('une vidéo 1080p ou 1440p reste sur le lecteur web', () => {
    for (const [l, h] of [[1920, 1080], [2560, 1440]]) {
        assert.equal(choisi(creer(), film(video(l, h))), false, `${l}x${h}`);
    }
});

test('la version demandée compte, sinon la première', () => {
    const item = film(video(1920, 1080, 'hd'), video(3840, 2160, 'uhd'));
    assert.equal(choisi(creer(), item), false);
    assert.equal(choisi(creer(), item, lancement(item, { mediaSourceId: 'uhd' })), true);
});

test('sans le détail des pistes, la largeur de l’élément sert, et sans rien on reste sur le web', () => {
    assert.equal(choisi(creer(), { Type: 'Movie', Width: 3840, Height: 2160 }), true);
    assert.equal(choisi(creer(), { Type: 'Movie' }), false);
});

test('pas de bascule au passage à l’élément suivant d’une file web (le client ne redonne pas la liste)', () => {
    const item = film(video(3840, 2160));
    assert.equal(choisi(creer(), item, { fullscreen: true }), false);
    assert.equal(choisi(creer(), item, { fullscreen: true, items: null }), false);
});

test('réglage coupé, direct, hors plein écran ou SyncPlay : rien ne change', () => {
    const item = film(video(3840, 2160));
    assert.equal(choisi(creer({ auto4k: false }), item), false);
    assert.equal(choisi(creer(), { ...item, Type: 'TvChannel' }), false);
    assert.equal(choisi(creer(), item, lancement(item, { fullscreen: false })), false);
    assert.equal(choisi(creer({ syncPlay: true }), item), false);
});

test('lecteur intégré choisi dans les réglages : toute vidéo y va, comme avant', () => {
    const item = film(video(1920, 1080));
    assert.equal(choisi(creer({ integre: true }), item), true);
    assert.equal(choisi(creer({ integre: true }), item, { fullscreen: true }), true);
});
