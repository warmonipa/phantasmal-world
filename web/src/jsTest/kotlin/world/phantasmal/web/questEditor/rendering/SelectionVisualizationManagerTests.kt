package world.phantasmal.web.questEditor.rendering

import kotlinx.browser.document
import org.w3c.dom.HTMLCanvasElement
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.externals.three.PerspectiveCamera
import world.phantasmal.web.externals.three.Euler
import world.phantasmal.web.externals.three.Matrix4
import world.phantasmal.web.externals.three.Quaternion
import world.phantasmal.web.externals.three.Vector3
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.WebTestContext
import world.phantasmal.web.test.createQuestModel
import world.phantasmal.web.test.createQuestObjectModel
import kotlin.js.unsafeCast
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SelectionVisualizationManagerTests : WebTestSuite {
    @Test
    fun boss_warp_uses_fixed_range_even_after_parameter_edit() = testAsync {
        val boss = createQuestObjectModel(ObjectType.Poison, floorId = 13).apply { setRoomInitialized() }
        boss.properties.value.single { it.offset == 40 }.setValue(90f)
        components.questEditorStore.setCurrentQuest(createQuestModel(objects = listOf(boss)))
        val (context, manager) = manager()
        components.questEditorStore.setSelectedEntity(boss)
        manager.setVisibleObjects(listOf(boss))
        assertEquals(1, shapes(context).size, context.helpers.children.map { it.name }.toString())
        assertEquals(20.0, horizontalRadius(shapes(context).single()), 0.01)
        boss.properties.value.single { it.offset == 40 }.setValue(200f)
        assertEquals(20.0, horizontalRadius(shapes(context).single()), 0.01)
    }

    @Test
    fun non_fog_sphere_kind_draws_only_a_circle_on_selection() = testAsync {
        val obj = createQuestObjectModel(ObjectType.EnvSound).apply {
            properties.value.single { it.offset == 48 }.setValue(25f)
            setRoomInitialized()
        }
        components.questEditorStore.setCurrentQuest(createQuestModel(objects = listOf(obj)))
        val (context, manager) = manager()
        manager.setVisibleObjects(listOf(obj))
        assertEquals(0, shapes(context).size)
        components.questEditorStore.setHighlightedEntity(obj)
        assertEquals(0, shapes(context).size)
        components.questEditorStore.setHighlightedEntity(null)
        components.questEditorStore.setSelectedEntity(obj)
        assertEquals(1, shapes(context).single().children.size)
        assertEquals("LineSegments", shapes(context).single().children.single().asDynamic().type as String)
        assertEquals(25.0, horizontalRadius(shapes(context).single()), 0.01)
        components.questEditorStore.setSelectedEntity(null)
        assertEquals(0, shapes(context).size)
        manager.setVisibleObjects(emptyList())
        assertEquals(0, context.helpers.children.size)
    }

    @Test
    fun new_shapes_are_visible_only_on_selection() = testAsync {
        val cases = listOf(
            ObjectType.FogCollision to listOf(40 to 20f),
            ObjectType.CharaCollision to listOf(40 to 12f, 44 to 8f, 48 to -1f),
            ObjectType.MapCollision to listOf(40 to 20f, 44 to 30f, 48 to 40f),
            ObjectType.ImageBoard to listOf(40 to 2f, 44 to 3f),
        )
        for ((type, values) in cases) {
            val obj = createQuestObjectModel(type).apply {
                for ((offset, value) in values) entity.data.setFloat(offset, value)
                if (type == ObjectType.ImageBoard) {
                    setWorldPosition(Vector3(7.0, 11.0, 13.0))
                    setWorldRotation(Euler(0.2, 0.4, 0.6, "ZXY"))
                }
                setRoomInitialized()
            }
            components.questEditorStore.setCurrentQuest(createQuestModel(objects = listOf(obj)))
            val (context, manager) = manager()
            manager.setVisibleObjects(listOf(obj))
            assertEquals(0, shapes(context).size, type.uniqueName)
            components.questEditorStore.setHighlightedEntity(obj)
            assertEquals(0, shapes(context).size, type.uniqueName)
            components.questEditorStore.setHighlightedEntity(null)
            components.questEditorStore.setSelectedEntity(obj)
            val shape = shapes(context).single()
            val expectedGeometry = when (type) {
                ObjectType.FogCollision -> "SphereGeometry"
                ObjectType.CharaCollision -> "BoxGeometry"
                else -> "PlaneGeometry"
            }
            if (type == ObjectType.ImageBoard) {
                assertEquals(2, shape.children.size)
                assertEquals(0, shape.children.count {
                    it.asDynamic().geometry.type == "PlaneGeometry"
                })
                assertTrue(shape.children.all {
                    it.asDynamic().type == "LineSegments" &&
                        it.asDynamic().material.depthTest == false
                })
                shape.updateMatrixWorld(true)
                val expected = Matrix4().compose(
                    Vector3(7.0, 11.0, 13.0),
                    Quaternion().setFromEuler(Euler(0.2, 0.4, 0.6, "ZXY")),
                    Vector3(1.0, 1.0, 1.0),
                )
                for ((child, radius) in shape.children.zip(listOf(21.0 to 31.0, 20.0 to 30.0))) {
                    val positions = child.asDynamic().geometry.getAttribute("position")
                    for ((index, corner) in listOf(
                        -radius.first to -radius.second,
                        radius.first to -radius.second,
                        radius.first to radius.second,
                        -radius.first to radius.second,
                    ).withIndex()) {
                        val actual = Vector3(
                            (positions.getX(index * 2) as Number).toDouble(),
                            (positions.getY(index * 2) as Number).toDouble(),
                            0.0,
                        ).applyMatrix4(shape.matrixWorld)
                        val world = Vector3(corner.first, corner.second, 0.0)
                            .applyMatrix4(expected)
                        assertEquals(world.x, actual.x, 0.001)
                        assertEquals(world.y, actual.y, 0.001)
                        assertEquals(world.z, actual.z, 0.001)
                    }
                }
            } else {
                assertEquals(if (type == ObjectType.MapCollision) 4 else 1,
                    shape.children.count { it.asDynamic().geometry.type == expectedGeometry }, type.uniqueName)
            }
            if (type == ObjectType.FogCollision) {
                assertEquals(2, shape.children.size)
                assertEquals(20.0, horizontalRadius(shape), 0.01)
            }
            components.questEditorStore.setSelectedEntity(null)
            assertEquals(0, shapes(context).size, type.uniqueName)
            manager.setVisibleObjects(emptyList())
        }
    }

    @Test
    fun legacy_ranges_are_selected_only_and_use_master_style() = testAsync {
        for ((type, raw, radius) in listOf(
            Triple(ObjectType.EventCollision, 25f, 25.0),
            Triple(ObjectType.ScriptCollision, 25f, 25.0),
            Triple(ObjectType.ElementalTrap, 20f, 40.0),
            Triple(ObjectType.StatusTrap, 20f, 40.0),
            Triple(ObjectType.HealTrap, 20f, 40.0),
            Triple(ObjectType.LargeElementalTrap, 20f, 70.0),
            Triple(ObjectType.PopupTrapNoTech, 20f, 40.0),
            Triple(ObjectType.PopupTrapsTechs, 20f, 40.0),
            Triple(ObjectType.RuinsPillarTrap, 20f, 40.0),
            Triple(ObjectType.TouchPlateObject, 20f, 30.0),
            Triple(ObjectType.Sensor, 20f, 70.0),
            Triple(ObjectType.ItemLight, 20f, 20.0),
            Triple(ObjectType.LensFlare, 2f, 20.0),
        )) {
            val obj = createQuestObjectModel(type).apply {
                properties.value.single { it.offset == 40 }.setValue(raw)
                setRoomInitialized()
            }
            components.questEditorStore.setCurrentQuest(createQuestModel(objects = listOf(obj)))
            val (context, manager) = manager()
            manager.setVisibleObjects(listOf(obj))
            fun ranges() = context.helpers.children.filter {
                it.name.startsWith("RangeRing") || it.name == "RangeFill"
            }
            assertEquals(0, ranges().size, type.uniqueName)
            components.questEditorStore.setHighlightedEntity(obj)
            assertEquals(0, ranges().size, type.uniqueName)
            components.questEditorStore.setSelectedEntity(obj)
            val range = ranges().single()
                assertEquals(if (type == ObjectType.ScriptCollision) "RangeRingBold" else "RangeRing", range.name)
                val positions = range.asDynamic().geometry.getAttribute("position").array
                var max = 0.0
                for (i in 0 until positions.length.unsafeCast<Int>() step 3) {
                    val x = positions[i].unsafeCast<Double>()
                    val z = positions[i + 2].unsafeCast<Double>()
                    max = maxOf(max, kotlin.math.sqrt(x * x + z * z))
                }
                assertEquals(radius + if (type == ObjectType.ScriptCollision) 4.0 else 2.0, max, 0.01, type.uniqueName)
                assertEquals(15.0, range.position.y, 0.01)
                assertEquals(0xFF0000, range.asDynamic().material.color.getHex() as Int)
                assertEquals(0.8, range.asDynamic().material.opacity as Double)
                assertEquals(false, range.asDynamic().material.depthTest as Boolean)
                assertEquals(1000, range.renderOrder)
            components.questEditorStore.setSelectedEntity(null)
            assertEquals(0, ranges().size, type.uniqueName)
            components.questEditorStore.setHighlightedEntity(null)
            manager.setVisibleObjects(emptyList())
        }
    }

    @Test
    fun obj_room_id_divider_tracks_selection_angle_rooms_radius_and_position() = testAsync {
        val obj = createQuestObjectModel(ObjectType.ObjRoomID).apply {
            properties.value.single { it.offset == 40 }.setValue(2f)
            properties.value.single { it.offset == 44 }.setValue(11f)
            properties.value.single { it.offset == 48 }.setValue(22f)
            properties.value.single { it.offset == 56 }.setValue(0f)
            setRoomInitialized()
        }
        components.questEditorStore.setCurrentQuest(createQuestModel(objects = listOf(obj)))
        val (context, manager) = manager()
        manager.setVisibleObjects(listOf(obj))
        fun divider() = context.helpers.children.single { it.name == "RoomIdDivider" }
        assertEquals(emptyList(), context.helpers.children.map { it.name })
        components.questEditorStore.setHighlightedEntity(obj)
        assertEquals(emptyList(), context.helpers.children.map { it.name })
        components.questEditorStore.setSelectedEntity(obj)

        fun checkGeometry(radius: Double, frontX: Double, frontZ: Double, endX: Double, endZ: Double) {
            val group = divider()
            assertEquals(0, shapes(context).size, "Obj Room ID has no generic pre-check circle")
            val ring = group.children.single { it.name == "RangeRing" }
            assertEquals(radius + 2.0, horizontalRadiusOfRing(ring), 0.01)
            assertEquals(0x00E5FF, ring.asDynamic().material.color.getHex() as Int)
            assertEquals(0.8, ring.asDynamic().material.opacity as Double)
            val line = group.children.single { it.name == "RoomIdDividerLine" }
            assertEquals(0x00E5FF, line.asDynamic().material.color.getHex() as Int)
            val points = line.asDynamic().geometry.getAttribute("position").array
            assertEquals(6, points.length.unsafeCast<Int>(), "divider vertex count")
            assertEquals(endX, points[3].unsafeCast<Double>(), 0.01, "divider endpoint X")
            assertEquals(endZ, points[5].unsafeCast<Double>(), 0.01, "divider endpoint Z")
            val front = group.children.single { it.name == "RoomIdFrontFill" }
            val back = group.children.single { it.name == "RoomIdBackFill" }
            assertEquals(0.2, front.asDynamic().material.opacity as Double)
            assertEquals(0.2, back.asDynamic().material.opacity as Double)
            fun midpoint(fill: world.phantasmal.web.externals.three.Object3D, coordinate: Int): Double {
                val vertices = fill.asDynamic().geometry.getAttribute("position").array
                return vertices[15 * 9 + 6 + coordinate].unsafeCast<Double>()
            }
            assertEquals(frontX * radius, midpoint(front, 0), 0.01)
            assertEquals(frontZ * radius, midpoint(front, 2), 0.01)
            assertEquals(-frontX * radius, midpoint(back, 0), 0.01)
            assertEquals(-frontZ * radius, midpoint(back, 2), 0.01)
            assertEquals(frontX * radius * 0.45, group.children[4].position.x, 0.01)
            assertEquals(frontZ * radius * 0.45, group.children[4].position.z, 0.01)
            assertEquals(-frontX * radius * 0.45, group.children[5].position.x, 0.01)
            assertEquals(-frontZ * radius * 0.45, group.children[5].position.z, 0.01)
            assertEquals(2, group.children.count { it.name == "RoomText" })
        }
        checkGeometry(20.0, 0.0, -1.0, 20.0, 0.0)
        assertEquals(11, divider().children[4].userData.asDynamic().roomId as Int)
        assertEquals(22, divider().children[5].userData.asDynamic().roomId as Int)
        obj.properties.value.single { it.offset == 56 }.setValue(kotlin.math.PI.toFloat() / 2)
        checkGeometry(20.0, -1.0, 0.0, 0.0, -20.0)
        val diagonal = kotlin.math.sqrt(0.5)
        obj.properties.value.single { it.offset == 56 }.setValue(kotlin.math.PI.toFloat() / 4)
        checkGeometry(20.0, -diagonal, -diagonal, 20.0 * diagonal, -20.0 * diagonal)
        obj.properties.value.single { it.offset == 56 }.setValue(3 * kotlin.math.PI.toFloat() / 2)
        checkGeometry(20.0, 1.0, 0.0, 0.0, 20.0)
        obj.properties.value.single { it.offset == 40 }.setValue(3f)
        checkGeometry(30.0, 1.0, 0.0, 0.0, 30.0)
        val oldFront = divider().children[4]
        obj.properties.value.single { it.offset == 44 }.setValue(33f)
        assertEquals(false, oldFront === divider().children[4])
        assertEquals(33, divider().children[4].userData.asDynamic().roomId as Int)
        val oldBack = divider().children[5]
        obj.properties.value.single { it.offset == 48 }.setValue(44f)
        assertEquals(false, oldBack === divider().children[5])
        assertEquals(44, divider().children[5].userData.asDynamic().roomId as Int)
        obj.setWorldPosition(Vector3(7.0, 11.0, 13.0))
        assertEquals(7.0, divider().position.x, 0.01)
        assertEquals(11.0, divider().position.y, 0.01)
        assertEquals(13.0, divider().position.z, 0.01)
        components.questEditorStore.setSelectedEntity(null)
        assertEquals(emptyList(), context.helpers.children.map { it.name })
        manager.setVisibleObjects(emptyList())
    }

    @Test
    fun selected_range_tracks_radius_and_position_edits() = testAsync {
        val obj = createQuestObjectModel(ObjectType.ElementalTrap).apply {
            properties.value.single { it.offset == 40 }.setValue(40f)
            setRoomInitialized()
        }
        components.questEditorStore.setCurrentQuest(createQuestModel(objects = listOf(obj)))
        val (context, manager) = manager()
        manager.setVisibleObjects(listOf(obj))
        components.questEditorStore.setSelectedEntity(obj)

        fun ring() = context.helpers.children.single { it.name == "RangeRing" }
        assertEquals(52.0, horizontalRadiusOfRing(ring()), 0.01)

        obj.properties.value.single { it.offset == 40 }.setValue(100f)
        assertEquals(82.0, horizontalRadiusOfRing(ring()), 0.01)

        obj.setWorldPosition(Vector3(7.0, 11.0, 13.0))
        assertEquals(7.0, ring().position.x, 0.01)
        assertEquals(26.0, ring().position.y, 0.01)
        assertEquals(13.0, ring().position.z, 0.01)

        manager.setVisibleObjects(emptyList())
        assertEquals(0, context.helpers.children.count { it.name == "RangeRing" })
    }

    private fun WebTestContext.manager(): Pair<QuestRenderContext, SelectionVisualizationManager> {
        val context = QuestRenderContext(
            document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
            PerspectiveCamera(),
        )
        disposer.add(context)
        val manager = disposer.add(SelectionVisualizationManager(
            components.questEditorStore, context, RoomIdRenderer(),
        ))
        return context to manager
    }

    private fun shapes(context: QuestRenderContext) =
        context.helpers.children.filter { it.name == "ObjectTriggerShape" }

    private fun horizontalRadius(shape: world.phantasmal.web.externals.three.Object3D): Double {
        val positions = shape.children[0].asDynamic().geometry.getAttribute("position").array
        var max = 0.0
        for (i in 0 until positions.length.unsafeCast<Int>() step 3) {
            val x = positions[i].unsafeCast<Double>()
            val z = positions[i + 2].unsafeCast<Double>()
            max = maxOf(max, kotlin.math.sqrt(x * x + z * z))
        }
        return max
    }

    private fun horizontalRadiusOfRing(ring: world.phantasmal.web.externals.three.Object3D): Double {
        val positions = ring.asDynamic().geometry.getAttribute("position").array
        var max = 0.0
        for (i in 0 until positions.length.unsafeCast<Int>() step 3) {
            val x = positions[i].unsafeCast<Double>()
            val z = positions[i + 2].unsafeCast<Double>()
            max = maxOf(max, kotlin.math.sqrt(x * x + z * z))
        }
        return max
    }
}
