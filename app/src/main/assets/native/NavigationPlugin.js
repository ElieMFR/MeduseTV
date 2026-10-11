export class NavigationPlugin {
    constructor({ playbackManager }) {
        window['NavigationHelper'] = this;

        this.playbackManager = playbackManager;
    }

    goBack() {
        // TV build: the Back key first closes plugin modals (see tvfocus.js)
        if (window['TvFocus'] && window['TvFocus'].closeTopModal()) {
            return;
        }
        var appRouter = window['Emby']['Page'];
        if (appRouter.canGoBack()) {
            appRouter.back();
        } else {
            window['NativeInterface'].exitApp();
        }
    }
}
