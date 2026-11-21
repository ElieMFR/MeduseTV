/**
 * Bouchon de l'API Google Cast, servi à la place de cast_sender.js (JellyfinWebViewClient).
 *
 * Cette appli n'a plus d'émetteur Chromecast. Mais le client web charge quand même son plugin
 * chromecastPlayer (l'appli annonce « remotecontrol », voir nativeshell.js), et ce plugin
 * relance toutes les secondes son initialisation tant que `chrome.cast.isAvailable` est faux
 * (jellyfin-web, src/plugins/chromecastPlayer/plugin.js, initializeCastPlayer). Ce bouchon se
 * comporte donc comme une API Cast chargée qui ne voit aucun appareil : l'initialisation réussit
 * une fois, `receiverListener('unavailable')` est appelé, le plugin ne propose aucune cible.
 *
 * Ce qu'utilise le plugin : window.chrome, chrome.cast.isAvailable, SessionRequest, ApiConfig,
 * initialize et requestSession. Rien d'autre n'est défini.
 */
(function () {
    'use strict';

    window.chrome = window.chrome || {};

    var cast = {
        VERSION: [1, 1],
        isAvailable: true,
        ReceiverAvailability: { AVAILABLE: 'available', UNAVAILABLE: 'unavailable' },
        ErrorCode: { RECEIVER_UNAVAILABLE: 'receiver_unavailable' },

        Error: function (code, description, details) {
            this.code = code;
            this.description = description || null;
            this.details = details || null;
        },

        SessionRequest: function (appId, capabilities) {
            this.appId = appId;
            this.capabilities = capabilities || [];
            this.dialRequest = null;
        },

        ApiConfig: function (sessionRequest, sessionListener, receiverListener, autoJoinPolicy, defaultActionPolicy) {
            this.sessionRequest = sessionRequest;
            this.sessionListener = sessionListener;
            this.receiverListener = receiverListener;
            this.autoJoinPolicy = autoJoinPolicy || null;
            this.defaultActionPolicy = defaultActionPolicy || null;
        },

        // Initialisation réussie, aucun appareil Cast disponible
        initialize: function (apiConfig, successCallback) {
            if (typeof successCallback === 'function') {
                successCallback();
            }
            if (apiConfig && typeof apiConfig.receiverListener === 'function') {
                apiConfig.receiverListener(cast.ReceiverAvailability.UNAVAILABLE);
            }
        },

        // Aucune session possible
        requestSession: function (successCallback, errorCallback) {
            if (typeof errorCallback === 'function') {
                errorCallback(new cast.Error(cast.ErrorCode.RECEIVER_UNAVAILABLE, 'Aucun appareil Cast.'));
            }
        }
    };

    window.chrome.cast = cast;
}());
