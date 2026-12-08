package world.phantasmal.web.questEditor.loading

import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.core.loading.AssetLoader
import world.phantasmal.web.core.models.ObjectVisualClass
import world.phantasmal.web.core.models.objectVisualClass
import world.phantasmal.web.core.rendering.disposeObject3DResources
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.externals.three.Matrix4
import world.phantasmal.web.externals.three.Raycaster
import world.phantasmal.web.externals.three.Vector3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.js.unsafeCast

class ObjectMarkerSpecTests : WebTestSuite {
    private val native = setOf(
        ObjectType.MainRagolTeleporterBattleInNextArea, ObjectType.Rainbow,
        ObjectType.FloatingBlueLight, ObjectType.PopupTrapNoTech,
        ObjectType.EnemyTypeBoxYellow, ObjectType.EnemyTypeBoxBlue,
        ObjectType.EmptyTypeBoxBlue, ObjectType.Camera, ObjectType.CcaAreaTeleporter,
        ObjectType.WhiteBird, ObjectType.OrangeBird, ObjectType.BiwaMushi,
        ObjectType.Seagull, ObjectType.WarpInBarbaRayRoom, ObjectType.GBAStation,
        ObjectType.AreaWarpEndingJung, ObjectType.UnknownItem898, ObjectType.Ep4TestDoor,
        ObjectType.TopOfSaintMillionEgg, ObjectType.Ep4BossRockSpawner,
    )

    private fun expectedSymbolColor(symbol: LogicSymbol): Int = when (symbol) {
        LogicSymbol.Bolt -> 0xE8D25A
        LogicSymbol.Door -> 0x5FD8E8
        LogicSymbol.Speaker, LogicSymbol.Music -> 0x6FDDB0
        LogicSymbol.Bulb, LogicSymbol.Star, LogicSymbol.Sparkle, LogicSymbol.Picture,
        LogicSymbol.Burst, LogicSymbol.LightningCloud -> 0xE8B85A
        LogicSymbol.Cloud -> 0xB89AE0
        LogicSymbol.Flame -> 0xE8885A
        LogicSymbol.Radar, LogicSymbol.Pin, LogicSymbol.Camera, LogicSymbol.Map -> 0x5FD8C0
        LogicSymbol.Wall -> 0xC8C8C8
        LogicSymbol.Unknown -> 0xA8A8A8
        LogicSymbol.Warp -> 0x8FA8F0
        LogicSymbol.Code, LogicSymbol.Chat, LogicSymbol.Hourglass, LogicSymbol.Plate,
        LogicSymbol.Trade, LogicSymbol.Menu, LogicSymbol.Box,
        LogicSymbol.Crosshair -> 0x6FB7E8
    }

    @Test
    fun every_logic_type_has_colored_geometry_and_a_pick_target() = testAsync {
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        try {
            for (type in ObjectType.entries.filter { objectMarkerSpec(it) == ObjectMarkerSpec.Logic }) {
                val mesh = loader.loadInstancedMesh(type, null)
                try {
                    assertEquals("LogicSymbol${logicSymbol(type).name}", mesh.name, type.uniqueName)
                    assertTrue(mesh.geometry.boundingSphere!!.radius > 0.0, type.uniqueName)
                    val materials = mesh.material.unsafeCast<Array<dynamic>>()
                    assertTrue(materials.isNotEmpty(), type.uniqueName)
                    assertTrue(materials.all { it.map == null }, "${type.uniqueName} uses a texture")
                    assertTrue(materials.any { material ->
                        material.opacity.unsafeCast<Double>() > 0.0 &&
                            material.color.getHex().unsafeCast<Int>() == expectedSymbolColor(logicSymbol(type))
                    }, "${type.uniqueName} must use its symbol color")
                    if (logicSymbol(type) != LogicSymbol.Bolt) {
                        assertTrue(materials.none { it.opacity.unsafeCast<Double>() == 0.85 },
                            "${type.uniqueName} unexpectedly has a fill")
                    }
                    mesh.count = 1
                    mesh.setMatrixAt(0, Matrix4())
                    mesh.updateMatrixWorld(true)
                    val center = mesh.geometry.boundingSphere!!.center
                    val raycaster = Raycaster()
                    raycaster.set(Vector3(center.x, center.y, center.z + 100.0), Vector3(0.0, 0.0, -1.0))
                    val hits = raycaster.intersectObject(mesh)
                    assertTrue(hits.isNotEmpty(), "${type.uniqueName} symbol must be pickable")
                    assertEquals(0, hits.first().asDynamic().instanceId as Int)
                } finally { disposeObject3DResources(mesh) }
            }
        } finally { loader.dispose() }
    }

