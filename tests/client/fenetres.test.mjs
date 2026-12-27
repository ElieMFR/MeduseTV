// Télécommande dans les fenêtres de plugins (tvfocus.js) : curseurs, cases à cocher, et page derrière la fenêtre.
// tvfocus.js est exécuté en entier avec un document simulé réduit à ce que ces trois cas interrogent.
//
// Lancer :  node --test tests/client/fenetres.test.mjs
// Essayer une copie modifiée de tvfocus.js :  TVFOCUS_JS=chemin/vers/copie.js node --test tests/client/fenetres.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const chemin = process.env.TVFOCUS_JS || fileURLToPath(new URL('../../app/src/main/assets/native/tvfocus.js', import.meta.url));
const source = readFileSync(chemin, 'utf8');

// Élément avec le focus : `zones` = les sélecteurs de ses parents, `type` = celui d'un champ
function element({ type, zones = [] } = {}) {
    const journal = [];
    return {
        journal,
        type,
        offsetParent: {},
        getBoundingClientRect: () => ({ left: 100, top: 100, width: 200, height: 60, right: 300, bottom: 160 }),
        closest: (selecteur) => (zones.some((z) => selecteur.split(', ').includes(z)) ? {} : null),
        matches: () => false,
        focus() { journal.push('focus'); },
        scrollIntoView() {},
        click() { journal.push('clic'); },
        stepUp() { journal.push('plus'); },
        stepDown() { journal.push('moins'); },
        dispatchEvent(e) { journal.push(e.type); },
    };
}

// `fenetre` : le panneau de Jellyfin Enhanced est ouvert et contient l'élément
function monde(actif, { fenetre = false } = {}) {
    const ecouteurs = { window: [], document: [] };
    const attentes = [];
    const defilements = [];
    const ongletEnHaut = element();
    const enTete = { querySelectorAll: () => [ongletEnHaut] };
    const panneau = {
        id: 'jellyfin-enhanced-panel',
        isConnected: true,
        classList: { contains: () => false },
        hasAttribute: () => false,
        getAttribute: () => '',
        querySelector: () => actif,
        querySelectorAll: () => [actif],
        contains: (el) => el === actif,
    };
    const body = { closest: () => null, classList: { contains: () => false } };
    const document = {
        activeElement: actif,
        body,
        documentElement: { classList: { contains: () => false, add() {} } },
        head: { appendChild() {} },
        createElement: () => ({ textContent: '' }),
        getElementById: () => null,
        querySelectorAll: (s) => (fenetre && s.includes('#jellyfin-enhanced-panel') ? [panneau] : []),
        querySelector: (s) => (s === '.skinHeader' ? enTete : null),
        addEventListener: (type, f) => ecouteurs.document.push({ type, f }),
    };
    const window = {
        innerWidth: 1920,
        innerHeight: 1080,
        addEventListener: (type, f) => ecouteurs.window.push({ type, f }),
        scrollTo: () => defilements.push('haut de page'),
    };

    new Function(
        'window', 'document', 'navigator', 'location', 'getComputedStyle', 'MutationObserver', 'setInterval',
        'setTimeout', 'requestAnimationFrame', 'HTMLElement', 'Event',
        source,
    )(
        window, document, { userAgent: 'Android 12' }, { hash: '#/home' },
        () => ({ display: 'block', visibility: 'visible' }),
        class { observe() {} disconnect() {} },
        () => {},
        (f) => attentes.push(f),
        () => {},
        class {},
        class { constructor(type) { this.type = type; } },
    );

    // Comme le navigateur : d'abord les écouteurs de la fenêtre, puis ceux du document
    const touche = (key, { repeat = false } = {}) => {
        let arretee = false;
        const e = {
            key, repeat, keyCode: 0, isTrusted: true, target: actif, defaultPrevented: false,
            preventDefault() { this.defaultPrevented = true; },
            stopImmediatePropagation() { arretee = true; },
            stopPropagation() { arretee = true; },
        };
        for (const l of [...ecouteurs.window, ...ecouteurs.document]) {
            if (l.type === 'keydown' && !arretee) l.f(e);
        }
        attentes.splice(0).forEach((f) => f());
        return e;
    };

    return { touche, defilements, ongletEnHaut };
}

test('fenêtre de plugin : Droite et Gauche règlent le curseur', () => {
    const curseur = element({ type: 'range' });
    const m = monde(curseur, { fenetre: true });
    m.touche('ArrowRight');
    m.touche('ArrowLeft');
    assert.deepEqual(curseur.journal, ['plus', 'input', 'change', 'moins', 'input', 'change']);
});

test('fenêtre de plugin : Haut et Bas ne règlent pas le curseur', () => {
    const curseur = element({ type: 'range' });
    const m = monde(curseur, { fenetre: true });
    m.touche('ArrowDown');
    assert.deepEqual(curseur.journal, []);
});

test('fenêtre de plugin : OK coche la case, une seule fois par appui', () => {
    for (const type of ['checkbox', 'radio']) {
        const coche = element({ type });
        const m = monde(coche, { fenetre: true });
        assert.equal(m.touche('Enter').defaultPrevented, true);
        m.touche('Enter', { repeat: true });
        assert.deepEqual(coche.journal, ['clic'], type);
    }
});

test('hors d’une fenêtre, OK sur une case est laissé à la page', () => {
    const coche = element({ type: 'checkbox' });
    const m = monde(coche);
    assert.equal(m.touche('Enter').defaultPrevented, false);
    assert.deepEqual(coche.journal, []);
});

test('fenêtre Media Carousel : Haut en haut de fenêtre ne fait pas remonter la page derrière', () => {
    const bouton = element({ zones: ['[aria-modal="true"]'] });
    const m = monde(bouton);
    m.touche('ArrowUp');
    assert.deepEqual(m.defilements, []);
    assert.deepEqual(m.ongletEnHaut.journal, []);
});

test('sur une page, Haut sur la première ligne atteint toujours l’en-tête', () => {
    const carte = element();
    const m = monde(carte);
    m.touche('ArrowUp');
    assert.deepEqual(m.ongletEnHaut.journal, ['focus']);
    assert.deepEqual(m.defilements, ['haut de page']);
});
