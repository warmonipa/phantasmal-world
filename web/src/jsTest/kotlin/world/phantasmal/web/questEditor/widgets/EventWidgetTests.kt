package world.phantasmal.web.questEditor.widgets

import org.w3c.dom.HTMLInputElement
import org.w3c.dom.asList
import org.w3c.dom.events.MouseEvent
import org.w3c.dom.events.MouseEventInit
import world.phantasmal.web.questEditor.controllers.EventsController
import world.phantasmal.web.questEditor.controllers.PlaybackState
import world.phantasmal.web.questEditor.models.QuestEventModel
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class EventWidgetTests : WebTestSuite {
    @Test
    fun selecting_an_event_scrolls_its_card_into_view() = testAsync {
        val event = QuestEventModel(
            id = 100,
            floorId = 0,
            roomId = 7,
            waveId = 4,
            delay = 0,
            unknown = 0,
            actions = mutableListOf(),
        )
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(events = listOf(event)))
        val controller = disposer.add(
            EventsController(store, components.playbackVisualizationStore),
        )
        var scrollCount = 0
        val widget = disposer.add(EventWidget(controller, event))
        val element = widget.element
        element.asDynamic().scrollIntoView = { _: dynamic ->
            scrollCount++
        }

        store.setSelectedEvent(event)

        assertEquals(1, scrollCount)
    }

    @Test
    fun clicking_sole_selected_event_deselects_back_to_all() = testAsync {
        val event = QuestEventModel(
            id = 100,
            floorId = 0,
            roomId = 7,
            waveId = 4,
            delay = 0,
            unknown = 0,
            actions = mutableListOf(),
        )
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(events = listOf(event)))
        val controller = disposer.add(
            EventsController(store, components.playbackVisualizationStore),
        )
        val widget = disposer.add(EventWidget(controller, event))
        val element = widget.element
        element.asDynamic().scrollIntoView = { _: dynamic -> }

        // First click selects the event.
        element.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true)))
        assertSame(event, store.selectedEvent.value)
        assertEquals(setOf(event), store.selectedEvents.value)

        // Second click on the same card deselects back to all events.
        element.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true)))
        assertNull(store.selectedEvent.value)
        assertTrue(store.selectedEvents.value.isEmpty())
    }

    @Test
    fun clicking_input_inside_selected_event_keeps_it_selected() = testAsync {
        val event = QuestEventModel(
            id = 100,
            floorId = 0,
            roomId = 7,
            waveId = 4,
            delay = 0,
            unknown = 0,
            actions = mutableListOf(),
        )
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(events = listOf(event)))
        val controller = disposer.add(
            EventsController(store, components.playbackVisualizationStore),
        )
        val widget = disposer.add(EventWidget(controller, event))
        val element = widget.element
        element.asDynamic().scrollIntoView = { _: dynamic -> }

        store.setSelectedEvent(event)
        val input = element.querySelector("input") as HTMLInputElement
        input.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true)))

        assertSame(event, store.selectedEvent.value)
        assertEquals(setOf(event), store.selectedEvents.value)
    }

    @Test
    fun clicking_multi_selected_event_narrows_selection_before_deselecting() = testAsync {
        val event1 = QuestEventModel(100, 0, 1, 1, 0, 0, mutableListOf())
        val event2 = QuestEventModel(101, 0, 1, 2, 0, 0, mutableListOf())
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(events = listOf(event1, event2)))
        val controller = disposer.add(
            EventsController(store, components.playbackVisualizationStore),
        )
        val widget1 = disposer.add(EventWidget(controller, event1))
        widget1.element.asDynamic().scrollIntoView = { _: dynamic -> }

        // Multi-select both events.
        controller.selectEvent(event1, ctrlKey = false)
        controller.selectEvent(event2, ctrlKey = true)
        assertEquals(setOf(event1, event2), store.selectedEvents.value)

        // Clicking event1 without Ctrl narrows to solely event1.
        widget1.element.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true)))
        assertSame(event1, store.selectedEvent.value)
        assertEquals(setOf(event1), store.selectedEvents.value)

        // Clicking event1 again deselects back to all.
        widget1.element.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true)))
        assertNull(store.selectedEvent.value)
        assertTrue(store.selectedEvents.value.isEmpty())
    }

    @Test
    fun double_clicking_selected_event_does_not_deselect() = testAsync {
        val event = QuestEventModel(100, 0, 1, 1, 0, 0, mutableListOf())
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(events = listOf(event)))
        val controller = disposer.add(
            EventsController(store, components.playbackVisualizationStore),
        )
        val widget = disposer.add(EventWidget(controller, event))
        widget.element.asDynamic().scrollIntoView = { _: dynamic -> }

        store.setSelectedEvent(event)
        widget.element.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true, detail = 2)))

        assertSame(event, store.selectedEvent.value)
        assertEquals(setOf(event), store.selectedEvents.value)
    }

    @Test
    fun clicking_playing_event_pauses_playback_without_deselecting() = testAsync {
        val event1 = QuestEventModel(100, 0, 1, 1, 0, 0, mutableListOf())
        val event2 = QuestEventModel(101, 0, 1, 2, 0, 0, mutableListOf())
        val store = components.questEditorStore
        val quest = createQuestModel(events = listOf(event1, event2))
        store.setCurrentQuest(quest)
        store.setCurrentArea(quest.areaVariants.value.first().area)
        val controller = disposer.add(
            EventsController(store, components.playbackVisualizationStore),
        )
        val widget1 = disposer.add(EventWidget(controller, event1))
        widget1.element.asDynamic().scrollIntoView = { _: dynamic -> }

        controller.play()
        assertEquals(PlaybackState.Playing, controller.playbackState.value)
        assertSame(event1, store.selectedEvent.value)

        // Clicking event1 while playing pauses playback and keeps event1 selected.
        widget1.element.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true, detail = 1)))
        assertEquals(PlaybackState.Paused, controller.playbackState.value)
        assertSame(event1, store.selectedEvent.value)
    }

    @Test
    fun event_card_labels_room_and_wave_number() = testAsync {
        val event = QuestEventModel(
            id = 100,
            floorId = 0,
            roomId = 7,
            waveId = 4,
            delay = 0,
            unknown = 0,
            actions = mutableListOf(),
        )
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(events = listOf(event)))
        val controller = disposer.add(
            EventsController(store, components.playbackVisualizationStore),
        )
        val widget = disposer.add(EventWidget(controller, event))

        val labels = widget.element.querySelectorAll("th").asList().map { it.textContent }

        assertTrue("Room:" in labels, "labels: $labels")
        assertTrue(labels.none { it?.startsWith("Section") == true }, "labels: $labels")
        assertTrue("Wave number:" in labels, "labels: $labels")
    }
}
