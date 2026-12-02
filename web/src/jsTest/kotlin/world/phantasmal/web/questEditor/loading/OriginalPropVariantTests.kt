package world.phantasmal.web.questEditor.loading

import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.psolib.fileFormats.quest.QuestObject
import world.phantasmal.web.core.loading.originalObjectVariant
import world.phantasmal.web.test.WebTestSuite
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OriginalPropVariantTests : WebTestSuite {
    @Test
    fun selectors_and_float_conversion_match_client() = test {
        val grass = QuestObject(ObjectType.SpiderPlant, floorId = 1)
        grass.data.setInt(52, 1)
        assertEquals(1, grass.model)
        for (type in listOf(ObjectType.Saw, ObjectType.LaserDetect)) {
            val obj = QuestObject(type, floorId = 1)
            obj.data.setFloat(48, 0.9f)
            assertEquals(0, obj.model)
            obj.data.setFloat(48, 1.1f)
            assertEquals(1, obj.model)
        }
        assertEquals(1, originalObjectVariant(ObjectType.BeeHive, 7))
        for (type in listOf(ObjectType.Cactus, ObjectType.BigBrownRock, ObjectType.BigBlackRocks)) {
            assertEquals(2, originalObjectVariant(type, 2))
            assertFailsWith<IllegalArgumentException> { originalObjectVariant(type, 3) }
        }
    }

    @Test
    fun static_variants_load_selected_assets() = testAsync {
        val paths = mutableListOf<String>()
        val loader = disposer.add(EntityAssetLoader { path ->
            paths += path
            components.assetLoader.loadArrayBuffer(path)
        })
        for ((type, max) in listOf(ObjectType.SpiderPlant to 1, ObjectType.Saw to 1,
            ObjectType.LaserDetect to 1, ObjectType.Cactus to 2, ObjectType.BigBrownRock to 2,
            ObjectType.BigBlackRocks to 2, ObjectType.BeeHive to 1)) {
            for (model in 0..max) {
                loader.loadInstancedMesh(type, model)
                components.objectAssetLoader.loadNinjaObject(type, model)
                assertEquals(true, components.objectAssetLoader.loadXvrTextures(type, model).isNotEmpty())
            }
        }
        assertEquals(true, "/objects/521-1.xj" in paths)
        assertEquals(true, "/objects/527-1.xj" in paths)
        assertEquals(true, "/objects/528-1.xj" in paths)
        assertEquals(true, "/objects/769-2.nj" in paths)
        assertEquals(true, "/objects/770-2.nj" in paths)
        assertEquals(true, "/objects/902-2.nj" in paths)
        assertEquals(true, "/objects/911-1.nj" in paths)
    }
}
