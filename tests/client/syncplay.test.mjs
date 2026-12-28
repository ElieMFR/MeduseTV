// Lecteur natif dans un groupe SyncPlay (ExoPlayerPlugin.js) : hors groupe rien ne change, en groupe jellyfin-web
// reçoit les événements d'un lecteur vidéo et les commandes de la télécommande passent par playbackManager.
// Lancer :  node --test tests/client/syncplay.test.mjs
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';

const source = readFileSync(fileURLToPath(new URL('../../app/src/main/assets/native/ExoPlayerPlugin.js', import.meta.url)), 'utf8')
    .replace('export class', 'class') + '\nglobalThis.ExoPlayerPlugin = ExoPlayerPlugin;';

const FILE = [
    { Id: 'a', ServerId: 's', PlaylistItemId: 'p1' },
    { Id: 'b', ServerId: 's', PlaylistItemId: 'p2' },
];

/** Faux NativePlayer et faux playbackManager ; `groupe` absent = hors groupe ou compte sans accès SyncPlay. */
function lecteur({ groupe } = {}) {
    const natif = [];
    const appels = [];
    const evenements = [];
    let horloge = 1000;
    const contexte = {
        NativePlayer: new Proxy({}, { get: (_, nom) => (...args) => natif.push([nom, ...args]) }),
        Date: { now: () => horloge },
    };
    contexte.window = contexte;
    vm.runInNewContext(source, contexte);

    const note = nom => (...args) => appels.push([nom, ...args]);
    let actif = null;
    let index = 0;
    const playbackManager = {
        setActivePlayer: player => { actif = player; appels.push(['setActivePlayer']); },
        getCurrentPlayer: () => actif,
        pause: note('pause'),
        unpause: note('unpause'),
        seek: ticks => appels.push(['seek', ticks]),
        nextTrack: note('nextTrack'),
        previousTrack: note('previousTrack'),
        play: note('play'),
        _playQueueManager: { getPlaylist: () => FILE.slice(), getCurrentPlaylistIndex: () => index },
    };
    if (groupe) playbackManager.syncPlayEnabled = true;

    const events = {
        trigger(obj, nom, args) {
            evenements.push(nom);
            // Ce que fait playbackManager à l'arrêt d'un lecteur qui gère sa file
            if (nom === 'itemstopped') {
                obj.streamInfo.ended = true;
                assert.equal(args[0].item.Id, undefined, 'rien à signaler au serveur');
                obj.destroy();
                actif = null;
            }
        },
    };
    const player = new contexte.ExoPlayerPlugin({
        events,
        playbackManager,
        appSettings: { maxStreamingBitrate: () => 1 },
        loading: { hide() {} },
    });
    return {
        player,
        natif,
        appels,
        evenements,
        avance: ms => { horloge += ms; },
        dernierElement: () => { index = FILE.length - 1; },
        actif: () => actif,
        lance: options => player.play({ items: FILE.slice(), startIndex: 0, ...options }),
        options: () => JSON.parse(natif.filter(a => a[0] === 'loadPlayer').at(-1)[1]),
        etat(etat, plus = {}) {
            evenements.length = 0;
            player.onNativeState({ id: 1, state: etat, paused: false, positionMs: 0, rate: 1, seeked: false, ...plus });
            return [...evenements];
        },
    };
}

test('un chapitre choisi est marqué comme endroit précis, pas une reprise', async () => {
    const items = [{ Id: 'a', UserData: { PlaybackPositionTicks: 900_000_000 } }];
    const chapitre = lecteur();
    await chapitre.player.play({ items: items.slice(), startIndex: 0, startPositionTicks: 300_000_000 });
    assert.equal(chapitre.options().exactStart, true);
    const reprise = lecteur();
    await reprise.player.play({ items: items.slice(), startIndex: 0, startPositionTicks: 900_000_000 });
    assert.equal(reprise.options().exactStart, undefined);
});

test('hors groupe, ou sans accès à SyncPlay, la lecture est celle d’avant', async () => {
    const l = lecteur();
    assert.equal(l.player.canPlayItem({}, { fullscreen: true }), true);
    await l.lance({ startPositionTicks: 50_000_000 });

    assert.deepEqual(l.options(), { startIndex: 0, startPositionTicks: 50_000_000, ids: ['a', 'b'] });
    assert.deepEqual(l.natif.map(a => a[0]), ['loadPlayer']);
    assert.deepEqual(l.appels, [], 'aucun appel à playbackManager');
    assert.equal(l.player.currentTime(), 0);

    await l.player.setCurrentPlaylistItem('p2');
    l.player.setPlaybackRate(1.5);
    l.player.onNativeRequest(1, 'pause');
    assert.deepEqual(l.etat('ready'), []);
    await l.player.stop(false);
    assert.deepEqual(l.natif.map(a => a[0]), ['loadPlayer', 'stopPlayer']);
});

