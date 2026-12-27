package org.jellyfin.mobile.update

import androidx.activity.ComponentDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.mobile.BuildConfig
import org.jellyfin.mobile.R
import org.jellyfin.mobile.ui.screens.connect.AccentViolet
import org.jellyfin.mobile.ui.screens.connect.ConnectBackground
import org.jellyfin.mobile.ui.utils.AppTheme
import org.jellyfin.mobile.ui.utils.tvFocusRing
import timber.log.Timber
import java.io.File
import java.util.Locale

/** Fenêtre « nouvelle version », aux couleurs de l'écran d'adresse du serveur. Retour équivaut à « Plus tard ». */
fun showTvUpdateDialog(
    activity: AppCompatActivity,
    release: TvUpdateChecker.Release,
    updater: TvUpdateChecker,
    startNow: Boolean,
) {
    // ComponentDialog fournit à Compose le cycle de vie qu'un AlertDialog n'a pas
    val dialog = ComponentDialog(activity, android.R.style.Theme_Translucent_NoTitleBar)
    val observer = object : DefaultLifecycleObserver {
        override fun onDestroy(owner: LifecycleOwner) = dialog.dismiss()
    }
    activity.lifecycle.addObserver(observer)
    val state = mutableStateOf<DownloadState>(DownloadState.Idle)
    var download: Job? = null
    // Fermer la fenêtre (Annuler ou Retour) annule le téléchargement en cours
    dialog.setOnDismissListener {
        download?.cancel()
        activity.lifecycle.removeObserver(observer)
        TvUpdateChecker.dialogOpen = false
    }
    val install = install@{
        if (download?.isActive == true) return@install
        // Confirmation d'Android annulée : l'APK est déjà là, on la rouvre sans retélécharger
        val ready = (state.value as? DownloadState.Ready)?.file?.takeIf { it.exists() }
        if (ready != null) {
            updater.install(ready)
            return@install
        }
        if (updater.askInstallPermission(release)) {
            dialog.dismiss()
            return@install
        }
        state.value = DownloadState.Running(null)
        download = activity.lifecycleScope.launch {
            try {
                val file = updater.fetchApk(release) { state.value = DownloadState.Running(it) }
                updater.install(file)
                // La fenêtre reste derrière celle d'Android : un refus ne perd pas la mise à jour.
                // Si l'installation réussit, Android arrête l'appli et la fenêtre disparaît avec elle.
                state.value = DownloadState.Ready(file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Update download failed")
                state.value = DownloadState.Failed(TvUpdateChecker.downloadFailureMessage(e))
            }
        }
    }
    dialog.setContentView(
        ComposeView(activity).apply {
            setContent {
                AppTheme {
                    UpdateContent(
                        release = release,
                        download = state.value,
                        onInstall = install,
                        onLater = dialog::dismiss,
                    )
                }
            }
        },
    )
    dialog.show()
    if (startNow) install()
}

/** Ce que la fenêtre affiche sous la version : rien, l'avancement ou l'échec */
private sealed interface DownloadState {
    object Idle : DownloadState
    data class Running(val percent: Int?) : DownloadState
    data class Failed(val message: Int) : DownloadState
    data class Ready(val file: File) : DownloadState
}

@Composable
private fun UpdateContent(
    release: TvUpdateChecker.Release,
    download: DownloadState,
    onInstall: () -> Unit,
    onLater: () -> Unit,
) {
    val notes = remember(release) { parseReleaseNotes(release.notes) }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val scrollStep = with(LocalDensity.current) { 120.dp.toPx() }
    val installFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { installFocus.requestFocus() }

    // Plein écran en deux colonnes : la version et les boutons à gauche, les notes sur toute la hauteur à droite
    Surface(color = ConnectBackground, contentColor = Color.White, modifier = Modifier.fillMaxSize()) {
        Row(
            // Haut et Bas font défiler les notes, Gauche et Droite passent d'un bouton à l'autre
            modifier = Modifier
                .onPreviewKeyEvent { event ->
                    val direction = when (event.key) {
                        Key.DirectionUp -> -1
                        Key.DirectionDown -> 1
                        else -> return@onPreviewKeyEvent false
                    }
                    if (event.type == KeyEventType.KeyDown) {
                        scope.launch { scrollState.animateScrollBy(direction * scrollStep) }
                    }
                    true
                }
                .padding(horizontal = 48.dp, vertical = 32.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(LEFT_WEIGHT)
                    .fillMaxHeight()
                    .padding(end = 32.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.app_logo),
                    contentDescription = null,
                    modifier = Modifier.height(40.dp),
                )
                Text(
                    text = stringResource(R.string.tv_update_available_title),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 32.dp, bottom = 16.dp),
                )
                InfoRow(stringResource(R.string.tv_update_new_version), release.versionName)
                InfoRow(stringResource(R.string.tv_update_installed_version), BuildConfig.VERSION_NAME)
                if (release.apkSize > 0) {
                    val megabytes = String.format(Locale.getDefault(), "%.1f", release.apkSize / BYTES_PER_MEGABYTE)
                    InfoRow(
                        label = stringResource(R.string.tv_update_size),
                        value = stringResource(R.string.tv_update_megabytes, megabytes),
                    )
                }
                Spacer(Modifier.weight(1f))
                DownloadStatus(download)
                UpdateButtons(download, installFocus, onInstall, onLater)
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(BorderColor),
            )
            Column(
                modifier = Modifier
                    .weight(RIGHT_WEIGHT)
                    .fillMaxHeight()
                    .padding(start = 32.dp),
            ) {
                // Un fondu en bas et une barre à droite montrent qu'il reste du texte et où l'on en est
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .scrollIndicators(scrollState),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(end = 20.dp),
                    ) {
                        notes.forEach { NoteRow(it) }
                    }
                }
                if (scrollState.maxValue > 0 && scrollState.maxValue < Int.MAX_VALUE) {
                    val more = scrollState.value < scrollState.maxValue
                    Text(
                        text = stringResource(
                            if (more) R.string.tv_update_scroll_more else R.string.tv_update_scroll_back,
                        ),
                        color = HeadingText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

/** Les deux boutons, dont le libellé suit l'état du téléchargement */
@Composable
private fun UpdateButtons(
    download: DownloadState,
    installFocus: FocusRequester,
    onInstall: () -> Unit,
    onLater: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // Pendant le téléchargement ce bouton garde la sélection et ne fait rien :
        // un second appui sur OK n'annule pas
        DialogButton(
            text = stringResource(
                when (download) {
                    DownloadState.Idle -> R.string.tv_update_install
                    is DownloadState.Running -> R.string.tv_update_wait
                    is DownloadState.Failed -> R.string.tv_update_retry
                    is DownloadState.Ready -> R.string.tv_update_reopen
                },
            ),
            primary = true,
            modifier = Modifier
                .weight(1f)
                .focusRequester(installFocus),
            onClick = onInstall,
        )
        DialogButton(
            text = stringResource(
                if (download is DownloadState.Running) {
                    R.string.tv_update_cancel
                } else {
                    R.string.tv_update_later
                },
            ),
            primary = false,
            modifier = Modifier.weight(1f),
            onClick = onLater,
        )
    }
}

/** Barre d'avancement pendant le téléchargement, message s'il a échoué */
@Composable
private fun DownloadStatus(download: DownloadState) {
    val modifier = Modifier
        .fillMaxWidth()
        .padding(bottom = 16.dp)
    when (download) {
        DownloadState.Idle, is DownloadState.Ready -> Text(
            text = stringResource(R.string.tv_update_confirm_hint),
            color = MutedText,
            fontSize = 14.sp,
            modifier = modifier,
        )
        is DownloadState.Running -> Column(modifier = modifier) {
            val percent = download.percent
            Text(
                text = if (percent == null) {
                    stringResource(R.string.tv_update_downloading)
                } else {
                    stringResource(R.string.tv_update_downloading_percent, percent)
                },
                fontSize = 15.sp,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            val bar = Modifier
                .fillMaxWidth()
                .height(8.dp)
            if (percent == null) {
                LinearProgressIndicator(modifier = bar, color = HeadingText)
            } else {
                LinearProgressIndicator(progress = percent / 100f, modifier = bar, color = HeadingText)
            }
        }
        is DownloadState.Failed -> Text(
            text = stringResource(download.message),
            color = ErrorText,
            fontSize = 15.sp,
            modifier = modifier,
        )
    }
}

/** Dessine la barre de défilement et, tant qu'il reste du texte, le fondu du bas */
private fun Modifier.scrollIndicators(scrollState: ScrollState): Modifier = drawWithContent {
    drawContent()
    val thumb = scrollThumb(scrollState.value, scrollState.maxValue, size.height) ?: return@drawWithContent
    val barWidth = 6.dp.toPx()
    val barLeft = size.width - barWidth
    val corner = CornerRadius(barWidth / 2)
    if (scrollState.value < scrollState.maxValue) {
        val fadeTop = size.height - 56.dp.toPx()
        drawRect(
            brush = Brush.verticalGradient(listOf(Color.Transparent, ConnectBackground), fadeTop, size.height),
            topLeft = Offset(0f, fadeTop),
            size = Size(barLeft, size.height - fadeTop),
        )
    }
    val thumbTop = Offset(barLeft, thumb.start * size.height)
    drawRoundRect(SecondaryButton, Offset(barLeft, 0f), Size(barWidth, size.height), corner)
    drawRoundRect(HeadingText, thumbTop, Size(barWidth, thumb.size * size.height), corner)
}

/** Ligne « libellé : valeur » de la colonne de gauche, valeurs alignées à droite */
@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, color = MutedText, fontSize = 14.sp)
        Text(text = value, fontSize = 14.sp)
    }
}

