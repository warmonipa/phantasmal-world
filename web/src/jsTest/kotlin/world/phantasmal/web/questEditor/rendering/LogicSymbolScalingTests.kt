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
import kotlin.js.unsafeCast
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import world.phantasmal.web.questEditor.loading.LogicSymbol
import world.phantasmal.web.questEditor.loading.logicSymbol
import world.phantasmal.web.questEditor.loading.geometry.createSymbolGeometry
import world.phantasmal.web.questEditor.loading.geometry.logicSymbolDoorLift

class LogicSymbolScalingTests : WebTestSuite {
    @Test
    fun lifted_door_tilts_around_its_raised_base() = testAsync {
        val model = createQuestObjectModel(ObjectType.ObjRoomID)
        val container = disposer.add(
            EntityInstanceContainer(createLogicSymbol(ObjectType.ObjRoomID)) {}
        )
        container.addInstance(model)
        val position = model.worldPosition.value
        val camera = PerspectiveCamera(45.0, 1.0, 1.0, 5000.0)
        camera.position.set(position.x + 100.0, position.y + 10000.0, position.z + 100.0)
        container.updateLogicSymbols(camera)
        val matrix = Matrix4()
        container.mesh.getMatrixAt(0, matrix)
        val raisedBase = Vector3(0.0, logicSymbolDoorLift, 0.0).applyMatrix4(matrix)
        assertEquals(position.x, raisedBase.x, 0.0001)
        assertEquals(position.y + logicSymbolDoorLift, raisedBase.y, 0.0001)
        assertEquals(position.z, raisedBase.z, 0.0001)

        val geometry = container.mesh.geometry.asDynamic()
        val vertices = geometry.getAttribute("position").array
        val materials = container.mesh.material.unsafeCast<Array<dynamic>>()
        var lowestVisibleY = Double.POSITIVE_INFINITY
        for (group in geometry.groups.unsafeCast<Array<dynamic>>()) {
            if (materials[group.materialIndex.unsafeCast<Int>()].opacity.unsafeCast<Double>() == 0.0)
                continue
            val start = group.start.unsafeCast<Int>()
            val end = start + group.count.unsafeCast<Int>()
            for (vertex in start until end) {
                val point = Vector3(
                    vertices[vertex * 3].unsafeCast<Double>(),
                    vertices[vertex * 3 + 1].unsafeCast<Double>(),
                    vertices[vertex * 3 + 2].unsafeCast<Double>(),
                ).applyMatrix4(matrix)
                lowestVisibleY = minOf(lowestVisibleY, point.y)
            }
        }
        assertTrue(lowestVisibleY > position.y + 40.0)
    }

    @Test
    fun every_symbol_has_opaque_geometry_and_finite_bounds() {
        for (symbol in LogicSymbol.entries) {
            val asset = createSymbolGeometry(symbol.name)
            val geometry = asset.geometry
            assertTrue(geometry.getAttribute("position").count.unsafeCast<Int>() > 0)
            assertTrue(geometry.boundingBox.min.y.unsafeCast<Double>().isFinite())
            assertTrue(geometry.boundingBox.max.y.unsafeCast<Double>().isFinite())
            val normals = geometry.getAttribute("normal")
            assertTrue(normals.count.unsafeCast<Int>() > 0)
            val allNormalsFinite = (0 until normals.count.unsafeCast<Int>()).all { i ->
                normals.getX(i).unsafeCast<Double>().isFinite() &&
                    normals.getY(i).unsafeCast<Double>().isFinite() &&
                    normals.getZ(i).unsafeCast<Double>().isFinite()
            }
            assertTrue(allNormalsFinite, "${symbol.name} has a non-finite normal")
            val visibleMaterials = asset.materials.unsafeCast<Array<dynamic>>()
                .filter { it.opacity.unsafeCast<Double>() > 0.0 }
            assertTrue(visibleMaterials.isNotEmpty())
            assertTrue(visibleMaterials.all {
                it.opacity.unsafeCast<Double>() == 1.0 && it.depthWrite.unsafeCast<Boolean>()
            })
        }
        assertTrue(createSymbolGeometry("Door").geometry.boundingBox.min.y.unsafeCast<Double>() > 40.0)
        for (symbol in listOf("Box", "Plate")) {
            val bounds = createSymbolGeometry(symbol).geometry.boundingBox
            assertTrue(bounds.max.z.unsafeCast<Double>() - bounds.min.z.unsafeCast<Double>() > 8.0)
        }
        val counter = createSymbolGeometry("ServiceCounter")
        val counterMaterials = counter.materials.unsafeCast<Array<dynamic>>()
        val counterGeometry = counter.geometry
        val counterPositions = counterGeometry.getAttribute("position")
        var front = Double.NEGATIVE_INFINITY
        var back = Double.POSITIVE_INFINITY
        for (group in counterGeometry.groups.unsafeCast<Array<dynamic>>()) {
            if (counterMaterials[group.materialIndex.unsafeCast<Int>()].opacity.unsafeCast<Double>() == 0.0)
                continue
            val start = group.start.unsafeCast<Int>()
            val end = start + group.count.unsafeCast<Int>()
            for (vertex in start until end) {
                val z = counterPositions.getZ(vertex).unsafeCast<Double>()
                front = maxOf(front, z)
                back = minOf(back, z)
            }
        }
        assertTrue(front - back > 6.0, "Service counter needs visible 3D depth")
        assertEquals(LogicSymbol.Quicksand, logicSymbol(ObjectType.UnknownItem903))
        assertEquals(LogicSymbol.PushZone, logicSymbol(ObjectType.UnknownItem904))
        assertEquals(LogicSymbol.Fireball, logicSymbol(ObjectType.Ep4TestParticle))
    }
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
        fun verticalFacing(cameraHeight: Double): Double {
            camera.position.set(0.0, cameraHeight, 100.0)
            container.updateLogicSymbols(camera)
            container.mesh.getMatrixAt(0, matrix)
            return matrix.asDynamic().elements[9].unsafeCast<Double>()
        }
        assertTrue(verticalFacing(100.0) > verticalFacing(0.0))
        assertEquals(verticalFacing(10000.0), verticalFacing(100000.0), 0.0001)
        camera.position.set(100.0, 100.0, 100.0)
        container.updateLogicSymbols(camera)
        container.mesh.getMatrixAt(0, matrix)
        val elements = matrix.asDynamic().elements
        val yaw = kotlin.math.atan2(100.0, 100.0)
        val rightX = kotlin.math.cos(yaw)
        val rightZ = -kotlin.math.sin(yaw)
        val sidewaysUp = elements[4].unsafeCast<Double>() * rightX +
            elements[6].unsafeCast<Double>() * rightZ
        assertEquals(0.0, sidewaysUp, 0.0001)

        for (height in listOf(100.0, 0.0)) {
            camera.position.set(0.0, height, 0.0)
            container.updateLogicSymbols(camera)
            container.mesh.getMatrixAt(0, matrix)
            for (i in 0 until 16)
                assertTrue(elements[i].unsafeCast<Double>().isFinite())
        }
    }
}
