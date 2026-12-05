package world.phantasmal.web.questEditor.rendering

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaybackRoomLabelTests {
    @Test
    fun construct_objects_rooms_are_labelled_objects_not_spawn() {
        assertEquals("Objects", playbackRoomLabelText(3, emptySet(), setOf(3)))
        assertEquals("Spawn", playbackRoomLabelText(5, setOf(5), setOf(3)))
        assertEquals("Spawn + Objects", playbackRoomLabelText(5, setOf(5), setOf(5)))
        assertNull(playbackRoomLabelText(9, setOf(5), setOf(3)))
    }
}
