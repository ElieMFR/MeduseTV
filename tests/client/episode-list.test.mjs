// Liste des épisodes d'InPlayerEpisodePreview à la télécommande (défaut du 2026-11-29 sur la Philips : rien de
// sélectionné à l'ouverture, Bas allait derrière la liste, Retour quittait la lecture).
// tvfocus.js est exécuté en entier avec un document simulé (sans navigateur, jsdom ni dépendance npm). La liste
// reprend la structure des gabarits du plugin 2.5.0 (Web/Components/*.ts).
//
// Lancer :  node --test tests/client/episode-list.test.mjs
// Essayer une copie modifiée de tvfocus.js :  TVFOCUS_JS=chemin/vers/copie.js node --test tests/client/episode-list.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const chemin = process.env.TVFOCUS_JS || fileURLToPath(new URL('../../app/src/main/assets/native/tvfocus.js', import.meta.url));
const source = readFileSync(chemin, 'utf8');

// Sélecteur CSS réduit : listes, descendance, balise, #id, .classe, [attribut], :not(...)
function correspondSimple(el, selecteur) {
    let reste = selecteur.replace(/:not\(([^()]*)\)/g, (_, s) => (correspondSimple(el, s) ? '\u0000' : ''));
    const morceaux = reste.match(/\u0000|^[a-z*][\w-]*|#[\w-]+|\.[\w-]+|\[[^\]]*\]|:[\w-]+/gi) || [];
    return morceaux.every((m) => {
        if (m === '\u0000') return false;
        if (m === '*') return true;
        if (m[0] === '#') return el.id === m.slice(1);
        if (m[0] === '.') return el.classes.has(m.slice(1));
        if (m[0] === ':') return false;
        if (m[0] === '[') {
            const [, nom, op, valeur] = /\[([\w-]+)(?:([*^]?=)"?([^"\]]*)"?)?\]/.exec(m);
            const v = nom === 'class' ? [...el.classes].join(' ') : nom === 'id' ? el.id : el.attributs[nom];
            if (v === undefined || v === '') return false;
            if (!op) return true;
            if (op === '=') return v === valeur;
            return op === '^=' ? v.startsWith(valeur) : v.includes(valeur);
        }
        return el.tag === m.toLowerCase();
    });
}
function correspond(el, selecteur) {
    return selecteur.split(',').some((s) => {
        const parties = s.trim().split(/\s+(?![^(]*\))/);
        if (!correspondSimple(el, parties.pop())) return false;
        let parent = el.parent;
        while (parties.length && parent) {
            if (correspondSimple(parent, parties[parties.length - 1])) parties.pop();
            parent = parent.parent;
        }
        return !parties.length;
    });
}

