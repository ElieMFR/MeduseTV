package org.jellyfin.mobile.utils

import android.util.Log
import org.jellyfin.mobile.BuildConfig
import timber.log.Timber

class JellyTree : Timber.DebugTree() {
    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
        if (shouldLog(BuildConfig.DEBUG, priority, tag)) super.log(priority, tag, message, t)
    }

    companion object {
        /** Tag des messages de la console de la page web (peuvent contenir adresses et jetons). */
        const val WEBVIEW_TAG = "WebView"

        /**
         * Appli publiée : seuls les avertissements et erreurs sont écrits, et jamais la console de la page.
         * Version de débogage : tout.
         */
        fun shouldLog(debug: Boolean, priority: Int, tag: String?): Boolean =
            debug || (priority >= Log.WARN && tag != WEBVIEW_TAG)
    }
}
