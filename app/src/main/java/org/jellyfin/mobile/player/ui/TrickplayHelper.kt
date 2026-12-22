package org.jellyfin.mobile.player.ui

import android.graphics.Bitmap
import android.text.format.DateUtils
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.AppCompatImageView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import coil3.ImageLoader
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.allowHardware
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.request.maxBitmapSize
import coil3.size.Dimension
import coil3.size.Size
import coil3.toBitmap
import org.jellyfin.mobile.R
import org.jellyfin.mobile.player.source.JellyfinMediaSource
import org.jellyfin.mobile.utils.Constants
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.trickplayApi
import org.jellyfin.sdk.api.client.util.AuthorizationHeaderBuilder
import org.jellyfin.sdk.model.api.ChapterInfo
import org.jellyfin.sdk.model.api.TrickplayInfoDto
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

class TrickplayHelper(
    private val thumbnailContainer: View,
    private val thumbnailView: AppCompatImageView,
    private val seekBarContainer: View,
    private val chapterNameView: AppCompatTextView,
    private val timeView: AppCompatTextView,
) : KoinComponent {
    private val api: ApiClient by inject()
    private val imageLoader: ImageLoader by inject()
    private val context = thumbnailView.context
    private val thumbnailDisplayHeight = context.resources.getDimensionPixelSize(R.dimen.trickplay_thumbnail_height)
    private var thumbnailDisplayWidth = 0

    private var trickPlayInfo: TrickplayInfoDto? = null
    private var itemId: UUID? = null
    private var mediaSourceId: UUID? = null
    private var durationMs: Long = 0L
    private var currentRequest: Disposable? = null
    private var frameX = 0
    private var frameY = 0
    private val sheets = TrickplaySheets<Bitmap>(::loadSheet, ::showFrame)
    private var chapters: List<ChapterInfo>? = null

    fun onMediaSourceChanged(source: JellyfinMediaSource?) {
        trickPlayInfo = null
        itemId = null
        mediaSourceId = null
        durationMs = 0L
        currentRequest?.dispose()
        currentRequest = null
        sheets.reset()
        chapters = null
        thumbnailContainer.visibility = View.GONE

        val item = source?.item
        val resolvedSourceId = source?.id
        val resolvedMediaSourceId = resolvedSourceId?.toUUIDOrNull()
        val resolvedTrickPlayInfo = item?.trickplay?.get(resolvedSourceId)?.values?.firstOrNull()
        if (item == null || resolvedMediaSourceId == null || resolvedTrickPlayInfo == null) return

        trickPlayInfo = resolvedTrickPlayInfo
        itemId = item.id
        mediaSourceId = resolvedMediaSourceId
        durationMs = source.runTime.inWholeMilliseconds
        chapters = item.chapters
        thumbnailDisplayWidth = (thumbnailDisplayHeight * resolvedTrickPlayInfo.width.toFloat() / resolvedTrickPlayInfo.height).roundToInt()
        thumbnailView.updateLayoutParams<ViewGroup.LayoutParams> { width = thumbnailDisplayWidth }
    }

    fun onScrubMove(position: Long) {
        if (trickPlayInfo == null || itemId == null || mediaSourceId == null) return
        if (durationMs <= 0) return

        val resolvedTrickPlayInfo = trickPlayInfo!!

        // Calculate trickplay tile position and offset based on scrubberposition
        val currentTile = position.floorDiv(resolvedTrickPlayInfo.interval).toInt()
        val tileSize = resolvedTrickPlayInfo.tileWidth * resolvedTrickPlayInfo.tileHeight
        val tileOffset = currentTile % tileSize
        val tileIndex = currentTile / tileSize
        val tileOffsetX = tileOffset % resolvedTrickPlayInfo.tileWidth
        val tileOffsetY = tileOffset / resolvedTrickPlayInfo.tileWidth
        frameX = tileOffsetX * resolvedTrickPlayInfo.width
        frameY = tileOffsetY * resolvedTrickPlayInfo.height

        // Always update horizontal position regardless of tile change, centered above scrubber
        val fraction = position.toFloat() / durationMs.toFloat()
        val scrubberX = seekBarContainer.x + fraction * seekBarContainer.width
        val clampMin = seekBarContainer.x
        val clampMax = (seekBarContainer.x + seekBarContainer.width - thumbnailDisplayWidth).coerceAtLeast(clampMin)
        thumbnailContainer.x = (scrubberX - thumbnailDisplayWidth / 2f).coerceIn(clampMin, clampMax)

        // Update chapter name and timestamp on every move
        val chapterName = chapters?.lastOrNull { it.startPositionTicks <= position * Constants.TICKS_PER_MILLISECOND }?.name
        chapterNameView.isVisible = !chapterName.isNullOrEmpty()
        if (!chapterName.isNullOrEmpty()) chapterNameView.text = chapterName
        timeView.text = formatPositionAsElapsedTime(position)

        sheets.request(tileIndex)
    }

    private fun showFrame(sheet: Bitmap) {
        val info = trickPlayInfo ?: return
        if (frameX + info.width > sheet.width || frameY + info.height > sheet.height) return
        thumbnailView.setImageBitmap(Bitmap.createBitmap(sheet, frameX, frameY, info.width, info.height))
        thumbnailContainer.visibility = View.VISIBLE
    }

    private fun loadSheet(index: Int, done: (Bitmap?) -> Unit) {
        val info = trickPlayInfo ?: return
        val url = api.trickplayApi.getTrickplayTileImageUrl(
            itemId = itemId ?: return,
            width = info.width,
            index = index,
            mediaSourceId = mediaSourceId ?: return,
        )
        currentRequest = imageLoader.enqueue(
            ImageRequest.Builder(context)
                .data(url)
                .size(Size.ORIGINAL)
                .maxBitmapSize(Size(Dimension.Undefined, Dimension.Undefined))
                // La découpe d'un aperçu demande une image lisible par l'appli
                .allowHardware(false)
                .httpHeaders(
                    NetworkHeaders.Builder()
                        .set(
                            "Authorization",
                            AuthorizationHeaderBuilder.buildHeader(
                                clientName = api.clientInfo.name,
                                clientVersion = api.clientInfo.version,
                                deviceId = api.deviceInfo.id,
                                deviceName = api.deviceInfo.name,
                                accessToken = api.accessToken,
                            ),
                        )
                        .build(),
                )
                .target(
                    onSuccess = { image -> done(image.toBitmap()) },
                    onError = { done(null) },
                )
                .build(),
        )
    }

    fun onScrubStop() {
        sheets.release()
        thumbnailContainer.visibility = View.GONE
    }

    private fun formatPositionAsElapsedTime(positionMs: Long): String {
        // Add half a second before truncating to match Media3's time display round-to-nearest behavior
        val roundToNearestThresholdMs = 500L
        return DateUtils.formatElapsedTime((positionMs + roundToNearestThresholdMs).milliseconds.inWholeSeconds)
    }
}
