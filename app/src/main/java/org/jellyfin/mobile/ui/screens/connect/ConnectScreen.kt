package org.jellyfin.mobile.ui.screens.connect

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import org.jellyfin.mobile.MainViewModel
import org.jellyfin.mobile.R
import org.jellyfin.mobile.ui.state.ServerSelectionMode
import org.jellyfin.mobile.ui.utils.CenterRow
import org.jellyfin.mobile.ui.utils.tvFocusRing

// Pas de bouton « Voir les téléchargements » : sur TV le dossier de téléchargement n'est jamais choisi (le réglage
// est masqué), l'écran des téléchargements ne ferait que proposer le sélecteur de dossiers d'Android
@Composable
fun ConnectScreen(
    mainViewModel: MainViewModel,
    showExternalConnectionError: Boolean,
    serverSelectionMode: ServerSelectionMode,
    onServerSelectionModeChange: (ServerSelectionMode) -> Unit,
) {
    // Fond bleu nuit et contenu centré, comme l'interface web servie par le serveur
    Surface(color = ConnectBackground, contentColor = Color.White) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LogoHeader()
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                ServerSelection(
                    showExternalConnectionError = showExternalConnectionError,
                    serverSelectionMode = serverSelectionMode,
                    onServerSelectionModeChange = onServerSelectionModeChange,
                    onConnected = { hostname ->
                        mainViewModel.switchServer(hostname)
                    },
                )
            }
        }
    }
}

@Stable
@Composable
fun LogoHeader() {
    CenterRow(
        modifier = Modifier.padding(vertical = 25.dp),
    ) {
        Image(
            painter = painterResource(R.drawable.app_logo),
            modifier = Modifier
                .height(72.dp),
            contentDescription = null,
        )
    }
}

@Stable
@Composable
fun StyledTextButton(
    text: String,
    enabled: Boolean = true,
    primary: Boolean = true,
    onClick: () -> Unit,
) {
    // Bouton principal violet comme l'interface web ; l'autre, discret (fond sombre et liseré)
    TextButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(vertical = 4.dp)
            .tvFocusRing(),
        enabled = enabled,
        border = if (primary) null else BorderStroke(1.dp, Color(0xFF475569)),
        colors = ButtonDefaults.buttonColors(
            backgroundColor = if (primary) AccentViolet else Color(0xFF1E293B),
            contentColor = Color.White,
            disabledBackgroundColor = Color(0xFF334155),
            disabledContentColor = Color(0xFF94A3B8),
        ),
    ) {
        Text(text = text)
    }
}

internal val ConnectBackground = Color(0xFF0F172A)
internal val AccentViolet = Color(0xFF3D36B2)
