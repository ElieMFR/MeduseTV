package org.jellyfin.mobile.settings

import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.ImageButton
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.view.children
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import de.Maxr1998.modernpreferences.Preference
import de.Maxr1998.modernpreferences.PreferencesAdapter
import de.Maxr1998.modernpreferences.helpers.categoryHeader
import de.Maxr1998.modernpreferences.helpers.defaultOnCheckedChange
import de.Maxr1998.modernpreferences.helpers.defaultOnClick
import de.Maxr1998.modernpreferences.helpers.defaultOnSelectionChange
import de.Maxr1998.modernpreferences.helpers.onClick
import de.Maxr1998.modernpreferences.helpers.pref
import de.Maxr1998.modernpreferences.helpers.screen
import de.Maxr1998.modernpreferences.helpers.singleChoice
import de.Maxr1998.modernpreferences.helpers.switch
import de.Maxr1998.modernpreferences.preferences.choice.SelectionItem
import org.jellyfin.mobile.BuildConfig
import org.jellyfin.mobile.R
import org.jellyfin.mobile.databinding.FragmentSettingsBinding
import org.jellyfin.mobile.update.TvUpdateChecker
import org.jellyfin.mobile.utils.BackPressInterceptor
import org.jellyfin.mobile.utils.Constants
import org.jellyfin.mobile.utils.applyWindowInsetsAsMargins
import org.jellyfin.mobile.utils.blockWebViewFocus
import org.jellyfin.mobile.utils.extensions.requireMainActivity
import org.jellyfin.mobile.utils.withThemedContext
import org.jellyfin.mobile.webapp.TvPlugins

class SettingsFragment : Fragment(), BackPressInterceptor {

    private val settingsAdapter: PreferencesAdapter by lazy { PreferencesAdapter(buildSettingsScreen()) }
    private var pluginsChanged = false
    private var restoreWebViewFocus: () -> Unit = {}

    init {
        Preference.Config.titleMaxLines = 2
        // TV build: the choice windows are not cancelable, Back did nothing: it now acts like « Annuler »
        Preference.Config.dialogBuilderFactory = { context ->
            AlertDialog.Builder(context).setOnKeyListener { dialog, keyCode, event ->
                val back = keyCode == KeyEvent.KEYCODE_BACK
                if (back && event.action == KeyEvent.ACTION_UP) {
                    val cancel = (dialog as? AlertDialog)?.getButton(DialogInterface.BUTTON_NEGATIVE)
                    if (cancel?.hasOnClickListeners() == true) cancel.performClick() else dialog.dismiss()
                }
                back
            }
        }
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
        styleBackArrow(binding.toolbar)
        binding.recyclerView.adapter = settingsAdapter
        // TV build: highlight the row focused with the remote
        binding.recyclerView.addOnChildAttachStateChangeListener(
            object : RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(view: View) {
                    if (view.isClickable) view.isFocusable = true
                    view.foreground = ContextCompat.getDrawable(view.context, R.drawable.tv_focus_highlight)
                }

                override fun onChildViewDetachedFromWindow(view: View) = Unit
            },
        )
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

    /** TV build: la flèche Retour comme celle du lecteur (disque blanc quand elle est choisie), alignée sur le titre. */
    private fun styleBackArrow(toolbar: Toolbar) {
        val arrow = toolbar.children.filterIsInstance<ImageButton>().firstOrNull() ?: return
        arrow.setBackgroundResource(R.drawable.player_button_background)
        arrow.imageTintList = ContextCompat.getColorStateList(arrow.context, R.color.player_button_content)
        val size = resources.getDimensionPixelSize(R.dimen.player_button_size)
        arrow.minimumWidth = size
        arrow.layoutParams = (arrow.layoutParams as Toolbar.LayoutParams).also { params ->
            params.width = size
            params.height = size
            params.gravity = Gravity.CENTER_VERTICAL or Gravity.START
            params.marginEnd = size / 4
        }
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
        categoryHeader(PREF_CATEGORY_VIDEO_PLAYER) {
            titleRes = R.string.pref_category_video_player
        }
        switch(Constants.PREF_EXOPLAYER_DIRECT_PLAY_ASS) {
            titleRes = R.string.pref_exoplayer_direct_play_ass
            summaryRes = R.string.pref_exoplayer_direct_play_ass_summary
            defaultValue = true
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
        singleChoice(Constants.PREF_EXOPLAYER_NETWORK_BUFFER, networkBufferOptions) {
            titleRes = R.string.pref_exoplayer_network_buffer
            initialSelection = Constants.NETWORK_BUFFER_AUTO
        }
        val subtitleSettingsIntent = Intent(Settings.ACTION_CAPTIONING_SETTINGS)
        if (subtitleSettingsIntent.resolveActivity(requireContext().packageManager) != null) {
            pref(Constants.PREF_SUBTITLE_STYLE) {
                titleRes = R.string.pref_subtitle_style
                defaultOnClick {
                    startActivity(subtitleSettingsIntent)
                }
            }
        }
        // TV build: server plugins can be turned off on this TV (lighter on slow TVs)
        val plugins = TvPlugins.seen(requireContext())
        if (plugins.isNotEmpty()) {
            categoryHeader(PREF_CATEGORY_TV_PLUGINS) {
                titleRes = R.string.tv_plugins_category
            }
            for (plugin in plugins) {
                switch(TvPlugins.enabledKey(plugin)) {
                    title = TvPlugins.label(plugin)
                    summary = TvPlugins.description(requireContext(), plugin)
                    defaultValue = true
                    defaultOnCheckedChange { pluginsChanged = true }
                }
            }
        }
        categoryHeader(PREF_CATEGORY_TV_APP) {
            titleRes = R.string.tv_app_category
        }
        // TV build: manual update check (also done automatically at startup)
        pref(PREF_TV_UPDATE) {
            titleRes = R.string.tv_update_pref_title
            summary = getString(R.string.tv_update_pref_summary, BuildConfig.VERSION_NAME)
            onClick {
                TvUpdateChecker(requireMainActivity()).check(userInitiated = true)
                false
            }
        }
        // TV build: inspect the web client over ADB (Chrome DevTools); it can read the session, so off by default
        categoryHeader(PREF_CATEGORY_TV_DEVELOPER) {
            titleRes = R.string.tv_developer_category
        }
        switch(Constants.PREF_TV_WEBVIEW_DEBUGGING) {
            titleRes = R.string.tv_webview_debugging_title
            summaryRes = R.string.tv_webview_debugging_summary
            defaultOnCheckedChange { checked -> WebView.setWebContentsDebuggingEnabled(checked) }
        }
    }

    companion object {
        const val PREF_CATEGORY_VIDEO_PLAYER = "pref_category_video"
        const val PREF_TV_UPDATE = "pref_tv_update"
        const val PREF_CATEGORY_TV_APP = "pref_category_tv_app"
        const val PREF_CATEGORY_TV_PLUGINS = "pref_category_tv_plugins"
        const val PREF_CATEGORY_TV_DEVELOPER = "pref_category_tv_developer"
    }
}
