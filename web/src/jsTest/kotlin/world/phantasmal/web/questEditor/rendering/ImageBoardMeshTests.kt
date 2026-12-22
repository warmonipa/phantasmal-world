package world.phantasmal.web.questEditor.rendering

import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.fileFormats.ninja.XvrTexture
import world.phantasmal.web.core.rendering.disposeObject3DResources
import world.phantasmal.web.externals.three.Matrix4
import world.phantasmal.web.externals.three.Euler
import world.phantasmal.web.externals.three.Quaternion
import world.phantasmal.web.externals.three.Raycaster
import world.phantasmal.web.externals.three.Vector3
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.psolib.fileFormats.quest.TriggerShape
import world.phantasmal.web.test.createQuestObjectModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ImageBoardMeshTests {
    @Test
    fun board_instance_uses_full_zxy_transform_and_updates_scale() {
        val model = createQuestObjectModel(ObjectType.ImageBoard)
        for ((offset, value) in listOf(40 to 2f, 44 to -3f, 48 to -4f)) {
            model.properties.value.single { it.offset == offset }.setValue(value)
        }
        val position = Vector3(15.0, 20.0, 25.0)
        val rotation = Euler(0.2, 0.4, 0.6, "ZXY")
        model.setWorldPosition(position)
        model.setWorldRotation(rotation)
        lateinit var container: EntityInstanceContainer
        container = EntityInstanceContainer(
            createImageBoardMesh(XvrTexture(0, 0 to 6, 4, 4, 8, Buffer.withSize(8)))
        ) { container.addInstance(model) }
        try {
            container.addInstance(model)
            val actual = Matrix4()
            container.mesh.getMatrixAt(0, actual)
            val expected = Matrix4().compose(position,
                Quaternion().setFromEuler(rotation), Vector3(2.0, -3.0, -4.0))
            for (i in 0 until 16) {
                assertEquals(expected.asDynamic().elements[i] as Double,
                    actual.asDynamic().elements[i] as Double, 0.0001)
            }
            model.properties.value.single { it.offset == 40 }.setValue(5f)
            container.mesh.getMatrixAt(0, actual)
            val origin = Vector3(0.0, 0.0, 0.0).applyMatrix4(actual)
            val xAxis = Vector3(1.0, 0.0, 0.0).applyMatrix4(actual)
            assertEquals(5.0, origin.distanceTo(xAxis), 0.0001)
        } finally {
            container.dispose()
        }
    }

    @Test
    fun selected_board_has_unoccluded_outline_and_no_fill() {
        val outline = TriggerShapeRenderer.createShape(
            TriggerShape.Quad(10f, 10f), 0x7293AC, true)
        try {
            assertEquals(2, outline.children.size)
            assertTrue(outline.children.all {
                it.asDynamic().material.depthTest == false
            })
        } finally {
            disposeObject3DResources(outline)
        }
    }

    @Test
    fun board_uvs_follow_the_client_quad_and_both_sides_are_pickable() {
        val image = XvrTexture(0, 0 to 6, 4, 4, 8, Buffer.withSize(8))
        val mesh = createImageBoardMesh(image)
        try {
            val positions = mesh.geometry.asDynamic().getAttribute("position")
            val uvs = mesh.geometry.asDynamic().getAttribute("uv")
            val corners = listOf(
                Triple(-10.0, -10.0, 0.0 to 0.0),
                Triple(10.0, -10.0, 0.0 to 1.0),
                Triple(10.0, 10.0, 1.0 to 1.0),
                Triple(-10.0, 10.0, 1.0 to 0.0),
            )
            for ((index, vertex) in listOf(0, 1, 2, 5).withIndex()) {
                val (x, y, uv) = corners[index]
                assertEquals(x, positions.getX(vertex) as Double, 0.0001)
                assertEquals(y, positions.getY(vertex) as Double, 0.0001)
                assertEquals(uv.first, uvs.getX(vertex) as Double, 0.0001)
                assertEquals(uv.second, uvs.getY(vertex) as Double, 0.0001)
            }
            mesh.count = 1
            mesh.setMatrixAt(0, Matrix4())
            mesh.updateMatrixWorld(true)
            for (side in listOf(-1.0, 1.0)) {
                val ray = Raycaster()
                ray.set(Vector3(0.0, 0.0, side * 100), Vector3(0.0, 0.0, -side))
                assertTrue(ray.intersectObject(mesh).isNotEmpty())
            }
        } finally {
            disposeObject3DResources(mesh)
        }
    }
}
