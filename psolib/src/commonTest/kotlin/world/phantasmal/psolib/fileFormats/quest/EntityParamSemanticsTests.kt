package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.test.LibTestSuite
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Targeted assertions for the user-decided parameter names and the semantic corrections of the
 * entity parameter rename (batch 2). The full text of every definition is pinned by the golden
 * snapshot in the jvmTest source set; these tests state *why* each name is what it is.
 */
class EntityParamSemanticsTests : LibTestSuite {
    private fun EntityType.prop(offset: Int): EntityProp =
        assertNotNull(properties.singleOrNull { it.offset == offset }, "$uniqueName has no single prop at $offset")

    private fun EntityProp.assertIs(name: String, type: EntityPropType, vararg inDescription: String) {
        assertEquals(name, this.name)
        assertEquals(type, this.type, name)
        for (s in inDescription) {
            assertTrue(description.orEmpty().contains(s), "$name description lacks \"$s\": $description")
        }
    }

    @Test
    fun ul_and_zol_gibbon_use_group_id_and_spawn_type() {
        for (type in listOf(NpcType.UlGibbon, NpcType.ZolGibbon)) {
            type.prop(44).assertIs("Group ID", EntityPropType.F32)
            type.prop(48).assertIs("Spawn type", EntityPropType.F32)
        }
        NpcType.UlGibbon.prop(48).assertIs("Spawn type", EntityPropType.F32, "spot appear", "jump appear")
    }

    @Test
    fun delsaber_and_gibbles_use_target_preference_and_the_shield_hp_delta() {
        for (type in listOf(NpcType.Delsaber, NpcType.Delsaber2)) {
            type.prop(44).assertIs("Shield max HP delta", EntityPropType.F32)
            type.prop(48).assertIs("Target preference", EntityPropType.F32, "prejudice")
        }
        NpcType.Gibbles.prop(48).assertIs("Target preference", EntityPropType.F32, "prejudice")
    }

    @Test
    fun sinow_beat_and_gold_expose_mirage_and_gold_switches() {
        for (type in listOf(NpcType.SinowBeat, NpcType.SinowGold)) {
            type.prop(44).assertIs("Disable mirage", EntityPropType.F32, "mirage")
            type.prop(48).assertIs("Sinow Gold", EntityPropType.F32, "Sinow Beat")
        }
    }

    @Test
    fun barbarous_wolf_variant_is_param2() {
        for (type in listOf(NpcType.SavageWolf, NpcType.BarbarousWolf, NpcType.SavageWolf2, NpcType.BarbarousWolf2)) {
            type.prop(48).assertIs("Barbarous variant", EntityPropType.F32, "Barbarous Wolf")
        }
    }

    @Test
    fun npc_param4_is_object_number_for_every_type_that_has_it() {
        var checked = 0
        for (type in NpcType.entries) {
            val p = type.properties.firstOrNull { it.offset == 56 && it.name == "Object number" } ?: continue
            checked++
            assertEquals(EntityPropType.F32, p.type, type.uniqueName)
            assertTrue("NPC object number" in p.description.orEmpty(), type.uniqueName)
        }
        assertEquals(62, checked, "Update when an NPC type gains or loses Object number.")
        assertTrue(NpcType.entries.none { t -> t.properties.any { it.name == "Character ID" } })
    }

    @Test
    fun recobox_exit_direction_legend_has_floor_ceiling_and_wall() {
        val d = NpcType.Recobox.prop(64).also {
            it.assertIs("Recon exit direction", EntityPropType.I16)
        }.description.orEmpty()
        assertTrue("0 or less = floor" in d, d)
        assertTrue("1 = ceiling" in d, d)
        assertTrue("2 or more = wall" in d, d)
    }

    @Test
    fun force_rare_rules_differ_by_family() {
        NpcType.Hildebear.prop(64).assertIs("Force rare", EntityPropType.I16, "1 or more")
        NpcType.Dorphon.prop(64).assertIs("Force rare", EntityPropType.I16, "lowest bit")
        NpcType.MerissaA.prop(64).assertIs("Force rare", EntityPropType.I16, "Blue Burst only", "lowest bit")
        NpcType.RagRappy.prop(64).assertIs("Force rare", EntityPropType.I16, "Blue Burst", "lowest bit", "non-zero")
        NpcType.PofuillySlime.prop(66).assertIs("Force rare", EntityPropType.I16, "Not Blue Burst", "Ignored on Blue Burst", "0.1%", "0.2%", "server", "newserv", "Verified on DC v2, GC v3 and Blue Burst")
        NpcType.PouillySlime.prop(48).assertIs("Param 2", EntityPropType.F32, "DC v2, GC v3 or Blue Burst (verified)", "newserv")
    }

    @Test
    fun player_set_exposes_player_slot_and_arrival_type() {
        ObjectType.PlayerSet.prop(40).assertIs("Player slot", EntityPropType.F32, "Client ID 0 to 3", "rounds")
        ObjectType.PlayerSet.prop(52).assertIs("Arrival type", EntityPropType.I32, "previous floor", "later floor", "Quest Warp", "Not a boolean")
        ObjectType.QuestWarp.prop(40).assertIs("Target arrival type", EntityPropType.F32, "offset 52", "2 or greater")
        assertTrue(ObjectType.PlayerSet.properties.none { it.name == "Return flag" || it.name == "Slot ID" })
    }

