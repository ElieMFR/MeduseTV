package org.jellyfin.mobile.settings

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
import android.webkit.WebView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import de.Maxr1998.modernpreferences.Preference
import de.Maxr1998.modernpreferences.PreferencesAdapter
import de.Maxr1998.modernpreferences.helpers.categoryHeader
import de.Maxr1998.modernpreferences.helpers.checkBox
import de.Maxr1998.modernpreferences.helpers.defaultOnCheckedChange
import de.Maxr1998.modernpreferences.helpers.defaultOnClick
import de.Maxr1998.modernpreferences.helpers.defaultOnSelectionChange
import de.Maxr1998.modernpreferences.helpers.onClick
import de.Maxr1998.modernpreferences.helpers.pref
import de.Maxr1998.modernpreferences.helpers.screen
import de.Maxr1998.modernpreferences.helpers.singleChoice
import de.Maxr1998.modernpreferences.preferences.CheckBoxPreference
import de.Maxr1998.modernpreferences.preferences.choice.SelectionItem
import org.jellyfin.mobile.BuildConfig
import org.jellyfin.mobile.R
import org.jellyfin.mobile.app.AppPreferences
import org.jellyfin.mobile.databinding.FragmentSettingsBinding
import org.jellyfin.mobile.update.TvUpdateChecker
import org.jellyfin.mobile.utils.AndroidVersion
import org.jellyfin.mobile.utils.BackPressInterceptor
import org.jellyfin.mobile.utils.Constants
import org.jellyfin.mobile.utils.applyWindowInsetsAsMargins
import org.jellyfin.mobile.utils.blockWebViewFocus
import org.jellyfin.mobile.utils.extensions.requireMainActivity
import org.jellyfin.mobile.utils.isPackageInstalled
import org.jellyfin.mobile.utils.withThemedContext
import org.jellyfin.mobile.webapp.TvPlugins
import org.koin.android.ext.android.inject

/** Vrai si une vidéo peut s'ouvrir dans le lecteur intégré : ses réglages sont alors modifiables. */
internal fun usesIntegratedPlayer(playerType: String, integratedForUltraHd: Boolean): Boolean =
    playerType == VideoPlayerType.EXO_PLAYER ||
        (playerType == VideoPlayerType.WEB_PLAYER && integratedForUltraHd)

class SettingsFragment : Fragment(), BackPressInterceptor {

    private val appPreferences: AppPreferences by inject()

    private val settingsAdapter: PreferencesAdapter by lazy { PreferencesAdapter(buildSettingsScreen()) }
    private lateinit var ultraHdPreference: Preference
    private lateinit var startLandscapeVideoInLandscapePreference: CheckBoxPreference
    private lateinit var swipeGesturesPreference: CheckBoxPreference
    private lateinit var pressSpeedUpPreference: CheckBoxPreference
    private lateinit var rememberBrightnessPreference: Preference
    private lateinit var horizontalGesturePreference: Preference
    private lateinit var directPlayAssPreference: Preference
    private lateinit var networkBufferPreference: Preference
    private lateinit var externalPlayerChoicePreference: Preference

    private var pluginsChanged = false
    private var restoreWebViewFocus: () -> Unit = {}

    init {
        Preference.Config.titleMaxLines = 2
    }

    /** Réglages du lecteur intégré qui valent aussi pour les vidéos 4K ouvertes depuis le lecteur web. */
    private fun enableUltraHdSharedSettings(playerType: String, integratedForUltraHd: Boolean) {
        val enabled = usesIntegratedPlayer(playerType, integratedForUltraHd)
        directPlayAssPreference.enabled = enabled
        directPlayAssPreference.requestRebind()
        networkBufferPreference.enabled = enabled
        networkBufferPreference.requestRebind()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val localInflater = inflater.withThemedContext(requireContext(), R.style.AppTheme_Settings)
        val binding = FragmentSettingsBinding.inflate(localInflater, container, false)
        binding.root.applyWindowInsetsAsMargins()
        binding.toolbar.setTitle(R.string.activity_name_settings)
        requireMainActivity().apply {
            setSupportActionBar(binding.toolbar)
            supportActionBar?.setDisplayHomeAsUpEnabled(true)
        }
        binding.recyclerView.adapter = settingsAdapter
        // TV build: highlight the row focused with the remote
        if (AndroidVersion.isAtLeastM) {
            binding.recyclerView.addOnChildAttachStateChangeListener(
                object : RecyclerView.OnChildAttachStateChangeListener {
                    override fun onChildViewAttachedToWindow(view: View) {
                        if (view.isClickable) view.isFocusable = true
                        view.foreground = ContextCompat.getDrawable(view.context, R.drawable.tv_focus_highlight)
                    }

                    override fun onChildViewDetachedFromWindow(view: View) = Unit
                },
            )
        }
        // TV build: take the remote focus away from the WebView kept behind this screen
        restoreWebViewFocus = requireActivity().blockWebViewFocus()
        binding.recyclerView.post {
            val first = (0 until binding.recyclerView.childCount)
                .map(binding.recyclerView::getChildAt)
                .firstOrNull { it.isFocusable && it.isEnabled }
            (first ?: binding.recyclerView).requestFocus()
        }
        return binding.root
    }

