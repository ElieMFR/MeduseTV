package org.jellyfin.mobile.player

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import org.jellyfin.mobile.player.source.RemoteJellyfinMediaSource
import org.jellyfin.mobile.utils.selectTrackByTypeAndGroup
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.UUID

/** Choix des pistes son et des sous-titres. */
class TrackSelectionTest {
    @AfterEach
    fun tearDown() = unmockkAll()

    private fun stream(position: Int, kind: MediaStreamType, codecName: String = "aac", url: String? = null) =
        mockk<MediaStream>(relaxed = true) {
            every { index } returns position
            every { type } returns kind
            every { isExternal } returns false
            every { codec } returns codecName
            every { deliveryUrl } returns url
            every { deliveryMethod } returns url?.let { SubtitleDeliveryMethod.EXTERNAL }
        }

    private fun source(vararg streams: MediaStream) = RemoteJellyfinMediaSource(
        itemId = UUID.randomUUID(),
        item = null,
        sourceInfo = mockk<MediaSourceInfo>(relaxed = true) {
            every { id } returns "source"
            every { mediaStreams } returns streams.toList()
            every { supportsDirectPlay } returns true
            every { defaultAudioStreamIndex } returns 0
        },
        playSessionId = "session",
        liveStreamId = null,
        maxStreamingBitrate = null,
        playbackDetails = null,
    )

    private fun group(formatId: String): Tracks.Group {
        val format = mockk<Format> { setField("id", formatId) }
        val trackGroup = mockk<TrackGroup> { every { getFormat(0) } returns format }
        return mockk { every { mediaTrackGroup } returns trackGroup }
    }

    private fun Format.setField(name: String, value: Any) =
        Format::class.java.getDeclaredField(name).apply { isAccessible = true }.set(this, value)

    private fun helper(mediaSource: RemoteJellyfinMediaSource, selector: DefaultTrackSelector, vararg ids: String) =
        TrackSelectionHelper(
            mockk(relaxed = true) {
                every { mediaSourceOrNull } returns mediaSource
                every { playerOrNull } returns mockk {
                    every { currentTracks.groups } returns
                        com.google.common.collect.ImmutableList.copyOf(ids.map(::group))
                }
            },
            { selector },
        )

    @Test
    fun `des identifiants préfixés sont triés par leurs nombres`() = runBlocking<Unit> {
        // Onze pistes son : « 0:10 » ne doit pas passer avant « 0:2 »
        val streams = Array(11) { stream(it, MediaStreamType.AUDIO) }
        val ids = Array(11) { "0:$it" }
        val selector = mockk<DefaultTrackSelector>()
        val chosen = slot<TrackGroup>()
        mockkStatic("org.jellyfin.mobile.utils.TrackSelectionUtilsKt")
        every { selector.selectTrackByTypeAndGroup(any(), capture(chosen)) } returns true

        helper(source(*streams), selector, *ids).selectAudioTrack(2) shouldBe true

        chosen.captured.getFormat(0).id shouldBe "0:2"
    }

    @Test
    fun `un numéro de piste inconnu est refusé sans planter`() = runBlocking<Unit> {
        val mediaSource = source(stream(0, MediaStreamType.AUDIO))

        helper(mediaSource, mockk()).selectAudioTrack(-1) shouldBe false
        mediaSource.selectAudioStream(stream(-1, MediaStreamType.AUDIO)) shouldBe false
        mediaSource.selectSubtitleStream(stream(5, MediaStreamType.SUBTITLE)) shouldBe false
    }

    @Test
    fun `un sous-titre mov_text livré en SRT est proposé au lecteur`() {
        val url = "/Videos/1/2/Subtitles/0/0/Stream.srt?api_key=a.b"

        val external = source(stream(0, MediaStreamType.SUBTITLE, "mov_text", url)).externalSubtitleStreams

        external.map { it.mimeType } shouldBe listOf(MimeTypes.APPLICATION_SUBRIP)
    }

    @Test
    fun `sans extension connue dans l'adresse, le codec décide`() {
        val byCodec = source(stream(0, MediaStreamType.SUBTITLE, "subrip", "/sous-titre?id=1"))
        val unknown = source(stream(0, MediaStreamType.SUBTITLE, "mov_text", "/sous-titre"))

        byCodec.externalSubtitleStreams.map { it.mimeType } shouldBe listOf(MimeTypes.APPLICATION_SUBRIP)
        unknown.externalSubtitleStreams.shouldBeEmpty()
    }
}
