package org.jellyfin.mobile.webapp

import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebViewAssetLoader.AssetsPathHandler
import androidx.webkit.WebViewCompat
import kotlinx.coroutines.launch
import org.jellyfin.mobile.MainViewModel
import org.jellyfin.mobile.R
import org.jellyfin.mobile.app.AppPreferences
import org.jellyfin.mobile.bridge.MediaSegments
import org.jellyfin.mobile.bridge.NativeInterface
import org.jellyfin.mobile.bridge.NativePlayer
import org.jellyfin.mobile.data.entity.ServerEntity
import org.jellyfin.mobile.databinding.FragmentWebviewBinding
import org.jellyfin.mobile.setup.ConnectFragment
import org.jellyfin.mobile.utils.AndroidVersion
import org.jellyfin.mobile.utils.BackPressInterceptor
import org.jellyfin.mobile.utils.Constants
import org.jellyfin.mobile.utils.Constants.FRAGMENT_WEB_VIEW_EXTRA_SERVER
import org.jellyfin.mobile.utils.applyDefault
import org.jellyfin.mobile.utils.applyWindowInsetsAsMargins
import org.jellyfin.mobile.utils.dip
import org.jellyfin.mobile.utils.extensions.getParcelableCompat
import org.jellyfin.mobile.utils.extensions.replaceFragment
import org.jellyfin.mobile.utils.fadeIn
import org.jellyfin.mobile.utils.isOutdated
import org.jellyfin.mobile.utils.openWebViewSettings
import org.jellyfin.mobile.utils.runOnUiThread
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import timber.log.Timber

class WebViewFragment : Fragment(), BackPressInterceptor, JellyfinWebChromeClient.FileChooserListener {
    val appPreferences: AppPreferences by inject()
    private val mainViewModel: MainViewModel by activityViewModel()
    private val webappFunctionChannel: WebappFunctionChannel by inject()
    private lateinit var assetsPathHandler: AssetsPathHandler
    private lateinit var jellyfinWebViewClient: JellyfinWebViewClient
    private val nativePlayer: NativePlayer by inject()
    private val mediaSegments: MediaSegments by inject()

    lateinit var server: ServerEntity
        private set
    private var connected = false

    // TV build: connection error that happened while the app was not in front, shown when it comes back
    private var errorPending = false
    private val timeoutRunnable = Runnable {
        handleError()
    }
    private val showLoadingContainerRunnable = Runnable {
        webViewBinding?.loadingContainer?.isVisible = true
    }

    // UI
    private var webViewBinding: FragmentWebviewBinding? = null

