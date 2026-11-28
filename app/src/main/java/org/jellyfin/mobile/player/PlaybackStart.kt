package org.jellyfin.mobile.player

import androidx.lifecycle.Lifecycle

/** Playback only starts on its own while the app is on screen. */
fun shouldPlayAfterLoad(requested: Boolean, appState: Lifecycle.State): Boolean =
    requested && appState.isAtLeast(Lifecycle.State.STARTED)
