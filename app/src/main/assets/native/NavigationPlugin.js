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
        // TV build: in the video player, Back first hides the controls. jellyfin-web cancels its own
        // "back" command when it did so; otherwise leave the page below
        if (location.hash.startsWith('#/video')) {
            const command = new CustomEvent('command', { detail: { command: 'back' }, bubbles: true, cancelable: true });
            if (!(document.activeElement || document.body).dispatchEvent(command)) {
                return;
            }
        }
        var appRouter = window['Emby']['Page'];
        if (appRouter.canGoBack()) {
            appRouter.back();
        } else {
            window['NativeInterface'].exitApp();
        }
    }
}
