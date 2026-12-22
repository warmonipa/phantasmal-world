package world.phantasmal.web.questEditor.rendering

import org.w3c.dom.HTMLCanvasElement
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.core.loading.AssetLoader
import world.phantasmal.web.core.rendering.DisposableThreeRenderer
import world.phantasmal.web.core.rendering.disposeObject3DResources
import world.phantasmal.web.externals.three.WebGLRenderer
import world.phantasmal.web.externals.three.PerspectiveCamera
import world.phantasmal.web.externals.three.Vector3
import world.phantasmal.web.externals.three.Scene
import world.phantasmal.web.questEditor.loading.EntityAssetLoader
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.NopRenderer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.js.unsafeCast

class EntityImageRendererTests : WebTestSuite {
    @Test
    fun event_collision_and_room_id_thumbnails_frame_their_markers() = testAsync {
        val assets = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        var distance = 0.0
        var markerRadius = 0.0
        val images = EntityImageRenderer(assets, { canvas: HTMLCanvasElement ->
            object : DisposableThreeRenderer {
                override val renderer = NopRenderer().apply {
                    asDynamic().domElement = canvas
                    asDynamic().render = { scene: Scene, camera: PerspectiveCamera ->
                        val marker = scene.children.single { it.name.startsWith("LogicSymbol") }
                        val sphere = marker.asDynamic().geometry.boundingSphere
                        markerRadius = sphere.radius as Double
                        distance = camera.position.asDynamic().distanceTo(sphere.center) as Double
                    }
                }.unsafeCast<WebGLRenderer>()
                override fun dispose() {}
            }
        })
        try {
            for (type in listOf(ObjectType.EventCollision, ObjectType.ObjRoomID)) {
                images.renderToImage(type)
                assertTrue(distance / markerRadius < 6.0, "${type.uniqueName} marker should fill the thumbnail")
                assertTrue(distance > markerRadius, "${type.uniqueName} camera should remain outside the marker")
            }
        } finally {
            images.dispose()
            assets.dispose()
        }
    }

    @Test
    fun logic_thumbnail_contains_only_its_symbol() = testAsync {
        val assets = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        var renderedScene: Scene? = null
        val images = EntityImageRenderer(assets, { canvas: HTMLCanvasElement ->
            object : DisposableThreeRenderer {
                override val renderer = NopRenderer().apply {
                    asDynamic().domElement = canvas
                    asDynamic().render = { scene: Scene, _: dynamic -> renderedScene = scene }
                }.unsafeCast<WebGLRenderer>()
                override fun dispose() {}
            }
        })
        try {
            val url = images.renderToImage(ObjectType.FogCollision)
            assertTrue(url.startsWith("data:image/png"))
            val scene = requireNotNull(renderedScene)
            assertTrue(scene.children.any { it.name == "LogicSymbolCloud" })
            assertTrue(scene.children.none { it.name == "ObjectTriggerShape" })
            val anchor = scene.children.first { it.name == "LogicSymbolCloud" }.asDynamic()
            val materials = anchor.material.unsafeCast<Array<dynamic>>()
            assertTrue(materials.any { it.visible != false && it.color.getHex().unsafeCast<Int>() == 0xC4AFD0 })
            assertTrue(materials.all { it.map == null })
        } finally {
            images.dispose()
            assets.dispose()
        }
    }

    @Test
    fun non_fog_sphere_thumbnail_has_only_a_symbol() = testAsync {
        val assets = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        var renderedScene: Scene? = null
        val images = EntityImageRenderer(assets, { canvas: HTMLCanvasElement ->
            object : DisposableThreeRenderer {
                override val renderer = NopRenderer().apply {
                    asDynamic().domElement = canvas
                    asDynamic().render = { scene: Scene, _: dynamic -> renderedScene = scene }
                }.unsafeCast<WebGLRenderer>()
                override fun dispose() {}
            }
        })
        try {
            images.renderToImage(ObjectType.EnvSound)
            assertTrue(requireNotNull(renderedScene).children.none { it.name == "ObjectTriggerShape" })
        } finally {
            images.dispose()
            assets.dispose()
        }
    }

    @Test
    fun fog_and_room_id_thumbnails_show_only_their_symbols() = testAsync {
        val assets = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        var renderedScene: Scene? = null
        val images = EntityImageRenderer(assets, { canvas: HTMLCanvasElement ->
            object : DisposableThreeRenderer {
                override val renderer = NopRenderer().apply {
                    asDynamic().domElement = canvas
                    asDynamic().render = { scene: Scene, _: dynamic -> renderedScene = scene }
                }.unsafeCast<WebGLRenderer>()
                override fun dispose() {}
            }
        })
        try {
            images.renderToImage(ObjectType.FogCollision)
            assertEquals(0, requireNotNull(renderedScene).children.count { it.name == "ObjectTriggerShape" })
            images.renderToImage(ObjectType.ObjRoomID)
            val roomScene = requireNotNull(renderedScene)
            assertEquals(0, roomScene.children.count { it.name == "ObjectTriggerShape" })
            assertEquals(0, roomScene.children.count { it.name == "RoomIdDivider" })
            assertEquals(1, roomScene.children.count { it.name == "LogicSymbolDoor" })
        } finally {
            images.dispose()
            assets.dispose()
        }
    }

