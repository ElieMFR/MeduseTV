package org.jellyfin.mobile.ui.utils

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Cadre blanc épais autour de l'élément qui a le focus : à la télécommande, le focus par défaut de Material
 * (liseré fin, voile léger) est presque invisible depuis le canapé. À placer avant `clickable` ou le champ de saisie.
 */
fun Modifier.tvFocusRing(shape: Shape = RoundedCornerShape(8.dp)): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    onFocusChanged { focused = it.hasFocus }
        .then(if (focused) Modifier.border(width = 4.dp, color = Color.White, shape = shape) else Modifier)
}
