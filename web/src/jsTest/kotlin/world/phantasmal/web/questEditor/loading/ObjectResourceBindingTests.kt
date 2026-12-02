package world.phantasmal.web.questEditor.loading

import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.psolib.fileFormats.quest.QuestObject
import world.phantasmal.web.core.rendering.conversion.ninjaObjectToMesh
import world.phantasmal.web.core.rendering.disposeObject3DResources
import world.phantasmal.web.externals.three.Mesh
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.viewer.models.ViewerModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ObjectResourceBindingTests : WebTestSuite {
    @Test
    fun viewer_catalog_exposes_confirmed_lobby_model_choices() {
        for (type in listOf(ObjectType.LobbyPigeon, ObjectType.ButterflyLobby)) {
            assertNotNull(ViewerModel.findBySlug("Object_${type.name}"))
            assertNotNull(ViewerModel.findBySlug("Object_${type.name}_1"))
        }
    }

    @Test
    fun editor_and_viewer_load_lobby_objects_with_decoded_materials() = testAsync {
        val editor = disposer.add(EntityAssetLoader(components.assetLoader))
        val viewer = components.objectAssetLoader
        for (type in listOf(
            ObjectType.LobbyPigeon,
            ObjectType.ButterflyLobby,
            ObjectType.LobbyEventObjectRedAndWhiteCurtain,
            ObjectType.WeddingLobby,
            ObjectType.TreeLobby,
        )) {
            checkTextured(editor.loadInstancedMesh(type, model = null), type)
            val model = viewer.loadNinjaObject(type)
            val textures = viewer.loadXvrTextures(type)
            checkTextured(ninjaObjectToMesh(model, textures), type, checkName = false)
        }
    }

    @Test
    fun lobby_model_parameters_are_read_from_the_correct_dat_fields() = test {
        val pigeon = QuestObject(ObjectType.LobbyPigeon, floorId = 15)
        pigeon.data.setInt(60, 1)
        assertEquals(60, pigeon.modelOffset)
        assertEquals(1, pigeon.model)

        val butterfly = QuestObject(ObjectType.ButterflyLobby, floorId = 15)
        butterfly.data.setInt(52, 1)
        assertEquals(52, butterfly.modelOffset)
        assertEquals(1, butterfly.model)
    }

    @Test
    fun lobby_variants_select_distinct_original_models_and_textures() = testAsync {
        val paths = mutableListOf<String>()
        val editor = disposer.add(EntityAssetLoader { path ->
            paths += path
            components.assetLoader.loadArrayBuffer(path)
        })
        val pigeon = ObjectType.LobbyPigeon
        checkTextured(editor.loadInstancedMesh(pigeon, model = -3), pigeon)
        checkTextured(editor.loadInstancedMesh(pigeon, model = 9), pigeon)
        val butterfly = ObjectType.ButterflyLobby
        checkTextured(editor.loadInstancedMesh(butterfly, model = -3), butterfly)
        checkTextured(editor.loadInstancedMesh(butterfly, model = 9), butterfly)
        assertEquals(
            listOf(
                "/objects/387.nj", "/objects/386.xvm",
                "/objects/387-1.nj", "/objects/386.xvm",
                "/objects/388.xj", "/objects/388.xvm",
                "/objects/388-1.xj", "/objects/388-1.xvm",
            ),
            paths,
        )
    }

    @Test
    fun confirmed_new_static_bindings_load_in_editor_and_viewer() = testAsync {
        val loader = disposer.add(EntityAssetLoader(components.assetLoader))
        val viewer = components.objectAssetLoader
        for ((type, variants) in listOf(
            ObjectType.JungleDesign to listOf(-1, 0, 1, 2, 3),
            ObjectType.BreakableBrownRock to listOf(null),
            ObjectType.OozingDesertPlant to listOf(-1, 0, 1, 2),
            ObjectType.DesertPlantHasCollision to listOf(null),
            ObjectType.UnknownItem897 to listOf(-1, 0, 1, 2),
            ObjectType.UnknownItem901 to listOf(-1, 0, 1, 2),
        )) {
            for (variant in variants) {
                checkTextured(loader.loadInstancedMesh(type, variant), type)
            }
            checkTextured(
                ninjaObjectToMesh(viewer.loadNinjaObject(type), viewer.loadXvrTextures(type)),
                type,
                checkName = false,
            )
        }
    }

    @Test
    fun confirmed_prop_parameters_offset_and_boundary_rendering() = testAsync {
        val loader = disposer.add(EntityAssetLoader(components.assetLoader))
        for ((type, maximum) in listOf(
            ObjectType.JungleDesign to 2,
            ObjectType.OozingDesertPlant to 1,
            ObjectType.UnknownItem897 to 1,
            ObjectType.UnknownItem901 to 1,
        )) {
            val obj = QuestObject(type, floorId = 1)
            obj.data.setInt(52, maximum)
            assertEquals(52, obj.modelOffset)
            assertEquals(maximum, obj.model)
            val first = checkTextured(loader.loadInstancedMesh(type, 0), type)
            val last = checkTextured(loader.loadInstancedMesh(type, maximum), type)
            assertEquals(first, checkTextured(loader.loadInstancedMesh(type, Int.MIN_VALUE), type))
            assertEquals(last, checkTextured(loader.loadInstancedMesh(type, Int.MAX_VALUE), type))
            if (type == ObjectType.JungleDesign) assertNotEquals(first, last)
        }
    }

    private fun checkTextured(mesh: Mesh, type: ObjectType, checkName: Boolean = true): Int {
        try {
            if (checkName) assertEquals(type.uniqueName, mesh.name)
            val count = mesh.geometry.asDynamic().attributes.position.count as Int
            assertTrue(count > 0, type.uniqueName)
            val material = mesh.material
            val materials: dynamic = js("Array.isArray(material) ? material : [material]")
            assertTrue((0 until (materials.length as Int)).any { materials[it].map?.image != null }, type.uniqueName)
            return count
        } finally {
            disposeObject3DResources(mesh)
        }
    }
}
