package world.phantasmal.web.questEditor.rendering.input.state

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.KeyboardEvent
import org.w3c.dom.events.KeyboardEventInit
import org.w3c.dom.pointerevents.PointerEvent
import org.w3c.dom.pointerevents.PointerEventInit
import world.phantasmal.psolib.fileFormats.quest.NpcType
import world.phantasmal.psolib.fileFormats.quest.QuestNpc
import world.phantasmal.psolib.fileFormats.quest.Version
import world.phantasmal.web.core.rendering.OrbitalCameraInputManager
import world.phantasmal.web.externals.three.Mesh
import world.phantasmal.web.externals.three.MeshBasicMaterial
import world.phantasmal.web.externals.three.PerspectiveCamera
import world.phantasmal.web.externals.three.PlaneGeometry
import world.phantasmal.web.externals.three.Vector2
import world.phantasmal.web.externals.three.Vector3
import world.phantasmal.web.questEditor.rendering.QuestRenderContext
import world.phantasmal.web.questEditor.rendering.input.PointerDownEvt
import world.phantasmal.web.questEditor.rendering.input.PointerUpEvt
import world.phantasmal.web.questEditor.rendering.input.QuestInputManager
import world.phantasmal.web.test.WebTestContext
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestModel
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class CreationStateTests : WebTestSuite {
    private fun createFlatGroundMesh(): Mesh =
        Mesh(
            PlaneGeometry(2000.0, 2000.0).apply { asDynamic().rotateX(-PI / 2.0) },
            MeshBasicMaterial(),
        ).apply {
            updateMatrixWorld(force = true)
        }

    private suspend fun WebTestContext.placeRagRappyAndForceRare(version: Version): NpcType {
        val store = components.questEditorStore
        val uiStore = components.questEditorUiStore
        val quest = createQuestModel(version = version)
        store.setCurrentQuest(quest)
        store.setCurrentArea(quest.areaVariants.value.first().area)

        val canvas = document.createElement("canvas") as HTMLCanvasElement
        val camera = PerspectiveCamera(45.0, 1.0, 1.0, 2000.0)
        val renderContext = disposer.add(QuestRenderContext(canvas, camera))
        val cameraInputManager = disposer.add(
            OrbitalCameraInputManager(canvas, camera, Vector3(0.0, 400.0, 400.0), false)
        )
        val ctx = StateContext(
            store,
            uiStore,
            renderContext,
            cameraInputManager,
            onNavigateToScriptLabel = {},
            onActivateEventsWidget = {},
        )
        val model = createQuestEntity(
            ctx,
            NpcType.RagRappy,
            quest,
            quest.areaVariants.value.first().area,
        )
        assertEquals(version, (model.entity as QuestNpc).version)
        // Force rare (param6) = 2: nonzero is rare outside Blue Burst, but only bit 0 counts on BB.
        (model.entity as QuestNpc).skin = 2
        return model.type as NpcType
    }

    @Test
    fun placed_npc_uses_gc_rappy_rare_rule_in_gc_quest() = testAsync {
        assertEquals(NpcType.AlRappy, placeRagRappyAndForceRare(Version.GC_V3))
    }

    @Test
    fun placed_npc_uses_bb_rappy_rare_rule_in_bb_quest() = testAsync {
        assertEquals(NpcType.RagRappy, placeRagRappyAndForceRare(Version.BB_V4))
    }

    @Test
    fun single_selected_logical_floor_is_used_for_new_entities() {
        assertEquals(
            expected = 16,
            actual = creationFloorId(currentFloorIds = setOf(16), mapAreaId = 17),
        )
    }

    @Test
    fun missing_or_ambiguous_floor_selection_falls_back_to_map_area() {
        val selections = listOf<Set<Int>?>(
            null,
            emptySet(),
            setOf(16, 17),
        )

        selections.forEach { selection ->
            assertEquals(
                expected = 5,
                actual = creationFloorId(currentFloorIds = selection, mapAreaId = 5),
                message = "Selection $selection should not identify one logical floor.",
            )
        }
    }

    @Test
    fun continuous_click_placement_adds_multiple_npcs_and_supports_undo() = testAsync {
        val store = components.questEditorStore
        val uiStore = components.questEditorUiStore
        val quest = createQuestModel()
        store.setCurrentQuest(quest)
        store.setCurrentArea(quest.areaVariants.value.first().area)

        val canvas = document.createElement("canvas") as HTMLCanvasElement
        val camera = PerspectiveCamera(45.0, 1.0, 1.0, 2000.0)
        val renderContext = disposer.add(QuestRenderContext(canvas, camera))
        renderContext.collisionGeometry = createFlatGroundMesh()
        val cameraInputManager = disposer.add(
            OrbitalCameraInputManager(
                canvas,
                camera,
                position = Vector3(0.0, 400.0, 400.0),
                screenSpacePanning = false,
            )
        )
        camera.updateMatrixWorld(force = true)
        val ctx = StateContext(
            store,
            uiStore,
            renderContext,
            cameraInputManager,
            onNavigateToScriptLabel = {},
            onActivateEventsWidget = {},
        )
        val state = IdleState(ctx, entityManipulationEnabled = true)

        uiStore.setPlacementEntityType(NpcType.Booma)

        val clickPoints = listOf(
            Vector2(-0.2, 0.0),
            Vector2(0.0, 0.0),
            Vector2(0.2, 0.0),
        )
        for (pt in clickPoints) {
            state.processEvent(PointerDownEvt(1, ctrlKey = false, shiftKey = false, pt, false))
            state.processEvent(PointerUpEvt(0, ctrlKey = false, shiftKey = false, pt, false, 0.0))
        }

        assertEquals(3, quest.npcs.value.size)
        assertEquals(listOf(NpcType.Booma, NpcType.Booma, NpcType.Booma), quest.npcs.value.map { it.type })
        assertSame(quest.npcs.value.last(), store.selectedEntity.value)
        assertEquals(NpcType.Booma, uiStore.placementEntityType.value)

        store.undo()
        assertEquals(2, quest.npcs.value.size)
        store.undo()
        assertEquals(1, quest.npcs.value.size)
    }

    @Test
    fun clicking_off_ground_in_placement_mode_does_not_place_entity() = testAsync {
        val store = components.questEditorStore
        val uiStore = components.questEditorUiStore
        val quest = createQuestModel()
        store.setCurrentQuest(quest)
        store.setCurrentArea(quest.areaVariants.value.first().area)

        val canvas = document.createElement("canvas") as HTMLCanvasElement
        val camera = PerspectiveCamera(45.0, 1.0, 1.0, 2000.0)
        val renderContext = disposer.add(QuestRenderContext(canvas, camera))
        // No collision geometry loaded -> pickGround returns null.
        val cameraInputManager = disposer.add(
            OrbitalCameraInputManager(
                canvas,
                camera,
                position = Vector3(0.0, 400.0, 400.0),
                screenSpacePanning = false,
            )
        )
        camera.updateMatrixWorld(force = true)
        val ctx = StateContext(
            store,
            uiStore,
            renderContext,
            cameraInputManager,
            onNavigateToScriptLabel = {},
            onActivateEventsWidget = {},
        )
        val state = IdleState(ctx, entityManipulationEnabled = true)

        uiStore.setPlacementEntityType(NpcType.Booma)

        val pt = Vector2(0.0, 0.0)
        state.processEvent(PointerDownEvt(1, ctrlKey = false, shiftKey = false, pt, false))
        state.processEvent(PointerUpEvt(0, ctrlKey = false, shiftKey = false, pt, false, 0.0))

        assertEquals(0, quest.npcs.value.size)
        assertEquals(NpcType.Booma, uiStore.placementEntityType.value)
    }

    @Test
    fun dragging_or_ctrl_click_in_placement_mode_does_not_place_entity() = testAsync {
        val store = components.questEditorStore
        val uiStore = components.questEditorUiStore
        val quest = createQuestModel()
        store.setCurrentQuest(quest)
        store.setCurrentArea(quest.areaVariants.value.first().area)

        val canvas = document.createElement("canvas") as HTMLCanvasElement
        val camera = PerspectiveCamera(45.0, 1.0, 1.0, 2000.0)
        val renderContext = disposer.add(QuestRenderContext(canvas, camera))
        renderContext.collisionGeometry = createFlatGroundMesh()
        val cameraInputManager = disposer.add(
            OrbitalCameraInputManager(
                canvas,
                camera,
                position = Vector3(0.0, 400.0, 400.0),
                screenSpacePanning = false,
            )
        )
        camera.updateMatrixWorld(force = true)
        val ctx = StateContext(
            store,
            uiStore,
            renderContext,
            cameraInputManager,
            onNavigateToScriptLabel = {},
            onActivateEventsWidget = {},
        )
        val state = IdleState(ctx, entityManipulationEnabled = true)

        uiStore.setPlacementEntityType(NpcType.Booma)

        val pt = Vector2(0.0, 0.0)
        // Left-drag beyond threshold.
        state.processEvent(PointerDownEvt(1, ctrlKey = false, shiftKey = false, pt, false))
        state.processEvent(PointerUpEvt(0, ctrlKey = false, shiftKey = false, pt, true, 12.0))
        // Ctrl+left-click (forced panning/rotating mode).
        state.processEvent(PointerDownEvt(1, ctrlKey = true, shiftKey = false, pt, false))
        state.processEvent(PointerUpEvt(0, ctrlKey = true, shiftKey = false, pt, false, 0.0))

        assertEquals(0, quest.npcs.value.size)
        assertEquals(NpcType.Booma, uiStore.placementEntityType.value)
    }

    @Test
    fun escape_key_exits_placement_mode_only_outside_editable_inputs() = testAsync {
        val store = components.questEditorStore
        val uiStore = components.questEditorUiStore
        val quest = createQuestModel()
        store.setCurrentQuest(quest)
        store.setCurrentArea(quest.areaVariants.value.first().area)

        val canvas = document.createElement("canvas") as HTMLCanvasElement
        canvas.asDynamic().setPointerCapture = { _: dynamic -> }
        canvas.asDynamic().releasePointerCapture = { _: dynamic -> }
        val camera = PerspectiveCamera(45.0, 1.0, 1.0, 1000.0)
        val renderContext = disposer.add(QuestRenderContext(canvas, camera))
        disposer.add(
            QuestInputManager(
                store,
                uiStore,
                components.viewportStore,
                renderContext,
                onNavigateToScriptLabel = {},
                onActivateEventsWidget = {},
            )
        )

        uiStore.setPlacementEntityType(NpcType.Booma)
        assertEquals("crosshair", canvas.style.cursor)

        // Escape dispatched from inside an <input> or dialog should not exit placement mode.
        val input = document.createElement("input") as HTMLInputElement
        document.body?.appendChild(input)
        try {
            input.dispatchEvent(KeyboardEvent("keydown", KeyboardEventInit(key = "Escape", bubbles = true)))
            assertEquals(NpcType.Booma, uiStore.placementEntityType.value)
            assertEquals("crosshair", canvas.style.cursor)
        } finally {
            input.remove()
        }

        val dialog = document.createElement("div").apply { className = "pw-dialog" }
        document.body?.appendChild(dialog)
        try {
            dialog.dispatchEvent(KeyboardEvent("keydown", KeyboardEventInit(key = "Escape", bubbles = true)))
            assertEquals(NpcType.Booma, uiStore.placementEntityType.value)
            assertEquals("crosshair", canvas.style.cursor)
        } finally {
            dialog.remove()
        }

        // Escape already consumed by an open menu (e.g. FloorSelectWidget calling preventDefault)
        // should not also exit placement mode.
        val consumedEscape = KeyboardEvent("keydown", KeyboardEventInit(key = "Escape", cancelable = true))
        consumedEscape.preventDefault()
        window.dispatchEvent(consumedEscape)
        assertEquals(NpcType.Booma, uiStore.placementEntityType.value)
        assertEquals("crosshair", canvas.style.cursor)

        // Escape dispatched directly on window exits placement mode.
        window.dispatchEvent(KeyboardEvent("keydown", KeyboardEventInit(key = "Escape")))
        assertNull(uiStore.placementEntityType.value)
        assertEquals("", canvas.style.cursor)
    }

    @Test
    fun enabling_quest_editing_after_init_rebuilds_idle_state_for_click_placement() = testAsync {
        val store = components.questEditorStore
        val uiStore = components.questEditorUiStore

        // Initialize QuestInputManager while no quest is loaded (questEditingEnabled == false).
        val canvas = document.createElement("canvas") as HTMLCanvasElement
        canvas.width = 200
        canvas.height = 200
        canvas.asDynamic().setPointerCapture = { _: dynamic -> }
        canvas.asDynamic().releasePointerCapture = { _: dynamic -> }
        canvas.asDynamic().getBoundingClientRect = {
            js("({ left: 0, top: 0, width: 200, height: 200 })")
        }
        val camera = PerspectiveCamera(45.0, 1.0, 1.0, 2000.0)
        val renderContext = disposer.add(QuestRenderContext(canvas, camera))
        renderContext.collisionGeometry = createFlatGroundMesh()
        disposer.add(
            QuestInputManager(
                store,
                uiStore,
                components.viewportStore,
                renderContext,
                onNavigateToScriptLabel = {},
                onActivateEventsWidget = {},
            )
        )
        camera.updateMatrixWorld(force = true)

        // Load quest afterwards so questEditingEnabled transitions false -> true.
        val quest = createQuestModel()
        store.setCurrentQuest(quest)
        store.setCurrentArea(quest.areaVariants.value.first().area)

        uiStore.setPlacementEntityType(NpcType.Booma)

        // Left-click center of canvas -> should place a Booma (IdleState must have refreshed).
        canvas.dispatchEvent(PointerEvent("pointerdown", PointerEventInit(button = 0, buttons = 1, clientX = 100, clientY = 100)))
        window.dispatchEvent(PointerEvent("pointerup", PointerEventInit(button = 0, buttons = 0, clientX = 100, clientY = 100)))

        assertEquals(1, quest.npcs.value.size)
        assertEquals(NpcType.Booma, quest.npcs.value.single().type)
    }

    @Test
    fun right_click_exits_placement_mode_while_right_drag_keeps_it_active() = testAsync {
        val store = components.questEditorStore
        val uiStore = components.questEditorUiStore
        val quest = createQuestModel()
        store.setCurrentQuest(quest)
        store.setCurrentArea(quest.areaVariants.value.first().area)

        val canvas = document.createElement("canvas") as HTMLCanvasElement
        canvas.asDynamic().setPointerCapture = { _: dynamic -> }
        canvas.asDynamic().releasePointerCapture = { _: dynamic -> }
        val camera = PerspectiveCamera(45.0, 1.0, 1.0, 1000.0)
        val renderContext = disposer.add(QuestRenderContext(canvas, camera))
        disposer.add(
            QuestInputManager(
                store,
                uiStore,
                components.viewportStore,
                renderContext,
                onNavigateToScriptLabel = {},
                onActivateEventsWidget = {},
            )
        )

        uiStore.setPlacementEntityType(NpcType.Booma)

        // Right-drag beyond threshold (20px) keeps placement mode active.
        canvas.dispatchEvent(PointerEvent("pointerdown", PointerEventInit(button = 2, buttons = 2, clientX = 100, clientY = 100)))
        window.dispatchEvent(PointerEvent("pointermove", PointerEventInit(button = 2, buttons = 2, clientX = 120, clientY = 100)))
        window.dispatchEvent(PointerEvent("pointerup", PointerEventInit(button = 2, buttons = 0, clientX = 120, clientY = 100)))
        assertEquals(NpcType.Booma, uiStore.placementEntityType.value)

        // Right-click with tiny 2px jitter exits placement mode.
        canvas.dispatchEvent(PointerEvent("pointerdown", PointerEventInit(button = 2, buttons = 2, clientX = 100, clientY = 100)))
        window.dispatchEvent(PointerEvent("pointermove", PointerEventInit(button = 2, buttons = 2, clientX = 102, clientY = 100)))
        window.dispatchEvent(PointerEvent("pointerup", PointerEventInit(button = 2, buttons = 0, clientX = 102, clientY = 100)))
        assertNull(uiStore.placementEntityType.value)
    }

    @Test
    fun changing_area_or_disposing_input_manager_clears_placement_mode() = testAsync {
        val store = components.questEditorStore
        val uiStore = components.questEditorUiStore
        val quest = createQuestModel()
        store.setCurrentQuest(quest)
        store.setCurrentArea(quest.areaVariants.value.first().area)

        val canvas = document.createElement("canvas") as HTMLCanvasElement
        canvas.asDynamic().setPointerCapture = { _: dynamic -> }
        canvas.asDynamic().releasePointerCapture = { _: dynamic -> }
        val camera = PerspectiveCamera(45.0, 1.0, 1.0, 1000.0)
        val renderContext = disposer.add(QuestRenderContext(canvas, camera))
        val inputManager = QuestInputManager(
            store,
            uiStore,
            components.viewportStore,
            renderContext,
            onNavigateToScriptLabel = {},
            onActivateEventsWidget = {},
        )

        uiStore.setPlacementEntityType(NpcType.Booma)
        inputManager.dispose()
        assertNull(uiStore.placementEntityType.value)
        assertEquals("", canvas.style.cursor)
    }
}
