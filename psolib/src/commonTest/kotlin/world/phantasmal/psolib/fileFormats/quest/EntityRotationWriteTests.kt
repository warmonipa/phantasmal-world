package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.fileFormats.Vec3
import world.phantasmal.psolib.test.LibTestSuite
import kotlin.test.Test
import kotlin.math.PI
import kotlin.test.assertEquals

class EntityRotationWriteTests : LibTestSuite {
    private fun wrap(rad: Float): Float = rad.toDouble().mod(2 * PI).toFloat()

    @Test
    fun object_rotation_write_keeps_angles_congruent_mod_0x10000() {
        val data = Buffer.withSize(OBJECT_BYTE_SIZE)
        data.setInt(28, -1)
        data.setInt(32, 70000)
        data.setInt(36, 991)
        val obj = QuestObject(1, data)

        val r = obj.rotation
        obj.setRotation(wrap(r.x), wrap(r.y), wrap(r.z))
        assertEquals(-1, data.getInt(28))
        assertEquals(70000, data.getInt(32))
        assertEquals(991, data.getInt(36))

        // A real change still writes.
        obj.setRotation(wrap(r.x), wrap(r.y), 0f)
        assertEquals(0, data.getInt(36))
    }

    @Test
    fun npc_rotation_write_keeps_angles_congruent_mod_0x10000() {
        val data = Buffer.withSize(NPC_BYTE_SIZE)
        data.setInt(32, -1)
        data.setInt(36, 70000)
        val npc = QuestNpc(Episode.I, 0, data)

        val r = npc.rotation
        npc.setRotation(wrap(r.x), wrap(r.y), wrap(r.z))
        assertEquals(-1, data.getInt(32))
        assertEquals(70000, data.getInt(36))
    }

    private val floatBitAngles = intArrayOf(
        1048592000, -1000004096, Int.MIN_VALUE, Int.MAX_VALUE, -1, 70000, -1082130432, 0,
    )

    @Test
    fun unedited_object_rotation_write_never_changes_bytes_for_any_stored_angle() {
        for (a in floatBitAngles) {
            val data = Buffer.withSize(OBJECT_BYTE_SIZE)
            data.setInt(28, a)
            data.setInt(32, a)
            data.setInt(36, a)
            val obj = QuestObject(1, data)

            val r = obj.rotation
            obj.setRotation(r.x, r.y, r.z)
            assertEquals(listOf(a, a, a), listOf(data.getInt(28), data.getInt(32), data.getInt(36)), "raw $a")

            obj.setRotation(wrap(r.x), wrap(r.y), wrap(r.z))
            assertEquals(listOf(a, a, a), listOf(data.getInt(28), data.getInt(32), data.getInt(36)), "wrapped $a")
        }
    }

    @Test
    fun unedited_npc_rotation_write_never_changes_bytes_for_any_stored_angle() {
        for (a in floatBitAngles) {
            val data = Buffer.withSize(NPC_BYTE_SIZE)
            data.setInt(32, a)
            data.setInt(36, a)
            data.setInt(40, a)
            val npc = QuestNpc(Episode.I, 0, data)
            val before = listOf(data.getInt(32), data.getInt(36), data.getInt(40))

            val r = npc.rotation
            npc.setRotation(r.x, r.y, r.z)
            assertEquals(before, listOf(data.getInt(32), data.getInt(36), data.getInt(40)), "raw $a")

            npc.setRotation(wrap(r.x), wrap(r.y), wrap(r.z))
            assertEquals(before, listOf(data.getInt(32), data.getInt(36), data.getInt(40)), "wrapped $a")
        }
    }

    @Test
    fun repeated_keep_rewrites_never_change_non_idempotent_wrapped_angles() {
        for (a in intArrayOf(-21102593, -21102591, -21102592, -10551296, -196608)) {
            val data = Buffer.withSize(OBJECT_BYTE_SIZE)
            data.setInt(28, a)
            data.setInt(32, a)
            data.setInt(36, a)
            val obj = QuestObject(1, data)

            var r = obj.rotation
            repeat(3) {
                // Each pass is what setRoom(keep) does: wrap the current rotation, write it, re-read.
                obj.setRotation(wrap(r.x), wrap(r.y), wrap(r.z))
                r = obj.rotation
                // The editor's model rotation holds the wrapped value, so feed that back in.
                r = Vec3(wrap(r.x), wrap(r.y), wrap(r.z))
                assertEquals(listOf(a, a, a), listOf(data.getInt(28), data.getInt(32), data.getInt(36)), "stored $a")
            }
        }
    }
}
