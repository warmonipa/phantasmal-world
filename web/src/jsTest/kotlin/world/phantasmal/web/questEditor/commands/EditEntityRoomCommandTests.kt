package world.phantasmal.web.questEditor.commands

import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.fileFormats.quest.NpcType
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestModel
import world.phantasmal.web.test.createQuestNpcModel
import kotlin.test.Test
import kotlin.test.assertEquals

class EditEntityRoomCommandTests : WebTestSuite {
    @Test
    fun undo_description_calls_the_dat_field_a_room() = testAsync {
        val npc = createQuestNpcModel(NpcType.Booma, Episode.I)
        components.questEditorStore.setCurrentQuest(createQuestModel(npcs = listOf(npc)))

        val command = EditEntityRoomCommand(
            components.questEditorStore,
            npc,
            newRoomId = 3,
            newRoom = null,
            oldRoomId = npc.roomId.value,
            oldRoom = null,
        )

        assertEquals("Edit ${NpcType.Booma.simpleName} room", command.description)
    }
}
