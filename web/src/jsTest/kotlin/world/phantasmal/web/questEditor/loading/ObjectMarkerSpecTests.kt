package world.phantasmal.web.questEditor.loading

import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.psolib.fileFormats.quest.NpcType
import world.phantasmal.web.core.loading.AssetLoader
import world.phantasmal.web.core.models.ObjectVisualClass
import world.phantasmal.web.core.models.objectVisualClass
import world.phantasmal.web.core.rendering.disposeObject3DResources
import world.phantasmal.web.test.WebTestSuite
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.js.unsafeCast

class ObjectMarkerSpecTests : WebTestSuite {
    @Test
    fun every_former_cylinder_type_has_an_explicit_spec() {
        val formerCylinders = ObjectType.entries.filter { objectVisualClass(it) != ObjectVisualClass.StaticModel }
        assertEquals(76, ObjectType.entries.count { objectMarkerSpec(it) != null })
        formerCylinders.forEach { assertNotNull(objectMarkerSpec(it), it.uniqueName) }
    }

    @Test
    fun every_editor_marker_uses_a_native_asset_and_correct_visual_class() {
        val realModels = setOf(ObjectType.TelepipeLocation, ObjectType.WhiteBird,
            ObjectType.Butterfly, ObjectType.Ep4TestDoor, ObjectType.Ep4BossRockSpawner)
        val realEffects = setOf(ObjectType.Particle, ObjectType.Ep2Particle, ObjectType.ItemLight)
        for (type in ObjectType.entries) {
            val spec = objectMarkerSpec(type) ?: continue
            assertTrue(spec.clientModel != null || spec.effectId != null, type.uniqueName)
            if (type in realModels || type in realEffects) {
                assertTrue(!spec.hologram, type.uniqueName)
            } else {
                assertTrue(spec.hologram, type.uniqueName)
                assertNotNull(spec.family, type.uniqueName)
                assertEquals(spec.family.color, spec.color, type.uniqueName)
            }
        }
        assertEquals(9, MarkerFamily.entries.map { it.color }.toSet().size)
        assertEquals(ObjectType.EmptyTypeBox, objectMarkerSpec(ObjectType.Unknown)!!.clientModel)
        assertTrue(objectMarkerSpec(ObjectType.Unknown)!!.question)
        assertTrue(objectMarkerSpec(ObjectType.Camera)!!.clientModel !=
            objectMarkerSpec(ObjectType.LiveCamera)!!.clientModel)
        assertEquals(0x1CA, objectMarkerSpec(ObjectType.ItemLight)!!.effectId)
        assertEquals(ObjectType.FlyingWhiteBird, objectMarkerSpec(ObjectType.WhiteBird)!!.clientModel)
        assertEquals(ObjectType.BlueButterfly, objectMarkerSpec(ObjectType.Butterfly)!!.clientModel)
        assertEquals(ObjectType.Ep4TestDoor, objectMarkerSpec(ObjectType.Ep4TestDoor)!!.clientModel)
        assertEquals(ObjectType.BigBrownRock, objectMarkerSpec(ObjectType.Ep4BossRockSpawner)!!.clientModel)
        assertEquals(ObjectType.Teleporter, objectMarkerSpec(ObjectType.TelepipeLocation)!!.clientModel)
        val sharedModels = ObjectType.entries.mapNotNull { type ->
            objectMarkerSpec(type)?.takeIf { it.hologram }?.let { type to it }
        }.groupBy { it.second.clientModel to it.second.family }
        sharedModels.values.forEach { group ->
            val symbols = group.map { it.first.typeId?.toInt()?.and(0xFFFF) ?: 1023 }
            assertEquals(symbols.size, symbols.toSet().size)
        }
    }

