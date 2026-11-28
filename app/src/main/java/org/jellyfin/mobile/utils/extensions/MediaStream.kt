package org.jellyfin.mobile.utils.extensions

import org.jellyfin.sdk.model.api.MediaStream

val MediaStream.isLandscape: Boolean
    get() = if (width != null && height != null) width!! >= height!! else true
