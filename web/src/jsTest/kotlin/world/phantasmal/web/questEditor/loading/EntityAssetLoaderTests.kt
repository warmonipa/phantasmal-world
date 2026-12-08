package world.phantasmal.web.questEditor.loading

import org.khronos.webgl.Uint8Array
import world.phantasmal.psolib.asm.dataFlowAnalysis.SCRIPT_NPC_TEMPLATES
import world.phantasmal.psolib.asm.dataFlowAnalysis.scriptNpcTemplate
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.psolib.fileFormats.quest.NpcType
import world.phantasmal.psolib.fileFormats.quest.QuestObject
import world.phantasmal.web.core.loading.AssetLoader
import world.phantasmal.web.core.rendering.disposeObject3DResources
import world.phantasmal.web.externals.three.DataTexture
import world.phantasmal.web.externals.three.InstancedMesh
import world.phantasmal.web.externals.three.MeshBasicMaterial
import world.phantasmal.web.externals.three.PlaneGeometry
import world.phantasmal.webui.obj
import world.phantasmal.web.test.WebTestSuite
import kotlin.js.unsafeCast
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class EntityAssetLoaderTests : WebTestSuite {
    @Test
    fun native_motion_frame_zero_bounds_match_independent_asset_evaluation() = testAsync {
        // f77/eval.py independently traverses the NJ/GJ node tree and NJM 0 at frame 0.
        // These two assets have equal bind and frame-0 bounds; the synthetic rotation
        // replacement test in NinjaGeometryConversionTests guards the channel semantics.
        val cases = listOf(
            Triple(ObjectType.UnknownItem898, doubleArrayOf(-20.73953, -38.05935, -100.65318),
                doubleArrayOf(62.33579, -5.30911, 124.04858)),
            Triple(ObjectType.Camera, doubleArrayOf(-88.0, 63.0, -88.0),
                doubleArrayOf(88.0, 98.0, 88.000003)),
        )
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        try {
            for ((type, min, max) in cases) {
                val mesh = loader.loadInstancedMesh(type, model = null)
                try {
                    val bounds = requireNotNull(mesh.geometry.boundingBox)
                    assertEquals(min[0], bounds.min.x, 0.02, "$type min.x")
                    assertEquals(min[1], bounds.min.y, 0.02, "$type min.y")
                    assertEquals(min[2], bounds.min.z, 0.02, "$type min.z")
                    assertEquals(max[0], bounds.max.x, 0.02, "$type max.x")
                    assertEquals(max[1], bounds.max.y, 0.02, "$type max.y")
                    assertEquals(max[2], bounds.max.z, 0.02, "$type max.z")
                } finally { disposeObject3DResources(mesh) }
            }
        } finally { loader.dispose() }
    }

    @Test
    fun player_set_loads_untextured_humar_body_and_head_without_hair() = testAsync {
        val delegate = AssetLoader(basePath = "/assets")
        val requested = mutableListOf<String>()
        val loader = EntityAssetLoader { path ->
            requested.add(path)
            delegate.loadArrayBuffer(path)
        }
        try {
            val mesh = loader.loadPlayerSetMesh()
            try {
                assertEquals("PlayerSetMannequin", mesh.name)
                assertTrue((mesh.geometry.asDynamic().attributes.position.count as Int) > 0)
                assertTrue("/player/HUmarBody.nj" in requested, requested.toString())
                assertTrue("/player/HUmarHead0.nj" in requested, requested.toString())
                assertFalse(requested.any { "Hair" in it || "Accessory" in it || it.endsWith(".afs") }, requested.toString())
                assertTrue(textureImages(mesh).isEmpty())
            } finally {
                disposeObject3DResources(mesh)
            }
        } finally {
            loader.dispose()
        }
    }

    @Test
    fun vol_opt_parts_load_real_textured_geometry() = testAsync {
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        try {
            for (type in listOf(NpcType.VolOptPart1, NpcType.VolOptPart1Sub,
                NpcType.VolOptCore, NpcType.VolOptMonitor, NpcType.VolOptHiraisin)) {
                for (ultimate in listOf(false, true)) {
                    val mesh = loader.loadInstancedMesh(type, model = null, ultimate = ultimate)
                    try {
                        assertEquals(type.uniqueName, mesh.name, "No placeholder for $type")
                        assertTrue((mesh.geometry.asDynamic().attributes.position.count as Int) > 0)
                        assertTrue(textureImages(mesh).isNotEmpty(), "No textures for $type")
                    } finally { disposeObject3DResources(mesh) }
                }
            }
        } finally { loader.dispose() }
    }

    @Test
    fun tower_terminal_variant_loads_its_textured_model() = testAsync {
        // PW4 places type 0x223, param4=3, in Tower room 30.
        val terminal = QuestObject(ObjectType.LittleCryotube, floorId = 17)
        terminal.data.setInt(52, 3)
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        try {
            val mesh = loader.loadInstancedMesh(terminal.type, model = terminal.model)
            try {
                assertEquals(terminal.type.uniqueName, mesh.name)
                assertTrue((mesh.geometry.asDynamic().attributes.position.count as Int) > 100)
                assertTrue(textureImages(mesh).isNotEmpty())
            } finally {
                disposeObject3DResources(mesh)
            }
        } finally {
            loader.dispose()
        }
    }

    @Test
    fun forest_door_digits_align_with_the_pso_world_font_texture_order() {
        assertEquals((0..9).toList(), (0..9).map(::forestDoorDigitTextureIndex))
        assertEquals(1, forestDoorDigitTextureIndex(11))
    }

    @Test
    fun stock_forest_door_params_select_the_expected_single_digit_texture() {
        val cases = listOf(
            // Packed param4, actual Door ID, displayed digit/texture slot.
            Triple(0x0602, 2, 6),
            Triple(0x0909, 9, 9),
            Triple(0x0408, 8, 4),
            Triple(0x0501, 1, 5),
            Triple(0x0803, 3, 8),
            Triple(0x0206, 6, 2),
            Triple(0x0307, 7, 3),
            Triple(0x073C, 60, 7),
            Triple(0x0B05, 5, 1),
        )

        for ((packedParam4, expectedDoorId, expectedDigitTexture) in cases) {
            val door = QuestObject(ObjectType.ForestDoor, floorId = 1)
            door.data.setInt(52, packedParam4)

            assertEquals(expectedDoorId, packedParam4 and 0xFF)
            assertEquals(expectedDigitTexture, door.forestDoorDigit)
            assertEquals(
                expectedDigitTexture,
                forestDoorDigitTextureIndex(door.forestDoorDigit),
            )
        }
    }

    @Test
    fun warp_color_param_selects_the_blue_or_red_line_texture() {
        // newserv: param6 0 = blue, 1 = red. The line models reference the red texture.
        for ((type, red, blue) in listOf(
            Triple(ObjectType.Teleporter, 2, 3),
            Triple(ObjectType.QuestWarp, 2, 3),
            Triple(ObjectType.Epilogue, 2, 3),
            Triple(ObjectType.TeleporterEp2, 8, 9),
        )) {
            val variant = entityTextureVariant(type)!!
            val warp = QuestObject(type, floorId = 1)

            warp.data.setInt(60, 0)
            assertEquals(mapOf(red to blue), variant.textureIndexOverrides(variant.variantOf(warp)))
            warp.data.setInt(60, 1)
            assertEquals(emptyMap(), variant.textureIndexOverrides(variant.variantOf(warp)))
        }
    }

    @Test
    fun laser_fence_color_params_select_the_matching_laser_texture() {
        // newserv: <=0 = red, 1 = cyan, 2 = green, >=3 = magenta; float params are truncated.
        val fence = QuestObject(ObjectType.LaserFence, floorId = 1)
        val fenceVariant = entityTextureVariant(ObjectType.LaserFence)!!
        for ((param1, texture) in listOf(-1f to 0, 0f to 0, 1.0000002f to 1, 2f to 2, 4f to 3)) {
            fence.data.setFloat(40, param1)
            assertEquals(
                mapOf(0 to texture),
                fenceVariant.textureIndexOverrides(fenceVariant.variantOf(fence)),
            )
        }

        val fenceSwitch = QuestObject(ObjectType.ForestLaserFenceSwitch, floorId = 1)
        val switchVariant = entityTextureVariant(ObjectType.ForestLaserFenceSwitch)!!
        fenceSwitch.data.setInt(60, 2)
        assertEquals(
            mapOf(0 to 2),
            switchVariant.textureIndexOverrides(switchVariant.variantOf(fenceSwitch)),
        )

        val ruinsFence = QuestObject(ObjectType.RuinsLaserFence4x2, floorId = 9)
        val ruinsFenceVariant = entityTextureVariant(ObjectType.RuinsLaserFence4x2)!!
        val ruinsSwitch = QuestObject(ObjectType.RuinsFenceSwitch, floorId = 9)
        val ruinsSwitchVariant = entityTextureVariant(ObjectType.RuinsFenceSwitch)!!
        for ((param5, fenceTexture, switchTexture) in listOf(
            Triple(0, 0, 1), Triple(1, 4, 7), Triple(2, 5, 8), Triple(3, 6, 9), Triple(7, 6, 9),
        )) {
            ruinsFence.data.setInt(56, param5)
            ruinsSwitch.data.setInt(56, param5)
            assertEquals(
                mapOf(0 to fenceTexture),
                ruinsFenceVariant.textureIndexOverrides(ruinsFenceVariant.variantOf(ruinsFence)),
            )
            assertEquals(
                mapOf(1 to switchTexture),
                ruinsSwitchVariant.textureIndexOverrides(ruinsSwitchVariant.variantOf(ruinsSwitch)),
            )
        }
    }

    @Test
    fun blue_and_red_warps_load_distinct_line_textures() = testAsync {
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        val red = loader.loadInstancedMesh(ObjectType.Teleporter, model = null, renderVariant = 1)
        val blue = loader.loadInstancedMesh(ObjectType.Teleporter, model = null, renderVariant = 0)

        assertTrue(textureImages(red).isNotEmpty())
        assertTrue(textureImages(red) != textureImages(blue))

        disposeObject3DResources(red)
        disposeObject3DResources(blue)
        loader.dispose()
    }

    @Test
    fun cloned_mesh_owns_its_disposable_resources() {
        val texture = DataTexture(Uint8Array(4), 1, 1).apply { needsUpdate = true }
        val firstSourceMaterial = MeshBasicMaterial(obj { map = texture })
        val secondSourceMaterial = MeshBasicMaterial(obj { map = texture })
        val source = InstancedMesh(
            PlaneGeometry(),
            arrayOf(firstSourceMaterial, secondSourceMaterial),
            1,
        )

        val first = cloneInstancedMeshWithOwnedResources(source)
        val second = cloneInstancedMeshWithOwnedResources(source)

        assertNotSame(source.geometry, first.geometry)
        assertNotSame(firstSourceMaterial, materials(first)[0])
        assertNotSame(texture, materials(first)[0].map)
        assertSame(materials(first)[0].map, materials(first)[1].map)
        assertTrue(materials(first)[0].map!!.asDynamic().version > 0)
        assertNotSame(first.geometry, second.geometry)
        assertNotSame(materials(first)[0], materials(second)[0])
        assertNotSame(materials(first)[0].map, materials(second)[0].map)
    }

    @Test
    fun transient_asset_failure_is_evicted_and_retried() = testAsync {
        val delegate = AssetLoader(basePath = "/assets")
        var geometryRequests = 0
        val loader = EntityAssetLoader { path ->
            if (path == "/objects/70.xj") {
                geometryRequests++
                if (geometryRequests == 1) {
                    error("Transient failure.")
                }
            }
            delegate.loadArrayBuffer(path)
        }

        assertFailsWith<IllegalStateException> {
            loader.loadInstancedMesh(ObjectType.ShopDoor, model = null)
        }

        val mesh = loader.loadInstancedMesh(ObjectType.ShopDoor, model = null)
        assertEquals(2, geometryRequests)

        disposeObject3DResources(mesh)
        loader.dispose()
    }

    @Test
    fun script_npc_templates_render_as_player_characters_with_their_visual_config() = testAsync {
        val delegate = AssetLoader(basePath = "/assets")
        val requested = mutableListOf<String>()
        val loader = EntityAssetLoader { path ->
            requested.add(path)
            delegate.loadArrayBuffer(path)
        }
        // RACTON (32): HUmar, costume 7, skin 1, face 3, head 0, hair 5, hair color (85, 73, 41).
        val racton = scriptNpcTemplate(32)!!
        val recostumed = racton.copy(appearance = racton.appearance.copy(costume = 0))
        val recolored = racton.copy(appearance = racton.appearance.copy(hairRed = 200))

        try {
            val mesh = loader.loadScriptNpcMesh(racton, NpcType.NpcHUmar)
            val stock = loader.loadInstancedMesh(NpcType.NpcHUmar, model = null)
            val other = loader.loadScriptNpcMesh(recostumed, NpcType.NpcHUmar)
            val tinted = loader.loadScriptNpcMesh(recolored, NpcType.NpcHUmar)

            try {
                assertEquals("ScriptNpc32", mesh.name)
                assertTrue((mesh.geometry.asDynamic().attributes.position.count as Int) > 0)
                assertTrue("/player/HUmarBody.nj" in requested, requested.toString())
                assertTrue("/player/HUmarHead0.nj" in requested, requested.toString())
                assertTrue("/player/HUmarHair5.nj" in requested, requested.toString())
                assertTrue("/player/HUmarTex.afs" in requested, requested.toString())
                // The stock Pioneer 2 NPC model is not what the template describes.
                assertNotEquals(textureImages(stock), textureImages(mesh))
                assertNotEquals(textureImages(other), textureImages(mesh))
                // The hair color tints the hair material.
                assertTrue(hairColors(mesh).contains(0x554929))
                assertTrue(hairColors(tinted).contains(0xC84929))
                assertFalse(hairColors(other).contains(0xC84929))
            } finally {
                disposeObject3DResources(mesh)
                disposeObject3DResources(stock)
                disposeObject3DResources(other)
                disposeObject3DResources(tinted)
            }
        } finally {
            loader.dispose()
        }
    }

    @Test
    fun every_stock_script_npc_template_builds_its_player_model_without_falling_back() = testAsync {
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))

        try {
            for (template in SCRIPT_NPC_TEMPLATES) {
                val mesh = loader.loadScriptNpcMesh(template, NpcType.NpcHUmar)

                try {
                    // The fallback is the stock NPC model, which carries the NPC type's name.
                    assertEquals("ScriptNpc${template.index}", mesh.name, template.toString())
                } finally {
                    disposeObject3DResources(mesh)
                }
            }
        } finally {
            loader.dispose()
        }
    }

    private fun hairColors(mesh: InstancedMesh): List<Int> =
        // The renderer feeds diffuse channels to Three.js unconverted, so compare raw channels.
        materials(mesh).map {
            val color = it.asDynamic().color
            fun channel(value: dynamic) = kotlin.math.round((value as Double) * 255).toInt()
            (channel(color.r) shl 16) or (channel(color.g) shl 8) or channel(color.b)
        }

    /** Fingerprints of the texture data each material samples. */
    private fun textureImages(mesh: InstancedMesh): List<String> =
        materials(mesh).mapNotNull { material ->
            val map = material.map?.asDynamic() ?: return@mapNotNull null
            // DataTextures keep texels on the image; compressed textures keep them per mipmap.
            val mipmaps = map.mipmaps?.unsafeCast<Array<dynamic>>()
            val bytes = (map.image?.data ?: mipmaps?.get(0)?.data)?.unsafeCast<Uint8Array>()
                ?: return@mapNotNull null
            (0 until minOf(bytes.length, 64)).joinToString(",") { bytes.asDynamic()[it].toString() }
        }

    private fun materials(mesh: InstancedMesh): Array<MeshBasicMaterial> =
        mesh.material.unsafeCast<Array<MeshBasicMaterial>>()
}
