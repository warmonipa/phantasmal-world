package world.phantasmal.web.questEditor.controllers

import world.phantasmal.psolib.asm.dataFlowAnalysis.FloorMapping
import world.phantasmal.psolib.fileFormats.quest.ChallengeModeSeedSimulation
import world.phantasmal.psolib.fileFormats.quest.ChallengeModeSimulatedWave
import world.phantasmal.psolib.fileFormats.quest.DatCmConfigPool
import world.phantasmal.psolib.fileFormats.quest.DatCmConfigPoolEntry
import world.phantasmal.psolib.fileFormats.quest.DatCmMonsterMapping
import world.phantasmal.psolib.fileFormats.quest.DatCmMonsterMappingEntry
import world.phantasmal.psolib.fileFormats.quest.DatCmRandomSpawn
import world.phantasmal.psolib.fileFormats.quest.DatCmRandomSpawnEntry
import world.phantasmal.psolib.fileFormats.quest.DatEventAction
import world.phantasmal.web.questEditor.models.QuestEventActionModel
import world.phantasmal.web.questEditor.models.QuestEventModel
import world.phantasmal.web.questEditor.models.effectiveQuestEvents
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertSame

class EventsControllerTests : WebTestSuite {
    @Test
    fun seed_toggle_switches_between_source_event2_and_read_only_event1_list() = testAsync {
        val source = QuestEventModel(
            id = 100,
            floorId = 0,
            roomId = 1,
            waveId = 4,
            delay = 10,
            unknown = 20,
            actions = mutableListOf(QuestEventActionModel.SetSwitchFlag(8)),
            cmWaveSettings = 0x0001_0101,
        )
        val quest = createQuestModel(events = listOf(source))
        quest.addCmRandomSpawn(DatCmRandomSpawn(
            0, 1, mutableListOf(DatCmRandomSpawnEntry(0f, 0f, 0f, 0, 0, 0, 0, 0)),
        ))
        quest.addCmConfigPool(DatCmConfigPool(0, mutableListOf(
            DatCmConfigPoolEntry(0f, 0f, 0f, 0f, 0f, 0, 0, 1, 0, 0, 0),
        )))
        quest.addCmMonsterMapping(DatCmMonsterMapping(0, mutableListOf(
            DatCmMonsterMappingEntry(0, 1, 1, 0),
        )))
        val store = components.questEditorStore
        store.setCurrentQuest(quest)
        store.setCurrentArea(quest.areaVariants.value.first().area)
        val ctrl = disposer.add(EventsController(store, components.playbackVisualizationStore))

        assertSame(source, ctrl.events.value.single())
        assertTrue(ctrl.enabled.value)
        assertTrue(ctrl.hasChallengeEvents.value)
        assertFalse(ctrl.simulateSeed.value)
        assertEquals("00000000", ctrl.seedHex.value)

        ctrl.setSeedHex("0x12345678")
        ctrl.setSimulateSeed(true)

        val generated = ctrl.events.value.single()
        assertEquals("12345678", ctrl.seedHex.value)
        assertTrue(ctrl.simulateSeed.value)
        assertEquals(100, generated.id.value)
        assertEquals(100, generated.challengeSourceEventId)
        assertEquals(null, generated.cmWaveSettings.value)
        assertFalse(ctrl.enabled.value, "Materialized Event1 preview must be read-only.")

        ctrl.nextSeed()
        assertEquals("12345679", ctrl.seedHex.value)

        ctrl.setSimulateSeed(false)

        assertSame(source, ctrl.events.value.single())
        assertTrue(ctrl.enabled.value)
    }

