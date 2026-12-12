// Deux défauts relevés sur la Philips le 2026-11-29 :
// - après une lecture abandonnée (serveur arrêté), la fiche revenait sans aucune sélection ;
// - lecteur web, la carte « Épisode suivant » recouvrait les sous-titres.
// tvfocus.js est exécuté en entier avec un document simulé réduit à ce que ces deux fonctions interrogent.
//
// Lancer :  node --test tests/client/retour-et-sous-titres.test.mjs
// Essayer une copie modifiée de tvfocus.js :  TVFOCUS_JS=chemin/vers/copie.js node --test tests/client/retour-et-sous-titres.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const chemin = process.env.TVFOCUS_JS || fileURLToPath(new URL('../../app/src/main/assets/native/tvfocus.js', import.meta.url));
const source = readFileSync(chemin, 'utf8');

const CARTE = '.upNextContainer:not(.hide):not(.upNextDialog-hidden)';
const PAGE = '.page:not(.hide), .mainAnimatedPage:not(.hide)';

function monde() {
    const ecouteurs = [];
    const intervalles = [];
    const attentes = [];
    const styles = [];
    const location = { hash: '#/details' };
    const scene = { carte: null, video: null, page: null };

    class Element {
        constructor({ top = 100, height = 60, affiche = true } = {}) {
            Object.assign(this, { top, height, affiche, classes: new Set() });
        }
        get offsetParent() { return this.affiche ? {} : null; }
        getBoundingClientRect() {
            return { left: 0, top: this.top, width: 200, height: this.height, right: 200, bottom: this.top + this.height };
        }
        closest() { return null; }
        focus() {
            document.activeElement = this;
            ecouteurs.filter((l) => l.type === 'focusin').forEach((l) => l.f({ target: this }));
        }
    }
    const body = { closest: () => null, classList: { contains: () => false } };
    const document = {
        activeElement: body,
        body,
        documentElement: { classList: { contains: () => false, add() {} } },
        head: { appendChild: (s) => styles.push(s) },
        createElement: () => ({ textContent: '' }),
        getElementById: () => null,
        querySelectorAll: () => [],
        querySelector(s) {
            if (s === CARTE) {
                const c = scene.carte;
                return c && !c.classes.has('hide') && !c.classes.has('upNextDialog-hidden') ? c : null;
            }
            if (s === 'video.htmlvideoplayer') return scene.video;
            if (s === PAGE) return scene.page;
            return null;
        },
        addEventListener: (type, f) => ecouteurs.push({ type, f }),
    };
    const window = { innerWidth: 1920, innerHeight: 1080, addEventListener() {} };

    new Function(
        'window', 'document', 'navigator', 'location', 'getComputedStyle', 'MutationObserver', 'setInterval',
        'setTimeout', 'requestAnimationFrame', 'HTMLElement',
        source,
    )(
        window, document, { userAgent: 'Android 12' }, location,
        () => ({ display: 'block', visibility: 'visible' }),
        class { observe() {} disconnect() {} },
        (f) => intervalles.push(f),
        (f) => attentes.push(f),
        () => {},
        Element,
    );

    return {
        document, window, location, scene, Element,
        tic: () => intervalles.forEach((f) => f()),
        attendre: () => attentes.splice(0).forEach((f) => f()),
        styles: () => styles.map((s) => s.textContent).join('\n'),
    };
}

// Fiche affichée avec son bouton de lecture
function fiche() {
    const m = monde();
    const reprendre = new m.Element({ top: 620 });
    const autre = new m.Element({ top: 800 });
    m.scene.page = { querySelectorAll: (s) => (s === '.btnPlay' ? [reprendre] : [autre]) };
    const retrouver = () => {
        m.window.TvFocus.restoreSelection();
        m.attendre();
        return m.document.activeElement;
    };
    return { ...m, reprendre, autre, retrouver };
}

test('au retour d\'un écran natif, la dernière sélection perdue est rendue', () => {
    const m = fiche();
    m.autre.focus();
    m.document.activeElement = m.document.body;
    assert.equal(m.retrouver(), m.autre);
});

