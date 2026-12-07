package world.phantasmal.web.questEditor.widgets

import org.w3c.dom.HTMLElement
import org.w3c.dom.asList
import world.phantasmal.core.Success
import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.asm.assemble
import world.phantasmal.psolib.asm.dataFlowAnalysis.ScriptNpcCreationOpcode
import world.phantasmal.psolib.asm.dataFlowAnalysis.ScriptNpcInteraction
import world.phantasmal.psolib.asm.dataFlowAnalysis.ScriptNpcInteractionKind
import world.phantasmal.psolib.asm.dataFlowAnalysis.ScriptNpcSpawn
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.psolib.fileFormats.quest.NpcType
import world.phantasmal.psolib.fileFormats.quest.QuestNpc
import world.phantasmal.psolib.fileFormats.quest.Version
import world.phantasmal.web.questEditor.controllers.EntityInfoController
import world.phantasmal.web.questEditor.controllers.EntityInfoPropModel
import world.phantasmal.web.questEditor.controllers.EventsController
import world.phantasmal.web.questEditor.models.QuestEventModel
import world.phantasmal.web.questEditor.models.QuestNpcModel
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestModel
import world.phantasmal.web.test.createQuestNpcModel
import world.phantasmal.web.test.createQuestObjectModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class EntityInfoWidgetTests : WebTestSuite {
    @Test
    fun legacy_object_already_in_a_newer_quest_remains_editable() = testAsync {
        val obj = createQuestObjectModel(ObjectType.Battery)
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(version = Version.BB_V4, objects = listOf(obj)))
        store.setSelectedEntity(obj)
        val controller = disposer.add(EntityInfoController(
            components.areaStore, store, components.questEditorUiStore, components.asmStore,
        ))
        val model = controller.props.value.filterIsInstance<EntityInfoPropModel.F32>()
            .single { it.label == "Model:" }
        model.setValue(1.0)
        assertEquals(1f, obj.entity.data.getFloat(40))
    }

    @Test
    fun integer_angle_parameters_replace_only_their_rotation_rows() = testAsync {
        val store = components.questEditorStore
        val controller = disposer.add(EntityInfoController(
            components.areaStore, store, components.questEditorUiStore, components.asmStore,
        ))
        val widget = disposer.add(EntityInfoWidget(controller))
        for ((id, hidden, labels) in listOf(
            Triple(36, listOf(true, false, false), listOf("Effect subtype:")),
            Triple(38, listOf(true, true, false), listOf("Trigger action:", "Chat match mode:")),
            Triple(340, listOf(false, false, true), listOf("Alternate effect:")),
        )) {
            val obj = createQuestObjectModel(ObjectType.VALUES.single { it.typeId?.toInt() == id })
            store.setCurrentQuest(createQuestModel(objects = listOf(obj)))
            store.setSelectedEntity(obj)
            val header = widget.element.querySelectorAll("th").asList()
                .single { it.textContent == "Rotation:" }.parentElement as HTMLElement
            val rows = generateSequence(header.nextElementSibling) { it.nextElementSibling }
                .take(3).map { (it as HTMLElement).hidden }.toList()
            assertEquals(hidden, rows, "object $id")
            for (label in labels) {
                assertTrue(controller.props.value.any { it is EntityInfoPropModel.I32 && it.label == label }, label)
                assertEquals(1, widget.element.querySelectorAll("th").asList().count { it.textContent == label }, label)
            }
        }
    }
    @Test
    fun event_id_button_activates_events_and_scrolls_to_the_exact_event_card() = testAsync {
        val objectModel = createQuestObjectModel(ObjectType.EventCollision)
        val event = QuestEventModel(100, 0, 7, 4, 0, 0, mutableListOf())
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(objects = listOf(objectModel), events = listOf(event)))
        store.setSelectedEntity(objectModel)
        var activationCount = 0
        val entityController = disposer.add(EntityInfoController(
            components.areaStore,
            store,
            components.questEditorUiStore,
            components.asmStore,
            onActivateEventsWidget = {
                assertTrue(store.selectedEvent.value == null)
                activationCount++
            },
        ))
        entityController.props.value
            .filterIsInstance<EntityInfoPropModel.I32>()
            .single { it.showGoToEvent }
            .setValue(100)
        val eventsController = disposer.add(
            EventsController(store, components.playbackVisualizationStore),
        )
        var scrollCount = 0
        val eventWidget = disposer.add(EventWidget(eventsController, event))
        eventWidget.element.asDynamic().scrollIntoView = { _: dynamic -> scrollCount++ }
        val entityWidget = disposer.add(EntityInfoWidget(entityController))
        val button = assertNotNull(
            entityWidget.element.querySelector("[title='Go to event']") as? HTMLElement,
        )

        button.click()

        assertEquals(1, activationCount)
        assertEquals(event, store.selectedEvent.value)
        assertEquals(1, scrollCount)
    }

    @Test
    fun rotation_rows_are_hidden_for_entities_without_a_rotation() = testAsync {
        val store = components.questEditorStore
        val controller = disposer.add(EntityInfoController(
            components.areaStore,
            store,
            components.questEditorUiStore,
            components.asmStore,
        ))
        val widget = disposer.add(EntityInfoWidget(controller))
        fun rotationRowsHidden(): List<Boolean> {
            val headers = widget.element.querySelectorAll("th").asList()
                .filter { it.textContent == "Rotation:" }
            val header = headers.single().parentElement as HTMLElement
            val rows = generateSequence(header.nextElementSibling) { it.nextElementSibling }
                .take(3).map { it as HTMLElement }.toList()
            return (listOf(header) + rows).map { it.hidden }
        }

        val rotating = createQuestObjectModel(ObjectType.EventCollision)
        store.setCurrentQuest(createQuestModel(objects = listOf(rotating)))
        store.setSelectedEntity(rotating)
        assertEquals(listOf(false, false, false, false), rotationRowsHidden())

        val countDown = createQuestObjectModel(ObjectType.CountDownObject)
        store.setCurrentQuest(createQuestModel(objects = listOf(countDown)))
        store.setSelectedEntity(countDown)
        assertEquals(listOf(true, true, true, true), rotationRowsHidden())
    }

    @Test
    fun object_info_labels_the_dat_fields_group_room_and_explains_group() = testAsync {
        val obj = createQuestObjectModel(ObjectType.EventCollision)
        obj.entity.group = 3
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(objects = listOf(obj)))
        store.setSelectedEntity(obj)
        val controller = disposer.add(EntityInfoController(
            components.areaStore,
            store,
            components.questEditorUiStore,
            components.asmStore,
        ))
        val widget = disposer.add(EntityInfoWidget(controller))
        val text = widget.element.textContent ?: ""

        assertTrue("Group:" in text)
        assertTrue("Room:" in text)
        assertFalse("Section:" in text, "text: $text")
        assertFalse("Appear Flag" in text)
        assertEquals("3", controller.group.value)
        val tooltip = assertNotNull(
            widget.element.querySelector("th[title^='0 = constructed when the floor loads']"),
        )
        assertEquals(
            "0 = constructed when the floor loads; non-zero = constructed by the " +
                "\"Construct objects\" event action or the unhide_obj script opcode for this " +
                "room + group",
            tooltip.getAttribute("title"),
        )
    }

    @Test
    fun enemy_box_offers_go_to_event_and_explains_its_event_id() = testAsync {
        val box = createQuestObjectModel(ObjectType.EnemyTypeBoxBlue)
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(objects = listOf(box)))
        store.setSelectedEntity(box)
        val entityController = disposer.add(EntityInfoController(
            components.areaStore,
            store,
            components.questEditorUiStore,
            components.asmStore,
            onActivateEventsWidget = {},
        ))
        val entityWidget = disposer.add(EntityInfoWidget(entityController))

        assertNotNull(entityWidget.element.querySelector("[title='Go to event']"))
        val label = assertNotNull(
            entityWidget.element.querySelectorAll("th").asList()
                .map { it as HTMLElement }
                .singleOrNull { it.textContent == "Event ID:" },
        )
        assertEquals("The wave event triggered when the box is opened.", label.title)
    }

    @Test
    fun npc_script_navigation_activates_the_editor_and_navigates_to_the_label() = testAsync {
        val bytecode = assemble(listOf("0:", "ret", "310:", "ret"), Version.BB_V4)
        assertTrue(bytecode is Success)
        val npc = createQuestNpcModel(
            world.phantasmal.psolib.fileFormats.quest.NpcType.Principal,
            Episode.I,
        )
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(npcs = listOf(npc), bytecodeIr = bytecode.value))
        store.setSelectedEntity(npc)
        var activationCount = 0
        val controller = disposer.add(EntityInfoController(
            components.areaStore,
            store,
            components.questEditorUiStore,
            components.asmStore,
            onActivateAsmEditor = { activationCount++ },
        ))
        val scriptProp = controller.props.value
            .filterIsInstance<EntityInfoPropModel.F32>()
            .single { it.isScriptLabel }
        scriptProp.setValue(310.0001220703125)
        val widget = disposer.add(EntityInfoWidget(controller))
        val button = assertNotNull(
            widget.element.querySelector("[title='Go to script label']") as? HTMLElement,
        )

        button.click()

        assertEquals(1, activationCount)
        val range = assertNotNull(components.asmStore.takePendingGoToLabelRange())
        assertTrue(range.startLineNo > 1, "Expected label 310, not the first script line: $range")
        assertTrue("Click to open script" !in (widget.element.textContent ?: ""))
    }

    @Test
    fun npc_label_missing_from_the_quest_script_does_not_open_the_script_at_line_one() = testAsync {
        val bytecode = assemble(listOf("0:", "ret"), Version.BB_V4)
        assertTrue(bytecode is Success)
        val npc = createQuestNpcModel(NpcType.MaleFat, Episode.I)
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(npcs = listOf(npc), bytecodeIr = bytecode.value))
        store.setSelectedEntity(npc)
        var activationCount = 0
        val controller = disposer.add(EntityInfoController(
            components.areaStore,
            store,
            components.questEditorUiStore,
            components.asmStore,
            onActivateAsmEditor = { activationCount++ },
        ))
        val scriptProp = controller.props.value
            .filterIsInstance<EntityInfoPropModel.F32>()
            .single { it.isScriptLabel }
        scriptProp.setValue(310.0)
        val widget = disposer.add(EntityInfoWidget(controller))
        val button = assertNotNull(
            widget.element.querySelector("button[title='Go to script label']") as? HTMLElement,
        )

        assertTrue(scriptProp.canGoToScriptLabel.value)
        assertFalse(button.hasAttribute("disabled"))
        button.click()

        assertEquals(0, activationCount)
        assertEquals(null, components.asmStore.takePendingGoToLabelRange())
    }

    @Test
    fun script_npc_metadata_and_interaction_navigation_are_rendered() = testAsync {
        val bytecode = assemble(listOf("320:", "ret"), Version.BB_V4)
        assertTrue(bytecode is Success)
        val npc = QuestNpcModel(
            QuestNpc(NpcType.NpcRAmar, Episode.I, floorId = 0, wave = 0),
            waveId = 0,
            components.npcPlacementPolicy,
            scriptSpawn = ScriptNpcSpawn(
                opcode = ScriptNpcCreationOpcode.NpcCrptalk,
                x = 113,
                y = 0,
                z = 64,
                angle = 60,
                templateIndex = 27,
                executionFloorIds = setOf(0),
                interactions = setOf(
                    ScriptNpcInteraction(320, ScriptNpcInteractionKind.Target),
                ),
            ),
        )
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(bytecodeIr = bytecode.value))
        store.setSelectedEntity(npc)
        var activationCount = 0
        val controller = disposer.add(EntityInfoController(
            components.areaStore,
            store,
            components.questEditorUiStore,
            components.asmStore,
            onActivateAsmEditor = { activationCount++ },
        ))
        val widget = disposer.add(EntityInfoWidget(controller))
        val text = widget.element.textContent ?: ""

        assertTrue("npc_crptalk_v3 (0x7D)" in text)
        assertTrue("NPC (Script)" in text)
        assertTrue("DACCI (27)" in text)
        assertTrue("Target 0x140" in text)
        assertTrue("Wave number:" in text)
        assertTrue("Script label:" in text)
        val button = assertNotNull(
            widget.element.querySelector("[title='Go to script label']") as? HTMLElement,
        )

        button.click()

        assertEquals(1, activationCount)
        assertNotNull(components.asmStore.takePendingGoToLabelRange())
    }

    @Test
    fun script_navigation_button_activates_the_editor_and_navigates_to_the_label() = testAsync {
        val bytecode = assemble(listOf("0:", "ret"), Version.BB_V4)
        assertTrue(bytecode is Success)
        val objectModel = createQuestObjectModel(ObjectType.ScriptCollision)
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(
            objects = listOf(objectModel),
            bytecodeIr = bytecode.value,
        ))
        store.setSelectedEntity(objectModel)
        var activationCount = 0
        val controller = disposer.add(EntityInfoController(
            components.areaStore,
            store,
            components.questEditorUiStore,
            components.asmStore,
            onActivateAsmEditor = { activationCount++ },
        ))
        val widget = disposer.add(EntityInfoWidget(controller))
        val button = assertNotNull(
            widget.element.querySelector("[title='Go to script label']") as? HTMLElement,
        )

        button.click()

        assertEquals(1, activationCount)
        assertNotNull(components.asmStore.takePendingGoToLabelRange())
    }
}
