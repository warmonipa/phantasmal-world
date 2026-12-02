package world.phantasmal.web.questEditor.models

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import world.phantasmal.psolib.fileFormats.quest.LobbyEvent
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.psolib.fileFormats.quest.QuestObject

class LobbyObjectSeasonTests {
    @Test
    fun tree_and_butterfly_hide_during_seasonal_events() {
        for (type in listOf(ObjectType.TreeLobby, ObjectType.ButterflyLobby)) {
            val obj = QuestObject(type, 15)
            assertTrue(lobbyObjectSeasonOk(obj, LobbyEventFilter.None))
            assertFalse(lobbyObjectSeasonOk(obj, LobbyEventFilter.Event(LobbyEvent.Halloween)))
        }
    }
    @Test
    fun curtain_wedding_and_pigeon_match_client_events() {
        val curtain = QuestObject(ObjectType.LobbyEventObjectRedAndWhiteCurtain, 15)
        val wedding = QuestObject(ObjectType.WeddingLobby, 15)
        val pigeon = QuestObject(ObjectType.LobbyPigeon, 15)
        fun visible(obj: QuestObject, event: LobbyEvent) = lobbyObjectSeasonOk(obj, LobbyEventFilter.Event(event))
        assertFalse(lobbyObjectSeasonOk(curtain, LobbyEventFilter.None))
        assertTrue(visible(curtain, LobbyEvent.SpringDecoration))
        assertTrue(visible(curtain, LobbyEvent.SummerDecoration))
        assertFalse(visible(curtain, LobbyEvent.Summer))
        assertTrue(visible(wedding, LobbyEvent.Wedding))
        assertFalse(visible(wedding, LobbyEvent.WhiteDay))
        assertTrue(lobbyObjectSeasonOk(pigeon, LobbyEventFilter.None))
        pigeon.data.setInt(56, 1)
        assertTrue(visible(pigeon, LobbyEvent.Wedding))
        assertFalse(visible(pigeon, LobbyEvent.Valentine))
        pigeon.data.setInt(56, 2)
        assertTrue(visible(pigeon, LobbyEvent.Valentine))
        assertTrue(visible(pigeon, LobbyEvent.WhiteDay))
        assertFalse(visible(pigeon, LobbyEvent.Wedding))
        pigeon.data.setInt(60, 1)
        assertTrue(visible(pigeon, LobbyEvent.Halloween))
        assertFalse(visible(pigeon, LobbyEvent.WhiteDay))
        pigeon.data.setInt(56, 0)
        assertTrue(lobbyObjectSeasonOk(pigeon, LobbyEventFilter.None))
        assertFalse(visible(pigeon, LobbyEvent.Halloween))
        assertTrue(lobbyObjectSeasonOk(pigeon, LobbyEventFilter.All))
    }

    @Test
    fun lobby_options_include_events_even_without_city_decorations() {
        val options = lobbyEventOptions(listOf(QuestObject(ObjectType.WeddingLobby, 15)))
        assertTrue(LobbyEventFilter.Event(LobbyEvent.Wedding) in options)
        assertTrue(LobbyEventFilter.Event(LobbyEvent.WhiteDay) in options)
        assertTrue(LobbyEventFilter.Event(LobbyEvent.SpringDecoration) in options)
        assertTrue(LobbyEventFilter.All in options)
        assertTrue(lobbyObjectSeasonOk(QuestObject(ObjectType.TreeLobby, 15), LobbyEventFilter.Event(LobbyEvent.Sonic)))
        assertTrue(lobbyObjectSeasonOk(QuestObject(ObjectType.TreeLobby, 15), LobbyEventFilter.Event(LobbyEvent.Spring)))
    }

    @Test
    fun pigeon_property_edits_update_visibility() {
        val obj = QuestObjectModel(QuestObject(ObjectType.LobbyPigeon, 15))
        val season = obj.properties.value.first { it.offset == 56 }
        val model = obj.properties.value.first { it.offset == 60 }
        val visible = lobbyObjectSeasonCell(obj, LobbyEventFilter.Event(LobbyEvent.Halloween))
        assertFalse(visible.value)
        season.setValue(1)
        model.setValue(1)
        assertTrue(visible.value)
        model.setValue(0)
        assertFalse(visible.value)
    }
}
