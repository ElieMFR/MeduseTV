// Clavier de la recherche (tvfocus.js) : les lettres de Jellyfin par défaut, le clavier d'Android sur OK.
// Lancer :  node --test tests/client/clavier-recherche.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const source = readFileSync(fileURLToPath(new URL('../../app/src/main/assets/native/tvfocus.js', import.meta.url)), 'utf8')
    .replace(/\r\n/g, '\n');

function monter() {
    const debut = source.indexOf('    const SEARCH_FIELD');
    const fin = source.indexOf('    // Recherche : au retour', debut);
    assert.ok(debut >= 0 && fin > debut, 'bloc du clavier de recherche introuvable');
    const ecouteurs = {};
    const attributs = {};
    let observer;
    const champ = {
        matches: () => true,
        getAttribute: (n) => attributs[n] ?? null,
        setAttribute: (n, v) => { attributs[n] = v; },
        blur: () => ecouteurs.focusout({ target: champ }),
        focus() {},
        dispatchEvent(e) { recus.push(e.type); },
    };
    const recus = [];
    const window = {};
    let actif;
    new Function('document', 'MutationObserver', 'window', source.slice(debut, fin))(
        {
            documentElement: {},
            get activeElement() { return actif; },
            querySelectorAll: () => [champ],
            addEventListener: (type, f) => { ecouteurs[type] = f; },
        },
        class { constructor(f) { observer = f; } observe() {} },
        window,
    );
    actif = champ;
    observer();
    const ok = () => ecouteurs.keydown({ keyCode: 13, target: champ, preventDefault() {} });
    const taper = (isTrusted = true) => {
        let retenu = false;
        ecouteurs.input({ target: champ, isTrusted, stopImmediatePropagation() { retenu = true; } });
        return retenu;
    };
    return { champ, attributs, ok, taper, recus, retour: () => window.TvSearchRelease(), telecommande: () => window.TvSearchKeyboard(), quitter: () => champ.blur() };
}

test('le champ de recherche ne fait pas sortir le clavier d’Android', () => {
    assert.equal(monter().attributs.inputmode, 'none');
});

test('OK ouvre le clavier, un second OK le referme, quitter le champ aussi', () => {
    const m = monter();
    m.ok();
    assert.equal(m.attributs.inputmode, 'text');
    m.ok();
    assert.equal(m.attributs.inputmode, 'none');
    m.ok();
    m.quitter();
    assert.equal(m.attributs.inputmode, 'none');
});

test('OK de la télécommande, transmis par l’appli, ouvre aussi le clavier', () => {
    const m = monter();
    m.telecommande();
    assert.equal(m.attributs.inputmode, 'text');
});

// Retour ferme le clavier sans que la page le sache : le OK suivant doit le rouvrir
test('OK de la télécommande rouvre le clavier fermé par Retour', () => {
    const m = monter();
    m.telecommande();
    m.telecommande();
    assert.equal(m.attributs.inputmode, 'text');
});

test('clavier ouvert, la frappe est retenue et la recherche part à la validation', () => {
    const m = monter();
    m.telecommande();
    assert.equal(m.taper(), true);
    assert.equal(m.taper(), true);
    assert.deepEqual(m.recus, []);
    m.ok();
    assert.deepEqual(m.recus, ['input']);
});

test('clavier fermé, les lettres de Jellyfin cherchent tout de suite', () => {
    assert.equal(monter().taper(false), false);
});

test('Retour, signalé par l’appli, lance la recherche retenue une seule fois', () => {
    const m = monter();
    m.telecommande();
    m.taper();
    m.retour();
    m.retour();
    assert.deepEqual(m.recus, ['input']);
});

// Philips : le clavier s'ouvre tout seul à l'arrivée sur la page, sans passer par OK
test('clavier ouvert tout seul, la frappe est retenue et Entrée le referme', () => {
    const m = monter();
    assert.equal(m.taper(), true);
    m.ok();
    assert.deepEqual(m.recus, ['input']);
    assert.equal(m.attributs.inputmode, 'none');
});
