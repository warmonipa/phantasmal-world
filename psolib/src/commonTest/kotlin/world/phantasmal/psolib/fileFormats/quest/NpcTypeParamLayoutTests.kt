package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.test.LibTestSuite
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Enemy entries store param6 as an int16 at 0x40 and param7 as an int16 at 0x42 (newserv
 * EnemySetEntry). A property wider than 16 bits at offset 64 would clobber param7.
 */
class NpcTypeParamLayoutTests : LibTestSuite {
    @Test
    fun no_npc_property_at_offset_64_is_wider_than_16_bits() {
        for (type in NpcType.entries) {
            for (prop in type.properties) {
                if (prop.offset == 64) {
                    assertEquals(
                        EntityPropType.I16,
                        prop.type,
                        "${type.uniqueName}: ${prop.name} at offset 64 must be an I16.",
                    )
                }
            }
        }
    }

    @Test
    fun enemies_with_param6_expose_param7_at_offset_66() {
        for (type in NpcType.entries) {
            if (!type.enemy || type.properties.none { it.offset == 64 }) continue

            val prop7 = type.properties.singleOrNull { it.offset == 66 }
            assertNotNull(prop7, "${type.uniqueName} has no property at offset 66.")
            assertEquals(EntityPropType.I16, prop7.type, type.uniqueName)
        }
    }

    @Test
    fun grouping_enemies_name_param7_group_id() {
        val groupTypes = listOf(
            NpcType.Booma, NpcType.Gobooma, NpcType.Gigobooma,
            NpcType.EvilShark, NpcType.PalShark, NpcType.GuilShark,
            NpcType.Dimenian, NpcType.LaDimenian, NpcType.SoDimenian,
            NpcType.Dimenian2, NpcType.LaDimenian2, NpcType.SoDimenian2,
            NpcType.Merillia, NpcType.Meriltas,
            NpcType.Dolmolm, NpcType.Dolmdarl,
            NpcType.Boota, NpcType.ZeBoota, NpcType.BaBoota,
            NpcType.Goran, NpcType.PyroGoran, NpcType.GoranDetonator,
        )

        for (type in groupTypes) {
            val prop7 = type.properties.singleOrNull { it.offset == 66 }
            assertNotNull(prop7, type.uniqueName)
            assertEquals("Group ID", prop7.name, type.uniqueName)
        }
    }

    @Test
    fun other_enemies_call_param7_param_7() {
        assertEquals("Param 7", NpcType.Hildebear.properties.single { it.offset == 66 }.name)
        assertTrue(NpcType.Hildebear.properties.none { it.offset == 66 && it.name == "Group ID" })
    }

    @Test
    fun npcs_with_a_hide_register_also_expose_the_visibility_register() {
        var checked = 0
        for (type in NpcType.entries) {
            if (type.properties.none { it.name == "Hide register" }) continue
            checked++

            val visibility = type.properties.singleOrNull { it.offset == 48 }
            assertEquals("Visibility register", visibility?.name, type.uniqueName)
            assertEquals(EntityPropType.F32, visibility?.type, type.uniqueName)
            // The script label logic keys on these two and must not move.
            assertEquals("Object number", type.properties.single { it.offset == 56 }.name)
            assertEquals("Script label", type.properties.single { it.offset == 60 }.name)
        }
        assertTrue(checked > 50, "Expected many friendly NPCs, found $checked.")
    }

    @Test
    fun slimes_name_param7_as_non_bb_force_rare() {
        for (type in listOf(NpcType.PofuillySlime, NpcType.PouillySlime)) {
            val prop = type.properties.single { it.offset == 66 }
            assertEquals("Force rare", prop.name, type.uniqueName)
            assertTrue(prop.description!!.contains("Not Blue Burst"), type.uniqueName)
        }
    }

    @Test
    fun force_rare_descriptions_follow_newserv() {
        val hildebear = NpcType.Hildebear.properties.single { it.name == "Force rare" }
        assertTrue(hildebear.description!!.startsWith("1 or more"))
        val rappy = NpcType.RagRappy.properties.single { it.name == "Force rare" }
        assertTrue(rappy.description!!.contains("Blue Burst"))
        assertTrue(rappy.description!!.contains("non-zero"))
    }
}
