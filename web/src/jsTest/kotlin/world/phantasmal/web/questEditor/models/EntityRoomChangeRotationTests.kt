package world.phantasmal.web.questEditor.models

import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.fileFormats.quest.NpcType
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.psolib.fileFormats.quest.QuestNpc
import world.phantasmal.psolib.fileFormats.quest.QuestObject
import world.phantasmal.web.core.euler
import world.phantasmal.web.externals.three.Euler
import world.phantasmal.web.externals.three.Quaternion
import world.phantasmal.web.externals.three.Vector3
import world.phantasmal.web.test.WebTestContext
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestModel
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Documents what a user drag and a room change do to an entity's rotation bytes.
 *
 * - Dragging an entity inside its room only translates it: the rotation bytes must stay identical,
 *   including float-bit-pattern angles (e.g. 1048592000) that cannot survive a Float round trip.
 *   Before the fix, the drag's final "set room" step re-derived the relative rotation from the
 *   world rotation (a quaternion round trip) and rewrote the angle bytes.
 * - Moving an entity into a different room keeps its *world* rotation (within floating point
 *   tolerance). When the two rooms have the same rotation the relative rotation is unchanged, so
 *   the rotation bytes (float-bit-pattern and out-of-range angles included) are kept. When the
 *   rooms' rotations differ the relative rotation, and therefore the bytes, change by the rooms'
 *   rotation difference.
 */
class EntityRoomChangeRotationTests : WebTestSuite {
    private val angles = intArrayOf(1048592000, -1000004096, 70000, -1, 0x4000, 0x1234)

    private fun WebTestContext.room(id: Int, pos: Vector3, rot: Euler) =
        RoomModel(id, pos, rot, components.areaStore.getVariant(Episode.I, 0, 0)!!)

    private fun objectAt(a: Int): QuestObjectModel = QuestObjectModel(
        QuestObject(ObjectType.PlayerSet, floorId = 0).apply {
            data.setInt(28, a)
            data.setInt(32, a)
            data.setInt(36, a)
        },
    )

    private fun WebTestContext.npcAt(a: Int): QuestNpcModel {
        val npc = QuestNpc(NpcType.AlRappy, Episode.I, floorId = 0, wave = 0)
        npc.data.setInt(32, a)
        npc.data.setInt(36, a)
        npc.data.setInt(40, a)
        return QuestNpcModel(npc, 0, components.npcPlacementPolicy)
    }

    private fun objBytes(m: QuestObjectModel) = listOf(28, 32, 36).map { m.entity.data.getInt(it) }
    private fun npcBytes(m: QuestNpcModel) = listOf(32, 36, 40).map { m.entity.data.getInt(it) }

    private val rotatedRoom = euler(0.3, 1.1, -0.7)

    @Test
    fun dragging_inside_the_same_room_keeps_rotation_bytes_identical() = test {
        val room = room(20, Vector3(7.0, 0.0, -3.0), rotatedRoom)

        for (a in angles) {
            val obj = objectAt(a)
            val npc = npcAt(a)
            obj.setRoom(room, keepRelativeTransform = true) // what the quest loader does
            npc.setRoom(room, keepRelativeTransform = true)

            // The viewport drag: world-position updates while moving, then the command's final
            // "set room" (same room) and "set position".
            for (i in 1..5) {
                obj.setWorldPosition(Vector3(10.0 + i, 2.0, 3.0 * i))
                npc.setWorldPosition(Vector3(10.0 + i, 2.0, 3.0 * i))
            }
            obj.setRoom(room)
            npc.setRoom(room)
            obj.setPosition(obj.position.value)
            npc.setPosition(npc.position.value)

            assertEquals(listOf(a, a, a), objBytes(obj), "object angle $a")
            assertEquals(listOf(a, a, a), npcBytes(npc), "npc angle $a")
        }
    }

    @Test
    fun repeated_same_room_set_room_keeps_rotation_bytes_identical() = test {
        val room = room(20, Vector3(7.0, 0.0, -3.0), rotatedRoom)
        val obj = objectAt(1048592000)
        obj.setRoom(room, keepRelativeTransform = true)
        repeat(10) { obj.setRoom(room, keepRelativeTransform = true) }
        repeat(10) { obj.setRoom(room) }
        assertEquals(listOf(1048592000, 1048592000, 1048592000), objBytes(obj))
    }

