package org.jellyfin.mobile

import android.app.Application
import android.net.http.HttpResponseCache
import android.webkit.WebView
import org.jellyfin.mobile.app.apiModule
import org.jellyfin.mobile.app.applicationModule
import org.jellyfin.mobile.data.databaseModule
import org.jellyfin.mobile.utils.Constants
import org.jellyfin.mobile.utils.JellyTree
import org.jellyfin.mobile.utils.isWebViewSupported
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.fragment.koin.fragmentFactory
import org.koin.core.context.startKoin
import timber.log.Timber
import java.io.File
import java.io.IOException

@Suppress("unused")
class JellyfinApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        // Setup logging
        Timber.plant(JellyTree())

        // Enable WebView debugging (TV build: also in release when turned on in the settings,
        // to inspect focus issues over ADB; off by default, it exposes the session to ADB)
        if (isWebViewSupported()) {
            val prefs = getSharedPreferences("${packageName}_preferences", MODE_PRIVATE)
            WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG || prefs.getBoolean(Constants.PREF_TV_WEBVIEW_DEBUGGING, false))
        }

        // TV build: disk cache for the images TvImageResizer fetches outside of the WebView cache
        installTvImageCache(File(cacheDir, "tv-images"), TV_IMAGE_CACHE_BYTES)

        startKoin {
            androidContext(this@JellyfinApplication)
            fragmentFactory()

            modules(
                applicationModule,
                apiModule,
                databaseModule,
            )
        }
    }

    private companion object {
        const val TV_IMAGE_CACHE_BYTES = 100L * 1024 * 1024
    }
}

/**
 * Ce cache est facultatif : si le stockage est plein ou illisible, l'appli démarre sans lui au lieu de planter
 * à chaque lancement (`HttpResponseCache.install` lève `IOException`).
 * internal : appelée directement par les tests.
 */
internal fun installTvImageCache(directory: File, maxBytes: Long) {
    try {
        HttpResponseCache.install(directory, maxBytes)
    } catch (e: IOException) {
        Timber.w(e, "Cache disque des images indisponible")
    }
}
