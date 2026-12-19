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

/**
 * TV build: le lecteur intégré ne reçoit l'AV1 en lecture directe que si l'appareil a un décodeur matériel.
 * Le décodeur logiciel de Google (`c2.android.av1.decoder`, Freebox Pop, Android 10) perd une image sur deux en
 * 1080p ; le serveur convertit alors la vidéo, ce qui se lit toujours. Les autres codecs ne changent pas.
 */
fun nativePlayerKeepsVideoCodec(codec: String, hasHardwareAv1: () -> Boolean): Boolean =
    codec != "av1" || hasHardwareAv1()
