export class ExoPlayerPlugin {
    constructor({ events, playbackManager, appSettings, loading }) {
        window['ExoPlayer'] = this;

        this.events = events;
        this.playbackManager = playbackManager;
        this.appSettings = appSettings;
        this.loading = loading;

        this.name = 'ExoPlayer';
        this.type = 'mediaplayer';
        this.id = 'exoplayer';

        // Prioritize first
        this.priority = -1;
        this.isLocalPlayer = true;

        // Current playback position in milliseconds
        this._currentTime = 0;
        this._paused = true;

        this._nativePlayer = window['NativePlayer'];

        // Visionnage en groupe (SyncPlay) : jellyfin-web pilote ce lecteur comme son lecteur vidéo
        this.syncPlayWrapAs = 'htmlvideoplayer';
        this._group = null; // lecture en cours dans un groupe, null hors groupe
        this._groupCount = 0;
    }

    async play(options) {
        // Sanitize input
        const items = options.items;
        options.ids = items.map(item => item.Id);
        // Autre position que la reprise enregistrée = endroit choisi (chapitre) : pas de recul
        const resumeTicks = (items[options.startIndex || 0] || items[0])?.UserData?.PlaybackPositionTicks;
        if (options.startPositionTicks && resumeTicks !== undefined && Number(options.startPositionTicks) !== resumeTicks) {
            options.exactStart = true;
        }
        delete options.items;

        // Posé par jellyfin-web seulement une fois dans un groupe
        if (this.playbackManager.syncPlayEnabled) {
            this._startGroup(items[options.startIndex || 0] || items[0], options);
        } else if (this._group) {
            this._endGroup(this.currentTime());
        }

        const preferences = {
            maxStreamingBitrateLocal: this.appSettings.maxStreamingBitrate(true, 'Video'),
            maxStreamingBitrateRemote: this.appSettings.maxStreamingBitrate(false, 'Video'),
        };

        this._paused = false;
        this._nativePlayer.loadPlayer(JSON.stringify(options), JSON.stringify(preferences));
        this.loading.hide();
    }

    shuffle(item) {}

    instantMix(item) {}

    queue(options) {}

    queueNext(options) {}

    canPlayMediaType(mediaType) {
        return mediaType === 'Video';
    }

    canQueueMediaType(mediaType) {
        return this.canPlayMediaType(mediaType);
    }

    canPlayItem(item, playOptions) {
        return playOptions.fullscreen;
    }

    async stop(destroyPlayer) {
        // En groupe, playbackManager « arrête » avant de charger la suite : le nouveau lecteur remplace l'ancien
        if (this._group && destroyPlayer === false) return;

        this._nativePlayer.stopPlayer();

        if (destroyPlayer) {
            this.destroy();
        }
    }

    nextTrack() {}

    previousTrack() {}

    seek(ticks) {
        this._nativePlayer.seekTicks(ticks);
    }

    currentTime(ms) {
        if (ms !== undefined) {
            this._nativePlayer.seekMs(ms);
        }
        return this._group ? this._groupPosition() : this._currentTime;
    }

    currentTimeAsync() {
        return Promise.resolve(this.currentTime());
    }

    duration(val) {
        return null;
    }

    /**
     * Get or set volume percentage as as string
     */
    volume(volume) {
        if (volume !== undefined) {
            this.setVolume(volume);
        }
        return null;
    }

    getVolume() {}

    setVolume(vol) {
        let volume = parseInt(vol);
        this._nativePlayer.setVolume(volume);
    }

    volumeUp() {}

    volumeDown() {}

    isMuted() {
        return false;
    }

    setMute(mute) {
        // Assume 30% as default when unmuting
        this._nativePlayer.setVolume(mute ? 0 : 30);
    }

    toggleMute() {}

    paused() {
        return this._paused;
    }

    pause() {
        this._paused = true;
        this._nativePlayer.pausePlayer();
    }

    unpause() {
        this._paused = false;
        this._nativePlayer.resumePlayer();
    }

    playPause() {
        if (this._paused) {
            this.unpause();
        } else {
            this.pause();
        }
    }

    canSetAudioStreamIndex() {
        return false;
    }

    setAudioStreamIndex(index) {}

    setSubtitleStreamIndex(index) {}

    async changeAudioStream(index) {}

    async changeSubtitleStream(index) {}

    getPlaylist() {
        return Promise.resolve([]);
    }

    getCurrentPlaylistItemId() {}

    setCurrentPlaylistItem(playlistItemId) {
        if (!this._group) return Promise.resolve();

        // En groupe, la file est celle de SyncPlay
        const items = this.playbackManager._playQueueManager.getPlaylist();
        const startIndex = items.findIndex(item => item.PlaylistItemId === playlistItemId);
        if (startIndex < 0) return Promise.resolve();

        return this.play({ items, startIndex, startPositionTicks: 0, fullscreen: true });
    }

    setRepeatMode() {}

    setQueueShuffleMode() {}

    getPlaybackRate() {
        return this._group ? this._group.rate : 1;
    }

