package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.test.LibTestSuite
import kotlin.test.Test
import kotlin.test.assertEquals

class QuestNpcWaveTests : LibTestSuite {
    private fun npcWithUnusedBytes(): QuestNpc {
        val data = Buffer.withSize(NPC_BYTE_SIZE)
        data.setShort(16, 7)
        data.setUByte(18, 0xABu.toUByte())
        data.setUByte(19, 0xCDu.toUByte())
        return QuestNpc(Episode.I, 0, data)
    }

    @Test
    fun wave2_is_a_u16_and_leaves_the_unused_bytes_at_0x12_alone() {
        val npc = npcWithUnusedBytes()
        assertEquals(7, npc.wave2)

        npc.wave2 = 300
        assertEquals(300, npc.wave2)
        assertEquals(0xAB, npc.data.getUByte(18).toInt())
        assertEquals(0xCD, npc.data.getUByte(19).toInt())

        // The value is unsigned and does not read the bytes after it.
        npc.wave2 = 0xFFFF
        assertEquals(0xFFFF, npc.wave2)
        assertEquals(0xAB, npc.data.getUByte(18).toInt())
    }
}
