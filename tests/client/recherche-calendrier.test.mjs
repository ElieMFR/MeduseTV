// Retour sur la recherche et calendrier de Jellyfin Enhanced (tvfocus.js), avec des éléments simulés.
// Lancer :  node --test tests/client/recherche-calendrier.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const source = readFileSync(fileURLToPath(new URL('../../app/src/main/assets/native/tvfocus.js', import.meta.url)), 'utf8')
    .replace(/\r\n/g, '\n');
const bloc = (debut, fin) => {
    const a = source.indexOf(debut);
    const b = source.indexOf(fin, a);
    if (a < 0 || b < 0) throw new Error(`repère introuvable : « ${a < 0 ? debut : fin} »`);
    return source.slice(a, b);
};

// Page de recherche simulée : les cartes sont ajoutées après la page, comme les résultats du serveur
function monter() {
    const ecouteurs = {};
    const journal = [];
    let page = null;
    let observer;
    const nouvellePage = () => {
        const cartes = [];
        const p = {
            cartes,
            querySelectorAll: (s) => cartes.filter((c) => s.includes(`"${c.dataset.id}"`)),
            ajouter(id, nom) {
                const c = {
                    dataset: { id },
                    closest: (s) => (s === '#searchPage' ? p : c),
                    focus: () => journal.push(nom),
                    scrollIntoView() {},
                };
                cartes.push(c);
                return c;
            },
        };
        return p;
    };
    const location = { hash: '#/search?query=slime' };
    const ecouter = (type, f) => { (ecouteurs[type] ||= []).push(f); };
    new Function('document', 'window', 'location', 'MutationObserver', bloc('    let searchMemory', '    // Fenêtre « Demander une série »'))(
        { addEventListener: ecouter, querySelector: () => page, documentElement: {} },
        { addEventListener: ecouter },
        location,
        class { constructor(f) { observer = f; } observe() {} },
    );
    return {
        journal,
        location,
        nouvellePage,
        afficher(p) { page = p; observer(); },
        emettre: (type, target) => ecouteurs[type].forEach((f) => f({ target })),
    };
}

// Choisir la deuxième carte, ouvrir sa fiche, puis revenir
function allerRetour(m, { avant = () => {} } = {}) {
    const p1 = m.nouvellePage();
    m.afficher(p1);
    p1.ajouter('a', 'A');
    m.emettre('focusin', p1.ajouter('b', 'B'));
    m.afficher(null);
    avant();
    const p2 = m.nouvellePage();
    m.afficher(p2);
    return p2;
}

test('retour sur la recherche : la carte choisie est reprise quand les résultats arrivent', () => {
    const m = monter();
    const p = allerRetour(m);
    p.ajouter('a', 'A');
    p.ajouter('b', 'B');
    m.afficher(p);
    assert.deepEqual(m.journal, ['B']);
});

test('une autre recherche ne reprend pas l\'ancienne carte', () => {
    const m = monter();
    const p = allerRetour(m, { avant: () => { m.location.hash = '#/search'; } });
    p.ajouter('b', 'B');
    m.afficher(p);
    assert.deepEqual(m.journal, []);
});

test('une touche appuyée avant les résultats garde la sélection de l\'utilisateur', () => {
    const m = monter();
    const p = allerRetour(m);
    m.emettre('keydown');
    p.ajouter('b', 'B');
    m.afficher(p);
    assert.deepEqual(m.journal, []);
});

test('calendrier : les blocs deviennent sélectionnables et OK les clique', () => {
    const classes = new Set();
    const journal = [];
    const bloc1 = {
        classList: { contains: (c) => classes.has(c), add: (c) => classes.add(c) },
        matches: () => true,
        click: () => journal.push('clic'),
    };
    let touche;
    const document = { activeElement: bloc1, querySelectorAll: () => [bloc1] };
    const marquer = new Function(
        'document',
        'window',
        `${bloc('    const CALENDAR_ITEMS', '    const fixSeerrCards')}\nreturn markCalendarItems;`,
    )(document, { addEventListener: (type, f) => { touche = f; } });
    marquer();
    assert.ok(classes.has('focusable'));
    assert.equal(bloc1.tabIndex, 0);
    const ok = { key: 'Enter', preventDefault() {}, stopImmediatePropagation() {} };
    touche(ok);
    touche({ ...ok, repeat: true });
    assert.deepEqual(journal, ['clic']);
});

test('demande de série : la saison choisie est reprise après que la liste est redessinée', () => {
    const journal = [];
    const body = {};
    let focusin;
    let redessine;
    let saison = null;
    const document = {
        body,
        documentElement: {},
        activeElement: body,
        addEventListener: (type, f) => { focusin = f; },
        querySelector: (s) => (s.includes('"3"') ? saison : null),
    };
    new Function('document', 'MutationObserver', bloc('    let season = null;', '    // Retenir où était'))(
        document,
        class { constructor(f) { redessine = f; } observe() {} disconnect() {} },
    );
    const boite = { dataset: { seasonNumber: '3' }, offsetParent: {}, focus: () => journal.push('saison 3') };
    boite.closest = () => boite;
    focusin({ target: boite });
    saison = boite;
    redessine();
    assert.deepEqual(journal, ['saison 3']);
    // La sélection a quitté la liste : on ne la ramène plus
    focusin({ target: { closest: () => null } });
    redessine();
    assert.deepEqual(journal, ['saison 3']);
});

test('menu de jellyfin : il n\'est pas pris pour un panneau de l\'en-tête', () => {
    assert.ok(source.includes("!e.closest('.skinHeader, .dialogContainer')"));
});
