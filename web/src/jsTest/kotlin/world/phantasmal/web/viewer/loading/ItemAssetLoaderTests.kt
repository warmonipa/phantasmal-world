package world.phantasmal.web.viewer.loading

import world.phantasmal.psolib.fileFormats.Vec3
import world.phantasmal.psolib.fileFormats.ninja.NinjaEvaluationFlags
import world.phantasmal.psolib.fileFormats.ninja.NinjaObject
import world.phantasmal.psolib.fileFormats.ninja.NjModel
import world.phantasmal.psolib.fileFormats.ninja.XjModel
import world.phantasmal.psolib.fileFormats.ninja.XjObject
import world.phantasmal.web.core.rendering.conversion.ninjaObjectToMesh
import world.phantasmal.web.core.rendering.disposeObject3DResources
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.viewer.models.ViewerModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ItemAssetLoaderTests : WebTestSuite {
    @Test
    fun nonweapon_catalog_models_convert_with_the_selected_materials() = testAsync {
        val items = ViewerModel.ITEMS.filterIsInstance<ViewerModel.Item>()
            .filter { it.kind != ViewerModel.ItemKind.Weapon }
        assertEquals(143, items.size)

        for (item in items) {
            val model = components.itemAssetLoader.loadNinjaObject(item.index)
            val textures = components.itemAssetLoader.loadXvrTextures(item.textureIndex)
            val slots = visibleTextureSlots(model)
            assertTrue(slots.isNotEmpty(), item.slug)
            assertTrue(slots.all { it in textures.indices }, "${item.slug} references $slots")
            val mesh = ninjaObjectToMesh(model, textures)
            try {
                assertTrue((mesh.geometry.asDynamic().attributes.position.count as Int) > 0, item.slug)
            } finally {
                disposeObject3DResources(mesh)
            }
        }
    }

    @Test
    fun multipart_mags_keep_both_visible_archive_roots() = testAsync {
        for (index in listOf(276, 289, 317, 318, 319)) {
            val root = components.itemAssetLoader.loadNinjaObject(index)
            assertEquals(null, root.model, "Mag model $index must have a container root")
            assertEquals(2, root.children.size, "Mag model $index")
            assertTrue(root.children.all { visibleTextureSlots(it).isNotEmpty() }, "Mag model $index")
        }
    }

    private fun visibleTextureSlots(root: NinjaObject<*, *>): Set<Int> = buildSet {
        fun visit(node: NinjaObject<*, *>) {
            if (!node.evaluationFlags.hidden) {
                when (val model = node.model) {
                    is NjModel -> model.meshes.mapNotNullTo(this) { it.textureId }
                    is XjModel -> model.meshes.mapNotNullTo(this) { it.material.textureId }
                    else -> Unit
                }
            }
            if (!node.evaluationFlags.breakChildTrace) node.children.forEach(::visit)
        }
        visit(root)
    }

    @Test
    fun only_wok_model_keeps_every_component() = test {
        val wok = xjObject()
        val ladle = xjObject()

        val combined = selectXjRoot(WOK_MODEL_INDEX, listOf(wok, ladle))

        assertEquals(2, combined.children.size)
        assertSame(wok, combined.children[0])
        assertSame(ladle, combined.children[1])

        assertSame(wok, selectXjRoot(WOK_MODEL_INDEX - 1, listOf(wok, ladle)))
        assertSame(wok, selectXjRoot(WOK_MODEL_INDEX + 1, listOf(wok, ladle)))
    }

    @Test
    fun single_root_item_models_are_not_wrapped() = test {
        val root = xjObject()

        assertSame(root, combineXjRoots(listOf(root)))
    }

    @Test
    fun item_models_must_have_a_root() = test {
        assertFailsWith<IllegalArgumentException> { combineXjRoots(emptyList()) }
    }

    private fun xjObject() = XjObject(
        offset = 0,
        evaluationFlags = NinjaEvaluationFlags(0),
        model = null,
        position = ZERO,
        rotation = ZERO,
        scale = ONE,
        children = mutableListOf(),
    )

    private companion object {
        val ZERO = Vec3(0f, 0f, 0f)
        val ONE = Vec3(1f, 1f, 1f)
    }
}
