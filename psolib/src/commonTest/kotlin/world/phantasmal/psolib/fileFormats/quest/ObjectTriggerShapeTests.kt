package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.test.LibTestSuite
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ObjectTriggerShapeTests : LibTestSuite {
    private fun variant(type: ObjectType) = ObjectSemanticVariant(type, type.uniqueName, type.properties)
    private fun shapes(obj: QuestObject) = ObjectTriggerShape.shapes(variant(obj.type), obj.data)

    @Test
    fun master_ring_types_have_shapes_or_a_researched_exception() {
        val masterRingIds = listOf(8, 18, 10, 11, 12, 13, 340, 359, 339, 34, 15, 22, 17, 14)
        val researchedExceptions = mapOf(
            17 to "visibility-only player distance gate, not a trigger ring",
            340 to "search center is runtime state at +0x2FC, not the controller position",
            14 to "room range is rendered with its divider, not as a generic shape",
        )
        for (id in masterRingIds) {
            val type = ObjectType.entries.first { it.typeId?.toInt() == id }
            val obj = QuestObject(type, 0)
            obj.data.setFloat(40, 20f)
            if (id in researchedExceptions) {
                // Exceptions are supported by research-final.
                assertEquals(emptyList(), shapes(obj), "type $id: ${researchedExceptions[id]}")
            } else {
                assertTrue(shapes(obj).isNotEmpty(), "type $id")
            }
        }
    }

    @Test
    fun legacy_trap_and_sensor_rings_follow_editor_rules() {
        val types = listOf(ObjectType.ElementalTrap, ObjectType.StatusTrap, ObjectType.HealTrap,
            ObjectType.LargeElementalTrap, ObjectType.Sensor, ObjectType.RuinsPillarTrap, ObjectType.PopupTrapsTechs)
        for (type in types) {
            val obj = QuestObject(type, 0)
            val v = variant(type)
            assertEquals(TriggerFamily.Trigger, ObjectTriggerShape.family(v), type.uniqueName)
            assertEquals(listOf(40), ObjectTriggerShape.parameterOffsets(v), type.uniqueName)
            obj.data.setFloat(40, 20f)
            val expected = when (type) {
                ObjectType.LargeElementalTrap -> 70f
                ObjectType.Sensor -> 70f
                else -> 40f
            }
            assertEquals(listOf(TriggerShape.XzCircle(expected)), shapes(obj), type.uniqueName)
            obj.data.setFloat(40, -200f)
            assertEquals(emptyList(), shapes(obj), type.uniqueName)
            obj.data.setFloat(40, Float.NaN)
            assertEquals(emptyList(), shapes(obj), type.uniqueName)
            obj.data.setFloat(40, Float.POSITIVE_INFINITY)
            assertEquals(emptyList(), shapes(obj), type.uniqueName)
        }
    }

    @Test
    fun families_and_unknown_shapes() {
        assertEquals(0x7293AC, ObjectTriggerShape.family(variant(ObjectType.EventCollision)).color)
        assertEquals(0x6FA87C, ObjectTriggerShape.family(variant(ObjectType.EnvSound)).color)
        assertEquals(0xC9A253, ObjectTriggerShape.family(variant(ObjectType.LightCollision)).color)
        assertEquals(0x9B7FC2, ObjectTriggerShape.family(variant(ObjectType.Poison)).color)
        assertEquals(0x9A9EA3, ObjectTriggerShape.family(variant(ObjectType.MapCollision)).color)
        assertEquals(0x5FAFAF, ObjectTriggerShape.family(variant(ObjectType.RadarCollision)).color)
        assertEquals(emptyList(), shapes(QuestObject(ObjectType.UnknownItem16, 0)))
        // The trap search center is runtime state; the projectile moves independently of its controller.
        assertEquals(emptyList(), shapes(QuestObject(ObjectType.PopupTrapNoTech, 0)))
        assertEquals(emptyList(), shapes(QuestObject(ObjectType.Ep4TestParticle, 0)))
        assertEquals(TriggerFamily.Light, ObjectTriggerShape.family(variant(ObjectType.TempleMapDetect)))
    }

    @Test
    fun circle_sphere_and_fallback_follow_client_formulas() {
        val fog = QuestObject(ObjectType.FogCollision, 0)
        fog.data.setFloat(40, -12f)
        assertEquals(listOf(TriggerShape.Sphere(12f)), shapes(fog))
        fog.data.setFloat(40, 25f)
        assertEquals(listOf(TriggerShape.Sphere(25f)), shapes(fog))
        for (type in listOf(ObjectType.FogCollision, ObjectType.FogCollisionSW, ObjectType.Poison, ObjectType.Heat)) {
            assertTrue(ObjectTriggerShape.isFogFamily(variant(type)), type.uniqueName)
            val fogShape = QuestObject(type, 0)
            fogShape.data.setFloat(40, 18f)
            assertEquals(listOf(TriggerShape.Sphere(18f)), shapes(fogShape), type.uniqueName)
        }
        assertEquals(false, ObjectTriggerShape.isFogFamily(variant(ObjectType.EnvSound)))
        val sound = QuestObject(ObjectType.EnvSound, 0)
        sound.data.setFloat(48, -1f)
        assertEquals(listOf(TriggerShape.Sphere(200f)), shapes(sound))
        sound.data.setFloat(48, 42f)
        assertEquals(listOf(TriggerShape.Sphere(42f)), shapes(sound))
        val light = QuestObject(ObjectType.LightCollision, 0)
        light.data.setShort(54, -7)
        assertEquals(listOf(TriggerShape.XzCircle(35f)), shapes(light))
        val plate = QuestObject(ObjectType.TouchPlateObject, 0)
        plate.data.setFloat(40, -15f)
        assertEquals(listOf(TriggerShape.Sphere(5f)), shapes(plate))
    }

    @Test
    fun box_walls_quad_and_unknown_box_branch() {
        val box = QuestObject(ObjectType.CharaCollision, 0)
        box.data.setFloat(40, 12f); box.data.setFloat(44, 8f); box.data.setFloat(48, -1f)
        assertEquals(listOf(TriggerShape.Box(8f, -50f, 50f, 12f, true)), shapes(box))
        val walls = QuestObject(ObjectType.MapCollision, 0)
        walls.data.setFloat(40, 20f); walls.data.setFloat(44, 30f); walls.data.setFloat(48, 40f)
        assertEquals(listOf(TriggerShape.Walls(10f, 0f, 30f, 20f)), shapes(walls))
        val quad = QuestObject(ObjectType.ImageBoard, 0)
        quad.data.setFloat(40, -2f); quad.data.setFloat(44, 3f)
        assertEquals(listOf(TriggerShape.Quad(20f, 30f)), shapes(quad))
        val unknownBox = QuestObject(ObjectType.UnknownItem904, 0)
        unknownBox.data.setFloat(44, 7f); unknownBox.data.setInt(60, 0)
        assertEquals(emptyList(), shapes(unknownBox))
        unknownBox.data.setInt(60, 1)
        assertEquals(listOf(TriggerShape.Sphere(7f)), shapes(unknownBox))
    }

    @Test
    fun multiple_shapes_and_boss_variant() {
        val room = QuestObject(ObjectType.ObjRoomID, 0)
        room.data.setFloat(40, -2f)
        assertEquals(emptyList(), shapes(room))
        val hazard = QuestObject(ObjectType.UnknownItem903, 0)
        hazard.data.setFloat(40, 80f); hazard.data.setInt(52, -500)
        assertEquals(listOf(TriggerShape.XzCircle(5f), TriggerShape.XzCircle(40f, true)), shapes(hazard))
        val boss = resolveObjectSemanticVariant(ObjectType.Poison, Version.entries.first(), Episode.I, 13)
        assertEquals(TriggerFamily.Warp, ObjectTriggerShape.family(boss))
        assertEquals(emptyList(), ObjectTriggerShape.parameterOffsets(boss))
        assertEquals(listOf(TriggerShape.XzCircle(20f)), ObjectTriggerShape.shapes(boss, hazard.data))
    }
}
