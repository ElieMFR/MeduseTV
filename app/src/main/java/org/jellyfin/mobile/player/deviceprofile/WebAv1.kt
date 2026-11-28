package org.jellyfin.mobile.player.deviceprofile

import android.os.Build
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil

/**
 * TV build: the web player drops many frames on AV1 on an old box without a hardware decoder (measured on
 * Android 8, none lost on Android 10). The decoders are only listed on Android 9 and older.
 */
fun webPlayerShouldSkipAv1(sdkInt: Int, hasHardwareDecoder: () -> Boolean): Boolean =
    sdkInt <= Build.VERSION_CODES.P && !hasHardwareDecoder()

/** A failed query counts as no hardware decoder: the server then converts, which always plays. */
fun hasHardwareAv1Decoder(): Boolean = runCatching {
    MediaCodecUtil.getDecoderInfos(MimeTypes.VIDEO_AV1, false, false).any { it.hardwareAccelerated }
}.getOrDefault(false)
