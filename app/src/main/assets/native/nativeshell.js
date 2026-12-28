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

// Version TV : jellyfin-web ouvre sa liaison en direct avec `api_key`, refusé par Jellyfin 12 quand l'ancienne
// authentification est désactivée. Sans elle : pas de visionnage en groupe ni de messages du serveur.
if (window.WebSocket) {
    window.WebSocket = class extends window.WebSocket {
        constructor(url, ...args) {
            super(String(url).replace(/(\/socket\?(?:[^#]*&)?)api_key=/i, '$1ApiKey='), ...args);
        }
    };
}

const features = [
    "castmenuhashchange",
    "clientsettings",
    "displaylanguage",
    // Version TV : ni « downloadmanagement », « filedownload » (entrées Télécharger / Copier l'URL du flux,
    // réglages de téléchargement) ni « fileinput » (envoi d'image) : inutiles sans gestionnaire de fichiers ni
    // presse-papiers sur une TV
    // « externallinks » absent non plus : pas de navigateur sur la TV, et le lien « contribuer aux traductions » encombre les réglages
    "exit",
    "htmlaudioautoplay",
    "htmlvideoautoplay",
    "multiserver",
    "physicalvolumecontrol",
    "remotecontrol",
    // « subtitleappearancesettings » absent : le lecteur de la TV prend son style dans les réglages de la TV,
    // la page Sous-titres du web n'y changeait rien
    "subtitleburnsettings"
];

const plugins = [
    'NavigationPlugin',
    'ExoPlayerPlugin',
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

    openClientSettings() {
        window.NativeInterface.openClientSettings();
    },

    selectServer() {
        window.NativeInterface.openServerSelection();
    },

    getPlugins() {
        return plugins;
    },

    // Version TV : plus de pont Chromecast (voir chrome.cast.js)
};

// Version TV : liste vide = « tous les codecs » pour le serveur, le profil vidéo disparaît alors en entier
function withoutVideoCodec(profiles, codec) {
    return (profiles || []).flatMap((p) => {
        if (p.Type !== 'Video' || !p.VideoCodec) return [p];
        const codecs = p.VideoCodec.split(',').filter((c) => c !== codec);
        return codecs.length ? [{ ...p, VideoCodec: codecs.join(',') }] : [];
    });
}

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
    // Version TV : un vieux boîtier sans décodeur AV1 matériel perd beaucoup d'images (39 % mesuré sur Android 8) :
    // AV1 n'est plus annoncé, le serveur convertit
    if (window.NativeInterface.shouldSkipWebAv1()) {
        profile.DirectPlayProfiles = withoutVideoCodec(profile.DirectPlayProfiles, 'av1');
        profile.TranscodingProfiles = withoutVideoCodec(profile.TranscodingProfiles, 'av1');
    }
    return profile;
}

window.NativeShell.AppHost = {
    init() {},
    getDefaultLayout() {
        return "tv";
    },
    supports(command) {
        command = command.toLowerCase();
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
