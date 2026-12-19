package org.jellyfin.mobile.player.deviceprofile

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class WebAv1Test {
    @Test
    fun `AV1 est écarté sur Android 9 ou plus ancien sans décodeur matériel`() {
        webPlayerShouldSkipAv1(26) { false } shouldBe true
        webPlayerShouldSkipAv1(28) { false } shouldBe true
    }

    @Test
    fun `AV1 reste annoncé avec un décodeur matériel`() {
        webPlayerShouldSkipAv1(28) { true } shouldBe false
    }

    @Test
    fun `à partir d'Android 10 rien ne change et les décodeurs ne sont pas consultés`() {
        webPlayerShouldSkipAv1(29) { error("décodeurs consultés") } shouldBe false
        webPlayerShouldSkipAv1(34) { error("décodeurs consultés") } shouldBe false
    }

    @Test
    fun `le lecteur intégré garde l'AV1 seulement avec un décodeur matériel`() {
        nativePlayerKeepsVideoCodec("av1") { true } shouldBe true
        nativePlayerKeepsVideoCodec("av1") { false } shouldBe false
    }

    @Test
    fun `les autres codecs ne dépendent pas du décodeur AV1`() {
        listOf("h264", "hevc", "vp9", "mpeg4").forEach { codec ->
            nativePlayerKeepsVideoCodec(codec) { error("ne doit pas être demandé") } shouldBe true
        }
    }
}
