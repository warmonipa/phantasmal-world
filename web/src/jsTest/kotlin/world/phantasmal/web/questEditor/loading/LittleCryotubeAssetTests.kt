package world.phantasmal.web.questEditor.loading

import kotlin.test.Test
import kotlin.test.assertTrue
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.core.loading.AssetLoader
import world.phantasmal.web.core.rendering.disposeObject3DResources
import world.phantasmal.web.test.WebTestSuite

class LittleCryotubeAssetTests : WebTestSuite {
    @Test
    fun model_two_loads_original_geometry_and_texture() = testAsync {
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        try {
            val mesh = loader.loadInstancedMesh(ObjectType.LittleCryotube, model = 2)
            try {
                assertTrue((mesh.geometry.asDynamic().attributes.position.count as Int) > 100)
            } finally {
                disposeObject3DResources(mesh)
            }
        } finally {
            loader.dispose()
        }
    }
    @Test
    fun variants_select_the_matching_map_assets_and_normalize_model() = testAsync {
        val delegate = AssetLoader(basePath = "/assets")
        val requests = mutableListOf<String>()
        val loader = EntityAssetLoader { path -> requests.add(path); delegate.loadArrayBuffer(path) }
        try {
            for (lower in listOf(false, true)) {
                for ((input, expected) in listOf(0 to 0, 1 to 1, 2 to 2, 3 to 3, -2 to 2, 9 to 3, Int.MIN_VALUE to 3)) {
                    requests.clear()
                    val mesh = loader.loadInstancedMesh(ObjectType.LittleCryotube, input, renderVariant = if (lower) 1 else 0)
                    try {
                        assertTrue((mesh.geometry.asDynamic().attributes.position.count as Int) > 100)
                        if (input in 0..3) {
                            val prefix = if (lower) "547-lower" else "547"
                            assertTrue("/objects/$prefix-$expected.xj" in requests, requests.toString())
                            val texture = if (lower) "547-lower.xvm" else "547.xvm"
                            assertTrue("/objects/$texture" in requests, requests.toString())
                        } else {
                            assertTrue(requests.isEmpty(), requests.toString())
                        }
                    } finally { disposeObject3DResources(mesh) }
                }
            }
        } finally { loader.dispose() }
    }
}