function monde() {
    const ecouteurs = [];
    const observateurs = [];
    const images = [];
    const minuteurs = [];
    const journal = { clics: [], touches: [] };
    let document;

    class Element {
        constructor(tag, { id = '', cls = '', attributs = {}, disabled = false } = {}, enfants = []) {
            this.tag = tag;
            this.id = id;
            this.classes = new Set(cls.split(' ').filter(Boolean));
            this.attributs = attributs;
            this.disabled = disabled;
            this.parent = null;
            this.children = [];
            this.dataset = {};
            this.style = {};
            this.title = '';
            this.innerText = '';
            this.tabIndex = tag === 'button' ? 0 : -1;
            this.onclick = null;
            enfants.forEach((e) => this.appendChild(e));
        }
        get classList() {
            const c = this.classes;
            return {
                contains: (n) => c.has(n), add: (n) => c.add(n), remove: (n) => c.delete(n), [Symbol.iterator]: () => c[Symbol.iterator](),
            };
        }
        get className() { return [...this.classes].join(' '); }
        get tagName() { return this.tag.toUpperCase(); }
        get isConnected() { return this === document.documentElement || !!this.parent?.isConnected; }
        get offsetParent() {
            for (let e = this; e; e = e.parent) if (e.classes.has('hide')) return null;
            return this.parent;
        }
        appendChild(e) { e.parent = this; this.children.push(e); return e; }
        replaceChildren(...enfants) {
            [...this.children].forEach((e) => e.remove());
            enfants.forEach((e) => this.appendChild(e));
        }
        remove() {
            if (this.contains(document.activeElement)) document.activeElement = document.body;
            if (this.parent) this.parent.children.splice(this.parent.children.indexOf(this), 1);
            this.parent = null;
        }
        contains(e) { for (; e; e = e.parent) if (e === this) return true; return false; }
        descendants() { return this.children.flatMap((e) => [e, ...e.descendants()]); }
        querySelectorAll(s) { return this.descendants().filter((e) => correspond(e, s)); }
        querySelector(s) { return this.querySelectorAll(s)[0] || null; }
        matches(s) { return correspond(this, s); }
        closest(s) { for (let e = this; e; e = e.parent) if (correspond(e, s)) return e; return null; }
        getBoundingClientRect() {
            const t = this.offsetParent ? 100 : 0;
            return { left: 0, top: 0, width: t, height: t, right: t, bottom: t };
        }
        focus() {
            // Comme le navigateur : un div sans tabindex ne prend pas le focus
            if (this.tabIndex < 0 || this.disabled || !this.isConnected) return;
            document.activeElement = this;
            ecouteurs.filter((l) => l.cible === document && l.type === 'focusin').forEach((l) => l.f({ target: this }));
        }
        blur() { document.activeElement = document.body; }
        click() {
            journal.clics.push(this.id || this.className);
            for (let e = this; e; e = e.parent) e.onclick?.();
        }
        scrollIntoView() {}
        dispatchEvent(ev) { journal.touches.push(ev.key); return true; }
    }
    const el = (tag, options, enfants) => new Element(tag, options, enfants);

    const body = el('body');
    const head = el('head');
    const html = el('html', { cls: 'layout-tv' }, [head, body]);
    const ecouter = (cible) => (type, f, capture) => ecouteurs.push({ cible, type, f, capture: !!capture });
    document = {
        documentElement: html,
        body,
        head,
        activeElement: body,
        createElement: (tag) => el(tag),
        querySelectorAll: (s) => html.querySelectorAll(s),
        querySelector: (s) => html.querySelector(s),
        getElementById: (id) => html.descendants().find((e) => e.id === id) || null,
        contains: (e) => html.contains(e),
    };
    document.addEventListener = ecouter(document);
    const window = { innerWidth: 1920, innerHeight: 1080 };
    window.addEventListener = ecouter(window);

    new Function(
        'window', 'document', 'navigator', 'location', 'getComputedStyle', 'MutationObserver', 'setInterval',
        'setTimeout', 'requestAnimationFrame', 'KeyboardEvent', 'HTMLElement',
        source,
    )(
        window, document, { userAgent: 'Android 12' }, { hash: '#/video' },
        () => ({ display: 'block', visibility: 'visible', opacity: '1', position: 'static' }),
        class { constructor(f) { this.f = f; } observe() { observateurs.push(this.f); } disconnect() {} },
        () => 0,
        (f) => minuteurs.push(f),
        (f) => images.push(f),
        class { constructor(type, init) { Object.assign(this, { type }, init); } },
        Element,
    );

    // Le DOM a changé : les observateurs puis la prochaine image
    const rafraichir = () => {
        observateurs.forEach((f) => f([]));
        images.splice(0).forEach((f) => f());
    };
    // Touche de la télécommande : écouteurs de window en capture, dans l'ordre. Rend vrai si elle n'atteint pas le lecteur
    const touche = (key, { repeat = false } = {}) => {
        let arretee = false;
        const e = {
            key, repeat, isTrusted: true, defaultPrevented: false,
            preventDefault() { this.defaultPrevented = true; },
            stopImmediatePropagation() { arretee = true; },
        };
        for (const l of ecouteurs.filter((x) => x.cible === window && x.type === 'keydown' && x.capture)) {
            if (arretee) break;
            l.f(e);
        }
        images.splice(0).forEach((f) => f());
        return arretee && e.defaultPrevented;
    };
    return { document, window, el, journal, rafraichir, touche };
}

// Ligne d'un épisode (ListElementTemplate.ts) ; l'épisode en cours a son bouton de lecture désactivé et sa vignette
// sans bouton
function episode(el, n, { enCours = false } = {}) {
    const titre = el('button', { id: `titre-${n}`, cls: 'listItem previewItemTitle' });
    return el('div', { id: `item-${n}`, cls: 'listItem previewListItem' }, [
        el('div', { cls: 'previewItemContainer' }, [
            titre,
            el('div', { cls: 'previewQuickActionContainer' }, [
                el('button', { id: `playButton-${n}`, disabled: enCours }),
                el('button', { id: `playStateButton-${n}` }),
                el('button', { id: `favoriteButton-${n}` }),
            ]),
        ]),
        el('div', { cls: enCours ? 'previewListItemContent selectedListItem' : 'previewListItemContent hide' }, [
            el('button', { id: `previewItemImageCard-${n}`, cls: 'cardImageContainer' }),
            el('div', { id: `cardOverlay-${n}`, cls: enCours ? 'cardOverlayContainer hide' : 'cardOverlayContainer' }, [
                el('button', { id: `start-item-${n}`, cls: 'cardOverlayButton' }),
            ]),
        ]),
    ]);
}

// Lecteur avec le bouton du plugin, puis la liste ouverte (DialogContainerTemplate.ts, PopupTitleTemplate.ts)
function liste() {
    const m = monde();
    const { el, document } = m;
    const pause = el('button', { id: 'pause', cls: 'btnPause' });
    const bouton = el('button', { id: 'popupPreviewButton' });
    document.body.appendChild(el('div', { cls: 'videoOsdBottom' }, [pause, bouton]));
    bouton.focus();

    const titre = el('div', { id: 'popupTitleContainer', cls: 'listItem previewPopupTitle' }, [
        el('span', { id: 'popupTitleSwitchIcon', cls: 'material-icons keyboard_backspace' }),
    ]);
    const contenu = el('div', { id: 'popupContentContainer', cls: 'actionSheetScroller' });
    const popup = el('div', { id: 'previewPopup' }, [
        el('div', { cls: 'dialogContainer' }, [el('div', { cls: 'dialog previewPopup' }, [titre, contenu])]),
    ]);
    document.body.appendChild(popup);
    m.rafraichir();
    contenu.replaceChildren(episode(el, 1), episode(el, 4, { enCours: true }), episode(el, 5));
    m.rafraichir();
    return { ...m, popup, titre, contenu, ouverte: () => !!document.getElementById('previewPopup') };
}
const choisi = (m) => m.document.activeElement.id;

