package org.jellyfin.mobile.player.ui

import io.kotest.matchers.shouldBe
import org.jellyfin.sdk.api.client.util.ApiSerializer
import org.jellyfin.sdk.model.DateTime
import org.jellyfin.sdk.model.serializer.DateTimeSerializer
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZoneId

/** D23 : les horaires du serveur sont en temps universel, l'appli les lit à l'heure de la télé. */
class LiveProgramTimeTest {
    @Test
    fun `le SDK convertit les horaires a l'heure locale`() {
        val expected = DateTime.ofInstant(Instant.parse("2026-12-13T12:45:00Z"), ZoneId.systemDefault())
        val date = ApiSerializer.json.decodeFromString(DateTimeSerializer(), "\"2026-12-13T12:45:00.0000000Z\"")
        date shouldBe expected
    }
}