    @Test
    fun family_colors_have_perceptual_separation_from_each_other_and_controls() {
        val reserved = setOf(0xFF4040, 0x40FF40, 0xFFFF40, 0x4080FF, 0x00E5FF, 0xFF8C00, 0xFFFFFF)
        val colors = MarkerFamily.entries.map { it.color }
        for (i in colors.indices) {
            for (j in i + 1 until colors.size) {
                assertTrue(deltaE(colors[i], colors[j]) >= 25.0,
                    "${MarkerFamily.entries[i]} vs ${MarkerFamily.entries[j]}")
            }
            for (control in reserved) {
                assertTrue(deltaE(colors[i], control) >= 25.0,
                    "${MarkerFamily.entries[i]} vs #${control.toString(16)}")
            }
        }
        for (control in reserved + colors) {
            assertTrue(deltaE(MarkerColors.NPC, control) >= 25.0,
                "NPC hologram vs #${control.toString(16)}")
        }
    }

    @Test
    fun native_proxy_markers_load_with_textured_hologram_materials() = testAsync {
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        try {
            for (type in listOf(ObjectType.Camera, ObjectType.RadarCollision,
                ObjectType.EnvSound, ObjectType.TargetableObject)) {
                val mesh = loader.loadInstancedMesh(type, null)
                try {
                    assertTrue(mesh.geometry.boundingSphere!!.radius > 0.0, type.uniqueName)
                    assertEquals(0, mesh.count)
                    assertEquals(true, mesh.userData.asDynamic().editorHologram)
                    val materials = if (mesh.material is Array<*>) {
                        mesh.material.unsafeCast<Array<dynamic>>().toList()
                    } else listOf(mesh.material.asDynamic())
                    materials.forEach { material ->
                        assertEquals(true, material.transparent)
                        assertEquals(false, material.depthWrite)
                        assertTrue((material.opacity as Double) in 0.45..0.6)
                    }
                    assertTrue(materials.any { it.map != null }, type.uniqueName)
                } finally { disposeObject3DResources(mesh) }
            }
        } finally { loader.dispose() }
    }

    @Test
    fun extracted_ep4_door_loads_its_nj_geometry() = testAsync {
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        try {
            val mesh = loader.loadInstancedMesh(ObjectType.Ep4TestDoor, null)
            try {
                assertEquals(ObjectType.Ep4TestDoor.uniqueName, mesh.name)
                assertTrue(mesh.geometry.boundingSphere!!.radius > 0.0)
            } finally { disposeObject3DResources(mesh) }
        } finally { loader.dispose() }
    }

    @Test
    fun item_light_effect_is_present_with_its_native_texture() = testAsync {
        val loader = ParticleAssetLoader(AssetLoader(basePath = "/assets"))
        try {
            val assets = loader.load(0)
            val effect = assertNotNull(assets.effect(0x1CA))
            assertNotNull(assets.texturesById[effect.textureId])
        } finally { loader.dispose() }
    }

    @Test
    fun stage_npc_palette_and_missing_npc_models_use_a_native_hologram() = testAsync {
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        try {
            val mesh = loader.loadInstancedMesh(NpcType.NpcEnemy, null)
            try {
                assertEquals("GenericNpcMarker", mesh.name)
                assertTrue(mesh.geometry.boundingSphere!!.radius > 0.0)
                assertEquals(0, mesh.count)
                assertEquals(true, mesh.userData.asDynamic().editorHologram)
            } finally { disposeObject3DResources(mesh) }
        } finally { loader.dispose() }
    }

    private fun deltaE(a: Int, b: Int): Double {
        fun lab(color: Int): DoubleArray {
            fun channel(shift: Int): Double {
                val v = ((color shr shift) and 255) / 255.0
                return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
            }
            val r = channel(16); val g = channel(8); val bl = channel(0)
            fun pivot(v: Double) = if (v > 0.008856) v.pow(1.0 / 3.0) else 7.787 * v + 16.0 / 116.0
            val x = pivot((r * 0.4124 + g * 0.3576 + bl * 0.1805) / 0.95047)
            val y = pivot(r * 0.2126 + g * 0.7152 + bl * 0.0722)
            val z = pivot((r * 0.0193 + g * 0.1192 + bl * 0.9505) / 1.08883)
            return doubleArrayOf(116 * y - 16, 500 * (x - y), 200 * (y - z))
        }
        val first = lab(a); val second = lab(b)
        return sqrt(first.indices.sumOf { (first[it] - second[it]) * (first[it] - second[it]) })
    }
}