    @Test
    fun seed_preview_replaces_event2_configuration_with_standard_event1_chain() = testAsync {
        val fixed = QuestEventModel(7, 0, 1, 1, 5, 0, mutableListOf())
        val source = QuestEventModel(
            id = 100,
            floorId = 1,
            roomId = 11,
            waveId = 4,
            delay = 10,
            unknown = 20,
            actions = mutableListOf(QuestEventActionModel.SetSwitchFlag(8)),
            cmWaveSettings = 0x0002_0302,
        )
        val simulation = ChallengeModeSeedSimulation(
            seed = 0x12345678u,
            waves = listOf(
                ChallengeModeSimulatedWave(
                    1, 100, 4, 11, 12, emptyList(),
                    materializedEventId = 100,
                    triggeredEventId = 10104,
                ),
                ChallengeModeSimulatedWave(
                    1, 100, 5, 11, 18, emptyList(),
                    materializedEventId = 10104,
                    triggeredEventId = null,
                ),
            ),
        )

        val displayed = effectiveQuestEvents(simulation, listOf(fixed, source))

        assertTrue(displayed[0] === fixed, "Fixed Event1 entries must remain unchanged.")
        assertEquals(listOf(100, 10104), displayed.drop(1).map { it.id.value })
        assertEquals(listOf(4, 5), displayed.drop(1).map { it.wave.value.id })
        assertEquals(listOf(12, 18), displayed.drop(1).map { it.delay.value })
        assertTrue(displayed.drop(1).all { it.cmWaveSettings.value == null })
        assertTrue(displayed.drop(1).all { it.challengeSourceEventId == 100 })
        assertEquals(
            10104,
            (displayed[1].actions.value.single() as QuestEventActionModel.TriggerEvent).eventId.value,
        )
        assertEquals(
            8,
            (displayed[2].actions.value.single() as QuestEventActionModel.SetSwitchFlag).switchFlag.value,
        )
    }

    @Test
    fun addEvent() = testAsync {
        // Setup.
        val store = components.questEditorStore
        val quest = createQuestModel(floorMappings = listOf(FloorMapping(1, 1, 1, 0)))
        store.setCurrentQuest(quest)
        store.setCurrentArea(quest.areaVariants.value.first().area)
        store.makeMainUndoCurrent()

        val ctrl = disposer.add(EventsController(store, components.playbackVisualizationStore))

        // Add an event.
        ctrl.addEvent()

        assertEquals(1, quest.events.value.size)

        // Undo.
        assertTrue(store.canUndo.value)
        assertFalse(store.canRedo.value)

        store.undo()

        assertTrue(quest.events.value.isEmpty())

        // Redo.
        assertFalse(store.canUndo.value)
        assertTrue(store.canRedo.value)

        store.redo()

        assertEquals(1, quest.events.value.size)
        assertTrue(store.canUndo.value)
        assertFalse(store.canRedo.value)
    }

    @Test
    fun addAction() = testAsync {
        // Setup.
        val store = components.questEditorStore
        val quest = createQuestModel(floorMappings = listOf(FloorMapping(1, 1, 1, 0)))
        store.setCurrentQuest(quest)
        store.setCurrentArea(quest.areaVariants.value.first().area)
        store.makeMainUndoCurrent()

        val ctrl = disposer.add(EventsController(store, components.playbackVisualizationStore))

        // Add an event and an action.
        ctrl.addEvent()
        val event = ctrl.events.value.first()
        ctrl.addAction(event, QuestEventActionModel.SetSwitchFlag.SHORT_NAME)

        // Undo.
        assertTrue(store.canUndo.value)
        assertFalse(store.canRedo.value)

        store.undo()

        assertTrue(event.actions.value.isEmpty())

        // Redo.
        assertTrue(store.canUndo.value) // Can still undo event creation at this point.
        assertTrue(store.canRedo.value)

        store.redo()

        assertEquals(1, event.actions.value.size)
    }

    @Test
    fun addAction_inserts_before_a_trailing_terminal_action() = testAsync {
        val stop = QuestEventActionModel.Preserved(DatEventAction.ConstructEnemiesStop(1, 2))
        val first = QuestEventActionModel.SetSwitchFlag(1)
        val event = QuestEventModel(
            id = 1, floorId = 0, roomId = 1, waveId = 1, delay = 0, unknown = 0,
            actions = mutableListOf(first, stop),
        )
        val quest = createQuestModel(events = listOf(event))
        val store = components.questEditorStore
        store.setCurrentQuest(quest)
        store.setCurrentArea(quest.areaVariants.value.first().area)
        store.makeMainUndoCurrent()
        val ctrl = disposer.add(EventsController(store, components.playbackVisualizationStore))

        ctrl.addAction(event, QuestEventActionModel.ClearSwitchFlag.SHORT_NAME)

        var actions = event.actions.value
        assertEquals(3, actions.size)
        assertSame(first, actions[0])
        assertTrue(actions[1] is QuestEventActionModel.ClearSwitchFlag)
        assertSame(stop, actions[2])

        store.undo()
        assertEquals(listOf(first, stop), event.actions.value)

        store.redo()
        actions = event.actions.value
        assertTrue(actions[1] is QuestEventActionModel.ClearSwitchFlag)
        assertSame(stop, actions[2])

        // An Unrecognized action is terminal too.
        val unknown = QuestEventActionModel.Preserved(
            DatEventAction.Unrecognized(byteArrayOf(0x7F, 1)),
        )
        event.removeAction(stop)
        event.addAction(unknown)
        event.addAction(QuestEventActionModel.TriggerEvent(2))
        assertSame(unknown, event.actions.value.last())
    }

