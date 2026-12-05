package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.test.LibTestSuite
import kotlin.test.Test
import kotlin.test.assertEquals

class QuestNpcSkinTests : LibTestSuite {
    private val families = listOf(
        listOf(NpcType.Booma, NpcType.Gobooma, NpcType.Gigobooma),
        listOf(NpcType.Dimenian, NpcType.LaDimenian, NpcType.SoDimenian),
        listOf(NpcType.Hildebear, NpcType.Hildeblue),
    )

    @Test
    fun type_detection_ignores_param7_at_offset_66() {
        for (family in families) {
            for (type in family) {
                for (param7 in listOf(1, 2, 3, 11, -1, -2, 32767, -32768)) {
                    val npc = QuestNpc(type, Episode.I, 1, 0)
                    npc.data.setShort(66, param7.toShort())
                    assertEquals(type, npc.type, "$type with param7=$param7")
                    assertEquals(type.skin, npc.skin, "$type skin with param7=$param7")
                }
            }
        }
    }

    @Test
    fun changing_type_keeps_param7_bytes() {
        val npc = QuestNpc(NpcType.Booma, Episode.I, 1, 0)
        npc.data.setShort(66, -1234)
        npc.type = NpcType.Gigobooma
        assertEquals(NpcType.Gigobooma, npc.type)
        assertEquals(-1234, npc.data.getShort(66).toInt())
    }

    @Test
    fun setting_skin_only_touches_the_low_16_bits() {
        val npc = QuestNpc(NpcType.Booma, Episode.I, 1, 0)
        npc.data.setShort(66, 0x1234)
        npc.skin = 2
        assertEquals(2, npc.data.getShort(64).toInt())
        assertEquals(0x1234, npc.data.getShort(66).toInt())
    }
}
