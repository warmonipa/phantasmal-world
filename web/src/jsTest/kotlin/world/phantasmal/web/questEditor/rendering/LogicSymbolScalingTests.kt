package world.phantasmal.web.questEditor.rendering

import world.phantasmal.psolib.fileFormats.quest.ObjectType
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
    fun symbol_keeps_world_size_until_its_visible_ink_would_be_too_small() = testAsync {
        assertEquals(1.0, logicSymbolScale(100.0, 45.0, 1000))
        val distance = 1000.0
        val scale = logicSymbolScale(distance, 45.0, 1000)
        val projectedHeight = 20.0 * scale * 1000.0 / (2 * distance * tan(45 * PI / 360))
        assertEquals(40.0, projectedHeight, 0.0001)
        assertTrue(logicSymbolScale(2000.0, 45.0, 1000) > scale)
    }

    @Test
    fun raycast_picks_the_enlarged_instance_near_its_screen_edge() = testAsync {
        val camera = PerspectiveCamera(45.0, 1.0, 1.0, 5000.0)
        camera.position.set(0.0, 0.0, 1000.0)
        camera.asDynamic().updateMatrixWorld()
        val container = disposer.add(EntityInstanceContainer(createLogicSymbol(ObjectType.EventCollision)) {})
        container.addInstance(createQuestObjectModel(ObjectType.EventCollision))
        container.updateLogicSymbols(camera, 1000)
        container.mesh.asDynamic().updateMatrixWorld()

        // At 14.5 px from center this is outside the native 16-unit plane, but inside
        // its enlarged rendered size (32 px wide).
        val raycaster = Raycaster()
        raycaster.setFromCamera(Vector2(29.0 / 1000.0, 28.0 / 1000.0), camera)
        val intersections = raycaster.intersectObject(container.mesh)
        assertEquals(1, intersections.size)
        assertEquals(0, intersections[0].instanceId)
    }
}