    @Test
    fun canGoToEvent() = testAsync {
        // Setup.
        val store = components.questEditorStore
        // Quest with two events, the first event triggers the second event.
        val quest = createQuestModel(
            floorMappings = listOf(FloorMapping(1, 1, 1, 0)),
            events = listOf(
                QuestEventModel(
                    id = 100,
                    floorId = 1,
                    roomId = 11,
                    waveId = 1,
                    delay = 50,
                    unknown = 0,
                    actions = mutableListOf(QuestEventActionModel.TriggerEvent(101)),
                ),
                QuestEventModel(
                    id = 101,
                    floorId = 1,
                    roomId = 11,
                    waveId = 2,
                    delay = 50,
                    unknown = 0,
                    actions = mutableListOf(QuestEventActionModel.SetSwitchFlag(7)),
                ),
            ),
        )
        store.setCurrentQuest(quest)
        store.setCurrentArea(quest.areaVariants.value.first().area)

        val ctrl = disposer.add(EventsController(store, components.playbackVisualizationStore))

        val canGoToEvent = ctrl.canGoToEvent(
            (ctrl.events[0].actions[0] as QuestEventActionModel.TriggerEvent).eventId
        )

        assertEquals(true, canGoToEvent.value)

        // Let event 100 point to nonexistent event 102.
        ctrl.setActionEventId(
            ctrl.events[0],
            ctrl.events[0].actions[0] as QuestEventActionModel.TriggerEvent,
            102,
        )

        assertEquals(false, canGoToEvent.value)

        // Add event 102.
        ctrl.selectEvent(null) // Deselect so the next event will be added at the end of the list.
        ctrl.addEvent()
        ctrl.setId(ctrl.events.value.last(), 102)

        assertEquals(true, canGoToEvent.value)

        // Remove event 102.
        ctrl.removeEvent(ctrl.events.value.last())

        assertEquals(false, canGoToEvent.value)
    }

    @Test
    fun playback_highlights_objects_for_action_08_and_enemies_for_actions_09_and_0d() = testAsync {
        val objects = QuestEventModel(
            id = 1, floorId = 0, roomId = 1, waveId = 1, delay = 0, unknown = 0,
            actions = mutableListOf(QuestEventActionModel.ConstructObjects(room = 3, group = 7)),
        )
        val enemies = QuestEventModel(
            id = 2, floorId = 0, roomId = 1, waveId = 2, delay = 0, unknown = 0,
            actions = mutableListOf(
                QuestEventActionModel.Preserved(DatEventAction.ConstructEnemies(5, 2)),
                QuestEventActionModel.Preserved(DatEventAction.ConstructEnemiesStop(6, 3)),
            ),
        )
        val quest = createQuestModel(events = listOf(objects, enemies))
        val store = components.questEditorStore
        store.setCurrentQuest(quest)
        store.setCurrentArea(quest.areaVariants.value.first().area)
        val playback = components.playbackVisualizationStore
        val ctrl = disposer.add(EventsController(store, playback))

        ctrl.selectEvent(objects)
        assertEquals(setOf(3), playback.playbackObjectRoomIds.value)
        assertEquals(emptySet(), playback.playbackSpawnRoomIds.value)

        ctrl.selectEvent(enemies)
        assertEquals(emptySet(), playback.playbackObjectRoomIds.value)
        assertEquals(setOf(5, 6), playback.playbackSpawnRoomIds.value)
    }
}
