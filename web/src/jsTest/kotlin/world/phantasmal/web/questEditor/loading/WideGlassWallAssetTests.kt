package world.phantasmal.web.questEditor.loading

import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertEquals
import world.phantasmal.psolib.fileFormats.quest.QuestObject
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.core.loading.AssetLoader
import world.phantasmal.web.core.rendering.disposeObject3DResources
import world.phantasmal.web.test.WebTestSuite

class WideGlassWallAssetTests : WebTestSuite {
    @Test
    fun second_model_loads_original_geometry() = testAsync {
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        try {
            val mesh = loader.loadInstancedMesh(ObjectType.WideGlassWallBreakable, model = 1)
            try { assertTrue((mesh.geometry.asDynamic().attributes.position.count as Int) > 100) }
            finally { disposeObject3DResources(mesh) }
        } finally { loader.dispose() }
    }
    @Test
    fun map_variants_and_model_boundaries_use_matching_assets() = testAsync {
        val wall = QuestObject(ObjectType.WideGlassWallBreakable, 11)
        wall.data.setInt(56, 2)
        assertEquals(2, wall.model)
        val delegate = AssetLoader(basePath = "/assets")
        val requests = mutableListOf<String>()
        val loader = EntityAssetLoader { path -> requests.add(path); delegate.loadArrayBuffer(path) }
        try {
            for (lower in listOf(false, true)) {
                for ((input, expected) in listOf(0 to 0, 1 to 1, 2 to 2, -1 to 1, 9 to 2, Int.MIN_VALUE to 2)) {
                    requests.clear()
                    val mesh = loader.loadInstancedMesh(ObjectType.WideGlassWallBreakable, input, renderVariant = if (lower) 1 else 0)
                    try {
                        assertTrue((mesh.geometry.asDynamic().attributes.position.count as Int) > 100)
                        if (input in 0..2) {
                            val geometry = if (lower) "548-lower-$expected.xj" else if (expected == 0) "548.xj" else "548-$expected.xj"
                            val texture = if (lower) "547-lower.xvm" else "548.xvm"
                            assertTrue("/objects/$geometry" in requests, requests.toString())
                            assertTrue("/objects/$texture" in requests, requests.toString())
                        } else assertTrue(requests.isEmpty(), requests.toString())
                    } finally { disposeObject3DResources(mesh) }
                }
            }
        } finally { loader.dispose() }
    }
}
