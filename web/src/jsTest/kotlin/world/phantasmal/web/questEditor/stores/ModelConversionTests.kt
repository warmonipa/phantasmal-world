package world.phantasmal.web.questEditor.stores

import world.phantasmal.psolib.fileFormats.quest.DatEvent
import world.phantasmal.psolib.fileFormats.quest.DatEventAction
import world.phantasmal.psolib.fileFormats.quest.DatEventStreamLayout
import world.phantasmal.psolib.fileFormats.quest.DatLayout
import world.phantasmal.web.questEditor.models.QuestEventActionModel
import world.phantasmal.web.test.WebTestContext
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

class ModelConversionTests : WebTestSuite {
    private fun WebTestContext.roundTrip(event: DatEvent): DatEvent {
        val quest = convertQuestFromModel(createQuestModel())
        @Suppress("UNCHECKED_CAST")
        (quest.events as MutableList<DatEvent>).add(event)
        val model = convertQuestToModel(
            quest, components.areaStore::getVariant, components.npcPlacementPolicy,
        )
        return convertQuestFromModel(model).events.single()
    }

    @Test
    fun high_bit_quest_id_and_language_survive_the_model_round_trip() = testAsync {
        // DC/GC/PC headers store quest_number as u16 and language as u8 (newserv), e.g. 0xFFF5 / 0xFF.
        val quest = convertQuestFromModel(createQuestModel())
        quest.id = 0xFFF5
        quest.language = 0xFF

        val model = convertQuestToModel(
            quest, components.areaStore::getVariant, components.npcPlacementPolicy,
        )

        assertEquals(0xFFF5, model.id.value)
        assertEquals(0xFF, model.language.value)
        val back = convertQuestFromModel(model)
        assertEquals(0xFFF5, back.id)
        assertEquals(0xFF, back.language)
    }

    @Test
    fun actions_without_an_editor_model_survive_the_model_round_trip() = testAsync {
        val unrecognized = DatEventAction.Unrecognized(byteArrayOf(0x7F, 1, 2))
        val event = DatEvent(
            id = 5, roomId = 1, wave = 2, delay = 3,
            actions = mutableListOf(
                DatEventAction.Nop(),
                DatEventAction.ConstructEnemies(4, 5),
                DatEventAction.ConstructObjects(6, 7),
                DatEventAction.SetSwitchFlag(8),
                DatEventAction.ClearSwitchFlag(9),
                unrecognized,
            ),
            floorId = 3, unknown = 0,
        )

        val actions = roundTrip(event).actions

        assertIs<DatEventAction.Nop>(actions[0])
        val enemies = assertIs<DatEventAction.ConstructEnemies>(actions[1])
        assertEquals(4, enemies.room.toInt())
        assertEquals(5, enemies.waveNumber.toInt())
        val objects = assertIs<DatEventAction.ConstructObjects>(actions[2])
        assertEquals(6, objects.room.toInt())
        assertEquals(7, objects.group.toInt())
        assertEquals(8, assertIs<DatEventAction.SetSwitchFlag>(actions[3]).switchFlag.toInt())
        assertEquals(9, assertIs<DatEventAction.ClearSwitchFlag>(actions[4]).switchFlag.toInt())
        assertSame(unrecognized, actions[5])
    }

    @Test
    fun event_flags_event_type_and_stream_offset_survive_the_model_round_trip() = testAsync {
        val layout = DatEventStreamLayout(byteArrayOf(1, 2, 3), 1, 0)
        val event = DatEvent(
            id = 5, roomId = 1, wave = 2, delay = 3,
            actions = mutableListOf(), floorId = 3, unknown = 0,
            flags = 4, eventType = 0, streamOffset = 12, streamLayout = layout,
        )

        val result = roundTrip(event)

        assertEquals(4, result.flags.toInt())
        assertEquals(0, result.eventType.toInt())
        assertEquals(12, result.streamOffset)
        assertSame(layout, result.streamLayout)
    }

    @Test
    fun dat_layout_survives_the_model_round_trip() = testAsync {
        val layout = DatLayout(emptyList(), byteArrayOf(1, 2))
        val model = createQuestModel(datLayout = layout)
        assertSame(layout, model.datLayout)

        val quest = convertQuestFromModel(model)
        assertSame(layout, quest.datLayout)

        val back = convertQuestToModel(
            quest, components.areaStore::getVariant, components.npcPlacementPolicy,
        )
        assertSame(layout, back.datLayout)
    }

    @Test
    fun preserved_action_describes_itself_with_readable_names() = testAsync {
        val action = QuestEventActionModel.Preserved(DatEventAction.ConstructEnemies(4, 5))
        assertEquals("Construct enemies", action.shortName)
        assertEquals("Construct enemies (Room 4, Wave number 5)", action.description)
    }

    @Test
    fun preserved_actions_use_final_interface_names() = testAsync {
        fun preserved(a: DatEventAction) = QuestEventActionModel.Preserved(a)

        assertEquals("No-op", preserved(DatEventAction.Nop()).shortName)
        assertEquals("No-op", preserved(DatEventAction.Nop()).description)
        val stop = preserved(DatEventAction.ConstructEnemiesStop(4, 5))
        assertEquals("Construct enemies (last action)", stop.shortName)
        assertEquals("Construct enemies (last action) (Room 4, Wave number 5)", stop.description)
        val unknown = preserved(DatEventAction.Unrecognized(byteArrayOf(0x7F, 1, 2)))
        assertEquals("Unknown action", unknown.shortName)
        assertEquals("Unknown action (3 bytes)", unknown.description)
    }

    @Test
    fun terminal_actions_not_at_the_end_are_moved_to_the_end_when_saving() = testAsync {
        val stop = DatEventAction.ConstructEnemiesStop(1, 2)
        val event = DatEvent(
            id = 5, roomId = 1, wave = 2, delay = 3,
            actions = mutableListOf(
                stop,
                DatEventAction.SetSwitchFlag(8),
                DatEventAction.ClearSwitchFlag(9),
            ),
            floorId = 3, unknown = 0,
        )

        val actions = roundTrip(event).actions

        assertEquals(3, actions.size)
        assertIs<DatEventAction.SetSwitchFlag>(actions[0])
        assertIs<DatEventAction.ClearSwitchFlag>(actions[1])
        assertSame(stop, actions[2])
    }
}
