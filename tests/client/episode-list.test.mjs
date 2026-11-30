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
    const journal = { clics: [], touches: [], changements: [] };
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
            this.textContent = '';
            this.tabIndex = tag === 'button' || tag === 'select' ? 0 : -1;
            this.onclick = null;
            this.ecoutes = [];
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
        addEventListener(type, f, options) { this.ecoutes.push({ type, f, once: !!options?.once }); }
        click() {
            journal.clics.push(this.id || this.className);
            // Comme le navigateur : le chemin est fixé au départ, le clic remonte sauf stopPropagation
            const cheminDuClic = [];
            for (let e = this; e; e = e.parent) cheminDuClic.push(e);
            let arrete = false;
            const ev = { stopPropagation() { arrete = true; } };
            for (const e of cheminDuClic) {
                if (arrete) break;
                e.onclick?.(ev);
                for (const l of e.ecoutes.filter((x) => x.type === 'click')) {
                    if (l.once) e.ecoutes.splice(e.ecoutes.indexOf(l), 1);
                    l.f(ev);
                }
            }
        }
        scrollIntoView() {}
        dispatchEvent(ev) {
            if (ev.type === 'change') journal.changements.push(`${this.id}=${this.selectedIndex}`);
            else journal.touches.push(ev.key);
            return true;
        }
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
// sans bouton. `fiche` : plusieurs versions (VersionSelectTemplate.ts) et un synopsis trop long
function episode(el, n, { enCours = false, fiche = false } = {}) {
    const titre = el('button', { id: `titre-${n}`, cls: 'listItem previewItemTitle' });
    let details = [];
    if (fiche) {
        const choix = el('select', { id: `versionSelect-${n}`, cls: 'previewVersionSelect' });
        choix.options = [{}, {}];
        choix.selectedIndex = 0;
        details = [
            choix,
            el('button', { id: `versionPlayButton-${n}`, cls: 'previewVersionPlayButton' }),
            el('button', { id: `readMore-${n}`, cls: 'previewItemReadMoreButton' }),
        ];
    }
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
            ...details,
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

    const texteDuTitre = el('h1', { cls: 'actionSheetTitle' });
    texteDuTitre.textContent = 'Saison 1';
    const titre = el('div', { id: 'popupTitleContainer', cls: 'listItem previewPopupTitle' }, [
        el('span', { id: 'popupTitleSwitchIcon', cls: 'material-icons keyboard_backspace' }),
        texteDuTitre,
    ]);
    const contenu = el('div', { id: 'popupContentContainer', cls: 'actionSheetScroller' });
    const popup = el('div', { id: 'previewPopup' }, [
        el('div', { cls: 'dialogContainer' }, [el('div', { cls: 'dialog previewPopup' }, [titre, contenu])]),
    ]);
    document.body.appendChild(popup);
    m.rafraichir();
    contenu.replaceChildren(episode(el, 1), episode(el, 4, { enCours: true }), episode(el, 5));
    m.rafraichir();
    return { ...m, popup, titre, texteDuTitre, contenu, ouverte: () => !!document.getElementById('previewPopup') };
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

// Le plugin retire la liste quand il lance un épisode (réglage « fermeture automatique », actif par défaut)
function lancerFermeLaListe(m, n) {
    m.document.getElementById(`start-item-${n}`).onclick = () => m.popup.remove();
    m.document.getElementById(`playButton-${n}`).onclick = () => m.popup.remove();
}

test('après OK sur un autre épisode, la sélection revient au lecteur', () => {
    for (const droite of [0, 1]) {
        const m = liste();
        lancerFermeLaListe(m, 5);
        m.touche('ArrowDown');
        if (droite) m.touche('ArrowRight');
        m.touche('Enter');
        assert.equal(m.ouverte(), false);
        assert.equal(choisi(m), 'popupPreviewButton', droite ? 'bouton lecture' : 'titre');
    }
});

test('après OK sur un autre épisode, commandes masquées, elles sont réaffichées', () => {
    const m = liste();
    lancerFermeLaListe(m, 5);
    m.document.querySelector('.videoOsdBottom').classes.add('videoOsdBottom-hidden');
    m.touche('ArrowDown');
    m.touche('Enter');
    // La flèche envoyée au client web fait afficher les commandes (la sélection va alors sur Pause)
    assert.deepEqual(m.journal.touches, ['ArrowDown']);
});

test('Retour dans la liste des saisons revient aux épisodes, un second Retour ferme la liste', () => {
    const m = liste();
    const { el, titre, contenu } = m;
    const saison = el('div', { id: 'group-2', cls: 'previewListItem' }, [
        el('button', { id: 'saison-2', cls: 'previewItemTitle previewGroupListItemTitle' }, [
            el('span', { cls: 'material-icons check' }),
        ]),
    ]);
    saison.onclick = (e) => {
        e.stopPropagation();
        titre.classes.delete('hide');
        contenu.replaceChildren(episode(el, 4, { enCours: true }));
    };
    titre.classes.add('hide');
    contenu.replaceChildren(saison);
    m.rafraichir();
    assert.equal(m.window.TvFocus.closeTopModal(), true);
    m.rafraichir();
    assert.equal(m.ouverte(), true);
    assert.equal(choisi(m), 'titre-4');
    assert.equal(m.window.TvFocus.closeTopModal(), true);
    assert.equal(m.ouverte(), false);
    assert.deepEqual(m.journal.touches, []);
});

test('fiche dépliée : Bas atteint le choix de version puis « Show more », avant l\'épisode suivant', () => {
    const m = liste();
    m.contenu.replaceChildren(episode(m.el, 4, { enCours: true, fiche: true }), episode(m.el, 5, { fiche: true }));
    m.rafraichir();
    assert.equal(choisi(m), 'titre-4');
    const apres = (key) => { m.touche(key); return choisi(m); };
    assert.equal(apres('ArrowDown'), 'versionSelect-4');
    assert.equal(apres('ArrowRight'), 'versionPlayButton-4');
    assert.equal(apres('ArrowDown'), 'readMore-4');
    assert.equal(apres('ArrowDown'), 'titre-5', 'la fiche repliée de l\'épisode 5 est sautée');
    assert.equal(apres('ArrowUp'), 'readMore-4');
    m.touche('Enter');
    assert.deepEqual(m.journal.clics, ['readMore-4']);
});

test('OK sur le choix de version passe à la version suivante et prévient le plugin', () => {
    const m = liste();
    m.contenu.replaceChildren(episode(m.el, 4, { enCours: true, fiche: true }));
    m.rafraichir();
    m.touche('ArrowDown');
    m.touche('Enter');
    m.touche('Enter');
    assert.deepEqual(m.journal.changements, ['versionSelect-4=1', 'versionSelect-4=0']);
    assert.equal(choisi(m), 'versionSelect-4');
});

test('OK sur Favori agit sur le favori sans déplier la ligne', () => {
    const m = liste();
    const journal = [];
    m.document.getElementById('favoriteButton-5').onclick = () => journal.push('favori');
    m.document.getElementById('item-5').onclick = () => journal.push('ligne dépliée');
    m.touche('ArrowDown');
    for (let i = 0; i < 3; i++) m.touche('ArrowRight');
    assert.equal(choisi(m), 'favoriteButton-5');
    m.touche('Enter');
    m.touche('Enter');
    assert.deepEqual(journal, ['favori', 'favori']);
    // Un clic à la souris garde le comportement du plugin
    m.document.getElementById('favoriteButton-5').click();
    assert.deepEqual(journal.slice(2), ['favori', 'ligne dépliée']);
});

test('enchaînement automatique : la sélection du bouton Lecture désactivé reste sur la même ligne', () => {
    const m = liste();
    m.touche('ArrowDown');
    m.touche('ArrowRight');
    assert.equal(choisi(m), 'playButton-5');
    // setItemOverlayActive du plugin : l'épisode 5 devient l'épisode en cours
    for (const [n, enCours] of [[4, false], [5, true]]) {
        m.document.getElementById(`playButton-${n}`).disabled = enCours;
        m.document.getElementById(`cardOverlay-${n}`).classes[enCours ? 'add' : 'delete']('hide');
    }
    m.rafraichir();
    assert.equal(choisi(m), 'titre-5');
});

const stylesInjectes = (m) => m.document.head.children.map((s) => s.textContent).join('\n');

test("la liste ne recale pas son défilement par-dessus celui du plugin (épisode en cours hors de l'écran)", () => {
    assert.match(stylesInjectes(monde()), /#previewPopup #popupContentContainer \{ overflow-anchor: none !important; \}/);
});

test('un élément sélectionné de la liste est écrit en blanc', () => {
    assert.match(stylesInjectes(monde()), /#previewPopup \.previewPopupTitle:focus \{[^}]*; color: #fff !important;/);
});

test('après « Show more » ou « Show less », le bouton sélectionné est ramené à l\'écran', () => {
    const m = liste();
    m.contenu.replaceChildren(episode(m.el, 4, { enCours: true, fiche: true }));
    m.rafraichir();
    m.touche('ArrowDown');
    m.touche('ArrowDown');
    assert.equal(choisi(m), 'readMore-4');
    const bouton = m.document.getElementById('readMore-4');
    const ordre = [];
    bouton.onclick = () => ordre.push('texte replié');
    bouton.scrollIntoView = () => ordre.push('ramené à l\'écran');
    m.touche('Enter');
    assert.deepEqual(ordre, ['texte replié', 'ramené à l\'écran']);
});

test('vidéo sans saison : la barre de titre vide ne se sélectionne pas', () => {
    const m = liste();
    // Le plugin affiche la flèche mais laisse le titre vide
    m.texteDuTitre.textContent = '';
    m.contenu.replaceChildren(episode(m.el, 4, { enCours: true }));
    m.rafraichir();
    assert.ok(m.touche('ArrowUp'));
    assert.equal(choisi(m), 'titre-4');
});

test("écran de pause affiché : la liste placée au-dessus de lui est masquée", () => {
    assert.match(stylesInjectes(monde()),
        /\.layout-tv\.pause-screen-active #previewPopup, [^{]*#previewPopup \* \{ visibility: hidden !important; \}/);
});

test('sans liste ouverte, les touches ne sont pas interceptées', () => {
    const m = monde();
    for (const key of ['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'Enter']) assert.equal(m.touche(key), false, key);
    assert.equal(m.window.TvFocus.closeTopModal(), false);
});
