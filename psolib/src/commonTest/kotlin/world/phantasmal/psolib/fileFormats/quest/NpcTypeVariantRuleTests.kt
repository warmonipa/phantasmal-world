package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.test.LibTestSuite
import kotlin.test.Test
import kotlin.test.assertEquals

/** Variant selection from param6 (skin) follows newserv Map.cc (enemy definitions). */
class NpcTypeVariantRuleTests : LibTestSuite {
    private fun detect(base: NpcType, param6: Int): NpcType {
        val npc = QuestNpc(base, base.episode!!, base.areaIds.first(), 0)
        npc.skin = param6
        return npcTypeFromQuestNpc(npc)
    }

    /** [variants] are the types for param6 = 0, 1, 2 (clamp(param6, 0, 2)). */
    private fun assertThreeWay(vararg variants: NpcType) {
        for ((p6, expected) in listOf(
            -100 to 0, -1 to 0, 0 to 0, 1 to 1, 2 to 2, 3 to 2, 100 to 2, 32767 to 2,
        ).map { it.first to variants[it.second] }) {
            assertEquals(expected, detect(variants[0], p6), "${variants[0]} param6=$p6")
        }
    }

    /** [low] for param6 <= 0, [high] for param6 > 0. */
    private fun assertPositive(low: NpcType, high: NpcType) {
        for (p6 in listOf(-32768, -2, -1, 0)) assertEquals(low, detect(low, p6), "$low param6=$p6")
        for (p6 in listOf(1, 2, 3, 100, 32767)) assertEquals(high, detect(low, p6), "$low param6=$p6")
    }

    @Test
    fun three_way_families_clamp_param6_to_0_2() {
        assertThreeWay(NpcType.Booma, NpcType.Gobooma, NpcType.Gigobooma)
        assertThreeWay(NpcType.EvilShark, NpcType.PalShark, NpcType.GuilShark)
        assertThreeWay(NpcType.Dimenian, NpcType.LaDimenian, NpcType.SoDimenian)
        assertThreeWay(NpcType.Boota, NpcType.ZeBoota, NpcType.BaBoota)
        assertThreeWay(NpcType.Goran, NpcType.PyroGoran, NpcType.GoranDetonator)
    }

    @Test
    fun two_way_positive_families_use_param6_greater_than_zero() {
        assertPositive(NpcType.SinowBerill, NpcType.SinowSpigell)
        assertPositive(NpcType.Merillia, NpcType.Meriltas)
        assertPositive(NpcType.UlGibbon, NpcType.ZolGibbon)
        assertPositive(NpcType.Dolmolm, NpcType.Dolmdarl)
        assertPositive(NpcType.SinowZoa, NpcType.SinowZele)
        assertPositive(NpcType.Hildebear, NpcType.Hildeblue)
    }

    @Test
    fun dubchik_uses_param6_not_equal_to_zero() {
        for (p6 in listOf(-1, 1, 2, 3, -32768)) assertEquals(NpcType.Gilchic, detect(NpcType.Dubchic, p6), "p6=$p6")
        assertEquals(NpcType.Dubchic, detect(NpcType.Dubchic, 0))
    }

    @Test
    fun blue_burst_flag_families_use_the_lowest_bit() {
        val pairs = listOf(
            NpcType.MerissaA to NpcType.MerissaAA,
            NpcType.Zu to NpcType.Pazuzu,
            NpcType.Dorphon to NpcType.DorphonEclair,
        )
        for ((low, high) in pairs) {
            for (p6 in listOf(0, 2, 4, -2, 256)) assertEquals(low, detect(low, p6), "$low p6=$p6")
            for (p6 in listOf(1, 3, -1, 257)) assertEquals(high, detect(low, p6), "$low p6=$p6")
        }
    }

    private fun detectRappy(base: NpcType, param6: Int, version: Version?): NpcType {
        val npc = QuestNpc(base, base.episode!!, base.areaIds.first(), 0)
        if (version != null) npc.version = version
        npc.skin = param6
        return npcTypeFromQuestNpc(npc)
    }

