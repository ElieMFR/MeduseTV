// Navigation à la télécommande dans les fenêtres de plugins (tvfocus.js) : `isVisible` et `moveInside`,
// exécutés sur tvfocus.js lui-même. Les deux fonctions sont découpées dans le fichier entre deux repères puis
// évaluées avec des éléments simulés (position, taille, visibilité), sans navigateur ni jsdom ni dépendance npm.
// Même principe que tests/client/bell.test.mjs de NotifySync.
//
// Lancer :  node --test tests/client/tvfocus.test.mjs
// Essayer une copie modifiée de tvfocus.js :  TVFOCUS_JS=chemin/vers/copie.js node --test tests/client/tvfocus.test.mjs
// Si tvfocus.js change de forme, le test échoue avec « repère introuvable » : mettre les repères à jour.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const chemin = process.env.TVFOCUS_JS || fileURLToPath(new URL('../../app/src/main/assets/native/tvfocus.js', import.meta.url));
// Le fichier est en CRLF dans l'arbre de travail Windows : les repères sont cherchés avec des fins de ligne LF
const source = readFileSync(chemin, 'utf8').replace(/\r\n/g, '\n');

// Texte de `source` depuis `debut` jusqu'à `fin` compris (ou exclu si `inclure` est faux)
function decouper(debut, fin, inclure = false) {
    const a = source.indexOf(debut);
    const b = source.indexOf(fin, a);
    if (a < 0 || b < 0) throw new Error(`repère introuvable dans ${chemin} : « ${(a < 0 ? debut : fin).trim()} »`);
    return source.slice(a, inclure ? b + fin.length : b);
}

const code = [
    decouper('    const FOCUSABLE', '    const inOverlay'), // FOCUSABLE, KEYS, isVisible
    decouper('    const moveInside', '        return best;\n    };\n', true),
    decouper('    const visibleBanner', '    });\n', true),
    decouper('    const JE_PAGES', '        return { next: moveInside(page, active, dir) };\n    };\n', true),
    decouper('    const jeFocusKey', '        || same[Math.min(index, same.length - 1)];\n    };\n', true),
].join('\n');

// Écran de la TV : 1920 x 1080 (viewport fixé par nativeshell.js)
const fenetre = { innerWidth: 1920, innerHeight: 1080 };
const getComputedStyle = (el) => ({ visibility: el.visibility });
// `document` simulé : visibleBanner l'interroge avec le sélecteur des bannières (rempli par chaque test)
const page = { bannieres: [] };
const document = {
    querySelectorAll(selecteur) {
        assert.equal(selecteur, '.editorsChoiceContainer .splide', 'visibleBanner ne cherche que les bannières');
        return page.bannieres;
    },
};
const { FOCUSABLE, isVisible, moveInside, visibleBanner, jePageStep, jeFocusKey, jeRestoreTarget } = new Function(
    'window',
    'getComputedStyle',
    'document',
    `${code}\nreturn { FOCUSABLE, isVisible, moveInside, visibleBanner, jePageStep, jeFocusKey, jeRestoreTarget };`,
)(fenetre, getComputedStyle, document);

// Élément simulé : coin haut-gauche (left, top), taille, et ce que jellyfin ou le navigateur en dirait
function element(left, top, { largeur = 200, hauteur = 60, affiche = true, visibility = 'visible', nom = `${left},${top}` } = {}) {
    return {
        nom,
        offsetParent: affiche ? {} : null, // null = display:none, ou dans un parent caché
        visibility,
        getBoundingClientRect: () => ({ left, top, width: largeur, height: hauteur, right: left + largeur, bottom: top + hauteur }),
    };
}

// Conteneur simulé : moveInside l'interroge avec le sélecteur FOCUSABLE et reçoit les éléments dans l'ordre du DOM
function conteneur(...elements) {
    return {
        querySelectorAll(selecteur) {
            assert.equal(selecteur, FOCUSABLE, 'moveInside ne cherche que les éléments focalisables');
            return elements;
        },
    };
}

test('isVisible : un élément affiché dans l\'écran est visible', () => {
    assert.equal(isVisible(element(100, 100)), true);
});

test('isVisible : rien, ou un élément non affiché, n\'est pas visible', () => {
    assert.equal(isVisible(null), false);
    assert.equal(isVisible(undefined), false);
    assert.equal(isVisible(element(100, 100, { affiche: false })), false);
});

test('isVisible : un élément sans largeur ou sans hauteur n\'est pas visible', () => {
    assert.equal(isVisible(element(100, 100, { largeur: 0 })), false);
    assert.equal(isVisible(element(100, 100, { hauteur: 0 })), false);
});

test('isVisible : visibility:hidden n\'est pas visible', () => {
    assert.equal(isVisible(element(100, 100, { visibility: 'hidden' })), false);
});

