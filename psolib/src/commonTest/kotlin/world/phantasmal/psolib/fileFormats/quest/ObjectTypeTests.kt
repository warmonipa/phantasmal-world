package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.test.LibTestSuite
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ObjectTypeTests : LibTestSuite {
    @Test
    fun season_object_types_map_to_their_lobby_event() {
        assertEquals(LobbyEvent.Christmas, ObjectType.ChristmasTree.lobbyEvent)
        assertEquals(LobbyEvent.Christmas, ObjectType.ChristmasWreath.lobbyEvent)
        assertEquals(LobbyEvent.Valentine, ObjectType.ValentinesHeart.lobbyEvent)
        assertEquals(LobbyEvent.Easter, ObjectType.EasterEgg.lobbyEvent)
        assertEquals(LobbyEvent.Halloween, ObjectType.HalloweenPumpkin.lobbyEvent)
        assertEquals(LobbyEvent.Sonic, ObjectType.Sonic.lobbyEvent)
        assertEquals(LobbyEvent.NewYear, ObjectType.TwentyFirstCentury.lobbyEvent)
        assertEquals(LobbyEvent.NewYear, ObjectType.Firework.lobbyEvent)
    }

    @Test
    fun welcome_board_has_no_lobby_event_because_its_event_is_unknown() {
        // WelcomeBoard is a city-lobby object but its event ID is not known, so it is
        // treated as always-visible (lobbyEvent = null).
        assertNull(ObjectType.WelcomeBoard.lobbyEvent)
    }

    @Test
    fun non_season_object_types_have_no_lobby_event() {
        assertNull(ObjectType.PlayerSet.lobbyEvent)
        assertNull(ObjectType.Teleporter.lobbyEvent)
        assertNull(ObjectType.Unknown.lobbyEvent)
    }

    @Test
    fun exactly_eight_object_types_are_seasonal() {
        // Guard: if a TObjCity_Season_* type is added/removed, update the mapping test above.
        val seasonal = ObjectType.entries.filter { it.lobbyEvent != null }
        assertEquals(8, seasonal.size, "Update the seasonal mapping test when this changes.")
    }

    @Test
    fun every_script_object_exposes_its_script_label_property() {
        val scriptObjectTypes = listOf(
            ObjectType.ScriptCollision,
            ObjectType.ScriptCollisionA,
            ObjectType.TargetableObject,
            ObjectType.ChatSensor,
            ObjectType.ForestConsole,
            ObjectType.RicoMessagePod,
            ObjectType.ComputerLikeCalus,
            ObjectType.RuinsCrystal,
            ObjectType.VRLink,
            ObjectType.GBAStation,
            ObjectType.TalkLinkToSupport,
            ObjectType.QuestCollision2,
        )

        for (type in scriptObjectTypes) {
            val obj = QuestObject(type, floorId = 0)
            assertNotNull(
                type.properties.find { it.offset == obj.possibleScriptLabelOffset },
                "${type.uniqueName} does not expose its script label property.",
            )
        }
    }

    @Test
    fun conditional_script_object_modes_control_the_active_label() {
        val targetable = QuestObject(ObjectType.TargetableObject, floorId = 0)
        targetable.data.setInt(60, 0)
        assertNull(targetable.activeScriptLabel)
        targetable.data.setInt(60, 100)
        assertEquals(100, targetable.activeScriptLabel)

        val chatSensor = QuestObject(ObjectType.ChatSensor, floorId = 0)
        chatSensor.data.setInt(52, 200)
        chatSensor.data.setInt(28, 1)
        assertNull(chatSensor.activeScriptLabel)
        chatSensor.data.setInt(28, 0)
        assertEquals(200, chatSensor.activeScriptLabel)

        for (type in listOf(ObjectType.TalkLinkToSupport, ObjectType.QuestCollision2)) {
            val obj = QuestObject(type, floorId = 0)
            obj.data.setInt(52, 300)
            obj.data.setInt(56, 1)
            assertNull(obj.activeScriptLabel)
            obj.data.setInt(56, 0)
            assertEquals(300, obj.activeScriptLabel)
        }
    }

    @Test
    fun corrected_object_ids_follow_newserv_semantics() {
        assertEquals(ObjectType.LobbyGameMenuCollision, objectTypeFromId(384))
        assertEquals(ObjectType.Seagull, objectTypeFromId(530))
        assertEquals(ObjectType.JungleDesign, objectTypeFromId(531))
        assertEquals(ObjectType.QuestCollision2, objectTypeFromId(698))

        assertEquals("Lobby Warp Menu Trigger", ObjectType.LobbyGameMenuCollision.uniqueName)
        assertEquals("Seagull", ObjectType.Seagull.uniqueName)
        assertEquals("Jungle Design", ObjectType.JungleDesign.uniqueName)
        assertEquals("Quest Collision 2", ObjectType.QuestCollision2.uniqueName)
        assertEquals(
            "Script manager",
            ObjectType.QuestCollision2.properties.single { it.offset == 56 }.name,
        )
    }

    @Test
    fun fog_objects_expose_the_client_parameters() {
        assertEquals(
            listOf(40, 52, 56),
            ObjectType.FogCollision.properties.map { it.offset },
        )
        assertEquals(
            listOf(40, 48, 52, 56, 60),
            ObjectType.FogCollisionSW.properties.map { it.offset },
        )
    }

    @Test
    fun event_triggering_objects_expose_their_event_id() {
        // Entering an Event Collision or opening an enemy box triggers a wave event (newserv's
        // object notes: param4 = event number). The editor shows it as "Event ID", which offers
        // "Go to event".
        val types = listOf(
            ObjectType.EventCollision,
            ObjectType.EnemyBoxGrey,
            ObjectType.EnemyBoxBrown,
            ObjectType.EnemyTypeBoxYellow,
            ObjectType.EnemyTypeBoxBlue,
            ObjectType.ContainerJungEnemy,
            ObjectType.DesertFixedTypeBoxBreakableCrystals,
        )
        for (type in types) {
            val obj = QuestObject(type, floorId = 1)
            obj.data.setInt(52, 77)
            obj.data.setFloat(40, 3f) // Crystal box contents type: trigger an event.

            assertEquals(77, obj.triggeredEventId, type.name)
            val prop = type.properties.singleOrNull { it.name == "Event ID" }
            assertEquals(52, assertNotNull(prop, type.name).offset, type.name)
            assertEquals(EntityPropType.I32, prop.type, type.name)
        }
    }

    @Test
    fun boxes_with_item_contents_trigger_no_event() {
        val crystalBox = QuestObject(ObjectType.DesertFixedTypeBoxBreakableCrystals, floorId = 1)
        crystalBox.data.setInt(52, 77)
        crystalBox.data.setFloat(40, 1f) // Random item.
        assertNull(crystalBox.triggeredEventId)

        // Map data stores float params with rounding noise; the client truncates them.
        crystalBox.data.setFloat(40, 3.0000002f)
        assertEquals(77, crystalBox.triggeredEventId)

        for (type in listOf(ObjectType.FixedTypeBox, ObjectType.RandomTypeBox1)) {
            val box = QuestObject(type, floorId = 1)
            box.data.setInt(52, 77)
            assertNull(box.triggeredEventId, type.name)
        }
    }

    @Test
    fun objects_without_parameters_expose_no_properties() {
        // newserv: "Random item box. There are no parameters." The Easter egg's model index
        // belongs to the Sonic object.
        assertEquals(emptyList(), ObjectType.RandomTypeBox1.properties)
        assertEquals(emptyList(), ObjectType.EasterEgg.properties)
    }

    @Test
    fun property_names_are_short_labels() {
        // Long explanations go in the description, shown as a tooltip.
        for (type in ObjectType.entries) {
            for (prop in type.properties) {
                assertTrue(prop.name.length <= 32, "${type.name}: \"${prop.name}\"")
            }
        }
    }

    @Test
    fun count_down_object_exposes_timer_fields_and_unpacked_switch_flags() {
        val props = ObjectType.CountDownObject.properties.associateBy { it.name }

        // angle.x / angle.y / angle.z hold the trigger mode, tick sound and duration (frames).
        assertEquals(28, props.getValue("Trigger mode").offset)
        assertEquals(32, props.getValue("Tick sound").offset)
        assertEquals(36, props.getValue("Timer duration (frames)").offset)
        for (name in listOf("Trigger mode", "Tick sound", "Timer duration (frames)")) {
            assertEquals(EntityPropType.I32, props.getValue(name).type, name)
        }

        // The switch flags are the 16-bit halves of param4 to param6; the low half of param5 and
        // param6 is unused and must stay untouched.
        val flagOffsets = mapOf(
            "Trigger switch flag" to 52,
            "Output switch flag 1" to 54,
            "Output switch flag 2" to 58,
            "Output switch flag 3" to 62,
        )
        for ((name, offset) in flagOffsets) {
            assertEquals(offset, props.getValue(name).offset, name)
            assertEquals(EntityPropType.U16, props.getValue(name).type, name)
        }
        assertTrue(ObjectType.CountDownObject.properties.none { it.offset == 56 || it.offset == 60 })
    }

    @Test
    fun forest_door_exposes_unlock_cutscene_parameters() {
        val props = ObjectType.ForestDoor.properties.associateBy { it.name }

        assertEquals(40, props.getValue("Cutscene camera X").offset)
        assertEquals(44, props.getValue("Cutscene camera Y").offset)
        assertEquals(48, props.getValue("Cutscene camera Z").offset)
        for (name in listOf("Cutscene camera X", "Cutscene camera Y", "Cutscene camera Z")) {
            assertEquals(EntityPropType.F32, props.getValue(name).type, name)
        }
        assertEquals(60, props.getValue("Unlock cutscene").offset)
        assertEquals(EntityPropType.I32, props.getValue("Unlock cutscene").type)
        // The packed door value is still split into the two code-coupled properties.
        assertEquals(52, props.getValue(EntityPropNames.FOREST_DOOR_SWITCH_FLAG).offset)
        assertEquals(52, props.getValue(EntityPropNames.FOREST_DOOR_NUMBER).offset)
    }

    @Test
    fun light_collision_exposes_color_and_light_parameters() {
        val props = ObjectType.LightCollision.properties.associateBy { it.name }

        assertEquals(40, props.getValue("Red").offset)
        assertEquals(44, props.getValue("Green").offset)
        assertEquals(48, props.getValue("Blue").offset)
        assertEquals(54, props.getValue("Influence radius factor").offset)
        assertEquals(52, props.getValue("Angular step per frame").offset)
        assertEquals(58, props.getValue("Blend strength delta").offset)
        assertEquals(EntityPropType.I16, props.getValue("Influence radius factor").type)
        assertEquals(EntityPropType.I16, props.getValue("Blend strength delta").type)
        assertEquals(56, props.getValue("Initial angle Y").offset)
        assertEquals(60, props.getValue("Initial angle Z").offset)
    }

    @Test
    fun wall_objects_expose_wall_type_and_flags() {
        val wallTypes = listOf(
            ObjectType.MapCollision,
            ObjectType.GreyWallLow,
            ObjectType.GreyWallHigh,
            ObjectType.BreakableWallWallButUnbreakable,
            ObjectType.BrokenCylinderAndRubble,
            ObjectType.ThreeBrokenWallPiecesOnFloor,
            ObjectType.HighBrickCylinder,
            ObjectType.LyingCylinder,
            ObjectType.BrickConeWithFlatTop,
            ObjectType.Medium3StoneWall,
        )
        for (type in wallTypes) {
            assertEquals(52, type.properties.single { it.name == "Wall type" }.offset, type.uniqueName)
            assertEquals(56, type.properties.single { it.name == "Flags" }.offset, type.uniqueName)
        }

        // The jungle rocks reuse their switch flag (param4) as the wall type.
        for (type in listOf(ObjectType.LittleRock, ObjectType.Little3StoneWall)) {
            assertEquals(52, type.properties.single { it.name == "Switch flag" }.offset, type.uniqueName)
            assertEquals(56, type.properties.single { it.name == "Flags" }.offset, type.uniqueName)
        }

        val size = ObjectType.MapCollision.properties.associateBy { it.name }
        assertEquals(40, size.getValue("Size X").offset)
        assertEquals(44, size.getValue("Size Y").offset)
        assertEquals(48, size.getValue("Size Z").offset)
    }

    @Test
    fun radar_icon_labels_match_the_game_parameters() {
        val props = ObjectType.RadarIcon.properties.associateBy { it.offset }

        assertEquals("Scale", props.getValue(40).name)
        // param2 is not read by TObjRaderIcon.
        assertEquals("Unused (param2)", props.getValue(44).name)
        assertEquals("Use custom color", props.getValue(52).name)
        assertEquals("Switch flag range", props.getValue(56).name)
        assertEquals("Custom color (ARGB)", props.getValue(60).name)
        assertTrue(ObjectType.RadarIcon.properties.none { it.name.contains("Depth", ignoreCase = true) })
    }
}
