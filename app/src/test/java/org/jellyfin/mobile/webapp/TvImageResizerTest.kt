package org.jellyfin.mobile.webapp

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/**
 * La WebView annonce un devicePixelRatio de 2 alors qu'un pixel de la page est un pixel de l'écran : jellyfin-web demande
 * les images à environ 2,3 fois la largeur affichée. Les tailles demandées sont divisées par 2.
 */
class TvImageResizerTest {
    private val base = "http://192.168.1.10:8096/Items/abc/Images/Primary"

    @Test
    fun `une image demandee en 894 de large est demandee en 447`() {
        TvImageResizer.scaleSizeParameters("$base?fillHeight=1341&fillWidth=894&tag=t1&quality=96") shouldBe
            "$base?fillHeight=670&fillWidth=447&tag=t1&quality=96"
    }

    @Test
    fun `largeur et hauteur sont divisees ensemble, le rapport est garde`() {
        TvImageResizer.scaleSizeParameters("$base?maxWidth=800&maxHeight=1200") shouldBe "$base?maxWidth=400&maxHeight=600"
    }

    @Test
    fun `les noms de parametres sont reconnus quelle que soit la casse`() {
        TvImageResizer.scaleSizeParameters("$base?MAXWIDTH=800") shouldBe "$base?MAXWIDTH=400"
    }

    @Test
    fun `une vignette deja petite n'est pas touchee`() {
        TvImageResizer.scaleSizeParameters("$base?maxWidth=200&maxHeight=240&quality=90") shouldBe null
        TvImageResizer.scaleSizeParameters("$base?fillWidth=240") shouldBe null
    }

    @Test
    fun `le rapport largeur hauteur est garde meme pres du plancher`() {
        TvImageResizer.scaleSizeParameters("$base?maxWidth=200&maxHeight=300") shouldBe "$base?maxWidth=160&maxHeight=240"
    }

    @Test
    fun `la taille ne descend jamais sous le plancher`() {
        TvImageResizer.scaleSizeParameters("$base?maxWidth=300") shouldBe "$base?maxWidth=240"
    }

    @Test
    fun `une adresse sans taille ou sans nombre n'est pas modifiee`() {
        TvImageResizer.scaleSizeParameters(base) shouldBe null
        TvImageResizer.scaleSizeParameters("$base?tag=t1&quality=90") shouldBe null
        TvImageResizer.scaleSizeParameters("$base?maxWidth=abc") shouldBe null
    }

    @Test
    fun `les autres parametres dont la balise d'image ne sont pas modifies`() {
        TvImageResizer.scaleSizeParameters("$base?tag=w900&format=webp&maxWidth=900") shouldBe "$base?tag=w900&format=webp&maxWidth=450"
    }

    @Test
    fun `un logo sans taille est demande moins large que les autres images`() {
        TvImageResizer.defaultWidth("/Items/abc/Images/Logo") shouldBe "800"
        TvImageResizer.defaultWidth("/items/abc/images/logo/0") shouldBe "800"
        TvImageResizer.defaultWidth("/Items/abc/Images/Backdrop/0") shouldBe "1920"
    }
}