test('isVisible : hors de l\'écran n\'est pas visible', () => {
    assert.equal(isVisible(element(100, -200)), false, 'au-dessus');
    assert.equal(isVisible(element(-300, 100)), false, 'à gauche');
    assert.equal(isVisible(element(100, 1080)), false, 'sous le bord du bas');
    assert.equal(isVisible(element(1920, 100)), false, 'au-delà du bord droit');
});

test('isVisible : un élément qui dépasse un peu du bord reste visible', () => {
    assert.equal(isVisible(element(100, 1050)), true, 'bas coupé par le bord');
    assert.equal(isVisible(element(100, -30)), true, 'haut coupé par le bord');
});

// Quatre éléments en grille :  A B
//                              C D
const A = element(100, 100, { nom: 'A' });
const B = element(500, 100, { nom: 'B' });
const C = element(100, 300, { nom: 'C' });
const D = element(500, 300, { nom: 'D' });
const grille = conteneur(A, B, C, D);

test('moveInside : va vers l\'élément le plus proche dans la direction de la flèche', () => {
    assert.equal(moveInside(grille, A, 'right'), B);
    assert.equal(moveInside(grille, A, 'down'), C);
    assert.equal(moveInside(grille, D, 'left'), C);
    assert.equal(moveInside(grille, D, 'up'), B);
});

test('moveInside : rien dans cette direction, rien ne bouge (le focus reste)', () => {
    assert.equal(moveInside(grille, A, 'left'), null);
    assert.equal(moveInside(grille, A, 'up'), null);
    assert.equal(moveInside(grille, D, 'right'), null);
    assert.equal(moveInside(grille, D, 'down'), null);
});

test('moveInside : un élément sur la même ligne n\'est pas « en dessous »', () => {
    // A et B ont le même centre vertical : Bas depuis A ne peut pas viser B
    assert.equal(moveInside(conteneur(A, B), A, 'down'), null);
    assert.equal(moveInside(conteneur(A, B), A, 'up'), null);
});

test('moveInside : l\'élément dans l\'axe gagne contre un élément un peu plus proche mais décalé', () => {
    // Depuis A (centre 200,130), Bas : H est à 300 px dessous dans l'axe ; V est à 100 px dessous mais décalé de 400 px
    // (score = distance + 2 x décalage : H vaut 300, V vaut 900)
    const H = element(100, 400, { nom: 'H' });
    const V = element(500, 200, { nom: 'V' });
    assert.equal(moveInside(conteneur(A, V, H), A, 'down'), H);
});

test('moveInside : saute les éléments cachés', () => {
    const cache = element(100, 300, { nom: 'cache', affiche: false });
    const invisible = element(100, 400, { nom: 'invisible', visibility: 'hidden' });
    const suivant = element(100, 500, { nom: 'suivant' });
    assert.equal(moveInside(conteneur(A, cache, invisible, suivant), A, 'down'), suivant);
});

test('moveInside : le focus n\'est pas dans la fenêtre, on prend le premier élément visible', () => {
    const ailleurs = element(900, 900, { nom: 'ailleurs' });
    const cache = element(100, 100, { nom: 'cache', affiche: false });
    assert.equal(moveInside(conteneur(cache, A, B), ailleurs, 'down'), A);
    assert.ok(!moveInside(conteneur(cache), ailleurs, 'down'), 'fenêtre sans élément visible : rien à focaliser');
});

// Point 4 de l'audit du 2026-11-11, décision d'Elie en attente (../_jellyfin-kit/projets/jellyfin-android-tv/A-DECIDER.md) :
// dans une fenêtre de plugin plus haute que l'écran (la fenêtre « Demander » d'une série à nombreuses saisons), ce qui est
// sous le bord de l'écran est écarté par isVisible, donc Bas ne l'atteint jamais et scrollIntoView n'est jamais appelé.
// `todo` : ce test échoue aujourd'hui et ne fait pas échouer la suite ; quand le comportement sera corrigé, il passera.
test('moveInside : un élément sous le bord de l\'écran reste atteignable avec Bas', { todo: 'A-DECIDER n° 4 : décision en attente' }, () => {
    const dernier = element(100, 1080 + 400, { nom: 'sous le bord' });
    assert.equal(moveInside(conteneur(A, C, dernier), C, 'down'), dernier);
});

// Bannière « choix de l'éditeur » simulée : position, taille, et présence d'une diapositive active
function banniere({ top = 149, hauteur = 6, affichee = true, diapositive = true } = {}) {
    return {
        offsetParent: affichee ? {} : null,
        getBoundingClientRect: () => ({ top, height: hauteur, bottom: top + hauteur }),
        querySelector: (sel) => (sel === '.splide__slide.is-active' && diapositive ? {} : null),
    };
}

test("visibleBanner : une bannière remplie, en haut de l'écran, est retenue", () => {
    const b = banniere({ hauteur: 500, diapositive: true });
    page.bannieres = [b];
    assert.equal(visibleBanner(), b);
});

test("visibleBanner : une bannière vide (sans diapositive active) n'est pas retenue, Bas peut atteindre les cartes (D12)", () => {
    page.bannieres = [banniere({ hauteur: 6, diapositive: false })];
    assert.equal(visibleBanner(), undefined);
});

