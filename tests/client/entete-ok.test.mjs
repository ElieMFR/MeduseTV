// OK sur un bouton de l'en-tête (tvfocus.js) : la recherche d'un panneau ouvert parcourt toute la page, elle est
// inutile sur les boutons qui changent de page (Retour, Accueil, Recherche).
// Lancer :  node --test tests/client/entete-ok.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const source = readFileSync(fileURLToPath(new URL('../../app/src/main/assets/native/tvfocus.js', import.meta.url)), 'utf8')
    .replace(/\r\n/g, '\n');

// Nombre de parcours de la page après un OK sur un bouton de l'en-tête portant la classe (ou l'identifiant) donné
function parcours(nom) {
    const debut = source.indexOf('    const NOTIFYSYNC_OPENER');
    const suite = source.indexOf('const p = dir && panelOpen();', debut);
    const fin = source.lastIndexOf('    window.addEventListener', suite);
    assert.ok(debut >= 0 && suite > debut && fin > debut, 'bloc des panneaux de l\'en-tête introuvable');
    let ok;
    let total = 0;
    const bouton = {
        closest: (s) => (s === '.skinHeader' ? {} : null),
        classList: { contains: () => false },
        matches: (selecteurs) => selecteurs.split(',').map((s) => s.trim()).includes(nom),
    };
    new Function('window', 'document', 'getComputedStyle', 'setTimeout', 'FOCUSABLE', 'isVisible', source.slice(debut, fin))(
        { innerWidth: 1920, addEventListener: (type, f) => { ok = f; } },
        { activeElement: bouton, querySelectorAll: () => { total++; return []; }, getElementById: () => null },
        () => ({}),
        (f) => f(),
        'button',
        () => true,
    );
    ok({ key: 'Enter' });
    return total;
}

test('Retour, Accueil et Recherche de l\'en-tête ne parcourent pas la page', () => {
    for (const nom of ['.headerBackButton', '.headerHomeButton', '.headerSearchButton']) {
        assert.equal(parcours(nom), 0, nom);
    }
});

test('les autres boutons de l\'en-tête cherchent toujours le panneau ouvert', () => {
    assert.equal(parcours('.headerSyncButton'), 2);
});