    @Test
    fun floor_13_boss_warp_thumbnail_uses_warp_arrow() = testAsync {
        val assets = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        var renderedScene: Scene? = null
        val images = EntityImageRenderer(assets, { canvas: HTMLCanvasElement ->
            object : DisposableThreeRenderer {
                override val renderer = NopRenderer().apply {
                    asDynamic().domElement = canvas
                    asDynamic().render = { scene: Scene, _: dynamic -> renderedScene = scene }
                }.unsafeCast<WebGLRenderer>()
                override fun dispose() {}
            }
        })
        try {
            images.renderToImage(ObjectType.Poison, bossWarp = true)
            assertTrue(requireNotNull(renderedScene).children.any { it.name == "LogicSymbolWarp" })
        } finally {
            images.dispose()
            assets.dispose()
        }
    }

    @Test
    fun particle_thumbnail_uses_the_palette_background() = testAsync {
        val assets = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        var clearAlpha: Double? = null
        var backgroundRed: Double? = null
        val images = EntityImageRenderer(assets, { canvas: HTMLCanvasElement ->
            object : DisposableThreeRenderer {
                override val renderer = NopRenderer().apply {
                    asDynamic().domElement = canvas
                    asDynamic().setClearColor = { color: dynamic, alpha: Double ->
                        clearAlpha = alpha
                        backgroundRed = color.r as Double
                    }
                }.unsafeCast<WebGLRenderer>()
                override fun dispose() {}
            }
        })
        try {
            for (type in listOf(ObjectType.Unknown, ObjectType.ItemLight)) {
                assertTrue(images.renderToImage(type).startsWith("data:image/png"), type.uniqueName)
            }
            assertEquals(1.0, clearAlpha)
            assertTrue(backgroundRed!! > 0.0)
        } finally {
            images.dispose()
            assets.dispose()
        }
    }

    @Test
    fun off_origin_native_models_are_framed_relative_to_their_bounds() = testAsync {
        val assets = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        var renderedCamera: PerspectiveCamera? = null
        var renderedScene: Scene? = null
        val images = EntityImageRenderer(assets, { canvas: HTMLCanvasElement ->
            object : DisposableThreeRenderer {
                override val renderer = NopRenderer().apply {
                    asDynamic().domElement = canvas
                    asDynamic().render = { scene: Scene, camera: PerspectiveCamera ->
                        renderedScene = scene
                        renderedCamera = camera
                    }
                }.unsafeCast<WebGLRenderer>()
                override fun dispose() {}
            }
        })
        try {
            for (type in listOf(ObjectType.Camera, ObjectType.UnknownItem898,
                ObjectType.Ep4BossRockSpawner)) {
                val mesh = assets.loadInstancedMesh(type, null)
                images.renderToImage(type)
                val thumbnail = requireNotNull(renderedScene).children
                    .single { it.asDynamic().isInstancedMesh == true }
                val thumbnailGeometry = thumbnail.asDynamic().geometry
                val center = thumbnailGeometry.boundingSphere.center.unsafeCast<Vector3>()
                if (type == ObjectType.Camera || type == ObjectType.UnknownItem898) {
                    assertTrue(thumbnailGeometry.userData.thumbnailClusterCount.unsafeCast<Int>() > 1)
                    assertTrue(thumbnailGeometry.userData.thumbnailTriangleCount.unsafeCast<Int>() > 0)
                    assertTrue(thumbnailGeometry.boundingSphere.radius.unsafeCast<Double>() <
                        mesh.geometry.boundingSphere!!.radius)
                    if (type == ObjectType.UnknownItem898) {
                        val bounds = thumbnailGeometry.boundingBox
                        assertTrue((bounds.max.x - bounds.min.x).unsafeCast<Double>() < 15.0)
                        assertTrue((bounds.max.z - bounds.min.z).unsafeCast<Double>() < 15.0)
                    }
                }
                val position = renderedCamera!!.position.clone().sub(center).normalize()
                val expected = Vector3(1.0, 1.0, 2.0).normalize()
                assertEquals(expected.x, position.x, 1e-6, type.uniqueName)
                assertEquals(expected.y, position.y, 1e-6, type.uniqueName)
                assertEquals(expected.z, position.z, 1e-6, type.uniqueName)
                disposeObject3DResources(mesh)
            }
        } finally {
            images.dispose()
            assets.dispose()
        }
    }
}