    @Test
    fun radar_icon_param2_is_unused_and_colour_rules_are_documented() {
        ObjectType.RadarIcon.prop(44).assertIs("Unused (param2)", EntityPropType.F32, "Not read")
        ObjectType.RadarIcon.prop(52).assertIs("Use custom color", EntityPropType.I32, "More than 0")
        ObjectType.RadarIcon.prop(56).assertIs("Switch flag range", EntityPropType.I32, "High 16 bits", "Low 16 bits")
        ObjectType.RadarIcon.prop(60).assertIs("Custom color (ARGB)", EntityPropType.I32)
    }

    @Test
    fun saw_packs_rotation_and_sweep_values() {
        ObjectType.Saw.prop(56).assertIs("Rotation range and speed", EntityPropType.I32, "High 16 bits", "rotation speed")
        ObjectType.Saw.prop(60).assertIs("Sweep mode and delay", EntityPropType.I32, "full circle", "delay")
        ObjectType.Saw.prop(52).assertIs("Disable switch flag", EntityPropType.I32)
    }

    @Test
    fun laser_fences_expose_half_extents() {
        for (type in listOf(ObjectType.LaserFenceEx, ObjectType.LaserSquareFenceEx)) {
            type.prop(44).assertIs(EntityPropNames.COLLISION_HALF_DEPTH, EntityPropType.F32, "transverse", "doubles")
            type.prop(48).assertIs(EntityPropNames.COLLISION_HALF_LENGTH, EntityPropType.F32, "parallel", "doubles")
        }
        assertEquals("Collision half-depth", EntityPropNames.COLLISION_HALF_DEPTH)
        assertEquals("Collision half-length", EntityPropNames.COLLISION_HALF_LENGTH)
    }

    @Test
    fun sparkmachine_single_column_mode_names_column_1() {
        ObjectType.SparkMachine.prop(44).assertIs("Single column mode", EntityPropType.F32, "column 1, counting from 0")
    }

    @Test
    fun trap_damage_type_legends() {
        ObjectType.StatusTrap.prop(56).assertIs(
            "Damage type", EntityPropType.I32, "15 = poison", "16 = paralysis", "17 = slow", "18 = confuse",
        )
        ObjectType.HealTrap.prop(56).assertIs(
            "Damage type", EntityPropType.I32, "6 = heal HP", "7 = clear negative status", "8 = no known effect",
        )
    }

    @Test
    fun countdown_object_flags_and_particle_ranges_and_city_service() {
        ObjectType.CountDownObject.prop(52).assertIs("Trigger switch flag", EntityPropType.U16)
        ObjectType.CountDownObject.prop(58).assertIs("Output switch flag 2", EntityPropType.U16)
        ObjectType.CountDownObject.prop(62).assertIs("Output switch flag 3", EntityPropType.U16)
        ObjectType.Particle.prop(52).assertIs("Long range", EntityPropType.I32, "1500", "400")
        ObjectType.Particle.prop(60).assertIs("Extra long range", EntityPropType.I32, "10000")
        ObjectType.MenuActivation.prop(52).assertIs("City service index", EntityPropType.I32, "out of range")
    }

    @Test
    fun corrected_object_parameters_expose_client_fields() {
        ObjectType.RadarCollision.prop(52).assertIs("Radar region ID", EntityPropType.I32, "low 16 bits")
        ObjectType.EffectObject.prop(28).assertIs("Effect subtype", EntityPropType.I32, "0-20")
        ObjectType.ChatSensor.prop(28).assertIs("Trigger action", EntityPropType.I32, "quest label")
        ObjectType.ChatSensor.prop(32).assertIs("Chat match mode", EntityPropType.I32, "any chat")
        ObjectType.PopupTrapNoTech.prop(36).assertIs("Alternate effect", EntityPropType.I32)
        ObjectType.PopupTrapNoTech.prop(52).assertIs("Reset duration delta", EntityPropType.I32, "30")
        ObjectType.EnvSoundEx.prop(48).assertIs("Camera radius", EntityPropType.F32, "200")
        ObjectType.Rainbow.prop(60).assertIs("Visibility distance² delta", EntityPropType.I32, "40000")
        ObjectType.LightningController.prop(48).assertIs("Lightning size scale", EntityPropType.F32, "1.3")
        ObjectType.OrangeBird.prop(52).assertIs("Path pattern", EntityPropType.I32, "negative")
        ObjectType.Battery.prop(40).assertIs("Model", EntityPropType.F32, "0..1")
        ObjectType.FloatingSoul.prop(60).assertIs("Drift phase speed 2", EntityPropType.I32)
    }

    @Test
    fun probabilities_are_called_chance_not_percent() {
        val offenders = NpcType.entries.flatMap { t -> t.properties.map { t to it } } +
            ObjectType.entries.flatMap { t -> t.properties.map { t to it } }
        for ((type, p) in offenders) {
            assertTrue("percent" !in p.name.lowercase(), "${type.uniqueName}: ${p.name}")
        }
        NpcType.SinowBerill.prop(48).assertIs("Stealth-on chance", EntityPropType.F32)
    }
}
