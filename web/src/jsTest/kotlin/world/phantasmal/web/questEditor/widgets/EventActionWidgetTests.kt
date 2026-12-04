package world.phantasmal.web.questEditor.widgets

import world.phantasmal.web.questEditor.controllers.EventsController
import world.phantasmal.web.questEditor.models.QuestEventActionModel
import world.phantasmal.web.questEditor.models.QuestEventModel
import world.phantasmal.web.test.WebTestContext
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestModel
import kotlin.test.Test
import kotlin.test.assertNotNull

class EventActionWidgetTests : WebTestSuite {
    private suspend fun WebTestContext.createWidget(action: QuestEventActionModel): EventActionWidget {
        val event = QuestEventModel(
            id = 100,
            floorId = 0,
            roomId = 7,
            waveId = 4,
            delay = 0,
            unknown = 0,
            actions = mutableListOf(action),
        )
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(events = listOf(event)))
        val controller = disposer.add(
            EventsController(store, components.playbackVisualizationStore),
        )
        return disposer.add(EventActionWidget(controller, event, action))
    }

    @Test
    fun construct_objects_inputs_are_titled_room_and_group() = testAsync {
        val widget = createWidget(QuestEventActionModel.ConstructObjects(3, 5))

        assertNotNull(widget.element.querySelector("[title='Room']"))
        assertNotNull(widget.element.querySelector("[title='Group']"))
    }

    @Test
    fun switch_flag_input_is_titled_switch_flag() = testAsync {
        val widget = createWidget(QuestEventActionModel.SetSwitchFlag(12))

        assertNotNull(widget.element.querySelector("[title='Switch flag']"))
    }
}
