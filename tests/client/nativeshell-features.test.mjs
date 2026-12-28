// Fonctions annoncées au client web par nativeshell.js (`NativeShell.AppHost.supports`).
// Lancer :  node --test tests/client/nativeshell-features.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';

const source = readFileSync(fileURLToPath(new URL('../../app/src/main/assets/native/nativeshell.js', import.meta.url)), 'utf8');
const features = vm.runInNewContext(`${source.match(/const features = \[[\s\S]*?\];/)[0]} features`);

test('les liens externes ne sont pas annoncés (lien « contribuer aux traductions » masqué)', () => {
    assert.ok(!features.includes('externallinks'));
});

test('les fonctions dont la TV se sert restent annoncées', () => {
    for (const feature of ['clientsettings', 'exit', 'multiserver', 'subtitleburnsettings']) {
        assert.ok(features.includes(feature), feature);
    }
});

test('l’apparence des sous-titres du web n’est pas annoncée (sans effet sur le lecteur de la TV)', () => {
    assert.ok(!features.includes('subtitleappearancesettings'));
});
