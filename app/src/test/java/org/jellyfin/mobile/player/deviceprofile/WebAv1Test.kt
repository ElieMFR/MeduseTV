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
}