    // External file access
    private var fileChooserActivityLauncher: ActivityResultLauncher<Intent> = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        fileChooserCallback?.onReceiveValue(FileChooserParams.parseResult(result.resultCode, result.data))
    }
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        server = requireNotNull(requireArguments().getParcelableCompat(FRAGMENT_WEB_VIEW_EXTRA_SERVER)) {
            "Server entity has not been supplied!"
        }

        assetsPathHandler = AssetsPathHandler(requireContext())
        jellyfinWebViewClient = object : JellyfinWebViewClient(
            lifecycleScope,
            server,
            assetsPathHandler,
            mainViewModel,
        ) {
            override fun onConnectedToWebapp() {
                val webViewBinding = webViewBinding ?: return
                val webView = webViewBinding.webView
                webView.removeCallbacks(timeoutRunnable)
                webView.removeCallbacks(showLoadingContainerRunnable)
                connected = true
                runOnUiThread {
                    errorPending = false
                    webViewBinding.loadingContainer.isVisible = false
                    webView.fadeIn()
                }
                // TV build: no battery optimization prompt, the box is always plugged in
            }

            override fun onErrorReceived() {
                handleError()
            }

            override fun onSecondaryPageFailed() {
                context?.let { Toast.makeText(it, R.string.tv_search_no_answer, Toast.LENGTH_LONG).show() }
            }

            override fun onRenderProcessGone() {
                runOnUiThread { recreateAfterRenderProcessGone() }
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        // TV build: cadre fixe, pour pouvoir remplacer la page seule quand le moteur web s'arrête
        return FrameLayout(inflater.context).apply { addView(inflatePage(inflater, this)) }
    }

    private fun inflatePage(inflater: LayoutInflater, frame: ViewGroup): View =
        FragmentWebviewBinding.inflate(inflater, frame, false).also { binding ->
            webViewBinding = binding
            binding.root.onBackBeforeKeyboard = {
                binding.webView.evaluateJavascript("window.TvSearchRelease?.()", null)
            }
        }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setUpPage()

        // Process JS functions called from other components (e.g. the PlayerActivity)
        // Lié à la vue (et non au fragment) : s'arrête avant destroy(), plus aucun appel sur un WebView détruit
        viewLifecycleOwner.lifecycleScope.launch {
            for (function in webappFunctionChannel) {
                webViewBinding?.webView?.evaluateJavascript(function, null)
            }
        }
    }

    private fun setUpPage() {
        val webView = webViewBinding!!.webView

        // Apply window insets
        webView.applyWindowInsetsAsMargins()

        // Setup exclusion rects for gestures
        if (AndroidVersion.isAtLeastQ) {
            @Suppress("MagicNumber")
            webView.doOnNextLayout {
                // Maximum allowed exclusion rect height is 200dp,
                // offsetting 100dp from the center in both directions
                // uses the maximum available space
                val verticalCenter = webView.measuredHeight / 2
                val offset = webView.resources.dip(100)

                // Arbitrary, currently 2x minimum touch target size
                val exclusionWidth = webView.resources.dip(96)

                webView.systemGestureExclusionRects = listOf(
                    Rect(
                        0,
                        verticalCenter - offset,
                        exclusionWidth,
                        verticalCenter + offset,
                    ),
                )
            }
        }

        // Setup WebView
        webView.initialize()

        webViewBinding!!.useDifferentServerButton.setOnClickListener { leaveForServerSelection() }
    }

    // Abandonne le chargement en cours et ouvre le choix du serveur
    private fun leaveForServerSelection() {
        webViewBinding?.let { binding ->
            binding.webView.removeCallbacks(timeoutRunnable)
            binding.webView.stopLoading()
            binding.loadingContainer.isVisible = false
        }
        onSelectServer(error = false)
    }

    override fun onResume() {
        super.onResume()
        // Posted: the activity is only marked as resumed once this callback has returned
        if (errorPending) {
            webViewBinding?.root?.post {
                if (errorPending) handleError()
            }
        }
    }

    override fun onInterceptBackPressed(): Boolean {
        // Page pas encore démarrée : Retour ramène au choix du serveur
        if (!connected) {
            leaveForServerSelection()
            return true
        }
        return webappFunctionChannel.goBack()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        destroyPage()
    }

    private fun destroyPage() {
        // Binding vidé en premier : les rappels du client web (autre fil) s'arrêtent alors à leur garde `?: return`
        val webView = webViewBinding?.webView
        webViewBinding = null
        if (webView != null) {
            // TV build: sans destroy(), l'ancien WebView (page, lecture HTML, mémoire) survivait au changement de serveur
            webView.removeCallbacks(timeoutRunnable)
            webView.removeCallbacks(showLoadingContainerRunnable)
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.webViewClient = WebViewClient()
            webView.webChromeClient = null
            webView.destroy()
        }
    }

    // TV build: la WebView tuée par Android (peu de mémoire libre) ne ferme plus l'appli : la vue est remplacée et la page
    // rechargée. Un deuxième arrêt dans la minute suit le chemin d'erreur habituel, pour ne pas boucler.
    private var lastRenderProcessGone = 0L

    private fun recreateAfterRenderProcessGone() {
        if (!isAdded) return
        val now = SystemClock.elapsedRealtime()
        val repeated = lastRenderProcessGone != 0L && now - lastRenderProcessGone < RENDER_GONE_LOOP_MS
        lastRenderProcessGone = now
        connected = false
        // La page qui lisait n'existe plus : sans ce signal, le service croit toujours lire et « Quitter » ne ferme plus.
        // Android peut refuser de joindre le service quand l'appli est en arrière-plan.
        runCatching { NativeInterface(requireContext()).hideMediaSession() }
            .onFailure { Timber.w(it, "Playback service not told that the page is gone") }
        if (repeated) {
            handleError()
            return
        }
        replacePage()
    }

    // Seule la page est remplacée : un détachement du fragment la ferait repasser par-dessus le lecteur ou les réglages
    private fun replacePage() {
        val frame = view as? ViewGroup ?: return
        val dead = webViewBinding?.webView ?: return
        // Un écran natif ouvert par-dessus tient la page hors de portée de la télécommande : la nouvelle aussi
        val focusable = dead.isFocusable
        val descendantFocusability = dead.descendantFocusability
        destroyPage()
        frame.removeAllViews()
        frame.addView(inflatePage(layoutInflater, frame))
        webViewBinding?.webView?.let { webView ->
            webView.isFocusable = focusable
            webView.descendantFocusability = descendantFocusability
            setUpPage()
            ViewCompat.requestApplyInsets(webView)
            if (focusable) webView.requestFocus()
        }
    }

    private fun WebView.initialize() {
        if (!appPreferences.ignoreWebViewChecks && isOutdated()) { // Check WebView version
            showOutdatedWebViewDialog(this)
            return
        }
        webViewClient = jellyfinWebViewClient
        webChromeClient = JellyfinWebChromeClient(this@WebViewFragment)
        settings.applyDefault()
        addJavascriptInterface(NativeInterface(requireContext()), "NativeInterface")
        addJavascriptInterface(nativePlayer, "NativePlayer")
        addJavascriptInterface(mediaSegments, "MediaSegments")

        loadUrl("${server.hostname.trimEnd('/')}/")
        postDelayed(timeoutRunnable, Constants.INITIAL_CONNECTION_TIMEOUT)
        postDelayed(showLoadingContainerRunnable, Constants.SHOW_PROGRESS_BAR_DELAY)
    }

    private fun showOutdatedWebViewDialog(webView: WebView) {
        AlertDialog.Builder(requireContext()).apply {
            setTitle(R.string.dialog_web_view_outdated)
            setMessage(R.string.dialog_web_view_outdated_message)
            setCancelable(false)

            val webViewPackage = WebViewCompat.getCurrentWebViewPackage(context)
            if (webViewPackage != null) {
                val marketUri = Uri.Builder().apply {
                    scheme("market")
                    authority("details")
                    appendQueryParameter("id", webViewPackage.packageName)
                }.build()
                val referrerUri = Uri.Builder().apply {
                    scheme("android-app")
                    authority(context.packageName)
                }.build()

                val marketIntent = Intent(Intent.ACTION_VIEW).apply {
                    data = marketUri
                    putExtra(Intent.EXTRA_REFERRER, referrerUri)
                }

                // Only show button if the intent can be resolved
                if (marketIntent.resolveActivity(context.packageManager) != null) {
                    setNegativeButton(R.string.dialog_button_check_for_updates) { _, _ ->
                        startActivity(marketIntent)
                        requireActivity().finishAfterTransition()
                    }
                }
            }
            setPositiveButton(R.string.dialog_button_open_settings) { _, _ ->
                requireContext().openWebViewSettings()
                requireActivity().finishAfterTransition()
            }
            setNeutralButton(R.string.dialog_button_ignore) { _, _ ->
                appPreferences.ignoreWebViewChecks = true
                // Re-initialize
                webView.initialize()
            }
        }.show()
    }

    private fun onSelectServer(error: Boolean = false) = runOnUiThread {
        val activity = activity
        if (activity != null && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            errorPending = false
            val extras = when {
                error -> Bundle().apply {
                    putBoolean(Constants.FRAGMENT_CONNECT_EXTRA_ERROR, true)
                }
                else -> null
            }
            parentFragmentManager.replaceFragment<ConnectFragment>(extras)
        } else if (error) {
            errorPending = true
        }
    }

    private fun handleError() {
        connected = false
        onSelectServer(error = true)
    }

    override fun onShowFileChooser(intent: Intent, filePathCallback: ValueCallback<Array<Uri>>) {
        fileChooserCallback = filePathCallback
        fileChooserActivityLauncher.launch(intent)
    }
}

// TV build: deux arrêts du moteur web à moins d'une minute d'intervalle : on ne recrée plus la vue (pas de boucle)
private const val RENDER_GONE_LOOP_MS = 60_000L
