// Bouchon Google Cast (chrome.cast.js, servi à la place de cast_sender.js) : chargé dans un `window` simulé, sans
// navigateur ni dépendance npm. Le client web charge son plugin chromecastPlayer même sans émetteur Chromecast ;
// ce plugin relance son initialisation chaque seconde tant que `chrome.cast.isAvailable` est faux
// (jellyfin-web, src/plugins/chromecastPlayer/plugin.js:97-127). Le bouchon doit l'arrêter net.
//
// Lancer :  node --test tests/client/chromecast-stub.test.mjs
// Essayer un autre fichier (ex. l'ancien chrome.cast.js) :  CHROME_CAST_JS=chemin/vers/copie.js node --test tests/client/chromecast-stub.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';

const chemin = process.env.CHROME_CAST_JS || fileURLToPath(new URL('../../app/src/main/assets/native/chrome.cast.js', import.meta.url));
const source = readFileSync(chemin, 'utf8');

// `window` simulé : script classique évalué dans un contexte dont `window` est l'objet global, comme dans le WebView
function charger({ chrome } = {}) {
    const minuteries = [];
    const appelsNatifs = [];
    const fenetre = {
        console: { debug() {}, log() {}, info() {}, warn() {}, error() {} },
        setTimeout: (fn, delai) => { minuteries.push(delai); return minuteries.length; },
        // Fournis pour que l'ancien fichier se charge ; le bouchon n'en a pas besoin
        CastPluginEventEmitter: function EventEmitter() {},
        NativeShell: { execCast: (...args) => { appelsNatifs.push(args); } },
    };
    if (chrome !== undefined) fenetre.chrome = chrome;
    fenetre.window = fenetre;
    vm.runInNewContext(source, fenetre);
    return { fenetre, minuteries, appelsNatifs };
}

// Réplique de initializeCastPlayer (plugin.js:97-127), avec ses issues : pas de `chrome` (fin), API indisponible
// (nouvel essai dans 1000 ms : la boucle), sinon initialize avec les rappels du plugin
function plugin(fenetre) {
    const etat = { reessais: 0, initReussie: false, erreur: false, recepteurs: null };
    const chrome = fenetre.chrome;
    if (!chrome) return etat;
    if (!chrome.cast?.isAvailable) {
        etat.reessais++;
        return etat;
    }
    const sessionRequest = new chrome.cast.SessionRequest('F007D354');
    const apiConfig = new chrome.cast.ApiConfig(sessionRequest, () => {}, (e) => { etat.recepteurs = e; });
    chrome.cast.initialize(apiConfig, () => { etat.initReussie = true; }, () => { etat.erreur = true; });
    return etat;
}

test('le script se charge sans exception et rend l\'API disponible', () => {
    const { fenetre } = charger();
    assert.equal(fenetre.chrome.cast.isAvailable, true);
});

test('le plugin web ne relance plus son initialisation chaque seconde', () => {
    const { fenetre } = charger();
    const etat = plugin(fenetre);
    assert.equal(etat.reessais, 0, 'aucun nouvel essai dans 1 s');
    assert.equal(etat.initReussie, true);
    assert.equal(etat.erreur, false);
});

test('aucun appareil Cast n\'est annoncé (le plugin ne propose aucune cible)', () => {
    const { fenetre } = charger();
    assert.equal(plugin(fenetre).recepteurs, 'unavailable');
});

test('requestSession échoue proprement par le rappel d\'erreur', () => {
    const { fenetre } = charger();
    let reussite = false;
    let erreur = null;
    fenetre.chrome.cast.requestSession(() => { reussite = true; }, (e) => { erreur = e; });
    assert.equal(reussite, false);
    assert.equal(erreur.code, fenetre.chrome.cast.ErrorCode.RECEIVER_UNAVAILABLE);
});

test('le bouchon n\'appelle pas le code natif et n\'arme aucune minuterie', () => {
    const { appelsNatifs, minuteries } = charger();
    assert.deepEqual(appelsNatifs, []);
    assert.deepEqual(minuteries, []);
});

test('un objet window.chrome déjà présent est conservé', () => {
    const existant = { runtime: { id: 'x' } };
    const { fenetre } = charger({ chrome: existant });
    assert.equal(fenetre.chrome, existant);
    assert.deepEqual(fenetre.chrome.runtime, { id: 'x' });
    assert.equal(fenetre.chrome.cast.isAvailable, true);
});

test('syntaxe ES5 (vieux moteurs TV) : ni flèche, ni let/const, ni ?.', () => {
    const sansCommentaires = source.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
    assert.doesNotMatch(sansCommentaires, /=>|\blet\b|\bconst\b|\?\./);
});