    override fun onInterceptBackPressed(): Boolean {
        return settingsAdapter.goBack()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        requireMainActivity().setSupportActionBar(null)
        restoreWebViewFocus()
        // Plugin choices apply on a fresh load of the web client
        if (pluginsChanged) requireActivity().findViewById<WebView>(R.id.web_view)?.reload()
    }

    @Suppress("LongMethod")
    private fun buildSettingsScreen() = screen(requireContext()) {
        collapseIcon = true
        // TV build: manual update check (also done automatically at startup)
        pref(PREF_TV_UPDATE) {
            titleRes = R.string.tv_update_pref_title
            summary = getString(R.string.tv_update_pref_summary, BuildConfig.VERSION_NAME)
            onClick {
                TvUpdateChecker(requireMainActivity()).check(userInitiated = true)
                false
            }
        }
        // TV build: server plugins can be turned off on this TV (lighter on slow TVs)
        val plugins = TvPlugins.seen(requireContext())
        if (plugins.isNotEmpty()) {
            categoryHeader(PREF_CATEGORY_TV_PLUGINS) {
                titleRes = R.string.tv_plugins_category
            }
            for (plugin in plugins) {
                checkBox(TvPlugins.enabledKey(plugin)) {
                    title = TvPlugins.label(plugin)
                    summaryRes = R.string.tv_plugins_summary_off
                    summaryOnRes = R.string.tv_plugins_summary_on
                    defaultValue = true
                    defaultOnCheckedChange { pluginsChanged = true }
                }
            }
        }
        categoryHeader(PREF_CATEGORY_MUSIC_PLAYER) {
            visible = false // TV build: phone only (notification, touch gestures, downloads)
            titleRes = R.string.pref_category_music_player
        }
        checkBox(Constants.PREF_MUSIC_NOTIFICATION_ALWAYS_DISMISSIBLE) {
            visible = false // TV build: phone only (notification, touch gestures, downloads)
            titleRes = R.string.pref_music_notification_always_dismissible_title
            summaryRes = R.string.pref_music_notification_always_dismissible_summary_off
            summaryOnRes = R.string.pref_music_notification_always_dismissible_summary_on
        }
        categoryHeader(PREF_CATEGORY_VIDEO_PLAYER) {
            titleRes = R.string.pref_category_video_player
        }
        val videoPlayerOptions = listOf(
            SelectionItem(VideoPlayerType.WEB_PLAYER, R.string.video_player_web, R.string.video_player_web_description),
            SelectionItem(
                VideoPlayerType.EXO_PLAYER,
                R.string.video_player_integrated,
                R.string.video_player_native_description,
            ),
            SelectionItem(
                VideoPlayerType.EXTERNAL_PLAYER,
                R.string.video_player_external,
                R.string.video_player_external_description,
            ),
        )
        singleChoice(Constants.PREF_VIDEO_PLAYER_TYPE, videoPlayerOptions) {
            titleRes = R.string.pref_video_player_type_title
            initialSelection = VideoPlayerType.WEB_PLAYER
            defaultOnSelectionChange { selection ->
                ultraHdPreference.enabled = selection == VideoPlayerType.WEB_PLAYER
                startLandscapeVideoInLandscapePreference.enabled = selection == VideoPlayerType.EXO_PLAYER
                swipeGesturesPreference.enabled = selection == VideoPlayerType.EXO_PLAYER
                rememberBrightnessPreference.enabled = selection == VideoPlayerType.EXO_PLAYER && swipeGesturesPreference.checked
                pressSpeedUpPreference.enabled = selection == VideoPlayerType.EXO_PLAYER
                horizontalGesturePreference.enabled = selection == VideoPlayerType.EXO_PLAYER
                enableUltraHdSharedSettings(selection, appPreferences.integratedPlayerForUltraHd)
                externalPlayerChoicePreference.enabled = selection == VideoPlayerType.EXTERNAL_PLAYER
            }
        }
        // TV build: the web player drops many frames on 4K videos on TV boxes
        ultraHdPreference = checkBox(Constants.PREF_TV_INTEGRATED_FOR_ULTRA_HD) {
            titleRes = R.string.pref_tv_integrated_for_ultra_hd
            summaryRes = R.string.pref_tv_integrated_for_ultra_hd_summary_off
            summaryOnRes = R.string.pref_tv_integrated_for_ultra_hd_summary_on
            enabled = appPreferences.videoPlayerType == VideoPlayerType.WEB_PLAYER
            defaultValue = true
            defaultOnCheckedChange { checked ->
                enableUltraHdSharedSettings(appPreferences.videoPlayerType, checked)
            }
        }
        startLandscapeVideoInLandscapePreference = checkBox(Constants.PREF_EXOPLAYER_START_LANDSCAPE_VIDEO_IN_LANDSCAPE) {
            visible = false // TV build: phone only (notification, touch gestures, downloads)
            titleRes = R.string.pref_exoplayer_start_landscape_video_in_landscape
            enabled = appPreferences.videoPlayerType == VideoPlayerType.EXO_PLAYER
        }
        swipeGesturesPreference = checkBox(Constants.PREF_EXOPLAYER_ALLOW_SWIPE_GESTURES) {
            visible = false // TV build: phone only (notification, touch gestures, downloads)
            titleRes = R.string.pref_exoplayer_allow_brightness_volume_gesture
            enabled = appPreferences.videoPlayerType == VideoPlayerType.EXO_PLAYER
            defaultValue = true
            defaultOnCheckedChange { checked ->
                rememberBrightnessPreference.enabled = checked
            }
        }
        rememberBrightnessPreference = checkBox(Constants.PREF_EXOPLAYER_REMEMBER_BRIGHTNESS) {
            visible = false // TV build: phone only (notification, touch gestures, downloads)
            titleRes = R.string.pref_exoplayer_remember_brightness
            enabled = appPreferences.videoPlayerType == VideoPlayerType.EXO_PLAYER && appPreferences.exoPlayerAllowSwipeGestures
            defaultOnCheckedChange { checked ->
                if (!checked) appPreferences.exoPlayerBrightness = BRIGHTNESS_OVERRIDE_NONE
            }
        }
        pressSpeedUpPreference = checkBox(Constants.PREF_EXOPLAYER_ALLOW_PRESS_SPEED_UP) {
            visible = false // TV build: phone only (notification, touch gestures, downloads)
            titleRes = R.string.pref_exoplayer_allow_press_speed_up
            summaryRes = R.string.pref_exoplayer_allow_press_speed_up_summary
            enabled = appPreferences.videoPlayerType == VideoPlayerType.EXO_PLAYER
            defaultValue = true
        }
        horizontalGesturePreference = checkBox(Constants.PREF_EXOPLAYER_ALLOW_HORIZONTAL_GESTURE) {
            visible = false // TV build: phone only (notification, touch gestures, downloads)
            titleRes = R.string.pref_exoplayer_allow_horizontal_gesture
            summaryRes = R.string.pref_exoplayer_allow_horizontal_gesture_summary
            enabled = appPreferences.videoPlayerType == VideoPlayerType.EXO_PLAYER
            defaultValue = true
        }
        directPlayAssPreference = checkBox(Constants.PREF_EXOPLAYER_DIRECT_PLAY_ASS) {
            titleRes = R.string.pref_exoplayer_direct_play_ass
            summaryRes = R.string.pref_exoplayer_direct_play_ass_summary
            enabled = usesIntegratedPlayer(appPreferences.videoPlayerType, appPreferences.integratedPlayerForUltraHd)
        }
        val networkBufferOptions = listOf(
            SelectionItem(
                Constants.NETWORK_BUFFER_AUTO,
                R.string.network_buffer_auto,
                R.string.network_buffer_auto_description,
            ),
            SelectionItem(
                Constants.NETWORK_BUFFER_LARGE,
                R.string.network_buffer_large,
                R.string.network_buffer_large_description,
            ),
            SelectionItem(
                Constants.NETWORK_BUFFER_EXTRA_LARGE,
                R.string.network_buffer_extra_large,
                R.string.network_buffer_extra_large_description,
            ),
        )
        networkBufferPreference = singleChoice(Constants.PREF_EXOPLAYER_NETWORK_BUFFER, networkBufferOptions) {
            titleRes = R.string.pref_exoplayer_network_buffer
            initialSelection = Constants.NETWORK_BUFFER_AUTO
            enabled = usesIntegratedPlayer(appPreferences.videoPlayerType, appPreferences.integratedPlayerForUltraHd)
        }

        // Generate available external player options
        val packageManager = requireContext().packageManager
        val externalPlayerOptions = listOf(
            SelectionItem(
                ExternalPlayerPackage.SYSTEM_DEFAULT,
                R.string.external_player_system_default,
                R.string.external_player_system_default_description,
            ),
            SelectionItem(
                ExternalPlayerPackage.MPV_PLAYER,
                R.string.external_player_mpv,
                R.string.external_player_mpv_description,
            ),
            SelectionItem(
                ExternalPlayerPackage.MX_PLAYER_FREE,
                R.string.external_player_mx_player_free,
                R.string.external_player_mx_player_free_description,
            ),
            SelectionItem(
                ExternalPlayerPackage.MX_PLAYER_PRO,
                R.string.external_player_mx_player_pro,
                R.string.external_player_mx_player_pro_description,
            ),
            SelectionItem(
                ExternalPlayerPackage.VLC_PLAYER,
                R.string.external_player_vlc_player,
                R.string.external_player_vlc_player_description,
            ),
            SelectionItem(
                ExternalPlayerPackage.MPVKT_PLAYER,
                R.string.external_player_mpvkt,
                R.string.external_player_mpvkt_description,
            ),
        ).filter { item ->
            item.key == ExternalPlayerPackage.SYSTEM_DEFAULT || packageManager.isPackageInstalled(item.key)
        }

        // Revert if current selection isn't available
        if (!packageManager.isPackageInstalled(appPreferences.externalPlayerApp)) {
            appPreferences.externalPlayerApp = ExternalPlayerPackage.SYSTEM_DEFAULT
        }

        externalPlayerChoicePreference = singleChoice(Constants.PREF_EXTERNAL_PLAYER_APP, externalPlayerOptions) {
            titleRes = R.string.external_player_app
            enabled = appPreferences.videoPlayerType == VideoPlayerType.EXTERNAL_PLAYER
        }
        val subtitleSettingsIntent = Intent(Settings.ACTION_CAPTIONING_SETTINGS)
        if (subtitleSettingsIntent.resolveActivity(requireContext().packageManager) != null) {
            pref(Constants.PREF_SUBTITLE_STYLE) {
                titleRes = R.string.pref_subtitle_style
                summaryRes = R.string.pref_subtitle_style_summary
                defaultOnClick {
                    startActivity(subtitleSettingsIntent)
                }
            }
        }
        // TV build: inspect the web client over ADB (Chrome DevTools); it can read the session, so off by default
        categoryHeader(PREF_CATEGORY_TV_DEVELOPER) {
            titleRes = R.string.tv_developer_category
        }
        checkBox(Constants.PREF_TV_WEBVIEW_DEBUGGING) {
            titleRes = R.string.tv_webview_debugging_title
            summaryRes = R.string.tv_webview_debugging_summary
            defaultOnCheckedChange { checked -> WebView.setWebContentsDebuggingEnabled(checked) }
        }
    }

    companion object {
        const val PREF_CATEGORY_MUSIC_PLAYER = "pref_category_music"
        const val PREF_CATEGORY_VIDEO_PLAYER = "pref_category_video"
        const val PREF_TV_UPDATE = "pref_tv_update"
        const val PREF_CATEGORY_TV_PLUGINS = "pref_category_tv_plugins"
        const val PREF_CATEGORY_TV_DEVELOPER = "pref_category_tv_developer"
    }
}
