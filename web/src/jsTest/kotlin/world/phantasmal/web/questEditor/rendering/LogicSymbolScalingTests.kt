package world.phantasmal.web.questEditor.rendering

import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.externals.three.Matrix4
import world.phantasmal.web.externals.three.PerspectiveCamera
import world.phantasmal.web.externals.three.Raycaster
import world.phantasmal.web.externals.three.Vector2
import world.phantasmal.web.externals.three.Vector3
import world.phantasmal.web.questEditor.loading.createLogicSymbol
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestObjectModel
import kotlin.math.PI
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LogicSymbolScalingTests : WebTestSuite {
    @Test
    fun symbol_keeps_unit_world_scale_and_fixed_picking_size_at_any_distance() = testAsync {
        val camera = PerspectiveCamera(45.0, 1.0, 1.0, 5000.0)
        val container = disposer.add(EntityInstanceContainer(createLogicSymbol(ObjectType.EventCollision)) {})
        container.addInstance(createQuestObjectModel(ObjectType.EventCollision))
        val matrix = Matrix4()
        val scale = Vector3()
        val raycaster = Raycaster()

        for (distance in listOf(100.0, 1000.0, 2000.0)) {
            camera.position.set(0.0, 12.0, distance)
            camera.asDynamic().updateMatrixWorld()
            container.updateLogicSymbols(camera)
            container.mesh.asDynamic().updateMatrixWorld()
            container.mesh.getMatrixAt(0, matrix)
            scale.asDynamic().setFromMatrixScale(matrix)
            assertEquals(1.0, scale.x, 0.0001)
            assertEquals(1.0, scale.y, 0.0001)
            assertEquals(1.0, scale.z, 0.0001)

            fun intersectionsAt(x: Double): Int {
                val ndcX = x / (distance * tan(45.0 * PI / 360.0))
                raycaster.setFromCamera(Vector2(ndcX, 0.0), camera)
                return raycaster.intersectObject(container.mesh).size
            }
            assertTrue(intersectionsAt(0.0) > 0)
            assertEquals(0, intersectionsAt(20.0))
        }
    }
}
