// Profil de lecture du lecteur web (nativeshell.js) : AV1 retiré quand l'appli le demande (vieux boîtier sans
// décodeur matériel), liste intacte sinon.
// Lancer :  node --test tests/client/nativeshell-av1.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';

const source = readFileSync(fileURLToPath(new URL('../../app/src/main/assets/native/nativeshell.js', import.meta.url)), 'utf8');

function profilPour(sansAv1) {
    const fenetre = {
        document: { querySelector: () => ({ content: '' }) },
        localStorage: { getItem: () => null, setItem() {} },
        MutationObserver: class { observe() {} },
        NativeInterface: { getDeviceInformation: () => '{}', shouldSkipWebAv1: () => sansAv1 },
    };
    fenetre.window = fenetre;
    vm.runInNewContext(source, fenetre);
    const profil = fenetre.NativeShell.AppHost.getDeviceProfile(() => ({
        DirectPlayProfiles: [
            { Type: 'Video', Container: 'mkv', VideoCodec: 'h264,hevc,av1' },
            { Type: 'Video', Container: 'webm', VideoCodec: 'av1' },
            { Type: 'Audio', Container: 'aac' },
        ],
        TranscodingProfiles: [{ Type: 'Video', Protocol: 'hls', Container: 'mp4', VideoCodec: 'av1,hevc,h264' }],
    }));
    // Objets créés dans un autre contexte : recopiés pour la comparaison stricte
    return JSON.parse(JSON.stringify(profil));
}

test('AV1 retiré de la lecture directe et de la conversion HLS', () => {
    const profil = profilPour(true);
    assert.deepEqual(profil.DirectPlayProfiles, [
        { Type: 'Video', Container: 'mkv', VideoCodec: 'h264,hevc' },
        { Type: 'Audio', Container: 'aac' },
    ]);
    assert.equal(profil.TranscodingProfiles[0].VideoCodec, 'hevc,h264');
});

test('AV1 gardé quand l\'appareil le lit bien', () => {
    const profil = profilPour(false);
    assert.equal(profil.DirectPlayProfiles.length, 3);
    assert.equal(profil.DirectPlayProfiles[0].VideoCodec, 'h264,hevc,av1');
    assert.equal(profil.TranscodingProfiles[0].VideoCodec, 'av1,hevc,h264');
});
