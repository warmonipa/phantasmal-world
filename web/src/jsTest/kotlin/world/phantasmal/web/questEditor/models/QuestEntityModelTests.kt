package world.phantasmal.web.questEditor.models

import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.fileFormats.ninja.angleToRad
import world.phantasmal.psolib.fileFormats.ninja.radToAngle
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.psolib.fileFormats.quest.QuestObject
import world.phantasmal.psolib.fileFormats.quest.NpcType
import world.phantasmal.web.core.euler
import world.phantasmal.web.externals.three.Vector3
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestNpcModel
import world.phantasmal.web.test.createQuestModel
import world.phantasmal.web.test.createQuestObjectModel
import world.phantasmal.web.questEditor.stores.convertQuestFromModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class QuestEntityModelTests : WebTestSuite {
    @Test
    fun actor_light_signed_halfwords_round_trip_without_touching_neighbors() = test {
        val light = createQuestObjectModel(ObjectType.LightCollision)
        val data = light.entity.data
        data.setShort(52, 0x1234)
        data.setShort(56, 0x5678)
        val radius = light.properties.value.single { it.offset == 54 }
        val strength = light.properties.value.single { it.offset == 58 }
        radius.setValue(-7)
        strength.setValue(-11)
        assertEquals(-7, data.getShort(54).toInt())
        assertEquals(-11, data.getShort(58).toInt())
        assertEquals(0x1234, data.getShort(52).toInt())
        assertEquals(0x5678, data.getShort(56).toInt())
        radius.updateValue()
        strength.updateValue()
        assertEquals(-7, radius.value.value)
        assertEquals(-11, strength.value.value)
    }

    @Test
    fun spatial_rotation_preserves_angle_fields_used_as_integer_parameters() = test {
        for ((type, offsets) in listOf(
            ObjectType.EffectObject to listOf(28),
            ObjectType.ChatSensor to listOf(28, 32),
            ObjectType.PopupTrapNoTech to listOf(36),
        )) {
            val obj = createQuestObjectModel(type)
            for (offset in offsets) obj.entity.data.setInt(offset, 123456 + offset)
            obj.syncRotationFromData()
            obj.setRotation(euler(0.4, 0.6, 0.8))
            obj.setWorldRotation(euler(0.8, 0.4, 0.6))
            for (offset in offsets) assertEquals(123456 + offset, obj.entity.data.getInt(offset))
        }
    }

    private fun bytesOf(data: world.phantasmal.psolib.buffer.Buffer): List<Byte> =
        List(data.size) { data.getByte(it) }

    @Test
    fun positions_are_updated_correctly_when_room_changes() = test {
        // Relative and world position start out the same.
        val entity = createQuestNpcModel(NpcType.AlRappy, Episode.I)
        entity.setPosition(Vector3(5.0, 5.0, 5.0))

        assertTrue(entity.position.value.equals(entity.worldPosition.value))

        // Initialize room and keep relative position the same so world position changes.
        entity.setRoom(RoomModel(
            20,
            Vector3(7.0, 7.0, 7.0),
            euler(.0, .0, .0),
            components.areaStore.getVariant(Episode.I, 0, 0)!!,
        ), keepRelativeTransform = true)

        assertEquals(5.0, entity.position.value.x)
        assertEquals(5.0, entity.position.value.y)
        assertEquals(5.0, entity.position.value.z)

        assertEquals(12.0, entity.worldPosition.value.x)
        assertEquals(12.0, entity.worldPosition.value.y)
        assertEquals(12.0, entity.worldPosition.value.z)

        // When room is then changed, relative position changes and world position stays the
        // same.
        entity.setRoom(RoomModel(
            30,
            Vector3(11.0, 11.0, 11.0),
            euler(.0, .0, .0),
            components.areaStore.getVariant(Episode.I, 0, 0)!!,
        ))

        assertEquals(1.0, entity.position.value.x)
        assertEquals(1.0, entity.position.value.y)
        assertEquals(1.0, entity.position.value.z)

        assertEquals(12.0, entity.worldPosition.value.x)
        assertEquals(12.0, entity.worldPosition.value.y)
        assertEquals(12.0, entity.worldPosition.value.z)
    }

    @Test
    fun editing_param6_leaves_param7_bytes_untouched_and_vice_versa() = test {
        val entity = createQuestNpcModel(NpcType.Booma, Episode.I)
        val data = entity.entity.data
        data.setShort(64, 0x1234)
        data.setShort(66, 0x5678)
        entity.properties.value.forEach { it.updateValue() }

        val param6 = entity.properties.value.single { it.offset == 64 }
        val param7 = entity.properties.value.single { it.offset == 66 }
        assertEquals(0x1234, param6.value.value)
        assertEquals(0x5678, param7.value.value)

        param6.setValue(-2)
        assertEquals(-2, data.getShort(64).toInt())
        assertEquals(0x5678, data.getShort(66).toInt())
        assertEquals(0x5678, param7.value.value)

        param7.setValue(7)
        assertEquals(-2, data.getShort(64).toInt())
        assertEquals(7, data.getShort(66).toInt())
        assertEquals(-2, param6.value.value)
    }

    @Test
    fun count_down_angle_fields_are_parameters_not_a_rotation() = test {
        val entity = createQuestObjectModel(ObjectType.CountDownObject)
        val mode = entity.properties.value.single { it.offset == 28 }
        val timer = entity.properties.value.single { it.offset == 36 }

        timer.setValue(1800)
        mode.setValue(1)
        assertEquals(1800, entity.entity.data.getInt(36))
        // The parameters are not applied as a rotation of the mesh.
        assertEquals(0.0, entity.rotation.value.z)
        assertEquals(0.0, entity.worldRotation.value.z)

        // Rotation edits cannot clobber the parameters.
        entity.setRotation(euler(1.0, 2.0, 3.0))
        entity.setWorldRotation(euler(1.0, 2.0, 3.0))
        assertEquals(1, entity.entity.data.getInt(28))
        assertEquals(1800, entity.entity.data.getInt(36))
        assertEquals(1800, timer.value.value)
        assertEquals(0.0, entity.worldRotation.value.y)
    }

    @Test
    fun loading_keeps_out_of_range_angle_bytes() = test {
        val entity = createQuestObjectModel(ObjectType.PlayerSet)
        entity.entity.data.setInt(28, -1)
        entity.entity.data.setInt(32, 70000)
        entity.entity.data.setInt(36, 991)
        val reloaded = QuestObjectModel(entity.entity)
        val room = RoomModel(
            20,
            Vector3(7.0, 7.0, 7.0),
            euler(.0, .0, .0),
            components.areaStore.getVariant(Episode.I, 0, 0)!!,
        )

        reloaded.setRoom(room, keepRelativeTransform = true)

        assertEquals(-1, reloaded.entity.data.getInt(28))
        assertEquals(70000, reloaded.entity.data.getInt(32))
        assertEquals(991, reloaded.entity.data.getInt(36))
    }

    @Test
    fun model_round_trip_keeps_out_of_range_angle_bytes() = test {
        // Models read the entity data on construction, so store the angles first.
        fun withAngles(type: ObjectType) = QuestObjectModel(
            QuestObject(type, floorId = 0).apply {
                data.setInt(28, -1)
                data.setInt(32, -16382)
                data.setInt(36, 70000)
            },
        )

        val obj = withAngles(ObjectType.CountDownObject)
        val other = withAngles(ObjectType.PlayerSet)
        val before = listOf(obj, other).map { bytesOf(it.entity.data) }
        val model = createQuestModel(episode = Episode.I, objects = listOf(obj, other))
        val room = RoomModel(
            obj.roomId.value,
            Vector3(7.0, 7.0, 7.0),
            euler(.0, .0, .0),
            components.areaStore.getVariant(Episode.I, 0, 0)!!,
        )
        for (o in model.objects.value) o.setRoom(room, keepRelativeTransform = true)

        val quest = convertQuestFromModel(model)

        for ((i, o) in quest.objects.withIndex()) {
            assertEquals(before[i], bytesOf(o.data), "object $i")
        }
    }
}