    @Test
    fun dragging_through_the_store_inside_the_room_keeps_rotation_bytes_identical() = testAsync {
        val store = components.questEditorStore
        val room = room(20, Vector3(7.0, 0.0, -3.0), rotatedRoom)
        val obj = objectAt(1048592000)
        store.setCurrentQuest(createQuestModel(objects = listOf(obj)))
        obj.setRoom(room, keepRelativeTransform = true)

        // Both world and relative flavours of the command go through the store.
        store.setEntityWorldPosition(obj, null, Vector3(30.0, 4.0, 5.0))
        store.setEntityPosition(obj, null, Vector3(1.0, 2.0, 3.0))
        store.setEntityRoom(obj, room)
        store.setEntityWorldPosition(obj, null, Vector3(31.0, 4.0, 5.0))

        assertEquals(listOf(1048592000, 1048592000, 1048592000), objBytes(obj))
    }

    @Test
    fun moving_to_a_different_room_with_the_same_rotation_keeps_rotation_bytes_identical() = test {
        val roomA = room(20, Vector3(7.0, 0.0, -3.0), rotatedRoom)
        val roomB = room(30, Vector3(-40.0, 5.0, 12.0), euler(0.3, 1.1, -0.7))

        for (a in angles) {
            val obj = objectAt(a)
            val npc = npcAt(a)
            obj.setRoom(roomA, keepRelativeTransform = true)
            npc.setRoom(roomA, keepRelativeTransform = true)
            val worldBefore = Euler().copy(obj.worldRotation.value)
            val posBefore = obj.worldPosition.value.clone()

            obj.setRoom(roomB)
            npc.setRoom(roomB)

            assertEquals(listOf(a, a, a), objBytes(obj), "object angle $a")
            assertEquals(listOf(a, a, a), npcBytes(npc), "npc angle $a")
            assertEquals(30, obj.entity.roomId.toInt())
            assertTrue(angleBetween(worldBefore, obj.worldRotation.value) < 1e-6, "world rotation, angle $a")
            assertTrue(posBefore.distanceTo(obj.worldPosition.value) < 1e-6, "world position, angle $a")
        }
    }

    @Test
    fun moving_to_a_different_room_preserves_the_world_rotation() = test {
        val roomA = room(20, Vector3(7.0, 0.0, -3.0), rotatedRoom)
        val roomB = room(30, Vector3(-40.0, 5.0, 12.0), euler(-0.4, 2.5, 0.9))

        for (a in angles) {
            val obj = objectAt(a)
            obj.setRoom(roomA, keepRelativeTransform = true)
            val worldBefore = obj.worldRotation.value.let { Euler().copy(it) }
            val posBefore = obj.worldPosition.value.clone()

            obj.setRoom(roomB)

            assertEquals(30, obj.roomId.value)
            assertEquals(30, obj.entity.roomId.toInt())
            assertTrue(angleBetween(worldBefore, obj.worldRotation.value) < 1e-6, "world rotation, angle $a")
            assertTrue(posBefore.distanceTo(obj.worldPosition.value) < 1e-6, "world position, angle $a")

            // The stored (room-relative) rotation must be the one that, combined with the new
            // room, gives the old world rotation. The bytes themselves may differ from the input.
            val q = Quaternion().setFromEuler(obj.rotation.value)
            q.multiply(Quaternion().setFromEuler(roomB.rotation))
            val worldFromRelative = Quaternion().setFromEuler(worldBefore)
            assertTrue(abs(abs(dot(q, worldFromRelative)) - 1.0) < 1e-6, "relative rotation, angle $a")
        }
    }

    private fun dot(a: Quaternion, b: Quaternion) = a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w

    private fun angleBetween(a: Euler, b: Euler): Double {
        val qa = Quaternion().setFromEuler(a)
        val qb = Quaternion().setFromEuler(b)
        return 2.0 * kotlin.math.acos(minOf(1.0, abs(dot(qa, qb))))
    }
}
