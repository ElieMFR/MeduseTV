// Liaison en direct avec le serveur (nativeshell.js) : jellyfin-web l'ouvre avec `api_key`, que Jellyfin 12 refuse
// quand l'ancienne authentification est désactivée. Sans elle, pas de visionnage en groupe.
// Lancer :  node --test tests/client/nativeshell-socket.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';

const source = readFileSync(fileURLToPath(new URL('../../app/src/main/assets/native/nativeshell.js', import.meta.url)), 'utf8');

function adresseOuverte(adresse) {
    let ouverte;
    const fenetre = {
        document: { querySelector: () => ({ content: '' }) },
        localStorage: { getItem: () => null, setItem() {} },
        MutationObserver: class { observe() {} },
        NativeInterface: { getDeviceInformation: () => '{}' },
        WebSocket: class { constructor(url) { ouverte = url; } },
    };
    fenetre.window = fenetre;
    vm.runInNewContext(source, fenetre);
    new fenetre.WebSocket(adresse);
    return ouverte;
}

test('la liaison de jellyfin-web part avec ApiKey', () => {
    assert.equal(
        adresseOuverte('ws://serveur:8096/socket?api_key=abc&deviceId=12'),
        'ws://serveur:8096/socket?ApiKey=abc&deviceId=12',
    );
});

test('les autres liaisons ne sont pas modifiées', () => {
    const autre = 'wss://exemple.invalid/flux?api_key=abc';
    assert.equal(adresseOuverte(autre), autre);
});