test("à l'ouverture, l'épisode en cours est sélectionné", () => {
    assert.equal(choisi(liste()), 'titre-4');
});

test('Haut et Bas changent d\'épisode, restent dans la liste et ne vont pas au lecteur', () => {
    const m = liste();
    assert.ok(m.touche('ArrowDown'));
    assert.equal(choisi(m), 'titre-5');
    assert.ok(m.touche('ArrowDown'));
    assert.equal(choisi(m), 'titre-5', 'dernière ligne : la sélection reste');
    m.touche('ArrowUp');
    m.touche('ArrowUp');
    assert.equal(choisi(m), 'titre-1');
    m.touche('ArrowUp');
    assert.equal(choisi(m), 'popupTitleContainer', 'le titre de la saison est au-dessus');
    m.touche('ArrowUp');
    assert.equal(choisi(m), 'popupTitleContainer');
});

test('Gauche et Droite parcourent les boutons de la ligne sans sortir', () => {
    const m = liste();
    const droite = () => { assert.ok(m.touche('ArrowRight')); return choisi(m); };
    assert.equal(droite(), 'playStateButton-4', 'le bouton de lecture désactivé est sauté');
    assert.equal(droite(), 'favoriteButton-4');
    assert.equal(droite(), 'favoriteButton-4');
    m.touche('ArrowLeft');
    m.touche('ArrowLeft');
    assert.ok(m.touche('ArrowLeft'));
    assert.equal(choisi(m), 'titre-4');
});

test('OK sur un autre épisode le lance ; une touche maintenue ne le relance pas', () => {
    const m = liste();
    m.touche('ArrowDown');
    assert.ok(m.touche('Enter', { repeat: true }));
    assert.deepEqual(m.journal.clics, []);
    assert.ok(m.touche('Enter'));
    assert.deepEqual(m.journal.clics, ['start-item-5']);
});

test("OK sur l'épisode en cours ferme la liste et revient au bouton qui l'a ouverte", () => {
    const m = liste();
    m.touche('Enter');
    assert.equal(m.ouverte(), false);
    assert.deepEqual(m.journal.clics, []);
    assert.equal(choisi(m), 'popupPreviewButton');
});

test('OK sur un bouton de la ligne agit sur ce bouton', () => {
    const m = liste();
    m.touche('ArrowRight');
    m.touche('Enter');
    assert.deepEqual(m.journal.clics, ['playStateButton-4']);
});

test('Retour ferme la liste sans envoyer Échap au client web (qui quitterait la lecture)', () => {
    const m = liste();
    assert.equal(m.window.TvFocus.closeTopModal(), true);
    assert.equal(m.ouverte(), false);
    assert.deepEqual(m.journal.touches, []);
    assert.equal(choisi(m), 'popupPreviewButton');
});

test('un focus parti derrière la liste y revient', () => {
    const m = liste();
    m.document.getElementById('pause').focus();
    m.rafraichir();
    assert.equal(choisi(m), 'titre-4');
});

test('liste des saisons : la saison en cours est sélectionnée, OK ouvre une saison puis son épisode', () => {
    const m = liste();
    const { el, titre, contenu } = m;
    const saison = (n, enCours) => el('div', { id: `group-${n}`, cls: 'previewListItem' }, [
        el('button', { id: `saison-${n}`, cls: 'previewItemTitle previewGroupListItemTitle' }, [
            el('span', { cls: enCours ? 'material-icons check' : '' }),
        ]),
    ]);
    titre.onclick = () => {
        titre.classes.add('hide');
        contenu.replaceChildren(saison(1, false), saison(2, true));
    };
    m.touche('ArrowUp');
    m.touche('ArrowUp');
    m.touche('Enter');
    m.rafraichir();
    assert.equal(choisi(m), 'saison-2');
    m.touche('ArrowUp');
    assert.equal(choisi(m), 'saison-1');
    m.document.getElementById('group-1').onclick = () => {
        titre.classes.delete('hide');
        contenu.replaceChildren();
    };
    m.touche('Enter');
    // Les épisodes arrivent après la réponse du serveur : en attendant, la sélection ne se pose pas sur le titre
    m.rafraichir();
    assert.notEqual(choisi(m), 'popupTitleContainer');
    contenu.replaceChildren(episode(el, 7), episode(el, 8));
    m.rafraichir();
    assert.equal(choisi(m), 'titre-7');
});

test('sans liste ouverte, les touches ne sont pas interceptées', () => {
    const m = monde();
    for (const key of ['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'Enter']) assert.equal(m.touche(key), false, key);
    assert.equal(m.window.TvFocus.closeTopModal(), false);
});
