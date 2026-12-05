package world.phantasmal.web.questEditor.controllers

import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.fileFormats.quest.NpcType
import world.phantasmal.psolib.fileFormats.quest.Version
import world.phantasmal.web.test.WebTestContext
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestModel
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EntityListControllerTests : WebTestSuite {
    private suspend fun WebTestContext.slimeList(version: Version): List<Any> {
        val store = components.questEditorStore
        val quest = createQuestModel(version = version)
        store.setCurrentQuest(quest)
        store.setCurrentArea(components.areaStore.getArea(Episode.I, 3)!!)
        val ctrl = disposer.add(EntityListController(store, components.questEditorUiStore, npcs = true))
        return ctrl.entities.value
    }

    @Test
    fun blue_burst_palette_hides_pouilly_slime() = testAsync {
        val list = slimeList(Version.BB_V4)
        assertTrue(NpcType.PofuillySlime in list)
        assertFalse(NpcType.PouillySlime in list)
    }

    @Test
    fun other_versions_palette_offers_pouilly_slime() = testAsync {
        val list = slimeList(Version.GC_V3)
        assertTrue(NpcType.PofuillySlime in list)
        assertTrue(NpcType.PouillySlime in list)
    }
}
