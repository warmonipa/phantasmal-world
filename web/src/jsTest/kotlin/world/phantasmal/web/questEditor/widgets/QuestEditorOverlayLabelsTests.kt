package world.phantasmal.web.questEditor.widgets

import kotlin.test.Test
import kotlin.test.assertEquals

class QuestEditorOverlayLabelsTests {
    @Test
    fun overlay_labels_use_dat_room_and_wave_number_names() {
        assertEquals("Room 7", roomLabel(7))
        assertEquals("Wave number 4", waveNumberLabel(4))
    }
}
