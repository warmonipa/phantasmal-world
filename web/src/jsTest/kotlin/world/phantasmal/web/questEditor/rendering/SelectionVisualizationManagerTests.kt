package world.phantasmal.web.questEditor.rendering

import kotlinx.browser.document
import org.w3c.dom.HTMLCanvasElement
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.externals.three.PerspectiveCamera
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestModel
import world.phantasmal.web.test.createQuestObjectModel
import kotlin.js.unsafeCast
import kotlin.test.Test
import kotlin.test.assertEquals

class SelectionVisualizationManagerTests : WebTestSuite {
    @Test
    fun boss_warp_range_is_fixed_20_in_vol_opt_area() = testAsync {
        val boss = createQuestObjectModel(ObjectType.Poison, floorId = 13).apply { setRoomInitialized() }
        boss.properties.value.single { it.offset == 40 }.setValue(90f)
        components.questEditorStore.setCurrentQuest(createQuestModel(objects = listOf(boss)))
        val context = QuestRenderContext(
            document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
            PerspectiveCamera(),
        )
        val manager = disposer.add(SelectionVisualizationManager(
            components.questEditorStore, context, RoomIdRenderer(),
        ))
        disposer.add(context)
        components.questEditorStore.setSelectedEntity(boss)
        manager.setVisibleObjects(listOf(boss))
        assertVisualizations(context, rings = 1, fills = 1, roomIdRanges = 0)
        assertEquals(22.0, outerRingHorizontalRadius(context.helpers.children.single { it.name == "RangeRing" }), 0.01)
    }

    @Test
    fun visualizations_follow_selection_and_rendered_object_visibility() = testAsync {
        val obj = createQuestObjectModel(ObjectType.ObjRoomID).apply {
            entity.data.setFloat(40, 2.0f)
            setRoomInitialized()
        }
        val other = createQuestObjectModel(ObjectType.EventCollision).apply {
            properties.value.single { it.offset == 40 }.setValue(25.0f)
            setRoomInitialized()
        }
        components.questEditorStore.setCurrentQuest(createQuestModel(objects = listOf(obj, other)))
        val context = QuestRenderContext(
            document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
            PerspectiveCamera(),
        )
        val manager = disposer.add(
            SelectionVisualizationManager(
                components.questEditorStore,
                context,
                RoomIdRenderer(),
            )
        )
        disposer.add(context)

        components.questEditorStore.setSelectedEntity(obj)
        assertVisualizations(context, rings = 0, fills = 0, roomIdRanges = 0)

        manager.setVisibleObjects(listOf(obj, other))
        assertVisualizations(context, rings = 2, fills = 1, roomIdRanges = 1)

        components.questEditorStore.setSelectedEntity(null)
        assertVisualizations(context, rings = 2, fills = 0, roomIdRanges = 0)

        components.questEditorStore.setHighlightedEntity(obj)
        assertVisualizations(context, rings = 2, fills = 1, roomIdRanges = 0)

        manager.setVisibleObjects(emptyList())
        assertVisualizations(context, rings = 0, fills = 0, roomIdRanges = 0)

        manager.setVisibleObjects(listOf(obj))
        assertVisualizations(context, rings = 1, fills = 1, roomIdRanges = 0)

        components.questEditorStore.setHighlightedEntity(null)
        assertVisualizations(context, rings = 1, fills = 0, roomIdRanges = 0)
    }

