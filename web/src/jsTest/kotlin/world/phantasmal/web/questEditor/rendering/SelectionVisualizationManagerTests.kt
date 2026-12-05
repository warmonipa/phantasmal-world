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
    fun visualizations_follow_selection_and_rendered_object_visibility() = testAsync {
        val obj = createQuestObjectModel(ObjectType.ObjRoomID).apply {
            entity.data.setFloat(40, 2.0f)
            setRoomInitialized()
        }
        components.questEditorStore.setCurrentQuest(createQuestModel(objects = listOf(obj)))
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
        assertEquals(0, context.helpers.children.size)

        manager.setVisibleObjects(listOf(obj))
        assertEquals(1, context.helpers.children.size)

        manager.setVisibleObjects(emptyList())
        assertEquals(0, context.helpers.children.size)

        manager.setVisibleObjects(listOf(obj))
        assertEquals(1, context.helpers.children.size)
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
        assertEquals(1, context.helpers.children.size)
        // 40 / 2 + 30 = 50; the ring is drawn 2 units thick on each side.
        assertEquals(52.0, outerRingRadius(context.helpers.children[0]), 0.01)

        // Editing the property redraws the circle.
        trap.properties.value.single { it.offset == 40 }.setValue(100.0f)
        assertEquals(1, context.helpers.children.size)
        assertEquals(82.0, outerRingRadius(context.helpers.children[0]), 0.01)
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
}
