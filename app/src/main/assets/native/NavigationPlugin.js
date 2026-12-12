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
        } else if (!this.backToFirstHomeTab()) {
            window['NativeInterface'].exitApp();
        }
    }

    // TV build: home tabs (favourites, plugin tabs) are not pages, so Back returns to the first one before leaving
    backToFirstHomeTab() {
        if (!location.hash.startsWith('#/home')) return false;
        const active = document.querySelector('.headerTabs .emby-tab-button-active');
        if (!active || active.getAttribute('data-index') === '0') return false;
        const first = document.querySelector('.headerTabs .emby-tab-button[data-index="0"]');
        first?.click();
        return !!first;
    }
}