test('au retour des réglages, la sélection signalée sur le corps de la page ne remplace pas la dernière', () => {
    const m = fiche();
    m.autre.focus();
    // Ce que fait la WebView quand elle reprend la main : un focusin sur le corps de la page
    const corps = Object.setPrototypeOf(m.document.body, m.Element.prototype);
    Object.assign(corps, { top: 0, height: 1080, affiche: true });
    corps.focus();
    assert.equal(m.retrouver(), m.autre);
});

test('au retour sans dernière sélection encore affichée, le bouton de lecture de la fiche est sélectionné', () => {
    const m = fiche();
    assert.equal(m.retrouver(), m.reprendre);
    m.autre.focus();
    m.autre.affiche = false;
    m.document.activeElement = m.document.body;
    assert.equal(m.retrouver(), m.reprendre);
});

test('au retour, une sélection déjà là n\'est pas déplacée', () => {
    const m = fiche();
    m.autre.focus();
    assert.equal(m.retrouver(), m.autre);
});

// Lecteur web avec la carte à 466 px du bas, comme sur la Philips
function lecteur() {
    const m = monde();
    m.location.hash = '#/video';
    m.scene.carte = new m.Element({ top: 614, height: 412 });
    m.scene.video = { textTracks: [{ mode: 'showing', cues: [{ line: -4 }] }] };
    return m;
}

test('carte affichée : chaque rendu de sous-titres passe au-dessus d\'elle', () => {
    const m = lecteur();
    m.tic();
    const css = m.styles();
    assert.match(css, /\.htmlvideoplayer::-webkit-media-text-track-container \{ transform: translateY\(-466px\)/);
    assert.match(css, /\.videoSubtitles \{ bottom: 466px !important; \}/);
    assert.match(css, /\.libassjs-canvas-parent, \.videoPlayerContainer > canvas \{ transform: translateY\(-466px\)/);
});

test('carte fermée, retirée ou lecteur quitté : les sous-titres reprennent leur place', () => {
    const quitter = [
        (m) => m.scene.carte.classes.add('upNextDialog-hidden'),
        (m) => m.scene.carte.classes.add('hide'),
        (m) => { m.scene.carte = null; },
        (m) => { m.scene.carte.height = 0; },
        (m) => { m.location.hash = '#/details'; },
    ];
    for (const partir of quitter) {
        const m = lecteur();
        m.tic();
        assert.match(m.styles(), /466px/);
        partir(m);
        m.tic();
        assert.doesNotMatch(m.styles(), /466px/, String(partir));
    }
});

test('pistes du navigateur réglées en haut de l\'écran : elles ne sont pas poussées hors de l\'écran', () => {
    const m = lecteur();
    m.scene.video.textTracks[0].cues[0].line = 1;
    m.tic();
    assert.doesNotMatch(m.styles(), /text-track-container/);
    assert.match(m.styles(), /\.videoSubtitles/);
});

// Relevé sur la Freebox avec le serveur réel le 2026-12-12 : Retour sur la carte quittait la vidéo
function lecteurAvecCarte() {
    const m = monde();
    let fermetures = 0;
    m.location.hash = '#/video';
    m.scene.carte = new m.Element({ top: 650 });
    m.scene.carte.querySelector = (s) => (s === '.btnHide' ? {
        click() {
            fermetures += 1;
            m.scene.carte.classes.add('upNextDialog-hidden');
        },
    } : null);
    return { ...m, fermetures: () => fermetures };
}

test('Retour sur la carte « Épisode suivant » la ferme sans quitter la vidéo, puis Retour reprend son rôle', () => {
    const m = lecteurAvecCarte();
    assert.equal(m.window.TvFocus.closeTopModal(), true);
    assert.equal(m.fermetures(), 1);
    assert.equal(m.window.TvFocus.closeTopModal(), false);
});

test('hors du lecteur, une carte restée dans la page ne retient pas Retour', () => {
    const m = lecteurAvecCarte();
    m.location.hash = '#/details';
    assert.equal(m.window.TvFocus.closeTopModal(), false);
    assert.equal(m.fermetures(), 0);
});