test("visibleBanner : cachée ou sous la moitié de l'écran, elle n'est pas retenue", () => {
    page.bannieres = [banniere({ affichee: false, hauteur: 500 }), banniere({ top: 900, hauteur: 300 })];
    assert.equal(visibleBanner(), undefined);
});

test("visibleBanner : parmi plusieurs bannières, la première remplie est retenue", () => {
    const vide = banniere({ diapositive: false, hauteur: 500 });
    const pleine = banniere({ diapositive: true, hauteur: 500 });
    page.bannieres = [vide, pleine];
    assert.equal(visibleBanner(), pleine);
});

// Pages Demandes et Calendrier de Jellyfin Enhanced : Droite/Gauche sans voisin ne doivent pas sauter à l'onglet du haut
function dansPage(el, page) {
    el.closest = (sel) => (page && sel.includes('#je-native-tab-panel-requests') ? page : null);
    return el;
}

test("jePageStep : sans voisin à droite, la touche est prise en charge et le focus reste (pas de saut vers l'onglet)", () => {
    const dernier = element(1000, 500, { largeur: 100 });
    const page = conteneur(element(100, 500), dernier);
    const pas = jePageStep(dansPage(dernier, page), 'right');
    assert.ok(pas, 'la touche doit être gérée ici');
    assert.ok(!pas.next, 'aucun voisin : le focus ne bouge pas');
});

test('jePageStep : avec un voisin à droite, le focus va dessus', () => {
    const a = element(100, 500, { largeur: 100 });
    const b = element(400, 500, { largeur: 100 });
    const page = conteneur(a, b);
    assert.equal(jePageStep(dansPage(a, page), 'right').next, b);
});

test('jePageStep : Haut, Bas et les éléments hors de ces pages ne sont pas touchés', () => {
    const a = element(100, 500);
    assert.equal(jePageStep(dansPage(a, conteneur(a)), 'down'), null);
    assert.equal(jePageStep(dansPage(element(0, 0), null), 'right'), null);
    assert.equal(jePageStep(null, 'right'), null);
});

// Page Demandes reconstruite par le plugin (innerHTML) : retrouver le bouton qui avait le focus (sondage de 30 s)
function bouton(cls, data = {}, text = '') {
    return { classList: [cls], dataset: data, textContent: text };
}
const pageDe = (...boutons) => ({ querySelectorAll: (sel) => boutons.filter((b) => `.${b.classList[0]}` === sel) });

test('jeRestoreTarget : après reconstruction, le bouton est retrouvé par son identifiant, pas par sa place', () => {
    const avant = bouton('je-request-remove-btn', { requestId: '42' });
    const cle = jeFocusKey(avant);
    const autre = bouton('je-request-remove-btn', { requestId: '7' });
    const meme = bouton('je-request-remove-btn', { requestId: '42' });
    // la liste a changé : le bouton 42 est maintenant en deuxième position (il était en première)
    assert.equal(jeRestoreTarget(pageDe(autre, meme), cle, 0), meme);
});

test('jeRestoreTarget : un bouton sans data-* (filtre) est retrouvé par son texte', () => {
    const cle = jeFocusKey(bouton('je-requests-tab', {}, 'Disponible'));
    const a = bouton('je-requests-tab', {}, 'Tous');
    const b = bouton('je-requests-tab', {}, 'Disponible');
    assert.equal(jeRestoreTarget(pageDe(a, b), cle, 4), b);
});

test('jeRestoreTarget : si la carte a disparu, le voisin du même rang reçoit le focus (jamais <body>)', () => {
    const cle = jeFocusKey(bouton('je-request-remove-btn', { requestId: '42' }));
    const x = bouton('je-request-remove-btn', { requestId: '1' });
    const y = bouton('je-request-remove-btn', { requestId: '2' });
    assert.equal(jeRestoreTarget(pageDe(x, y), cle, 1), y);
    assert.equal(jeRestoreTarget(pageDe(x, y), cle, 9), y, 'rang trop grand : le dernier');
});

test("jeFocusKey : un élément sans classe je-* n'est pas suivi", () => {
    assert.equal(jeFocusKey(bouton('autre-classe')), null);
    assert.equal(jeFocusKey(null), null);
});

// Vieilles TV (Android 9 et moins) : les rangées de l'accueil hors écran ne calculent pas leurs styles (mesure Philips :
// recalcul à froid environ 3,5 s au lieu de 6,5 s). La règle doit rester dans le bloc `tv-lite`, pas sur les TV récentes.
test('tv-lite : content-visibility sur les rangées de l\'accueil', () => {
    const bloc = decouper("classList.add('tv-lite')", "document.head.appendChild(lite)");
    assert.match(bloc, /\.homePage \.verticalSection:not\(\.editorsChoiceContainer\) \{ content-visibility: auto; contain-intrinsic-size: auto 400px; \}/);
});
