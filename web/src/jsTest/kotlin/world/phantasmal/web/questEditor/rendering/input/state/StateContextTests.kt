package world.phantasmal.web.questEditor.rendering.input.state

import kotlinx.browser.document
import org.w3c.dom.HTMLCanvasElement
import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.asm.dataFlowAnalysis.ParticleInteractionEvent
import world.phantasmal.psolib.asm.dataFlowAnalysis.ParticleSpawn
import world.phantasmal.psolib.asm.dataFlowAnalysis.ParticleSpawnOpcode
import world.phantasmal.psolib.asm.dataFlowAnalysis.ParticleSpawnOrigin
import world.phantasmal.psolib.asm.dataFlowAnalysis.ParticleSpawnSource
import world.phantasmal.psolib.fileFormats.quest.NpcType
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.psolib.fileFormats.quest.QuestNpc
import world.phantasmal.psolib.asm.dataFlowAnalysis.ScriptNpcCreationOpcode
import world.phantasmal.psolib.asm.dataFlowAnalysis.ScriptNpcSpawn
import world.phantasmal.web.core.rendering.OrbitalCameraInputManager
import world.phantasmal.web.externals.three.InstancedMesh
import world.phantasmal.web.externals.three.Mesh
import world.phantasmal.web.externals.three.MeshBasicMaterial
import world.phantasmal.web.externals.three.PerspectiveCamera
import world.phantasmal.web.externals.three.SphereGeometry
import world.phantasmal.web.externals.three.Vector2
import world.phantasmal.web.externals.three.Vector3
import world.phantasmal.web.questEditor.models.QuestEventModel
import world.phantasmal.web.questEditor.models.QuestNpcModel
import world.phantasmal.web.questEditor.controllers.EventsController
import world.phantasmal.web.questEditor.rendering.EntityInstanceContainer
import world.phantasmal.web.questEditor.rendering.QuestRenderContext
import world.phantasmal.web.questEditor.rendering.input.PointerDownEvt
import world.phantasmal.web.questEditor.rendering.input.PointerUpEvt
import world.phantasmal.web.questEditor.rendering.input.KeyboardEvt
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.WebTestContext
import world.phantasmal.web.test.createQuestModel
import world.phantasmal.web.test.createQuestNpcModel
import world.phantasmal.web.test.createQuestObjectModel
import world.phantasmal.web.questEditor.widgets.EventWidget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StateContextTests : WebTestSuite {
    @Test
    fun viewport_enemy_activates_events_and_scrolls_to_its_matching_card() = testAsync {
        val store = components.questEditorStore
        val enemy = createQuestNpcModel(NpcType.Booma, Episode.I).apply {
            setRoomId(7)
            setWaveId(4)
        }
        val event = event(roomId = 7, waveId = 4)
        store.setCurrentQuest(createQuestModel(npcs = listOf(enemy), events = listOf(event)))
        val eventsController = disposer.add(
            EventsController(store, components.playbackVisualizationStore),
        )
        var scrollCount = 0
        val eventWidget = disposer.add(EventWidget(eventsController, event))
        eventWidget.element.asDynamic().scrollIntoView = { _: dynamic -> scrollCount++ }
        var activationCount = 0
        val context = createStateContext(onActivateEventsWidget = { activationCount++ })

        context.selectViewportEntity(enemy)

        assertEquals(1, activationCount)
        assertEquals(event, store.selectedEvent.value)
        assertEquals(1, scrollCount)
    }

    @Test
    fun viewport_enemy_activates_events_before_selecting_its_matching_event() = testAsync {
        val store = components.questEditorStore
        val enemy = createQuestNpcModel(NpcType.Booma, Episode.I).apply {
            setRoomId(7)
            setWaveId(4)
        }
        val event = event(roomId = 7, waveId = 4)
        store.setCurrentQuest(createQuestModel(npcs = listOf(enemy), events = listOf(event)))
        var activationCount = 0
        val context = createStateContext(onActivateEventsWidget = {
            assertNull(store.selectedEvent.value)
            activationCount++
        })

        context.selectViewportEntity(enemy)

        assertEquals(1, activationCount)
        assertEquals(event, store.selectedEvent.value)
    }

    @Test
    fun viewport_entities_without_a_matching_event_do_not_activate_events() = testAsync {
        val store = components.questEditorStore
        val enemy = createQuestNpcModel(NpcType.Booma, Episode.I).apply {
            setRoomId(8)
            setWaveId(4)
        }
        val objectModel = createQuestObjectModel(ObjectType.PlayerSet)
        store.setCurrentQuest(createQuestModel(
            npcs = listOf(enemy),
            objects = listOf(objectModel),
            events = listOf(event(roomId = 7, waveId = 4)),
        ))
        var activationCount = 0
        val context = createStateContext(onActivateEventsWidget = { activationCount++ })

        context.selectViewportEntity(enemy)
        context.selectViewportEntity(objectModel)

        assertEquals(0, activationCount)
        assertEquals(objectModel, store.selectedEntity.value)
        assertNull(store.selectedEvent.value)
        assertEquals(emptySet(), store.selectedEvents.value)
    }

    @Test
    fun clicking_a_particle_navigates_to_its_primary_script_label() = testAsync {
        var navigatedLabel: Int? = null
        val context = createStateContext(onNavigateToScriptLabel = { navigatedLabel = it })
        val particle = ParticleSpawn(
            origin = ParticleSpawnOrigin.WorldPosition(0, 0, 0),
            particleId = 349,
            lifetimeFrames = 30,
            source = ParticleSpawnSource.Opcode(ParticleSpawnOpcode.ParticleV3),
            hasExtendedDrawRange = false,
            interactionEvents = setOf(
                ParticleInteractionEvent(302, ParticleInteractionEvent.Kind.Talk),
                ParticleInteractionEvent(217, ParticleInteractionEvent.Kind.Talk),
            ),
        )
        val marker = Mesh(SphereGeometry(1.0), MeshBasicMaterial()).apply {
            userData = particle
        }
        context.renderContext.particleMarkers.add(marker)
        context.renderContext.particleMarkers.updateMatrixWorld(true)
        val state = IdleState(context, entityManipulationEnabled = true)
        val pointer = Vector2(0.0, 0.0)

        state.processEvent(PointerDownEvt(1, false, false, pointer, false))
        state.processEvent(PointerUpEvt(0, false, false, pointer, false))

        assertEquals(217, navigatedLabel)
    }

    @Test
    fun nearest_script_npc_is_selectable_but_does_not_enter_manipulation_state() = testAsync {
        val editableNpc = createQuestNpcModel(NpcType.NpcHUmar, Episode.I).apply {
            setWorldPosition(Vector3(0.0, 0.0, 0.0))
        }
        val scriptNpc = QuestNpcModel(
            QuestNpc(NpcType.NpcHUmar, Episode.I, floorId = 0, wave = 0),
            waveId = 0,
            components.npcPlacementPolicy,
            scriptSpawn = ScriptNpcSpawn(
                opcode = ScriptNpcCreationOpcode.NpcCrp,
                x = 0,
                y = 0,
                z = 3,
                angle = 0,
                templateIndex = 0,
                executionFloorIds = setOf(0),
            ),
        ).apply {
            setWorldPosition(Vector3(0.0, 0.0, 3.0))
        }
        components.questEditorStore.setCurrentQuest(createQuestModel(npcs = listOf(editableNpc)))
        val context = createStateContext()
        val mesh = InstancedMesh(SphereGeometry(1.0), MeshBasicMaterial(), 2).apply {
            count = 0
        }
        val container = disposer.add(EntityInstanceContainer(mesh) {})
        container.addInstance(editableNpc)
        container.addInstance(scriptNpc)
        context.renderContext.entities.add(mesh)
        context.renderContext.entities.updateMatrixWorld(true)
        val state = IdleState(context, entityManipulationEnabled = true)

        val nextState = state.processEvent(
            PointerDownEvt(1, false, false, Vector2(0.0, 0.0), false)
        )

        assertEquals(state, nextState)
        assertEquals(scriptNpc, components.questEditorStore.selectedEntity.value)

        val afterDelete = state.processEvent(KeyboardEvt("Delete"))

        assertEquals(state, afterDelete)
        assertEquals(scriptNpc, components.questEditorStore.selectedEntity.value)
    }

    @Test
    fun right_drag_rotates_entities_with_a_rotation_but_not_a_count_down_object() = testAsync {
        for ((type, rotates) in listOf(ObjectType.EventCollision to true, ObjectType.CountDownObject to false)) {
            val obj = createQuestObjectModel(type).apply {
                setWorldPosition(Vector3(0.0, 0.0, 0.0))
            }
            components.questEditorStore.setCurrentQuest(createQuestModel(objects = listOf(obj)))
            val context = createStateContext()
            val mesh = InstancedMesh(SphereGeometry(1.0), MeshBasicMaterial(), 1).apply {
                count = 0
            }
            val container = disposer.add(EntityInstanceContainer(mesh) {})
            container.addInstance(obj)
            context.renderContext.entities.add(mesh)
            context.renderContext.entities.updateMatrixWorld(true)
            val state = IdleState(context, entityManipulationEnabled = true)

            val next = state.processEvent(PointerDownEvt(2, false, false, Vector2(0.0, 0.0), false))

            assertEquals(obj, components.questEditorStore.selectedEntity.value, "$type selected")
            assertEquals(rotates, next is RotationState, "$type rotation state")
        }
    }

    private fun WebTestContext.createStateContext(
        onNavigateToScriptLabel: (Int) -> Unit = {},
        onActivateEventsWidget: () -> Unit = {},
    ): StateContext {
        val canvas = document.createElement("canvas") as HTMLCanvasElement
        val camera = PerspectiveCamera(60.0, 1.0, 0.1, 1000.0).apply {
            position.set(0.0, 0.0, 10.0)
            lookAt(Vector3(0.0, 0.0, 0.0))
            updateProjectionMatrix()
            updateMatrixWorld(true)
        }
        val renderContext = disposer.add(QuestRenderContext(canvas, camera))
        val cameraInputManager = disposer.add(OrbitalCameraInputManager(
            canvas = canvas,
            camera = camera,
            position = Vector3(0.0, 0.0, 10.0),
            screenSpacePanning = false,
        ))
        return StateContext(
            questEditorStore = components.questEditorStore,
            questEditorUiStore = components.questEditorUiStore,
            renderContext = renderContext,
            cameraInputManager = cameraInputManager,
            onNavigateToScriptLabel = onNavigateToScriptLabel,
            onActivateEventsWidget = onActivateEventsWidget,
        )
    }

    private fun event(roomId: Int, waveId: Int): QuestEventModel = QuestEventModel(
        id = 100,
        floorId = 0,
        roomId = roomId,
        waveId = waveId,
        delay = 0,
        unknown = 0,
        actions = mutableListOf(),
    )
}