    @Test
    fun rappy_rare_uses_the_lowest_bit_on_blue_burst_in_every_episode() {
        for (v in listOf(null, Version.BB_V4)) {
            assertEquals(NpcType.RagRappy, detectRappy(NpcType.RagRappy, 0, v), "ep1 $v")
            assertEquals(NpcType.RagRappy, detectRappy(NpcType.RagRappy, 2, v), "ep1 $v")
            assertEquals(NpcType.AlRappy, detectRappy(NpcType.RagRappy, 1, v), "ep1 $v")
            assertEquals(NpcType.AlRappy, detectRappy(NpcType.RagRappy, -1, v), "ep1 $v")
            assertEquals(NpcType.RagRappy2, detectRappy(NpcType.RagRappy2, 2, v), "ep2 $v")
            assertEquals(NpcType.LoveRappy, detectRappy(NpcType.RagRappy2, 1, v), "ep2 $v")
            assertEquals(NpcType.SandRappy, detectRappy(NpcType.SandRappy, 2, v), "ep4 $v")
            assertEquals(NpcType.DelRappy, detectRappy(NpcType.SandRappy, 3, v), "ep4 $v")
        }
    }

    @Test
    fun rappy_rare_is_nonzero_on_other_versions() {
        for (v in listOf(Version.GC_V3, Version.DC_V2, Version.PC_V2, Version.GC_NTE)) {
            assertEquals(NpcType.RagRappy, detectRappy(NpcType.RagRappy, 0, v), "$v")
            assertEquals(NpcType.AlRappy, detectRappy(NpcType.RagRappy, 1, v), "$v")
            assertEquals(NpcType.AlRappy, detectRappy(NpcType.RagRappy, 2, v), "$v")
            assertEquals(NpcType.LoveRappy, detectRappy(NpcType.RagRappy2, 2, v), "$v")
        }
    }

    @Test
    fun mericarol_family_maps_0_1_2_and_treats_other_values_as_mericarol() {
        assertEquals(NpcType.Mericarol, detect(NpcType.Mericarol, 0))
        assertEquals(NpcType.Merikle, detect(NpcType.Mericarol, 1))
        assertEquals(NpcType.Mericus, detect(NpcType.Mericarol, 2))
        for (p6 in listOf(-1, 3, 100)) assertEquals(NpcType.Mericarol, detect(NpcType.Mericarol, p6), "p6=$p6")
    }

    @Test
    fun setting_a_variant_type_writes_a_param6_that_detects_the_same_type() {
        val types = listOf(
            NpcType.Booma, NpcType.Gobooma, NpcType.Gigobooma, NpcType.EvilShark, NpcType.PalShark,
            NpcType.GuilShark, NpcType.Dimenian, NpcType.LaDimenian, NpcType.SoDimenian,
            NpcType.Dimenian2, NpcType.LaDimenian2, NpcType.SoDimenian2, NpcType.Boota,
            NpcType.ZeBoota, NpcType.BaBoota, NpcType.Goran, NpcType.PyroGoran,
            NpcType.GoranDetonator, NpcType.SinowBerill, NpcType.SinowSpigell, NpcType.Merillia,
            NpcType.Meriltas, NpcType.UlGibbon, NpcType.ZolGibbon, NpcType.Dolmolm,
            NpcType.Dolmdarl, NpcType.SinowZoa, NpcType.SinowZele, NpcType.Hildebear,
            NpcType.Hildeblue, NpcType.Hildebear2, NpcType.Hildeblue2, NpcType.Dubchic,
            NpcType.Gilchic, NpcType.Dubchic2, NpcType.Gilchic2, NpcType.MerissaA,
            NpcType.MerissaAA, NpcType.Zu, NpcType.Pazuzu, NpcType.Dorphon,
            NpcType.DorphonEclair, NpcType.RagRappy, NpcType.AlRappy, NpcType.RagRappy2,
            NpcType.LoveRappy, NpcType.SandRappy, NpcType.DelRappy, NpcType.Mericarol,
            NpcType.Merikle, NpcType.Mericus, NpcType.SaintMilion, NpcType.Shambertin,
            NpcType.PoisonLily, NpcType.NarLily, NpcType.PoisonLily2, NpcType.NarLily2,
        )
        for (type in types) {
            val npc = QuestNpc(type, type.episode!!, type.areaIds.first(), 0)
            assertEquals(type, npcTypeFromQuestNpc(npc), "$type round trip")
        }
    }

