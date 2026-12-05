package world.phantasmal.web.questEditor.widgets

import org.w3c.dom.HTMLInputElement
import world.phantasmal.psolib.fileFormats.quest.Version
import world.phantasmal.web.questEditor.controllers.QuestInfoController
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QuestInfoWidgetTests : WebTestSuite {
    private fun idInput(widget: QuestInfoWidget) =
        widget.element.querySelector("input[type=number]") as HTMLInputElement

    @Test
    fun id_input_is_limited_to_u16_for_non_bb_versions_only() = testAsync {
        val store = components.questEditorStore
        val ctrl = disposer.add(QuestInfoController(store))
        val widget = disposer.add(QuestInfoWidget(ctrl))

        store.setCurrentQuest(createQuestModel(version = Version.GC_V3))
        val input = idInput(widget)
        assertEquals("0", input.min)
        assertEquals("65535", input.max)

        store.setCurrentQuest(createQuestModel(version = Version.BB_V4))
        assertEquals("", input.getAttribute("max") ?: "")
        assertNull(input.getAttribute("max"))
    }
}