    setPlaybackRate(rate) {
        const group = this._group;
        if (!group || rate === group.rate) return;

        group.positionMs = this._groupPosition();
        group.at = Date.now();
        group.rate = rate;
        this._nativePlayer.setPlaybackRate(rate);
    }

    // Lus par playbackManager quand ce lecteur est le lecteur actif, donc seulement en groupe
    isPlaying() {
        return this._group !== null;
    }

    currentItem() {
        return this._group ? { Id: this._group.itemId, ServerId: this._group.serverId } : null;
    }

    getPlayerState() {
        // Sans NowPlayingItem : la position est déjà envoyée au serveur par le lecteur natif
        return { PlayState: {} };
    }

    removeFromPlaylist() {
        return Promise.resolve();
    }

    destroy() {
        if (!this._releasing) this._nativePlayer.destroyPlayer();
    }

    _startGroup(item, options) {
        options.startPositionTicks = Math.round(options.startPositionTicks || 0);
        options.syncPlayId = ++this._groupCount;
        this._group = {
            id: options.syncPlayId,
            itemId: item.Id,
            serverId: item.ServerId,
            started: false,
            state: 'idle',
            paused: false,
            rate: 1,
            positionMs: options.startPositionTicks / 10000,
            at: Date.now()
        };
        // SyncPlay s'accroche au lecteur actif
        this.playbackManager.setActivePlayer(this);
    }

    /** Fin de la lecture en groupe : playbackManager et SyncPlay reviennent à l'état sans lecteur. */
    _endGroup(positionMs) {
        if (!this._group) return;
        this._group = null;
        this._paused = true;
        if (this.playbackManager.getCurrentPlayer() !== this) return;

        this.streamInfo = {}; // lu par playbackManager à l'arrêt
        this._releasing = true;
        try {
            // item vide : rien n'est envoyé au serveur, le lecteur natif s'en charge
            this._trigger('itemstopped', { item: {}, positionMs });
        } finally {
            this._releasing = false;
        }
    }

    _groupPosition() {
        const group = this._group;
        const running = group.state === 'ready' && !group.paused;
        return group.positionMs + (running ? (Date.now() - group.at) * group.rate : 0);
    }

    _trigger(name, arg) {
        this.events.trigger(this, name, arg === undefined ? [] : [arg]);
    }

    /** État du lecteur natif (SyncPlayBridge.kt), traduit en événements de lecteur vidéo. */
    onNativeState(native) {
        const group = this._group;
        if (!group || native.id !== group.id) return;
        if (native.state === 'stopped') {
            this._endGroup(native.positionMs);
            return;
        }

        const previous = { state: group.state, paused: group.paused };
        group.positionMs = native.positionMs;
        group.at = Date.now();
        group.state = native.state;
        group.paused = native.paused;
        group.rate = native.rate;
        this._paused = native.paused;

        if (!group.started) {
            if (native.state !== 'ready') return;
            group.started = true;
            this._trigger('playbackstart', {});
            return;
        }

        if (native.paused !== previous.paused) this._trigger(native.paused ? 'pause' : 'unpause');

        if (native.state === 'buffering') {
            if (previous.state !== 'buffering') this._trigger('waiting');
        } else if (native.state === 'ready') {
            // Après un saut déjà en mémoire il n'y a pas de chargement : SyncPlay attend quand même « playing »
            if (previous.state !== 'ready' || native.seeked || (previous.paused && !native.paused)) {
                this._trigger('playing');
            }
        } else if (native.state === 'ended') {
            if (previous.state !== 'ended') this._onGroupItemEnded();
            return;
        }

        this._trigger('timeupdate');
    }

    _onGroupItemEnded() {
        const queue = this.playbackManager._playQueueManager;
        if (queue.getCurrentPlaylistIndex() < queue.getPlaylist().length - 1) {
            this.playbackManager.nextTrack();
        } else {
            this.stop(true);
        }
    }

    /** Commande de la télécommande pendant un groupe : elle passe par playbackManager pour que le groupe suive. */
    onNativeRequest(id, action, value) {
        if (!this._group || id !== this._group.id) return;

        const manager = this.playbackManager;
        switch (action) {
            case 'pause':
                manager.pause(this);
                break;
            case 'unpause':
                manager.unpause(this);
                break;
            case 'seek':
                manager.seek(Math.round(value * 10000), this);
                break;
            case 'next':
                manager.nextTrack(this);
                break;
            case 'previous':
                manager.previousTrack(this);
                break;
            case 'episode':
                manager.play({ ids: value, serverId: this._group.serverId, fullscreen: true });
                break;
        }
    }

    async getDeviceProfile() {
        return {
            Name: 'ExoPlayer Stub',
            MaxStreamingBitrate: 100000000,
            MaxStaticBitrate: 100000000,
            MusicStreamingTranscodingBitrate: 320000,
            DirectPlayProfiles: [{Type: 'Video'}, {Type: 'Audio'}],
            CodecProfiles: [],
            SubtitleProfiles: [],
            TranscodingProfiles: []
        };
    }
}
