package world.phantasmal.web.questEditor.rendering

import kotlin.test.Test
import kotlin.test.assertEquals
import world.phantasmal.psolib.Episode

class LittleCryotubeMapTests {
    @Test
    fun lower_assets_are_only_selected_for_episode_two_seabed_lower() {
        assertEquals(1, cryotubeRenderVariant(Episode.II, 11))
        assertEquals(0, cryotubeRenderVariant(Episode.II, 10))
        assertEquals(0, cryotubeRenderVariant(Episode.II, 17))
        assertEquals(0, cryotubeRenderVariant(Episode.I, 11))
        assertEquals(0, cryotubeRenderVariant(null, null))
    }
}
