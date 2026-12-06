package world.phantasmal.web.questEditor.rendering

import kotlinx.browser.document
import org.w3c.dom.HTMLCanvasElement
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.core.euler
import world.phantasmal.web.externals.three.Camera
import world.phantasmal.web.externals.three.Vector3
import kotlin.math.PI
import world.phantasmal.web.externals.three.CylinderGeometry
import world.phantasmal.web.externals.three.Color
import world.phantasmal.web.externals.three.InstancedMesh
import world.phantasmal.web.externals.three.MeshBasicMaterial
import world.phantasmal.web.externals.three.Matrix4
import world.phantasmal.web.core.loading.AssetLoader
import world.phantasmal.web.core.rendering.disposeObject3DResources
import world.phantasmal.web.questEditor.loading.EntityAssetLoader
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestObjectModel
import world.phantasmal.webui.obj
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlayerSetMarkersTests : WebTestSuite {
    @Test fun player_slots_have_distinct_colors_and_invalid_slots_are_gray() {
        assertEquals(0xFF4040, playerSetColor(0f))
        assertEquals(0x40FF40, playerSetColor(1f))
        assertEquals(0xFFFF40, playerSetColor(2f))
        assertEquals(0x4080FF, playerSetColor(3f))
        assertEquals(0x40FF40, playerSetColor(1.0000002f))
        assertEquals(0xFFFF40, playerSetColor(2.0000005f))
        assertEquals(0x4080FF, playerSetColor(3.0000007f))
        assertEquals(0xFF4040, playerSetColor(0.49f))
        assertEquals(0x40FF40, playerSetColor(0.51f))
        assertEquals(0x4080FF, playerSetColor(3.49f))
        assertEquals(0x999999, playerSetColor(3.9997f))
        assertEquals(0x999999, playerSetColor(Float.NaN))
        assertEquals(0x999999, playerSetColor(Float.POSITIVE_INFINITY))
    }

    @Test fun arrival_types_have_distinct_arrow_colors() {
        assertEquals(0x00E5FF, playerSetArrowColor(0))
        assertEquals(0xFF8C00, playerSetArrowColor(1))
        assertEquals(0xFFFFFF, playerSetArrowColor(2))
        assertEquals(0xFFFFFF, playerSetArrowColor(65535))
        assertEquals(0x555555, playerSetArrowColor(65536))
        assertEquals(0x555555, playerSetArrowColor(-1))
    }
    @Test fun baked_figure_front_and_ground_arrow_match_at_several_angles() = testAsync {
        val loader = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        val mesh = loader.loadPlayerSetMesh()
        val context = disposer.add(QuestRenderContext(
            document.createElement("canvas") as HTMLCanvasElement, Camera(),
        ))
        val markers = PlayerSetMarkers(context)
        val entity = createQuestObjectModel(ObjectType.PlayerSet)
        val instance = disposer.add(EntityInstance(entity, mesh, 0) {})
        markers.add(entity)
        try {
            val position = mesh.geometry.asDynamic().getAttribute("position")
            val bounds = requireNotNull(mesh.geometry.boundingBox)
            val noseZ = (0 until position.count.unsafeCast<Int>())
                .filter { position.getY(it) > bounds.max.y - 3.0 &&
                    position.getY(it) < bounds.max.y - 1.0 &&
                    kotlin.math.abs(position.getX(it) as Double) < 0.05 }
                .maxOf { position.getZ(it) as Double }
            // The baked head's centered facial protrusion is on local +Z.
            assertTrue(noseZ > 0.5)
            val arrowMesh = context.helpers.children.filterIsInstance<InstancedMesh>().single()
            val figureMatrix = Matrix4()
            val arrowMatrix = Matrix4()
            for (yaw in listOf(0.0, PI / 2, PI, -PI / 2)) {
                entity.setWorldRotation(euler(0.2, yaw, 0.3))
                mesh.getMatrixAt(0, figureMatrix)
                arrowMesh.getMatrixAt(0, arrowMatrix)
                fun direction(matrix: Matrix4, z: Double): Vector3 {
                    val origin = Vector3().applyMatrix4(matrix)
                    return Vector3(0.0, 0.0, z).applyMatrix4(matrix).sub(origin).normalize()
                }
                val figureFront = direction(figureMatrix, noseZ)
                val arrowFront = direction(arrowMatrix, 8.0)
                assertTrue(figureFront.distanceTo(arrowFront) < 1e-6, "yaw=$yaw")
                assertTrue(kotlin.math.abs(figureFront.x - kotlin.math.sin(yaw)) < 1e-6)
                assertTrue(kotlin.math.abs(figureFront.z - kotlin.math.cos(yaw)) < 1e-6)
            }
        } finally {
            markers.dispose()
            disposeObject3DResources(mesh)
            loader.dispose()
        }
    }

    @Test fun instance_color_tracks_slot_edits_after_compaction() = testAsync {
        val mesh = InstancedMesh(CylinderGeometry(1.0, 1.0, 1.0, 8), MeshBasicMaterial(obj {}), 2)
        mesh.count = 0
        val container = disposer.add(EntityInstanceContainer(mesh) {})
        val first = createQuestObjectModel(ObjectType.PlayerSet)
        val second = createQuestObjectModel(ObjectType.PlayerSet)
        container.addInstance(first)
        container.addInstance(second)
        second.properties.value.first { it.offset == 40 }.setValue(2f)
        container.removeInstance(first)
        val color = Color()
        mesh.asDynamic().getColorAt(0, color)
        assertEquals(Color(playerSetColor(2f)).asDynamic().getHex() as Int, color.asDynamic().getHex() as Int)
        second.properties.value.first { it.offset == 40 }.setValue(3f)
        mesh.asDynamic().getColorAt(0, color)
        assertEquals(Color(playerSetColor(3f)).asDynamic().getHex() as Int, color.asDynamic().getHex() as Int)
    }

    @Test fun arrow_colors_follow_arrival_edits_after_compaction_without_labels() = testAsync {
        val context = disposer.add(QuestRenderContext(
            document.createElement("canvas") as HTMLCanvasElement,
            Camera(),
        ))
        val markers = PlayerSetMarkers(context)
        val first = createQuestObjectModel(ObjectType.PlayerSet)
        val second = createQuestObjectModel(ObjectType.PlayerSet)
        markers.add(first)
        markers.add(second)
        val mesh = context.helpers.children.filterIsInstance<InstancedMesh>().single()
        assertEquals(1, context.helpers.children.size)
        second.properties.value.first { it.offset == 52 }.setValue(1)
        markers.remove(first)
        val color = Color()
        mesh.asDynamic().getColorAt(0, color)
        assertEquals(Color(0xFF8C00).asDynamic().getHex() as Int, color.asDynamic().getHex() as Int)
        second.properties.value.first { it.offset == 52 }.setValue(65536)
        mesh.asDynamic().getColorAt(0, color)
        assertEquals(Color(0x555555).asDynamic().getHex() as Int, color.asDynamic().getHex() as Int)
        markers.dispose()
    }
}