    @Test
    fun event_symbol_has_solid_fill_and_translucent_wire_materials_with_invisible_pick_volume() {
        val mesh = createLogicSymbol(ObjectType.EventCollision)
        try {
            val materials = mesh.material.unsafeCast<Array<dynamic>>()
            val opacities = materials.map { it.opacity.unsafeCast<Double>() }.toSet()
            assertTrue(opacities.containsAll(setOf(0.0, 0.3, 0.35, 0.8, 0.85)))
            val fillIndex = materials.indexOfFirst {
                it.opacity.unsafeCast<Double>() == 0.85 &&
                    it.color.getHex().unsafeCast<Int>() == 0xE8D25A
            }
            assertTrue(fillIndex >= 0, "Bolt fill must be muted yellow at 85% opacity")
            assertEquals(true, materials[fillIndex].transparent.unsafeCast<Boolean>())
            assertEquals(false, materials[fillIndex].depthWrite.unsafeCast<Boolean>())
            assertTrue(materials.any {
                it.opacity.unsafeCast<Double>() == 0.8 &&
                    it.color.getHex().unsafeCast<Int>() == 0xFFF3A0
            }, "Bolt outline must be pale yellow")
            assertTrue(materials.all { it.map == null })
            val groups = mesh.geometry.asDynamic().groups
            assertEquals(materials.size, groups.length.unsafeCast<Int>())
            assertTrue(groups[fillIndex].count.unsafeCast<Int>() > 0)
            val position = mesh.geometry.asDynamic().getAttribute("position").array
            var minZ = Double.POSITIVE_INFINITY
            var maxZ = Double.NEGATIVE_INFINITY
            for (groupIndex in materials.indices.filter { materials[it].opacity.unsafeCast<Double>() > 0.0 }) {
                val group = groups[groupIndex]
                val start = group.start.unsafeCast<Int>()
                val end = start + group.count.unsafeCast<Int>()
                for (vertex in start until end) {
                    val z = position[vertex * 3 + 2].unsafeCast<Double>()
                    minZ = minOf(minZ, z)
                    maxZ = maxOf(maxZ, z)
                }
            }
            assertTrue(minZ < 0.0 && maxZ > 0.0)
        } finally {
            disposeObject3DResources(mesh)
        }
    }

    @Test
    fun repeated_symbol_instances_share_geometry() = testAsync {
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        try {
            val first = loader.loadInstancedMesh(ObjectType.EventCollision, null)
            val second = loader.loadInstancedMesh(ObjectType.EventCollision, null)
            try {
                assertTrue(first.geometry === second.geometry)
                assertTrue(first.geometry.asDynamic().getAttribute("position").count.unsafeCast<Int>() > 0)
                disposeObject3DResources(first)
                assertTrue(second.geometry.asDynamic().getAttribute("position").count.unsafeCast<Int>() > 0)
            } finally {
                disposeObject3DResources(second)
            }
        } finally { loader.dispose() }
    }

    @Test
    fun registry_covers_each_nonstatic_type_with_one_visual_source() {
        ObjectType.entries.forEach { type ->
            val expected = when {
                type in native -> ObjectMarkerSpec.NativeModel
                type in setOf(ObjectType.Particle, ObjectType.Ep2Particle,
                    ObjectType.Ep4LightSource, ObjectType.ItemLight) -> ObjectMarkerSpec.Particle
                type == ObjectType.TelepipeLocation -> ObjectMarkerSpec.Telepipe
                objectVisualClass(type) == ObjectVisualClass.StaticModel -> null
            else -> ObjectMarkerSpec.Logic
            }
            assertEquals(expected, objectMarkerSpec(type), type.uniqueName)
        }
        assertEquals(20, native.size)
        assertEquals(ObjectMarkerSpec.Logic, objectMarkerSpec(ObjectType.Unknown))
        assertEquals(ObjectMarkerSpec.Logic, objectMarkerSpec(ObjectType.Firework))
        assertEquals(ObjectMarkerSpec.Logic, objectMarkerSpec(ObjectType.LiveCamera))
    }

