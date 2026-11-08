// Version TV : toujours utiliser la disposition TV (navigation télécommande/croix directionnelle) de jellyfin-web
window.localStorage.setItem('layout', 'tv');

// Version TV : afficher en 1920 px de large (comme les applis Tizen/webOS), le WebView met à l'échelle de l'écran
(() => {
    const content = 'width=1920, user-scalable=no';
    let viewport = document.querySelector('meta[name=viewport]');
    if (!viewport) {
        viewport = document.createElement('meta');
        viewport.name = 'viewport';
        document.head.appendChild(viewport);
    }
    viewport.content = content;
    // jellyfin-web peut réécrire la balise plus tard, garder la nôtre
    new MutationObserver(() => {
        if (viewport.content !== content) viewport.content = content;
    }).observe(viewport, { attributes: true, attributeFilter: ['content'] });
})();

const features = [
    "castmenuhashchange",
    "clientsettings",
    "displaylanguage",
    // Version TV : ni « downloadmanagement », « filedownload » (entrées Télécharger / Copier l'URL du flux,
    // réglages de téléchargement) ni « fileinput » (envoi d'image) : inutiles sans gestionnaire de fichiers ni
    // presse-papiers sur une TV
    "exit",
    "externallinks",
    "htmlaudioautoplay",
    "htmlvideoautoplay",
    "multiserver",
    "physicalvolumecontrol",
    "remotecontrol",
    "subtitleappearancesettings",
    "subtitleburnsettings"
];

const plugins = [
    'NavigationPlugin',
    'ExoPlayerPlugin',
    'ExternalPlayerPlugin',
    'MediaSegmentsPlugin'
];

// Ajouter les chargeurs de plugins
for (const plugin of plugins) {
    window[plugin] = async () => {
        const pluginDefinition = await import(`/native/${plugin}.js`);
        return pluginDefinition[plugin];
    };
}

const { deviceId, deviceName, appName, appVersion } = JSON.parse(window.NativeInterface.getDeviceInformation());
const codecCaps = JSON.parse(window.NativeInterface.getCodecCapabilities());

window.NativeShell = {
    enableFullscreen() {
        window.NativeInterface.enableFullscreen();
    },

    disableFullscreen() {
        window.NativeInterface.disableFullscreen();
    },

    openUrl(url, target) {
        window.NativeInterface.openUrl(url);
    },

    updateMediaSession(mediaInfo) {
        window.NativeInterface.updateMediaSession(JSON.stringify(mediaInfo));
    },

    hideMediaSession() {
        window.NativeInterface.hideMediaSession();
    },

    updateVolumeLevel(value) {
        window.NativeInterface.updateVolumeLevel(value);
    },

    downloadFile(downloadInfo) {
        window.NativeInterface.downloadFiles(JSON.stringify([downloadInfo]));
    },

    downloadFiles(downloadInfo) {
        window.NativeInterface.downloadFiles(JSON.stringify(downloadInfo));
    },

    openDownloadManager() {
        window.NativeInterface.openDownloadManager();
    },

    openClientSettings() {
        window.NativeInterface.openClientSettings();
    },

    selectServer() {
        window.NativeInterface.openServerSelection();
    },

    getPlugins() {
        return plugins;
    },

    async execCast(action, args, callback) {
        this.castCallbacks = this.castCallbacks || {};
        this.castCallbacks[action] = callback;
        window.NativeInterface.execCast(action, JSON.stringify(args));
    },

    async castCallback(action, keep, err, result) {
        const callbacks = this.castCallbacks || {};
        const callback = callbacks[action];
        callback && callback(err || null, result);
        if (!keep) {
            delete callbacks[action];
        }
    }
};

function getDeviceProfile(profileBuilder, item) {
    const profile = profileBuilder();
    // Version TV : le WebView des boîtiers Android TV décode mal le MP3 (grésillements, saturation),
    // donc le MP3 audio seul n'est jamais lu en direct : le serveur envoie de l'AAC à la place
    const withoutMp3 = (list) => (list || '').split(',').filter((c) => c && c !== 'mp3').join(',');
    profile.DirectPlayProfiles = (profile.DirectPlayProfiles || []).flatMap((p) => {
        if (p.Type !== 'Audio') return [p];
        if (p.Container === 'mp3' || p.AudioCodec === 'mp3') return [];
        return [{ ...p, Container: withoutMp3(p.Container), ...(p.AudioCodec ? { AudioCodec: withoutMp3(p.AudioCodec) } : {}) }];
    });
    // Audio transcodé en un seul flux AAC continu : les segments HLS recollés par le WebView
    // sonnent saccadés avec un écho sur ces boîtiers
    profile.TranscodingProfiles = (profile.TranscodingProfiles || []).map((t) => (
        t.Type === 'Audio' ? { ...t, Container: 'aac', AudioCodec: 'aac', Protocol: 'http' } : t
    ));
    return profile;
}

window.NativeShell.AppHost = {
    init() {},
    getDefaultLayout() {
        return "tv";
    },
    supports(command) {
        command = command.toLowerCase();
        if (command === "chromecast") {
            return window.NativeInterface.hasChromecast();
        }
        return features.includes(command);
    },
    getDeviceProfile,
    deviceName() {
        return deviceName;
    },
    deviceId() {
        return deviceId;
    },
    appName() {
        return appName;
    },
    appVersion() {
        return appVersion;
    },
    exit() {
        window.NativeInterface.exitApp();
    }
};
