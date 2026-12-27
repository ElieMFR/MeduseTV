// Version TV : filet de sécurité pour la navigation à la télécommande, en plus du focusManager de jellyfin-web.
// - Haut sur la première ligne d'une page atteint l'en-tête (onglets, recherche, menu utilisateur) même quand une
//   bannière pleine largeur commence sous l'en-tête, ce qui le cache à la navigation spatiale.
// - Bas depuis l'en-tête revient dans la page.
// - Le focus n'est jamais laissé sur <body> (rien de surligné, la télécommande semble morte).
(() => {
    const FOCUSABLE = 'button:not([disabled]), a[href], input:not([type=hidden]), select, textarea, [tabindex]:not([tabindex="-1"])';
    const KEYS = { ArrowUp: 'up', ArrowDown: 'down', ArrowLeft: 'left', ArrowRight: 'right' };

    const isVisible = (el) => {
        if (!el || el.offsetParent === null) return false;
        const r = el.getBoundingClientRect();
        return r.width > 0 && r.height > 0 && r.bottom > 0 && r.top < window.innerHeight
            && r.right > 0 && r.left < window.innerWidth
            && getComputedStyle(el).visibility !== 'hidden';
    };

    // aria-modal : fenêtres Media Carousel, où Haut ne doit pas faire remonter la page derrière
    const inOverlay = (el) => !!el?.closest('.dialogContainer, .dialog, .actionSheet, .videoOsdBottom, .upNextDialog, [aria-modal="true"]');

    const header = () => document.querySelector('.skinHeader');

    const headerTarget = () => {
        const h = header();
        if (!h) return null;
        const candidates = [
            ...h.querySelectorAll('.emby-tab-button-active'),
            ...h.querySelectorAll('.emby-tab-button'),
            ...h.querySelectorAll(FOCUSABLE),
        ];
        return candidates.find(isVisible) || null;
    };

    const pageTarget = () => {
        const page = document.querySelector('.page:not(.hide), .mainAnimatedPage:not(.hide)') || document.body;
        const visible = (el) => isVisible(el) && !el.closest('.skinHeader');
        // Préférer le contenu (cartes) aux widgets latéraux comme le sélecteur alphabétique
        return [...page.querySelectorAll('.card')].find(visible)
            || [...page.querySelectorAll(FOCUSABLE)].find((el) => visible(el) && !el.closest('.alphaPicker'))
            || null;
    };

    // Nouvelle page sans rien de focalisé (ex. ouverture d'un dossier) : focaliser son premier élément
    window.addEventListener('hashchange', () => {
        setTimeout(() => {
            const a = document.activeElement;
            if ((!a || a === document.body) && !location.hash.startsWith('#/video')) pageTarget()?.focus();
        }, 1200);
    });

    // Avatar de l'en-tête : le serveur envoie toujours les images d'utilisateur en 1024 px (les paramètres de taille sont ignorés)
    // et le WebView les réduit ~20 fois sans lissage, ce qui est crénelé sur la TV. On les réduit
    // une fois sur un canvas, par moitiés avec lissage de haute qualité, et on affiche le résultat.
    const avatarCache = new Map();
    const downscaled = (url, size) => {
        // Clé avec la taille : une image réduite trop petite ne doit pas resservir en plus grand
        const key = `${url}|${size}`;
        if (!avatarCache.has(key)) {
            avatarCache.set(key, new Promise((resolve) => {
                const img = new Image();
                img.onload = () => {
                    let src = img;
                    let w = img.naturalWidth;
                    let h = img.naturalHeight;
                    while (w / 2 >= size) {
                        w = Math.round(w / 2);
                        h = Math.round(h / 2);
                        const canvas = document.createElement('canvas');
                        canvas.width = w;
                        canvas.height = h;
                        const ctx = canvas.getContext('2d');
                        ctx.imageSmoothingQuality = 'high';
                        ctx.drawImage(src, 0, 0, w, h);
                        src = canvas;
                    }
                    // Adresse blob: courte plutôt qu'une image data: de ~60 Ko : relire ce style chaque
                    // seconde coûtait ~4 ms sur la Freebox
                    if (src === img) {
                        resolve(null);
                        return;
                    }
                    try {
                        src.toBlob((blob) => resolve(blob ? URL.createObjectURL(blob) : null), 'image/png');
                    } catch (e) {
                        resolve(null);
                    }
                };
                img.onerror = () => resolve(null);
                img.src = url;
            }));
        }
        return avatarCache.get(key);
    };
    // Jellyfin réécrit le bouton de l'en-tête (changement d'utilisateur, de page) : le vérifier régulièrement
    setInterval(() => {
        document.querySelectorAll('.headerUserButton .headerUserButtonRound').forEach((el) => {
            const match = /url\(["']?(https?:[^"')]+)["']?\)/.exec(el.style.backgroundImage);
            if (!match) return;
            // 2 fois la taille d'affichage à l'écran
            const onScreen = el.getBoundingClientRect().width * devicePixelRatio * (window.visualViewport?.scale || 1);
            // En-tête masqué (largeur 0) : attendre qu'il s'affiche pour connaître la vraie taille
            if (!onScreen) return;
            downscaled(match[1], Math.max(64, Math.ceil(onScreen * 2))).then((data) => {
                if (data && el.style.backgroundImage.includes(match[1])) el.style.backgroundImage = `url("${data}")`;
            });
        });
    }, 1000);

    // Bannière « choix de l'éditeur » de l'accueil : le focus est sur le bouton « Regarder » de la diapositive et
    // Gauche/Droite changent de diapositive (les flèches à l'écran sont masquées, voir le style plus bas)
    const bannerOf = (el) => el?.closest?.('.editorsChoiceContainer .splide');
    const focusBannerButton = (splide) => {
        const slide = splide.querySelector('.splide__slide.is-active');
        (slide?.querySelector('.editorsChoiceItemButton') || slide)?.focus();
    };

    const style = document.createElement('style');
    style.textContent = [
        '.layout-tv .editorsChoiceScrollButtonsContainer, .layout-tv .editorsChoicePlayPause { display: none !important; }',
        '.layout-tv #je-native-tab-panel-calendar .focusable:focus { outline: 3px solid #fff !important; outline-offset: -3px; }',
        // Même taille de base que l'appli Samsung (Tizen) : 27 px au lieu des 20 px par défaut de jellyfin en mode TV,
        // plus lisible depuis le canapé et identique sur toutes les TV
        'html.layout-tv { font-size: 27px !important; }',
        // Liste des épisodes (InPlayerEpisodePreview) : rien n'y montre l'élément sélectionné
        '.layout-tv #previewPopup button:focus, .layout-tv #previewPopup select:focus, .layout-tv #previewPopup .previewPopupTitle:focus { outline: 3px solid #fff !important; outline-offset: -3px; background: rgba(255,255,255,.18) !important; color: #fff !important; border-radius: 6px; }',
        // Le plugin recale lui-même le défilement quand les épisodes précédents arrivent : sans ceci la WebView le
        // recale aussi, et l'épisode en cours sort de l'écran
        '.layout-tv #previewPopup #popupContentContainer { overflow-anchor: none !important; }',
    ].join('\n');
    document.head.appendChild(style);

    // Mode clair sur vieux appareils (Android 9 et moins, ex. TV de 2017) : le flou derrière les panneaux et les grandes
    // ombres sont les effets les plus coûteux pour leur GPU, on les retire
    const androidVersion = Number((/Android (\d+)/.exec(navigator.userAgent) || [])[1]);
    if (androidVersion && androidVersion <= 9) {
        document.documentElement.classList.add('tv-lite');
        const lite = document.createElement('style');
        lite.textContent = [
            '.tv-lite *, .tv-lite *::before, .tv-lite *::after { backdrop-filter: none !important; -webkit-backdrop-filter: none !important; }',
            '.tv-lite .card, .tv-lite .cardBox, .tv-lite .cardScalable, .tv-lite .skinHeader { box-shadow: none !important; }',
            // Fondu d'apparition des pochettes (et du bandeau de Jellyfin Enhanced) : mesuré sur la Philips, l'accueil tombe
            // à 12 images par seconde avec, et monte à 47 sans
            '.tv-lite .cardImageContainer, .tv-lite .je-as-broadcast-form { animation: none !important; }',
            // Rangées de l’accueil : le navigateur ne calcule les styles que de celles proches de l’écran. Mesuré sur la
            // Philips à froid : environ 3,5 s de calcul de styles au lieu de 6,5 s (4 essais), navigation identique
            // La bannière d’Editor's Choice déborde de sa section : la règle la coupait en bas, elle est exclue
            '.homePage .verticalSection:not(.editorsChoiceContainer) { content-visibility: auto; contain-intrinsic-size: auto 400px; }',
        ].join('\n');
        document.head.appendChild(lite);
    }

    document.addEventListener('focusin', (e) => {
        if (e.target.matches?.('.editorsChoiceItemBanner')) {
            const btn = e.target.querySelector('.editorsChoiceItemButton');
            if (btn) btn.focus();
        }
    });

    // La lecture automatique peut changer de diapositive pendant qu'une est focalisée : garder le focus sur la diapositive visible
    setInterval(() => {
        const splide = bannerOf(document.activeElement);
        if (splide && !document.activeElement.closest('.splide__slide.is-active')) focusBannerButton(splide);
    }, 400);

    // Cartes Seerr de Jellyfin Enhanced : retirer les liens vers le site de Seerr, il n'y a pas de navigateur sur un
    // boîtier TV (le focus, le cadre et la touche OK sont gérés par le plugin)
    let seerrPending = false;
    // Calendrier de Jellyfin Enhanced : événements et filtres sont de simples blocs, la télécommande ne peut pas les
    // choisir. `focusable` est la classe que jellyfin-web reconnaît dans sa navigation
    const CALENDAR_ITEMS = ['.je-calendar-event', '.je-calendar-agenda-event', '.je-calendar-card', '.je-calendar-legend-item']
        .map((c) => `#je-native-tab-panel-calendar ${c}`).join(', ');
    const markCalendarItems = () => {
        document.querySelectorAll(CALENDAR_ITEMS).forEach((el) => {
            if (el.classList.contains('focusable')) return;
            el.classList.add('focusable');
            el.tabIndex = 0;
        });
    };
    // OK sur un bloc : la WebView ne clique d'elle-même que les boutons et les liens
    window.addEventListener('keydown', (e) => {
        const item = document.activeElement;
        if (e.key !== 'Enter' || !item?.matches?.(CALENDAR_ITEMS)) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        if (!e.repeat) item.click();
    }, true);
    const fixSeerrCards = () => {
        seerrPending = false;
        markCalendarItems();
        document.querySelectorAll('.jellyseerr-card a.jellyseerr-more-info-link[href], a.je-request-external-link[href]').forEach((a) => {
            a.removeAttribute('href');
            a.tabIndex = -1;
        });
    };
    new MutationObserver(() => {
        if (!seerrPending) {
            seerrPending = true;
            requestAnimationFrame(fixSeerrCards);
        }
    }).observe(document.documentElement, { childList: true, subtree: true });

    // Les fenêtres modales de plugins (ex. la demande Seerr) ne sont pas des dialogues jellyfin, donc la navigation spatiale
    // les quitterait pour la page derrière : on navigue à l'intérieur de la modale ouverte la plus haute
    // Un dialogue jellyfin (ex. la liste ouverte par un <select>) au-dessus de la modale gère lui-même ses touches
    const jellyfinDialogOpen = () => [...document.querySelectorAll('.dialogContainer .dialog')].some((d) => d.getBoundingClientRect().width > 0 && getComputedStyle(d).visibility !== 'hidden');
    // Parcourir toute la page à la recherche de [class*="-modal"] coûtait ~9 ms par appel sur la Freebox et se produit à
    // chaque touche et changement de focus : on tient plutôt les candidats à jour à partir des mutations du DOM
    const MODAL_SELECTOR = '[class*="-modal"], #jellyfin-enhanced-panel';
    const modalCandidates = new Set(document.querySelectorAll(MODAL_SELECTOR));
    const isModalCandidate = (el) => el.id === 'jellyfin-enhanced-panel' || (el.getAttribute('class') || '').includes('-modal');
    new MutationObserver((mutations) => {
        for (const m of mutations) {
            if (m.type === 'attributes') {
                if (isModalCandidate(m.target)) modalCandidates.add(m.target);
                continue;
            }
            for (const n of m.addedNodes) {
                if (n.nodeType !== 1) continue;
                if (isModalCandidate(n)) modalCandidates.add(n);
                if (n.firstElementChild) n.querySelectorAll(MODAL_SELECTOR).forEach((e) => modalCandidates.add(e));
            }
        }
    }).observe(document.documentElement, { childList: true, subtree: true, attributes: true, attributeFilter: ['class', 'id'] });
    const openModal = () => {
        if (jellyfinDialogOpen()) return null;
        let top = null;
        for (const m of modalCandidates) {
            if (!m.isConnected) {
                modalCandidates.delete(m);
                continue;
            }
            const shown = m.id === 'jellyfin-enhanced-panel' || m.classList.contains('show') || m.hasAttribute('open');
            if (shown && isModalCandidate(m) && getComputedStyle(m).display !== 'none' && m.querySelector(FOCUSABLE)) top = m;
        }
        return top;
    };

    const moveInside = (container, current, dir) => {
        const items = [...container.querySelectorAll(FOCUSABLE)].filter(isVisible);
        if (!items.includes(current)) return items[0];
        const c = current.getBoundingClientRect();
        const cx = c.left + c.width / 2;
        const cy = c.top + c.height / 2;
        let best = null;
        let bestScore = Infinity;
        for (const el of items) {
            if (el === current) continue;
            const r = el.getBoundingClientRect();
            const x = r.left + r.width / 2;
            const y = r.top + r.height / 2;
            const dx = x - cx;
            const dy = y - cy;
            const ok = (dir === 'up' && dy < -1) || (dir === 'down' && dy > 1)
                || (dir === 'left' && dx < -1) || (dir === 'right' && dx > 1);
            if (!ok) continue;
            const main = dir === 'up' || dir === 'down' ? Math.abs(dy) : Math.abs(dx);
            const cross = dir === 'up' || dir === 'down' ? Math.abs(dx) : Math.abs(dy);
            const score = main + cross * 2;
            if (score < bestScore) {
                bestScore = score;
                best = el;
            }
        }
        return best;
    };

    // Pages Demandes et Calendrier de Jellyfin Enhanced : sans voisin à gauche ou à droite, la navigation par
    // défaut de jellyfin sautait à l'onglet du haut. On cherche le voisin dans la page, sinon le focus reste.
    const JE_PAGES = '#je-native-tab-panel-requests, #je-native-tab-panel-calendar';
    const jePageStep = (active, dir) => {
        const page = active?.closest?.(JE_PAGES);
        if (!page || (dir !== 'left' && dir !== 'right')) return null;
        return { next: moveInside(page, active, dir) };
    };
    window.addEventListener('keydown', (e) => {
        const step = jePageStep(document.activeElement, KEYS[e.key]);
        if (!step) return;
        e.preventDefault();
        step.next?.focus();
    }, true);

    // Jellyfin Enhanced reconstruit toute la page Demandes (innerHTML) à chaque sondage, 30 s par défaut : le
    // bouton focalisé disparaît et le focus tombe sur <body>. On retient quel bouton l'avait (classe je-* et
    // attributs data-*, ou son texte) et on le retrouve dans la page reconstruite ; s'il a disparu, le voisin du même rang.
    const jeFocusKey = (el) => {
        const cls = [...(el?.classList || [])].find((c) => c.startsWith('je-'));
        if (!cls) return null;
        const data = Object.entries(el.dataset || {}).map(([k, v]) => `${k}=${v}`).join('&');
        return { cls, data, text: data ? '' : (el.textContent || '').trim() };
    };
    const jeRestoreTarget = (page, key, index) => {
        const same = [...page.querySelectorAll(`.${key.cls}`)];
        return same.find((e) => { const k = jeFocusKey(e); return k && k.data === key.data && k.text === key.text; })
            || same[Math.min(index, same.length - 1)];
    };
    let jeLast = null;
    const jeObserver = new MutationObserver(() => {
        const a = document.activeElement;
        if (!jeLast || (a && a !== document.body && a.isConnected)) return;
        const page = document.getElementById(jeLast.pageId);
        // La page reconstruite n'a pas encore ses blocs sélectionnables
        markCalendarItems();
        const target = page && jeRestoreTarget(page, jeLast.key, jeLast.index);
        if (target) target.focus();
    });
    document.addEventListener('focusin', (e) => {
        const page = e.target?.closest?.(JE_PAGES);
        if (!page) {
            jeLast = null;
            jeObserver.disconnect();
            return;
        }
        const key = jeFocusKey(e.target);
        if (!key) return;
        jeLast = { pageId: page.id, key, index: [...page.querySelectorAll(`.${key.cls}`)].indexOf(e.target) };
        jeObserver.observe(page, { childList: true, subtree: true });
    });

    // Recherche : le clavier d'Android et les lettres de Jellyfin s'affichaient ensemble, le premier cachant les
    // résultats. Le champ garde les lettres ; OK dessus ouvre le clavier d'Android
    const SEARCH_FIELD = '.searchfields-txtSearch';
    let reopening = false;
    const quietSearchField = () => {
        for (const field of document.querySelectorAll(SEARCH_FIELD)) {
            if (!field.getAttribute('inputmode')) field.setAttribute('inputmode', 'none');
        }
    };
    new MutationObserver(quietSearchField).observe(document.documentElement, { childList: true, subtree: true });
    const setSearchKeyboard = (field, mode) => {
        field.setAttribute('inputmode', mode);
        // Android ne relit le mode qu'à la prise de sélection
        reopening = true;
        field.blur();
        field.focus();
        reopening = false;
    };
    // Clavier d'Android ouvert, chaque lettre relançait la recherche : on retient la frappe jusqu'à la validation
    let held = null;
    let releasing = false;
    const releaseSearch = () => {
        const field = held;
        if (!field) return;
        held = null;
        releasing = true;
        field.dispatchEvent(new Event('input', { bubbles: true }));
        releasing = false;
    };
    document.addEventListener('input', (e) => {
        // isTrusted : frappe du clavier d'Android, qui peut s'ouvrir seul. Les lettres de Jellyfin cherchent aussitôt
        if (releasing || !e.isTrusted || !e.target?.matches?.(SEARCH_FIELD)) return;
        held = e.target;
        e.stopImmediatePropagation();
    }, true);
    // Retour ferme le clavier sans prévenir la page : l'appli appelle cette fonction
    window.TvSearchRelease = releaseSearch;
    // OK de la télécommande n'envoie aucune touche à un champ : MainActivity appelle cette fonction. Elle n'arrive
    // que clavier fermé, et la page ne sait pas quand Retour l'a fermé : on ouvre toujours
    window.TvSearchKeyboard = () => {
        const field = document.activeElement;
        if (field?.matches?.(SEARCH_FIELD)) setSearchKeyboard(field, 'text');
    };
    // La touche Entrée (celle du clavier d'Android) bascule
    document.addEventListener('keydown', (e) => {
        if (e.keyCode !== 13 || !e.target?.matches?.(SEARCH_FIELD)) return;
        const open = held || e.target.getAttribute('inputmode') !== 'none';
        releaseSearch();
        setSearchKeyboard(e.target, open ? 'none' : 'text');
        e.preventDefault();
    }, true);
    document.addEventListener('focusout', (e) => {
        if (reopening || !e.target?.matches?.(SEARCH_FIELD)) return;
        e.target.setAttribute('inputmode', 'none');
        releaseSearch();
    });

    // Recherche : au retour d'une fiche, jellyfin-web reconstruit la page et redonne le focus au champ, ce qui perd la
    // carte choisie et rouvre le clavier. On la retient avec l'adresse de la recherche et on la reprend au retour
    let searchMemory = null; // { hash, id, rank }
    let searchPage = null;
    let searchUntil = 0;
    const searchCards = (page, id) => [...page.querySelectorAll(`.card[data-id="${id}"]`)];
    document.addEventListener('focusin', (e) => {
        const card = e.target?.closest?.('#searchPage .card[data-id]');
        if (!card) return;
        const rank = searchCards(card.closest('#searchPage'), card.dataset.id).indexOf(card);
        searchMemory = { hash: location.hash, id: card.dataset.id, rank };
        searchUntil = 0;
    });
    const restoreSearchCard = () => {
        const page = document.querySelector('#searchPage:not(.hide)');
        if (page !== searchPage) {
            searchPage = page;
            // Les résultats arrivent après la page : on les attend quelques secondes
            searchUntil = page && searchMemory?.hash === location.hash ? Date.now() + 8000 : 0;
        }
        if (!page || Date.now() > searchUntil) return;
        const cards = searchCards(page, searchMemory.id);
        const card = cards[searchMemory.rank] || cards[0];
        if (!card) return;
        searchUntil = 0;
        card.focus();
        card.scrollIntoView({ block: 'center' });
    };
    new MutationObserver(restoreSearchCard).observe(document.documentElement, { childList: true, subtree: true });
    // Une touche avant l'arrivée des résultats : ne plus déplacer la sélection
    window.addEventListener('keydown', () => { searchUntil = 0; }, true);

    // Fenêtre « Demander une série » : Jellyfin Enhanced redessine la liste des saisons toutes les 10 s, la sélection
    // tombait sur <body> puis revenait à « Toutes les saisons ». On retient la saison et on la reprend
    let season = null;
    const seasonObserver = new MutationObserver(() => {
        const a = document.activeElement;
        if (season === null || (a && a !== document.body && a.isConnected)) return;
        const box = document.querySelector(`.jellyseerr-season-checkbox[data-season-number="${season}"]`);
        if (box?.offsetParent) box.focus();
    });
    document.addEventListener('focusin', (e) => {
        // Le corps de la page n'est pas un choix de l'utilisateur
        if (e.target === document.body) return;
        const box = e.target?.closest?.('.jellyseerr-season-checkbox[data-season-number]');
        season = box ? box.dataset.seasonNumber : null;
        if (box) seasonObserver.observe(document.documentElement, { childList: true, subtree: true });
        else seasonObserver.disconnect();
    });

    // Retenir où était le focus avant l'ouverture d'une modale, pour le restaurer à la fermeture
    let focusBeforeModal = null;
    document.addEventListener('focusin', (e) => {
        // Le corps de la page n'est pas une sélection : la WebView le signale quand elle reprend la main, au retour
        // des réglages de l'appli
        if (e.target instanceof HTMLElement && e.target !== document.body && !openModal()?.contains(e.target)) {
            focusBeforeModal = e.target;
        }
    });

    // <select> dans une modale de plugin : la liste propre à jellyfin se ferme par history.back(), ce qui
    // ferme aussi la modale du plugin. On utilise à la place une petite liste dessinée dans la modale.
    let picker = null;
    const closePicker = (apply) => {
        if (!picker) return;
        const { el, select } = picker;
        if (apply !== undefined && select.value !== apply) {
            select.value = apply;
            select.dispatchEvent(new Event('change', { bubbles: true }));
        }
        el.remove();
        picker = null;
        select.focus();
    };
    const openPicker = (select, modal) => {
        const el = document.createElement('div');
        el.className = 'tv-select-picker';
        const r = select.getBoundingClientRect();
        const m = modal.getBoundingClientRect();
        el.style.cssText = `position:fixed;left:${r.left}px;top:${Math.max(m.top, 40)}px;width:${Math.max(r.width, 320)}px;max-height:${window.innerHeight - 80}px;overflow:auto;`
            + 'z-index:100000;background:#1c2230;border:2px solid #fff;border-radius:8px;padding:6px;box-shadow:0 10px 40px rgba(0,0,0,.6);';
        for (const opt of select.options) {
            if (opt.disabled) continue;
            const b = document.createElement('button');
            b.type = 'button';
            b.textContent = opt.textContent;
            b.dataset.value = opt.value;
            b.style.cssText = 'display:block;width:100%;text-align:left;padding:12px 16px;margin:2px 0;border:0;border-radius:6px;'
                + `font:inherit;font-size:1.1em;color:#fff;background:${opt.value === select.value ? 'rgba(255,255,255,.18)' : 'transparent'};`;
            b.addEventListener('focus', () => { b.style.outline = '3px solid #fff'; });
            b.addEventListener('blur', () => { b.style.outline = 'none'; });
            b.addEventListener('click', () => closePicker(opt.value));
            el.appendChild(b);
        }
        modal.appendChild(el);
        picker = { el, select };
        (el.querySelector(`[data-value="${CSS.escape(select.value)}"]`) || el.querySelector('button'))?.focus();
    };

    window.addEventListener('keydown', (e) => {
        if (e.key !== 'Enter') return;
        const select = document.activeElement;
        const modal = openModal();
        if (!modal || select?.tagName !== 'SELECT' || !modal.contains(select)) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        openPicker(select, modal);
    }, true);
    // Bloquer aussi le chemin souris/tactile (jellyfin ouvre sa liste au clic)
    document.addEventListener('click', (e) => {
        const modal = openModal();
        if (modal && e.target.tagName === 'SELECT' && modal.contains(e.target)) {
            e.preventDefault();
            e.stopImmediatePropagation();
            openPicker(e.target, modal);
        }
    }, true);

    // Liste des épisodes d'InPlayerEpisodePreview (lecteur web) : le plugin ne gère pas la télécommande (rien de
    // sélectionné, les flèches pilotaient le lecteur derrière). Le focus entre sur l'épisode en cours, Haut/Bas
    // changent de ligne, Gauche/Droite parcourent les boutons de la ligne, OK sur un titre lance l'épisode.
    const episodeList = () => document.getElementById('previewPopup');
    // Pas isVisible : les lignes sous le bord de l'écran doivent rester atteignables, la liste défile
    const episodeRows = (popup) => [...popup.querySelectorAll('.previewPopupTitle, .previewListItem')]
        .flatMap((line) => (line.classList.contains('previewListItem')
            // Titre et boutons d'action, puis ceux de la fiche dépliée : choix de version, « Show more »
            ? ['.previewItemTitle, .previewQuickActionContainer button', '.previewVersionSelect, .previewVersionPlayButton',
                '.previewItemReadMoreButton'].map((selector) => [...line.querySelectorAll(selector)])
            // Titre « Saison N » : il ramène à la liste des saisons quand sa flèche est affichée. Vidéo sans saison :
            // la flèche est là mais la barre est vide et n'ouvre qu'un panneau vide
            : [[line].filter((t) => t.querySelector('#popupTitleSwitchIcon:not(.hide)')
                && t.querySelector('h1')?.textContent.trim())]))
        .map((row) => row.filter((el) => el.offsetParent !== null && !el.disabled))
        .filter((row) => row.length);
    // L'épisode en cours est le seul sans bouton de lecture sur sa vignette ; la saison en cours est cochée
    const preferredEpisode = (popup, rows) => {
        const current = (popup.querySelector('.cardOverlayContainer.hide')
            || popup.querySelector('.previewGroupListItemTitle .check'))?.closest('.previewListItem');
        const lines = rows.filter((row) => row[0].closest('.previewListItem'));
        return (lines.find((row) => row[0].closest('.previewListItem') === current) || lines[0])?.[0];
    };
    const focusEpisode = (el) => {
        if (!el) return;
        if (el.classList.contains('previewPopupTitle')) el.tabIndex = 0;
        el.focus();
        el.scrollIntoView({ block: 'nearest' });
    };
    // Liste fermée : sélection sur son bouton si les commandes sont affichées, sinon les réafficher
    const backToPlayer = () => {
        if (visibleOsd()) document.getElementById('popupPreviewButton')?.focus();
        else showOsdIfLost();
    };
    const closeEpisodeList = (popup) => {
        popup.remove();
        backToPlayer();
    };
    const activateEpisode = (popup, el) => {
        // La liste d'un <select> ne s'ouvre pas ici : OK passe à la version suivante
        if (el.tagName === 'SELECT') {
            el.selectedIndex = (el.selectedIndex + 1) % el.options.length;
            el.dispatchEvent(new Event('change', { bubbles: true }));
            return;
        }
        let target = el;
        if (el.classList.contains('previewItemTitle') && !el.classList.contains('previewGroupListItemTitle')) {
            // Un clic sur le titre ne fait que déplier la fiche : lancer la lecture (ou revenir à l'épisode en cours)
            const line = el.closest('.previewListItem');
            if (line.querySelector('.cardOverlayContainer.hide')) {
                closeEpisodeList(popup);
                return;
            }
            target = line.querySelector('[id^="start-item-"]');
        } else if (el.id.startsWith('favoriteButton-')) {
            // Le plugin laisse ce clic remonter à la ligne, qui se déplie et fait sauter la liste
            el.addEventListener('click', (e) => e.stopPropagation(), { once: true });
        }
        target?.click();
        // « Show more » / « Show less » changent la hauteur de la fiche : garder le bouton sélectionné à l'écran
        if (el.classList.contains('previewItemReadMoreButton')) {
            requestAnimationFrame(() => el.scrollIntoView({ block: 'nearest' }));
        }
        // Lancer un épisode ferme la liste (réglage du plugin) : la sélection ne doit pas se perdre
        if (!popup.isConnected) backToPlayer();
    };
    // La liste se remplit après son ouverture (et à chaque changement de saison) : y garder le focus
    let episodeFocusPending = false;
    const enterEpisodeList = () => {
        episodeFocusPending = false;
        const popup = episodeList();
        if (!popup) return;
        const rows = episodeRows(popup);
        if (!rows.some((row) => row.includes(document.activeElement))) focusEpisode(preferredEpisode(popup, rows));
    };
    const scheduleEpisodeFocus = () => {
        if (episodeFocusPending || !episodeList()) return;
        episodeFocusPending = true;
        requestAnimationFrame(enterEpisodeList);
    };
    new MutationObserver(scheduleEpisodeFocus).observe(document.documentElement, { childList: true, subtree: true });
    document.addEventListener('focusin', scheduleEpisodeFocus);
    window.addEventListener('keydown', (e) => {
        const dir = KEYS[e.key];
        if (!dir && e.key !== 'Enter') return;
        const popup = episodeList();
        if (!popup) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        const rows = episodeRows(popup);
        const active = document.activeElement;
        const y = rows.findIndex((row) => row.includes(active));
        if (y < 0) {
            focusEpisode(preferredEpisode(popup, rows));
        } else if (dir === 'up' || dir === 'down') {
            focusEpisode(rows[y + (dir === 'down' ? 1 : -1)]?.[0]);
        } else if (dir) {
            focusEpisode(rows[y][rows[y].indexOf(active) + (dir === 'right' ? 1 : -1)]);
        } else if (!e.repeat) {
            activateEpisode(popup, active);
        }
    }, true);

    // Panneaux ouverts depuis un bouton de l'en-tête (flux actifs...) : les plugins les affichent comme des boîtes
    // flottantes, pas des dialogues. Le focus entre dedans, les flèches y restent, Retour les ferme.
    // La cloche NotifySync (6.0.1.5+) gère elle-même la télécommande en mode TV : on n'y touche pas, Retour
    // doit seulement lui parvenir sous forme de la touche Échap qu'elle écoute.
    const NOTIFYSYNC_OPENER = '#netflix-bell';
    const notifySyncOpen = () => document.getElementById('notification-dropdown')?.style.display === 'flex';
    let panel = null; // { el, opener }
    const panelOpen = () => {
        if (!panel) return null;
        const cs = getComputedStyle(panel.el);
        if (!document.contains(panel.el) || cs.display === 'none' || cs.visibility === 'hidden'
            || cs.opacity === '0' || panel.el.getBoundingClientRect().width === 0) {
            panel = null;
            return null;
        }
        return panel;
    };
    const floatingBoxes = () => [...document.querySelectorAll('body *')].filter((e) => {
        // Mesuré sur la Freebox (accueil, 2 600 éléments) : ~25 ms par passage. Un pré-filtre sur
        // offsetParent double ce temps : getComputedStyle reste le test le moins cher ici
        const cs = getComputedStyle(e);
        if (cs.position !== 'fixed' || cs.display === 'none' || cs.visibility === 'hidden' || cs.opacity === '0') return false;
        const r = e.getBoundingClientRect();
        // Les dialogues de jellyfin (menu SyncPlay...) ne sont pas des panneaux : Retour les fermerait en recliquant
        // leur bouton, ce qui en ouvrait un second
        return r.width > 150 && r.height > 80 && r.width < window.innerWidth * 0.9
            && !e.closest('.skinHeader, .dialogContainer');
    });
    window.addEventListener('keydown', (e) => {
        if (e.key !== 'Enter') return;
        const opener = document.activeElement;
        if (!opener?.closest?.('.skinHeader') || opener.classList.contains('emby-tab-button')) return;
        // Retour, Accueil, Recherche changent de page : inutile d'analyser toute la page pour un panneau
        if (opener.matches(NOTIFYSYNC_OPENER + ', .headerBackButton, .headerHomeButton, .headerSearchButton')) return;
        const before = new Set(floatingBoxes());
        setTimeout(() => {
            const el = floatingBoxes().find((b) => !before.has(b) && b.querySelector(FOCUSABLE + ', .dropdown-item, .filter-pill'));
            if (!el) return;
            panel = { el, opener };
            const first = [...el.querySelectorAll(FOCUSABLE + ', .dropdown-item, .filter-pill')].find(isVisible);
            if (first) {
                if (first.tabIndex < 0 && !first.hasAttribute('tabindex')) first.tabIndex = 0;
                first.focus();
            }
        }, 450);
    }, true);
    window.addEventListener('keydown', (e) => {
        const dir = KEYS[e.key];
        const p = dir && panelOpen();
        if (!p) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        const items = FOCUSABLE + ', .dropdown-item, .filter-pill';
        p.el.querySelectorAll(items).forEach((i) => { if (!i.hasAttribute('tabindex') && i.tabIndex < 0) i.tabIndex = 0; });
        const container = { querySelectorAll: () => p.el.querySelectorAll(items) };
        const target = moveInside(container, document.activeElement, dir);
        if (target) {
            target.focus();
            target.scrollIntoView({ block: 'nearest' });
        }
    }, true);
    const closePanel = () => {
        const p = panelOpen();
        if (!p) return false;
        // Le bouton de fermeture du panneau lui-même, pas ceux de chaque élément (ex. « ignorer la notification »)
        const close = [...p.el.querySelectorAll('button')].find((b) => isVisible(b)
            && !b.closest('.dropdown-item, .list-container, [class*="-item"], [class*="card"]')
            && (/close|fermer/i.test(`${b.className} ${b.title} ${b.getAttribute('aria-label') || ''}`) || (b.innerText || '').trim() === 'close'));
        if (close) close.click();
        else p.opener.click();
        panel = null;
        if (document.contains(p.opener)) p.opener.focus();
        return true;
    };

    // Quand une modale de plugin se ferme seule (Annuler, Demander...), rendre le focus
    let modalWasOpen = false;
    setInterval(() => {
        const modal = openModal();
        const open = !!modal;
        // Vient de s'ouvrir et le focus est resté sur la page derrière : le déplacer à l'intérieur
        if (open && !modalWasOpen && !modal.contains(document.activeElement)) {
            [...modal.querySelectorAll(FOCUSABLE)].find(isVisible)?.focus();
        }
        if (modalWasOpen && !open) {
            const a = document.activeElement;
            if ((!a || a === document.body) && focusBeforeModal && document.contains(focusBeforeModal)) focusBeforeModal.focus();
        }
        modalWasOpen = open;
    }, 300);

    window.TvFocus = {
        // Appelé par l'appli à la fermeture d'un écran natif (lecteur, réglages), qui peut faire perdre la sélection.
        // jellyfin-web ne la remet qu'à la réponse du serveur : rien ne revient s'il ne répond plus. Rend le dernier
        // élément sélectionné, à défaut le bouton de lecture de la fiche
        restoreSelection() {
            setTimeout(() => {
                const a = document.activeElement;
                if (a && a !== document.body) return;
                const page = document.querySelector('.page:not(.hide), .mainAnimatedPage:not(.hide)');
                const target = [focusBeforeModal, ...(page?.querySelectorAll('.btnPlay') || [])].find(isVisible)
                    || pageTarget();
                target?.focus();
            }, 500);
        },
        // Appelé par la touche Retour avant le client web : Jellyfin Enhanced remplace ce Retour sur ses onglets
        // (Demandes, Calendrier) et revenait à l'Accueil en laissant le panneau ouvert
        closeHeaderPanel() {
            if (notifySyncOpen()) {
                (document.activeElement || document.body).dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27, bubbles: true }));
                return true;
            }
            return closePanel();
        },
        closeTopModal() {
            if (picker) {
                closePicker();
                return true;
            }
            if (this.closeHeaderPanel()) return true;
            const episodes = episodeList();
            if (episodes) {
                // Depuis la liste des saisons, revenir aux épisodes de la saison cochée
                const season = episodes.querySelector('.previewGroupListItemTitle .check');
                if (season) season.closest('.previewListItem').click();
                else closeEpisodeList(episodes);
                return true;
            }
            // Dialogues affichés par des plugins dans le conteneur de dialogues de jellyfin
            // sans entrée d'historique : Retour quitterait la page. On ferme le plus haut comme le fait un clic
            // à l'extérieur (les dialogues propres à jellyfin le gèrent de la même façon).
            // Le bouton de fermeture du dialogue d'abord : Échap devient « retour » chez jellyfin et
            // quitterait la page pour un dialogue de plugin sans entrée d'historique. Sinon Échap,
            // sur lequel se ferment les dialogues de jellyfin (menus sous-titres/audio…).
            const dialogs = [...document.querySelectorAll('.dialogContainer .dialog')]
                .filter((d) => d.getBoundingClientRect().width > 0);
            if (dialogs.length) {
                const top = dialogs[dialogs.length - 1];
                const close = [...top.querySelectorAll('button')].find((b) => isVisible(b)
                    && (/btnCancel|btnClose|close/i.test(b.className) || /^(annuler|fermer|cancel|close|×|✕)$/i.test((b.innerText || b.title || '').trim())));
                if (close) {
                    close.click();
                    return true;
                }
                const target = top.contains(document.activeElement) ? document.activeElement : top;
                target.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27, bubbles: true }));
                return true;
            }
            // Carte « Épisode suivant » du lecteur web : Retour quittait la vidéo. On la cache comme son bouton,
            // ainsi que le fait le lecteur intégré
            const next = location.hash.startsWith('#/video')
                && document.querySelector('.upNextContainer:not(.hide):not(.upNextDialog-hidden)');
            if (next) {
                next.querySelector('.btnHide')?.click();
                return true;
            }
            const modal = openModal();
            if (!modal) return false;
            const close = [...modal.querySelectorAll('button')].find((b) => isVisible(b)
                && (/close|cancel/i.test(b.className) || /^(annuler|fermer|cancel|close|×|✕)$/i.test((b.innerText || b.title || '').trim())));
            if (close) close.click();
            else modal.classList.remove('show');
            if (focusBeforeModal && document.contains(focusBeforeModal)) focusBeforeModal.focus();
            return true;
        },
    };

    window.addEventListener('keydown', (e) => {
        const dir = KEYS[e.key];
        if (!dir) return;
        const modal = openModal();
        if (!modal) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        // Sur un curseur, Gauche et Droite le règlent ; Haut et Bas en sortent
        const slider = document.activeElement;
        if (!picker && slider?.type === 'range' && (dir === 'left' || dir === 'right') && modal.contains(slider)) {
            if (dir === 'right') slider.stepUp();
            else slider.stepDown();
            slider.dispatchEvent(new Event('input', { bubbles: true }));
            slider.dispatchEvent(new Event('change', { bubbles: true }));
            return;
        }
        const target = moveInside(picker ? picker.el : modal, document.activeElement, dir);
        if (target) {
            target.focus();
            target.scrollIntoView({ block: 'nearest' });
        }
    }, true);

    // OK sur une case d'une fenêtre de plugin : la WebView ne la coche pas d'elle-même
    window.addEventListener('keydown', (e) => {
        const box = document.activeElement;
        if (e.key !== 'Enter' || (box?.type !== 'checkbox' && box?.type !== 'radio') || !openModal()?.contains(box)) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        if (!e.repeat) box.click();
    }, true);

    // En pause, commandes masquées et focus nulle part (touche lecture/pause de la télécommande) :
    // afficher les commandes, la vérification ci-dessous met alors le focus sur Lecture/Pause
    const showOsdIfLost = () => {
        if (!location.hash.startsWith('#/video') || visibleOsd()) return;
        const a = document.activeElement;
        if (a && a !== document.body) return;
        document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', code: 'ArrowDown', keyCode: 40, bubbles: true }));
    };
    document.addEventListener('pause', (e) => {
        if (e.target.tagName === 'VIDEO') showOsdIfLost();
    }, true);


    // Lecteur vidéo : quand les commandes apparaissent, le focus va sur Lecture/Pause (pas la barre de progression),
    // Haut depuis la barre de progression et Bas depuis la barre du haut y reviennent
    const visibleOsd = () => (location.hash.startsWith('#/video')
        ? document.querySelector('.videoOsdBottom:not(.videoOsdBottom-hidden)') : null);
    let osdWasVisible = false;
    // Gauche/Droite avec les commandes masquées : jellyfin avance ou recule et met le focus sur la
    // barre de progression ; on l'y laisse pour que les appuis suivants continuent d'avancer
    let seekOpenedAt = 0;
    window.addEventListener('keydown', (e) => {
        if ((e.key === 'ArrowLeft' || e.key === 'ArrowRight') && location.hash.startsWith('#/video') && !visibleOsd()) {
            seekOpenedAt = Date.now();
        }
    }, true);
    // Carte « Épisode suivant » du lecteur web : elle recouvrait les sous-titres. Tant qu'elle est affichée, ils sont
    // remontés de la hauteur qu'elle occupe depuis le bas de l'écran. Rendus de jellyfin-web couverts : pistes du
    // navigateur (réglage par défaut), éléments de jellyfin (style « personnalisé »), ASS (libass) et images
    // PGS / VobSub (libbitsub, toile sans classe posée à côté de la vidéo). Les sous-titres incrustés par le serveur
    // font partie de l'image
    const lift = document.createElement('style');
    document.head.appendChild(lift);
    const liftSubtitles = () => {
        const card = location.hash.startsWith('#/video')
            && document.querySelector('.upNextContainer:not(.hide):not(.upNextDialog-hidden)');
        const rect = card ? card.getBoundingClientRect() : null;
        const height = rect?.height ? Math.ceil(window.innerHeight - rect.top) : 0;
        const css = [];
        if (height > 0) {
            const up = `{ transform: translateY(-${height}px) !important; }`;
            // Pistes réglées en haut de l'écran : la carte ne les gêne pas, les remonter les ferait sortir
            const tracks = Array.from(document.querySelector('video.htmlvideoplayer')?.textTracks || []);
            if (!tracks.some((t) => t.mode === 'showing' && t.cues?.[0]?.line >= 0)) {
                css.push(`.htmlvideoplayer::-webkit-media-text-track-container ${up}`);
            }
            // `bottom` plutôt qu'un décalage : réglés en haut, ces sous-titres restent à leur place
            css.push(`.videoSubtitles { bottom: ${height}px !important; }`);
            css.push(`.videoPlayerContainer .libassjs-canvas-parent, .videoPlayerContainer > canvas ${up}`);
        }
        const text = css.join('\n');
        if (lift.textContent !== text) lift.textContent = text;
    };
    setInterval(() => {
        liftSubtitles();
        const osd = visibleOsd();
        if (osd && !osdWasVisible) {
            const a = document.activeElement;
            const seeking = a?.classList.contains('osdPositionSlider') && Date.now() - seekOpenedAt < 1000;
            if (!seeking && (!a || a === document.body || a.classList.contains('osdPositionSlider'))) osd.querySelector('.btnPause')?.focus();
        }
        osdWasVisible = !!osd;
    }, 200);
    window.addEventListener('keydown', (e) => {
        const dir = KEYS[e.key];
        const osd = dir && visibleOsd();
        if (!osd || inOverlay(document.activeElement) && !document.activeElement.closest('.videoOsdBottom')) return;
        const a = document.activeElement;
        const play = osd.querySelector('.btnPause');
        if (!play) return;
        if ((dir === 'up' && a?.classList.contains('osdPositionSlider'))
            || (dir === 'down' && a?.closest?.('.skinHeader'))
            || !a || a === document.body) {
            // preventDefault seulement : la navigation spatiale de jellyfin ignore la touche, mais le lecteur
            // la voit encore et garde les commandes affichées (l'arrêter les laissait se masquer après 3 s)
            e.preventDefault();
            play.focus();
        }
    }, true);

    // OSD vidéo : Gauche/Droite parcourent la rangée de boutons au lieu de sauter sur le curseur de
    // progression pleine largeur placé dessous
    window.addEventListener('keydown', (e) => {
        if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return;
        const current = document.activeElement;
        const osd = current?.closest?.('.videoOsdBottom');
        if (!osd || current.tagName !== 'BUTTON') return;
        const cr = current.getBoundingClientRect();
        const cy = cr.top + cr.height / 2;
        const row = [...osd.querySelectorAll('button')]
            .filter((b) => {
                if (!isVisible(b) || b.disabled) return false;
                const r = b.getBoundingClientRect();
                return Math.abs(r.top + r.height / 2 - cy) < Math.max(cr.height, r.height) / 2;
            })
            .sort((a, b) => a.getBoundingClientRect().left - b.getBoundingClientRect().left);
        const next = row[row.indexOf(current) + (e.key === 'ArrowRight' ? 1 : -1)];
        // preventDefault seulement, pour que le lecteur remette à zéro son minuteur de masquage de 3 s (voir plus haut)
        e.preventDefault();
        next?.focus();
    }, true);

    // Bas depuis l'en-tête arrive sur la bannière quand elle est à l'écran (ses diapositives commencent sous
    // l'en-tête, donc la navigation spatiale la sauterait)
    // Une bannière vide (aucune diapositive active : serveur sans sélection, ou pas encore chargée) ne compte pas :
    // sinon Bas est avalé et le focus reste dans l'en-tête, sans jamais atteindre les cartes
    const visibleBanner = () => [...document.querySelectorAll('.editorsChoiceContainer .splide')].find((s) => {
        const r = s.getBoundingClientRect();
        return s.offsetParent !== null && r.height > 0 && r.top < window.innerHeight / 2 && r.bottom > 0
            && !!s.querySelector('.splide__slide.is-active');
    });
    window.addEventListener('keydown', (e) => {
        if (e.key !== 'ArrowDown' || !document.activeElement?.closest?.('.skinHeader')) return;
        const splide = visibleBanner();
        if (!splide) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        focusBannerButton(splide);
    }, true);

    window.addEventListener('keydown', (e) => {
        const splide = bannerOf(document.activeElement);
        if (!splide || (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight')) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        splide.querySelector(e.key === 'ArrowLeft' ? '.splide__arrow--prev' : '.splide__arrow--next')?.click();
        setTimeout(() => focusBannerButton(splide), 150);
    }, true);

    document.addEventListener('keydown', (e) => {
        const dir = KEYS[e.key];
        if (!dir || !e.isTrusted || notifySyncOpen()) return;
        const before = document.activeElement;

        // Laisser jellyfin-web déplacer le focus d'abord, puis vérifier s'il a vraiment bougé
        setTimeout(() => {
            const now = document.activeElement;
            const lost = !now || now === document.body;
            if (!lost && now !== before) return;
            if (inOverlay(before)) return;

            const fromHeader = !!before?.closest?.('.skinHeader');
            let target = null;
            if (dir === 'up' && !fromHeader) target = headerTarget();
            else if (dir === 'down' && fromHeader) target = pageTarget();
            else if (lost) target = pageTarget() || headerTarget();

            if (target) {
                target.focus();
                if (!fromHeader && dir === 'up') window.scrollTo({ top: 0, behavior: 'smooth' });
            }
        }, 60);
    }, true);
})();