    @Test
    fun every_logic_type_maps_to_its_expected_symbol() {
        val expected = mapOf(
            8 to LogicSymbol.Bolt, 18 to LogicSymbol.Code, 21 to LogicSymbol.Code,
            698 to LogicSymbol.Code, 14 to LogicSymbol.Door, 6 to LogicSymbol.Speaker,
            40 to LogicSymbol.Speaker, 41 to LogicSymbol.Speaker, 66 to LogicSymbol.Music,
            4 to LogicSymbol.Bulb, 17 to LogicSymbol.Star, 29 to LogicSymbol.Star,
            30 to LogicSymbol.Star, 7 to LogicSymbol.Cloud, 24 to LogicSymbol.Cloud,
            352 to LogicSymbol.Cloud, 913 to LogicSymbol.Flame, 33 to LogicSymbol.Chat,
            38 to LogicSymbol.Chat, 37 to LogicSymbol.Hourglass, 34 to LogicSymbol.Plate,
            23 to LogicSymbol.Radar, 31 to LogicSymbol.Radar, 9 to LogicSymbol.Wall,
            20 to LogicSymbol.Wall, 64 to LogicSymbol.Menu, 87 to LogicSymbol.Trade,
            384 to LogicSymbol.Menu, 697 to LogicSymbol.Warp, 32 to LogicSymbol.Box,
            35 to LogicSymbol.Crosshair, 36 to LogicSymbol.Sparkle, 26 to LogicSymbol.Picture,
            39 to LogicSymbol.Pin, 83 to LogicSymbol.Burst, 523 to LogicSymbol.LightningCloud,
            672 to LogicSymbol.Camera, 424 to LogicSymbol.Map,
        )
        for (type in ObjectType.entries) {
            assertEquals(expected[type.typeId?.toInt()] ?: LogicSymbol.Unknown, logicSymbol(type), type.uniqueName)
        }
        assertEquals(LogicSymbol.Warp, logicSymbol(ObjectType.Poison, bossWarp = true))
    }

    @Test
    fun poison_fog_uses_cloud_except_for_floor_13_boss_warp() = testAsync {
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        try {
            val fog = loader.loadInstancedMesh(ObjectType.Poison, null)
            val warp = loader.loadInstancedMesh(ObjectType.Poison, null, renderVariant = -13)
            try {
                assertEquals("LogicSymbolCloud", fog.name)
                assertEquals("LogicSymbolWarp", warp.name)
            } finally {
                disposeObject3DResources(fog)
                disposeObject3DResources(warp)
            }
        } finally { loader.dispose() }
    }

    @Test
    fun native_models_use_opaque_source_geometry() = testAsync {
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        try {
            for (type in native) {
                val mesh = loader.loadInstancedMesh(type, null)
                try {
                    assertEquals(type.uniqueName, mesh.name, type.uniqueName)
                    assertTrue(mesh.geometry.boundingSphere!!.radius > 0.0, type.uniqueName)
                    assertTrue(mesh.userData.asDynamic().editorHologram != true, type.uniqueName)
                    val materials = if (mesh.material is Array<*>) {
                        mesh.material.unsafeCast<Array<dynamic>>().toList()
                    } else listOf(mesh.material.asDynamic())
                    assertTrue(materials.any { it.map != null }, "${type.uniqueName} has no client texture")
                } finally { disposeObject3DResources(mesh) }
            }
        } finally { loader.dispose() }
    }

    @Test
    fun selected_native_models_match_independent_transformed_bounds() = testAsync {
        // References: bb-psov4 psomodel for 400/961; weighted_model in
        // ephinea4haven/scripts/render_npc_models.py for 898.
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        try {
            val cases = listOf(
                Triple(ObjectType.Camera,
                    doubleArrayOf(-88.0, 63.0, -88.0), doubleArrayOf(88.0, 98.0, 88.0)),
                Triple(ObjectType.UnknownItem898,
                    doubleArrayOf(-20.740, -38.060, -100.654), doubleArrayOf(62.336, -5.309, 124.049)),
                Triple(ObjectType.Ep4BossRockSpawner,
                    doubleArrayOf(-197.18, -25.05, -454.55), doubleArrayOf(78.42, 202.92, -40.46)),
            )
            for ((type, expectedMin, expectedMax) in cases) {
                val mesh = loader.loadInstancedMesh(type, null)
                try {
                    val box = assertNotNull(mesh.geometry.boundingBox)
                    val actualMin = doubleArrayOf(box.min.x, box.min.y, box.min.z)
                    val actualMax = doubleArrayOf(box.max.x, box.max.y, box.max.z)
                    for (axis in 0..2) {
                        assertEquals(expectedMin[axis], actualMin[axis], 0.1, "${type.uniqueName} min axis $axis")
                        assertEquals(expectedMax[axis], actualMax[axis], 0.1, "${type.uniqueName} max axis $axis")
                    }
                } finally { disposeObject3DResources(mesh) }
            }
        } finally { loader.dispose() }
    }

    @Test
    fun invisible_logic_and_generic_npc_use_original_placeholders() = testAsync {
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        try {
            for (type in listOf(ObjectType.RadarCollision, ObjectType.Unknown,
                ObjectType.Firework, ObjectType.LiveCamera)) {
                val mesh = loader.loadInstancedMesh(type, null)
                try {
                    assertTrue(mesh.geometry.boundingSphere!!.radius > 0.0)
                    assertTrue(mesh.userData.asDynamic().editorHologram != true)
                } finally { disposeObject3DResources(mesh) }
            }
        } finally { loader.dispose() }
    }
}