test('en groupe, le lecteur natif est accepté, devient le lecteur actif et démarre quand il est prêt', async () => {
    const l = lecteur({ groupe: true });
    assert.equal(l.player.syncPlayWrapAs, 'htmlvideoplayer');
    assert.equal(l.player.canPlayItem({}, { fullscreen: true }), true);
    await l.lance({ startPositionTicks: 100_000.6 });

    assert.equal(l.actif(), l.player);
    assert.equal(l.options().syncPlayId, 1);
    assert.equal(l.options().startPositionTicks, 100_001);
    assert.deepEqual(l.etat('buffering'), []);
    assert.deepEqual(l.etat('ready'), ['playbackstart']);
    assert.equal(JSON.stringify(l.player.getPlayerState()), '{"PlayState":{}}', 'pas de second rapport au serveur');
    assert.equal(l.player.currentItem().ServerId, 's');
});

test('les changements d’état deviennent les événements attendus par SyncPlay', async () => {
    const l = lecteur({ groupe: true });
    await l.lance();
    l.etat('ready');

    assert.deepEqual(l.etat('ready', { paused: true }), ['pause', 'timeupdate']);
    assert.deepEqual(l.etat('ready'), ['unpause', 'playing', 'timeupdate']);
    assert.deepEqual(l.etat('buffering'), ['waiting', 'timeupdate']);
    assert.deepEqual(l.etat('ready'), ['playing', 'timeupdate']);
    assert.deepEqual(l.etat('ready', { seeked: true }), ['playing', 'timeupdate'], 'saut sans chargement');
});

test('la position avance entre deux nouvelles du lecteur, pas pendant la pause', async () => {
    const l = lecteur({ groupe: true });
    await l.lance();
    l.etat('ready', { positionMs: 5000 });
    l.avance(400);
    assert.equal(l.player.currentTime(), 5400);
    assert.equal(await l.player.currentTimeAsync(), 5400);

    l.player.setPlaybackRate(2);
    l.avance(100);
    assert.equal(l.player.currentTime(), 5600);
    assert.deepEqual(l.natif.at(-1), ['setPlaybackRate', 2]);

    l.etat('ready', { paused: true, positionMs: 6000 });
    l.avance(1000);
    assert.equal(l.player.currentTime(), 6000);
});

test('la télécommande passe par playbackManager', async () => {
    const l = lecteur({ groupe: true });
    await l.lance();
    l.appels.length = 0;
    for (const action of ['pause', 'unpause', 'next', 'previous']) l.player.onNativeRequest(1, action);
    l.player.onNativeRequest(1, 'seek', 1500);
    l.player.onNativeRequest(99, 'pause');

    assert.deepEqual(l.appels.map(a => a[0]), ['pause', 'unpause', 'nextTrack', 'previousTrack', 'seek']);
    assert.equal(l.appels.at(-1)[1], 15_000_000);
});

test('épisode suivant : demandé au groupe, puis chargé sans fermer l’ancien lecteur', async () => {
    const l = lecteur({ groupe: true });
    await l.lance();
    l.etat('ready');
    l.appels.length = 0;
    l.etat('ended');
    l.etat('ended');
    assert.deepEqual(l.appels, [['nextTrack']]);

    await l.player.stop(false);
    assert.ok(!l.natif.some(a => a[0] === 'stopPlayer'));
    await l.player.setCurrentPlaylistItem('p2');
    assert.equal(l.options().startIndex, 1);
    assert.equal(l.options().syncPlayId, 2);
    assert.deepEqual(l.etat('stopped'), [], 'l’ancien lecteur qui se ferme est ignoré');
});

test('dernier élément terminé : le lecteur est fermé', async () => {
    const l = lecteur({ groupe: true });
    await l.lance();
    l.etat('ready');
    l.dernierElement();
    l.etat('ended');
    assert.ok(l.natif.some(a => a[0] === 'stopPlayer'));
});

test('lecteur fermé : playbackManager n’a plus de lecteur actif et rien n’est renvoyé au lecteur natif', async () => {
    const l = lecteur({ groupe: true });
    await l.lance();
    l.etat('ready');
    l.natif.length = 0;

    assert.deepEqual(l.etat('stopped', { positionMs: 9000 }), ['itemstopped']);
    assert.equal(l.actif(), null);
    assert.deepEqual(l.natif, []);
    assert.equal(l.player.currentTime(), 0);
});
