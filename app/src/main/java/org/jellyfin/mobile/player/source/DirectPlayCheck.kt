package org.jellyfin.mobile.player.source

import androidx.core.net.toUri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.videosApi
import org.jellyfin.sdk.model.api.MediaProtocol
import org.jellyfin.sdk.model.api.MediaSourceInfo
import timber.log.Timber
import java.io.IOException
import java.util.UUID

// L'index d'un MKV tient dans les premières centaines d'octets
private const val HEAD_LENGTH = 4096

/** Regarde le début d'un fichier que le serveur propose de lire tel quel. */
class DirectPlayCheck(
    private val apiClient: ApiClient,
    private val dataSourceFactory: DataSource.Factory,
) {
    /** Vrai pour un MKV que le lecteur intégré ne saurait pas ouvrir (voir [hasTracksAfterMedia]). */
    suspend fun needsRepackaging(itemId: UUID, source: MediaSourceInfo): Boolean {
        val size = source.size ?: return false
        val isMatroskaFile = source.protocol == MediaProtocol.FILE && source.container.orEmpty().contains("mkv")
        if (!isMatroskaFile) return false

        val url = apiClient.videosApi.getVideoStreamUrl(itemId = itemId, static = true, mediaSourceId = source.id)
        val head = withContext(Dispatchers.IO) { readHead(url) } ?: return false
        return hasTracksAfterMedia(head, size)
    }

    private fun readHead(url: String): ByteArray? {
        val dataSource = dataSourceFactory.createDataSource()
        return try {
            dataSource.open(DataSpec.Builder().setUri(url.toUri()).setLength(HEAD_LENGTH.toLong()).build())
            val head = ByteArray(HEAD_LENGTH)
            var length = 0
            while (length < head.size) {
                val read = dataSource.read(head, length, head.size - length)
                if (read < 0) break
                length += read
            }
            head.copyOf(length)
        } catch (e: IOException) {
            // La lecture elle-même dira ce qui ne va pas
            Timber.w(e, "Cannot check the file layout")
            null
        } finally {
            dataSource.close()
        }
    }
}
