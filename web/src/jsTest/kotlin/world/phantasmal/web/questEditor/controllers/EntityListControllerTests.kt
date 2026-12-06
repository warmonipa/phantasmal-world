package world.phantasmal.web.questEditor.controllers

import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.fileFormats.quest.NpcType
import world.phantasmal.psolib.fileFormats.quest.Version
import world.phantasmal.web.test.WebTestContext
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EntityListControllerTests : WebTestSuite {
    @Test
    fun episode_one_battle_palettes_match_client_factories() = testAsync {
        val store = components.questEditorStore
        store.setCurrentQuest(createQuestModel(version = Version.BB_V4))
        val ctrl = disposer.add(EntityListController(store, components.questEditorUiStore, npcs = true))
        val expected = setOf(
            NpcType.NpcEnemy,
            NpcType.Hildebear, NpcType.Hildeblue,
            NpcType.GrassAssassin,
            NpcType.EvilShark, NpcType.PalShark, NpcType.GuilShark,
            NpcType.SinowBeat, NpcType.SinowGold,
            NpcType.Delsaber, NpcType.ChaosBringer,
        )

        for (areaId in listOf(16, 17)) {
            store.setCurrentArea(components.areaStore.getArea(Episode.I, areaId)!!)
            assertEquals(expected, ctrl.entities.value.toSet(), "Episode I area $areaId")
        }
    }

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
