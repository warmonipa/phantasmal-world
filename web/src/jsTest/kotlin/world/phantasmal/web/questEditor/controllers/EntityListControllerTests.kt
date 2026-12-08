package world.phantasmal.web.questEditor.controllers

import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.fileFormats.quest.NpcType
import world.phantasmal.psolib.fileFormats.quest.ObjectType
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
    fun gba_station_is_offered_only_in_gc_v3_city_palettes() = testAsync {
        val store = components.questEditorStore
        val ui = components.questEditorUiStore
        val ctrl = disposer.add(EntityListController(store, ui, npcs = false))

        for (episode in listOf(Episode.I, Episode.II)) {
            for (version in listOf(Version.GC_V3, Version.BB_V4, Version.DC_V2)) {
                store.setCurrentQuest(createQuestModel(episode = episode, version = version))
                store.setCurrentArea(components.areaStore.getArea(episode, 0)!!)
                ui.setOmnispawn(false)
                assertEquals(version == Version.GC_V3, ObjectType.GBAStation in ctrl.entities.value,
                    "$version $episode floor 0")
                ui.setOmnispawn(true)
                assertEquals(version == Version.GC_V3, ObjectType.GBAStation in ctrl.entities.value,
                    "$version $episode omnispawn")
            }
        }
    }

    @Test
    fun legacy_objects_are_available_only_in_v1_v2_palettes_including_omnispawn() = testAsync {
        val store = components.questEditorStore
        val ui = components.questEditorUiStore
        val ctrl = disposer.add(EntityListController(store, ui, npcs = false))
        val legacy = setOf(ObjectType.Battery, ObjectType.FloatingSoul, ObjectType.Butterfly)
        val supported = setOf(Version.DC_V1, Version.DC_V2, Version.PC_V2)
        for (version in Version.entries) {
            store.setCurrentQuest(createQuestModel(version = version))
            for ((area, expected) in listOf(1 to setOf(ObjectType.Battery), 14 to legacy - ObjectType.Battery)) {
                store.setCurrentArea(components.areaStore.getArea(Episode.I, area)!!)
                ui.setOmnispawn(false)
                assertEquals(if (version in supported) expected else emptySet(), ctrl.entities.value.toSet().intersect(legacy), "$version area $area")
                ui.setOmnispawn(true)
                assertEquals(if (version in supported) legacy else emptySet(), ctrl.entities.value.toSet().intersect(legacy), "$version omnispawn")
            }
        }
    }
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
