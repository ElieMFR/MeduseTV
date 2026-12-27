package org.jellyfin.mobile.setup

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import org.jellyfin.mobile.MainViewModel
import org.jellyfin.mobile.databinding.FragmentComposeBinding
import org.jellyfin.mobile.ui.screens.connect.ConnectScreen
import org.jellyfin.mobile.ui.state.ServerSelectionMode
import org.jellyfin.mobile.ui.state.modeAfterBack
import org.jellyfin.mobile.ui.utils.AppTheme
import org.jellyfin.mobile.utils.BackPressInterceptor
import org.jellyfin.mobile.utils.Constants
import org.jellyfin.mobile.utils.applyWindowInsetsAsMargins
import org.koin.androidx.viewmodel.ext.android.activityViewModel

class ConnectFragment : Fragment(), BackPressInterceptor {
    private val mainViewModel: MainViewModel by activityViewModel()
    private var _viewBinding: FragmentComposeBinding? = null
    private val viewBinding get() = _viewBinding!!
    private val composeView: ComposeView get() = viewBinding.composeView

    // Tenu ici (et non dans l'écran) pour que la touche Retour de la télécommande puisse le modifier
    private var serverSelectionMode by mutableStateOf(ServerSelectionMode.ADDRESS)

    private val encounteredConnectionError
        get() = arguments?.getBoolean(Constants.FRAGMENT_CONNECT_EXTRA_ERROR) == true

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _viewBinding = FragmentComposeBinding.inflate(inflater, container, false)
        return composeView.apply { applyWindowInsetsAsMargins() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Apply window insets
        ViewCompat.requestApplyInsets(composeView)

        composeView.setContent {
            AppTheme {
                ConnectScreen(
                    mainViewModel = mainViewModel,
                    showExternalConnectionError = encounteredConnectionError,
                    serverSelectionMode = serverSelectionMode,
                    onServerSelectionModeChange = { serverSelectionMode = it },
                )
            }
        }
    }

    // Retour depuis la liste « Choisir un serveur » : retour à l'écran d'adresse, comme la flèche à l'écran.
    // Depuis l'adresse, écran ouvert exprès : retour au serveur enregistré au lieu de quitter l'appli
    override fun onInterceptBackPressed(): Boolean {
        val previous = serverSelectionMode.modeAfterBack()
        if (previous != null) {
            serverSelectionMode = previous
            return true
        }
        return !encounteredConnectionError && mainViewModel.restoreServer()
    }
}
