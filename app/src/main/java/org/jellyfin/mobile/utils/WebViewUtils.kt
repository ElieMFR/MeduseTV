/**
 * Taken and adapted from https://github.com/tachiyomiorg/tachiyomi/blob/master/app/src/main/java/eu/kanade/tachiyomi/util/system/WebViewUtil.kt
 *
 * Copyright 2015 Javier Tomás
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.jellyfin.mobile.utils

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.webkit.CookieManager
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.Toast
import androidx.webkit.WebViewAssetLoader
import org.jellyfin.mobile.R
import timber.log.Timber

fun Context.isWebViewSupported(): Boolean {
    @Suppress("TooGenericExceptionCaught")
    try {
        // May throw android.webkit.WebViewFactory$MissingWebViewPackageException if WebView is not installed
        CookieManager.getInstance()
    } catch (e: Exception) {
        Timber.e(e)
        return false
    }

    return packageManager.hasSystemFeature(PackageManager.FEATURE_WEBVIEW)
}

/** Ouvre le réglage de la WebView. Des TV n'ont pas cet écran : dire alors quoi mettre à jour */
fun Context.openWebViewSettings() {
    val message = try {
        startActivity(Intent(Settings.ACTION_WEBVIEW_SETTINGS))
        R.string.toast_reopen_after_change
    } catch (e: ActivityNotFoundException) {
        Timber.e(e)
        R.string.toast_update_web_view
    }
    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}

fun WebView.isOutdated(): Boolean =
    getWebViewMajorVersion() < Constants.MINIMUM_WEB_VIEW_VERSION

private fun WebView.getWebViewMajorVersion(): Int {
    val userAgent = getDefaultUserAgentString()
    val version = """.*Chrome/(\d+)\..*""".toRegex().matchEntire(userAgent)?.let { match ->
        match.groupValues.getOrNull(1)?.toInt()
    } ?: 0

    Timber.i("WebView user agent is $userAgent, detected version is $version")

    return version
}

// Based on https://stackoverflow.com/a/29218966
private fun WebView.getDefaultUserAgentString(): String {
    val originalUA: String = settings.userAgentString

    // Next call to getUserAgentString() will get us the default
    settings.userAgentString = null
    val defaultUserAgentString = settings.userAgentString

    // Revert to original UA string
    settings.userAgentString = originalUA

    return defaultUserAgentString
}

@SuppressLint("SetJavaScriptEnabled")
fun WebSettings.applyDefault() {
    javaScriptEnabled = true
    domStorageEnabled = true
    setSupportMultipleWindows(true)

    // TV build: honor the 1920px viewport set by nativeshell.js and scale it to fit the screen,
    // so the web UI renders like on a 1080p TV instead of a 960x540 "phone" (density 2x)
    useWideViewPort = true
    loadWithOverviewMode = true
    textZoom = 100
    // Theme songs/videos start on their own when opening an item page
    mediaPlaybackRequiresUserGesture = false
    // Without "Mobile" jellyfin-web stops treating the box as a touch phone
    userAgentString = userAgentString.replace(" Mobile Safari/", " Safari/")
}

/**
 * Opens the requested file from the application's assets directory.
 *
 * On some devices Android doesn't set the JavaScript MIME type,
 * thus manually set it to "application/javascript" where applicable.
 *
 * @see WebViewAssetLoader.AssetsPathHandler.handle
 */
fun WebViewAssetLoader.AssetsPathHandler.inject(path: String): WebResourceResponse? = handle(path)?.apply {
    if (path.endsWith(".js", ignoreCase = true)) {
        mimeType = "application/javascript"
    }
}
