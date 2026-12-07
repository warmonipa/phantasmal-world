package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.test.LibTestSuite
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Radius formulas from newserv Map.cc (trigger_radius / radius / visibility_radius). */
class ObjectRangeRadiusTests : LibTestSuite {
    @Test
    fun type_352_resolves_by_version_episode_and_area() {
        for (version in Version.entries) {
            val boss = resolveObjectSemanticVariant(ObjectType.Poison, version, Episode.I, 13)
            assertEquals("Boss Warp", boss.name)
            assertTrue(boss.properties.isEmpty())
            assertNull(ObjectRangeRadius.parameterOffset(boss))
            assertEquals(20f, ObjectRangeRadius.radius(boss, null))
            assertEquals(20f, ObjectRangeRadius.radius(boss, 200f))

            for ((episode, area) in listOf(Episode.I to 8, Episode.I to 9, Episode.I to 10, Episode.II to 13)) {
                val fog = resolveObjectSemanticVariant(ObjectType.Poison, version, episode, area)
                assertEquals("Poison Fog", fog.name)
                assertTrue(fog.properties.isNotEmpty())
                assertEquals(40, ObjectRangeRadius.parameterOffset(fog))
                assertEquals(30f, ObjectRangeRadius.radius(fog, 30f))
                assertEquals(30f, ObjectRangeRadius.radius(fog, -30f))
            }
        }
    }

    @Test
    fun raw_radius_objects_use_param1_directly() {
        assertEquals(120f, ObjectRangeRadius.radius(ObjectType.EventCollision, 120f))
        assertEquals(75f, ObjectRangeRadius.radius(ObjectType.ScriptCollision, 75f))
    }

    @Test
    fun small_mine_traps_trigger_at_half_value_plus_30() {
        val types = listOf(
            ObjectType.ElementalTrap,
            ObjectType.StatusTrap,
            ObjectType.HealTrap,
            ObjectType.PopupTrapNoTech,
            ObjectType.PopupTrapsTechs,
            ObjectType.RuinsPillarTrap,
        )

        for (type in types) {
            assertEquals(30f, ObjectRangeRadius.radius(type, 0f), type.uniqueName)
            assertEquals(80f, ObjectRangeRadius.radius(type, 100f), type.uniqueName)
        }
    }

    @Test
    fun large_elemental_trap_triggers_at_half_value_plus_60() {
        assertEquals(60f, ObjectRangeRadius.radius(ObjectType.LargeElementalTrap, 0f))
        assertEquals(110f, ObjectRangeRadius.radius(ObjectType.LargeElementalTrap, 100f))
    }

    @Test
    fun mine_traps_expose_explosion_radius_delta() {
        val types = listOf(
            ObjectType.ElementalTrap,
            ObjectType.StatusTrap,
            ObjectType.HealTrap,
            ObjectType.LargeElementalTrap,
        )

        for (type in types) {
            val prop = type.properties.singleOrNull { it.offset == 44 }
            assertEquals("Explosion radius delta", prop?.name, type.uniqueName)
            assertEquals(EntityPropType.F32, prop?.type, type.uniqueName)
        }
    }

    @Test
    fun other_scaled_radii() {
        // Touch plate: value + 10.
        assertEquals(15f, ObjectRangeRadius.radius(ObjectType.TouchPlateObject, 5f))
        // Sensor: value + 50, clamped below to 0.
        assertEquals(60f, ObjectRangeRadius.radius(ObjectType.Sensor, 10f))
        assertNull(ObjectRangeRadius.radius(ObjectType.Sensor, -50f))
        // Item light: negative means 30.
        assertEquals(30f, ObjectRangeRadius.radius(ObjectType.ItemLight, -1f))
        assertEquals(45f, ObjectRangeRadius.radius(ObjectType.ItemLight, 45f))
        // Lens flare and room ID: value * 10; negative lens flare is visible everywhere.
        assertEquals(50f, ObjectRangeRadius.radius(ObjectType.LensFlare, 5f))
        assertNull(ObjectRangeRadius.radius(ObjectType.LensFlare, -1f))
        assertEquals(30f, ObjectRangeRadius.radius(ObjectType.ObjRoomID, 3f))
        assertEquals(50f, ObjectRangeRadius.radius(ObjectType.LightCollision, -10f))
        assertEquals(10f, ObjectRangeRadius.radius(ObjectType.PopupTrapNoTech, -80f))
    }

    @Test
    fun unrelated_types_have_no_range_circle() {
        assertFalse(ObjectRangeRadius.supports(ObjectType.Teleporter))
        assertNull(ObjectRangeRadius.radius(ObjectType.Teleporter, 100f))
        assertTrue(ObjectRangeRadius.supports(ObjectType.ElementalTrap))
    }

    @Test
    fun radius_props_use_the_documented_offsets_and_types() {
        for (type in ObjectType.entries.filter { ObjectRangeRadius.supports(it) }) {
            val prop = type.properties.singleOrNull { it.offset == ObjectRangeRadius.parameterOffset(type) }
            assertEquals(if (type == ObjectType.LightCollision) EntityPropType.I16 else EntityPropType.F32,
                prop?.type, type.uniqueName)
        }
    }

    @Test
    fun editor_logic_ranges_cover_their_actual_parameters() {
        assertEquals(48, ObjectRangeRadius.parameterOffset(ObjectType.EnvSound))
        assertEquals(120f, ObjectRangeRadius.radius(ObjectType.EnvSound, 120f))
        assertEquals(50f, ObjectRangeRadius.radius(ObjectType.LightCollision, 10f))
        for (type in listOf(
            ObjectType.ScriptCollisionA, ObjectType.RadarCollision, ObjectType.RadarHideCollision,
            ObjectType.BoxDetectObject, ObjectType.SymbolChatObject, ObjectType.ChatSensor,
            ObjectType.Pioneer2InvisibleTouchplate, ObjectType.LobbyGameMenuCollision,
            ObjectType.QuestCollision2, ObjectType.BGMCollision, ObjectType.FogCollision,
            ObjectType.FogCollisionSW, ObjectType.EffectObject, ObjectType.Poison,
            ObjectType.Heat, ObjectType.UnknownItem903,
        )) {
            assertEquals(40, ObjectRangeRadius.parameterOffset(type), type.uniqueName)
            assertEquals(120f, ObjectRangeRadius.radius(type, 120f), type.uniqueName)
        }
    }
}
