package org.jellyfin.mobile.ui.state

enum class ServerSelectionMode {
    ADDRESS,
    AUTO_DISCOVERY,
}

/**
 * Mode atteint par la touche Retour depuis ce mode, ou `null` s'il n'y en a pas
 * (la touche est alors laissée à l'activité : retour arrière puis sortie de l'appli).
 */
fun ServerSelectionMode.modeAfterBack(): ServerSelectionMode? = when (this) {
    ServerSelectionMode.AUTO_DISCOVERY -> ServerSelectionMode.ADDRESS
    ServerSelectionMode.ADDRESS -> null
}