    @Test
    fun saint_milion_family_uses_the_lowest_bit() {
        assertEquals(NpcType.SaintMilion, detect(NpcType.SaintMilion, 2))
        assertEquals(NpcType.Shambertin, detect(NpcType.SaintMilion, 3))
    }

    private fun slime(version: Version, param2: Float = 0f, param7: Short = 0): QuestNpc {
        val npc = QuestNpc(NpcType.PofuillySlime, Episode.I, 3, 0, version)
        npc.data.setFloat(48, param2)
        npc.data.setShort(66, param7)
        return npc
    }

    @Test
    fun slime_rare_is_param7_bit0_on_non_blue_burst_versions() {
        for (v in Version.entries.filter { it != Version.BB_V4 }) {
            assertEquals(NpcType.PouillySlime, npcTypeFromQuestNpc(slime(v, param7 = 1)), "$v p7=1")
            assertEquals(NpcType.PouillySlime, npcTypeFromQuestNpc(slime(v, param7 = 3)), "$v p7=3")
            assertEquals(NpcType.PofuillySlime, npcTypeFromQuestNpc(slime(v, param7 = 2)), "$v p7=2")
            assertEquals(NpcType.PofuillySlime, npcTypeFromQuestNpc(slime(v, param7 = 0)), "$v p7=0")
            // param2 is never read by the client.
            assertEquals(NpcType.PofuillySlime, npcTypeFromQuestNpc(slime(v, param2 = 1f)), "$v p2=1")
        }
    }

    @Test
    fun slime_is_always_pofuilly_on_blue_burst() {
        assertEquals(NpcType.PofuillySlime, npcTypeFromQuestNpc(slime(Version.BB_V4, param7 = 1)))
        assertEquals(NpcType.PofuillySlime, npcTypeFromQuestNpc(slime(Version.BB_V4, param2 = 1f)))
        assertEquals(NpcType.PofuillySlime, npcTypeFromQuestNpc(slime(Version.BB_V4, param2 = 1f, param7 = 1)))
    }

    @Test
    fun slime_type_setter_only_touches_param7_bit0_on_non_blue_burst() {
        for (v in Version.entries.filter { it != Version.BB_V4 }) {
            val npc = slime(v, param2 = 7f, param7 = 0x1236)
            npc.type = NpcType.PouillySlime
            assertEquals(0x1237, npc.data.getShort(66).toInt(), "$v set")
            assertEquals(7f, npc.data.getFloat(48), "$v param2")
            assertEquals(NpcType.PouillySlime, npc.type)
            npc.type = NpcType.PofuillySlime
            assertEquals(0x1236, npc.data.getShort(66).toInt(), "$v clear")
            assertEquals(7f, npc.data.getFloat(48), "$v param2")
            assertEquals(NpcType.PofuillySlime, npc.type)
        }
    }

    @Test
    fun slime_type_setter_leaves_bytes_unchanged_on_blue_burst() {
        val npc = slime(Version.BB_V4, param2 = 1f, param7 = 0x0101)
        val before = npc.data.size.let { n -> List(n) { npc.data.getByte(it) } }
        npc.type = NpcType.PouillySlime
        assertEquals(before, List(npc.data.size) { npc.data.getByte(it) })
        assertEquals(NpcType.PofuillySlime, npc.type)
    }

    @Test
    fun slime_availability_excludes_pouilly_only_on_blue_burst() {
        assertEquals(false, NpcType.PouillySlime.isAvailableIn(Version.BB_V4))
        assertEquals(true, NpcType.PofuillySlime.isAvailableIn(Version.BB_V4))
        for (v in Version.entries.filter { it != Version.BB_V4 }) {
            assertEquals(true, NpcType.PouillySlime.isAvailableIn(v), "$v")
        }
    }

    @Test
    fun slime_type_round_trips_per_non_blue_burst_version() {
        for (v in Version.entries.filter { it != Version.BB_V4 }) {
            for (type in listOf(NpcType.PofuillySlime, NpcType.PouillySlime)) {
                val npc = QuestNpc(type, Episode.I, 3, 0, v)
                assertEquals(type, npcTypeFromQuestNpc(npc), "$v $type")
            }
        }
    }
}