@Composable
private fun NoteRow(line: NoteLine) {
    val text = buildAnnotatedString {
        line.parts.forEach { part ->
            if (part.bold) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part.text) }
            } else {
                append(part.text)
            }
        }
    }
    when (line.kind) {
        NoteLine.Kind.HEADING -> Text(
            text = text,
            color = HeadingText,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
        )
        NoteLine.Kind.BULLET -> Row(modifier = Modifier.padding(vertical = 3.dp)) {
            Text(text = "•", color = HeadingText, modifier = Modifier.padding(end = 12.dp))
            Text(text = text, fontSize = 15.sp)
        }
        NoteLine.Kind.TEXT -> Text(text = text, fontSize = 15.sp, modifier = Modifier.padding(vertical = 3.dp))
    }
}

@Composable
private fun DialogButton(text: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    // Le bouton sélectionné se voit de loin : fond blanc et texte noir
    var focused by remember { mutableStateOf(false) }
    val background = when {
        focused -> Color.White
        primary -> AccentViolet
        else -> SecondaryButton
    }
    TextButton(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .onFocusChanged { focused = it.hasFocus }
            .tvFocusRing(),
        border = if (primary || focused) null else BorderStroke(1.dp, BorderColor),
        colors = ButtonDefaults.textButtonColors(
            backgroundColor = background,
            contentColor = if (focused) Color.Black else Color.White,
        ),
    ) {
        Text(text = text)
    }
}

private const val LEFT_WEIGHT = 0.4f
private const val RIGHT_WEIGHT = 0.6f
private const val BYTES_PER_MEGABYTE = 1_000_000.0
private val BorderColor = Color(0xFF475569)
private val SecondaryButton = Color(0xFF1E293B)
private val MutedText = Color(0xFF94A3B8)
private val HeadingText = Color(0xFFA5B4FC)
private val ErrorText = Color(0xFFFCA5A5)
