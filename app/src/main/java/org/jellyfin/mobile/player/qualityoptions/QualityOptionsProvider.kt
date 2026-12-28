package org.jellyfin.mobile.player.qualityoptions

/** TV build: quelques choix lisibles depuis le canapé, « Automatique » en premier. */
class QualityOptionsProvider {

    /** Un choix mémorisé qui n'est plus au menu limiterait l'image sans que rien ne le montre. */
    fun isOffered(bitrate: Int): Boolean = defaultQualityOptions.any { it.bitrate == bitrate && bitrate > 0 }

    private val defaultQualityOptions = listOf(
        QualityOption(maxHeight = 0, bitrate = 0), // auto
        QualityOption(maxHeight = 2160, bitrate = 80000000),
        QualityOption(maxHeight = 1080, bitrate = 10000000),
        QualityOption(maxHeight = 720, bitrate = 4000000),
        QualityOption(maxHeight = 480, bitrate = 1500000),
    )

    /** « 4K », « 1080p »… : la taille de l'image telle qu'on la nomme, null si inconnue. */
    @Suppress("MagicNumber")
    fun sizeName(videoWidth: Int?, videoHeight: Int?): String? {
        if (videoWidth == null || videoHeight == null || videoHeight <= 0) return null
        val width = maxOf(videoWidth, videoHeight * 16 / 9)
        return when {
            width >= 3800 -> "4K"
            width >= 1900 -> "1080p"
            width >= 1260 -> "720p"
            else -> "${videoHeight}p"
        }
    }

    @Suppress("MagicNumber")
    fun getApplicableQualityOptions(videoWidth: Int?, videoHeight: Int?): List<QualityOption> {
        // TV build: sans la taille de l'image, tous les choix sont proposés
        if (videoWidth == null || videoHeight == null || videoHeight <= 0) return defaultQualityOptions

        // If the aspect ratio is less than 16/9, set the width as if it were pillarboxed
        // i.e. 4:3 1440x1080 -> 1920x1080
        val maxAllowedWidth = maxOf(videoWidth, videoHeight * 16 / 9)

        val maxAllowedHeight = when {
            maxAllowedWidth >= 3800 -> 2160
            // Some 1080p videos are apparently reported as 1912
            maxAllowedWidth >= 1900 -> 1080
            maxAllowedWidth >= 1260 -> 720
            // Toujours de quoi baisser quand la connexion est mauvaise
            else -> 480
        }

        return defaultQualityOptions.filter { option -> option.maxHeight <= maxAllowedHeight }
    }
}