    @Test
    fun laser_fence_collision_rectangle_matches_the_true_collision_area() = testAsync {
        // Props are half extents (newserv doubles them). Param2 (offset 44) is transverse to the
        // lasers, which run along the fence's local Z axis; param3 (offset 48) is parallel.
        val fence = createQuestObjectModel(ObjectType.LaserFenceEx).apply {
            properties.value.single { it.offset == 44 }.setValue(50.0f)
            properties.value.single { it.offset == 48 }.setValue(100.0f)
            setRoomInitialized()
        }
        components.questEditorStore.setCurrentQuest(createQuestModel(objects = listOf(fence)))
        val context = QuestRenderContext(
            document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
            PerspectiveCamera(),
        )
        val manager = disposer.add(
            SelectionVisualizationManager(
                components.questEditorStore,
                context,
                RoomIdRenderer(),
            )
        )
        disposer.add(context)

        components.questEditorStore.setSelectedEntity(fence)
        manager.setVisibleObjects(listOf(fence))
        assertEquals(1, context.helpers.children.size)

        val mesh = context.helpers.children[0].asDynamic()
        val positions = mesh.geometry.getAttribute("position").array.unsafeCast<Array<Float>>()
        var maxX = 0.0
        var maxZ = 0.0
        for (i in positions.indices step 3) {
            maxX = maxOf(maxX, kotlin.math.abs(positions[i].toDouble()))
            maxZ = maxOf(maxZ, kotlin.math.abs(positions[i + 2].toDouble()))
        }

        // The outline's outer edge is half a strip thickness (1.5) beyond the collision edge.
        assertEquals(50.0 + 1.5, maxX, 0.01)
        assertEquals(100.0 + 1.5, maxZ, 0.01)
    }

    @Test
    fun mine_trap_range_circle_uses_the_real_trigger_radius() = testAsync {
        val trap = createQuestObjectModel(ObjectType.ElementalTrap).apply {
            properties.value.single { it.offset == 40 }.setValue(40.0f)
            setRoomInitialized()
        }
        components.questEditorStore.setCurrentQuest(createQuestModel(objects = listOf(trap)))
        val context = QuestRenderContext(
            document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
            PerspectiveCamera(),
        )
        val manager = disposer.add(
            SelectionVisualizationManager(
                components.questEditorStore,
                context,
                RoomIdRenderer(),
            )
        )
        disposer.add(context)

        components.questEditorStore.setSelectedEntity(trap)
        manager.setVisibleObjects(listOf(trap))
        assertVisualizations(context, rings = 1, fills = 1, roomIdRanges = 0)
        // 40 / 2 + 30 = 50; the ring is drawn 2 units thick on each side.
        assertEquals(52.0, outerRingRadius(context.helpers.children.single { it.name == "RangeRing" }), 0.01)

        // Editing the property redraws the circle.
        trap.properties.value.single { it.offset == 40 }.setValue(100.0f)
        assertVisualizations(context, rings = 1, fills = 1, roomIdRanges = 0)
        assertEquals(82.0, outerRingRadius(context.helpers.children.single { it.name == "RangeRing" }), 0.01)

        components.questEditorStore.setSelectedEntity(null)
        assertVisualizations(context, rings = 1, fills = 0, roomIdRanges = 0)
    }

    private fun assertVisualizations(
        context: QuestRenderContext,
        rings: Int,
        fills: Int,
        roomIdRanges: Int,
    ) {
        val names = context.helpers.children.map { it.name }
        assertEquals(rings, names.count { it == "RangeRing" }, "Always-on rings")
        assertEquals(fills, names.count { it == "RangeFill" }, "Selected or hovered fills")
        assertEquals(roomIdRanges, names.count { it.startsWith("RoomIdRangeVisualization_") }, "Selected room ID ranges")
        assertEquals(rings + fills + roomIdRanges, names.size, "Unexpected helper visualizations")
    }

    private fun outerRingRadius(ring: dynamic): Double {
        val positions = ring.geometry.getAttribute("position").array.unsafeCast<Array<Float>>()
        var max = 0.0
        for (i in positions.indices step 3) {
            val x = positions[i].toDouble()
            val y = positions[i + 1].toDouble()
            val z = positions[i + 2].toDouble()
            max = maxOf(max, kotlin.math.sqrt(x * x + y * y + z * z))
        }
        return max
    }

    private fun outerRingHorizontalRadius(ring: dynamic): Double {
        val positions = ring.geometry.getAttribute("position").array.unsafeCast<Array<Float>>()
        var max = 0.0
        for (i in positions.indices step 3) {
            val x = positions[i].toDouble()
            val z = positions[i + 2].toDouble()
            max = maxOf(max, kotlin.math.sqrt(x * x + z * z))
        }
        return max
    }
}
