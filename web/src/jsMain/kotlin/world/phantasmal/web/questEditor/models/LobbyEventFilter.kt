package world.phantasmal.web.questEditor.models

import world.phantasmal.cell.Cell
import world.phantasmal.cell.cell
import world.phantasmal.cell.map
import world.phantasmal.psolib.fileFormats.quest.LobbyEvent
import world.phantasmal.psolib.fileFormats.quest.QuestObject
import world.phantasmal.psolib.fileFormats.quest.ObjectType

/**
 * UI selection for which Pioneer 2 / city seasonal decorations to render.
 *
 * - [None]: hide all seasonal decorations (default — a clean city).
 * - [All]: show every seasonal decoration at once (the raw data; opt-in).
 * - [Event]: show only the given event's decorations.
 *
 * Individual lobby objects can also depend on parameters and the active event.
 */
sealed interface LobbyEventFilter {
    object None : LobbyEventFilter
    object All : LobbyEventFilter
    data class Event(val event: LobbyEvent) : LobbyEventFilter
}

/**
 * Returns `true` if an object should be shown under [filter].
 *
 * Objects whose `ObjectType.lobbyEvent` is `null` (non-seasonal) always pass. Seasonal objects
 * (non-null [objectEvent]) pass only when [filter] is [LobbyEventFilter.All] or matches their
 * specific event.
 */
fun lobbyEventSeasonOk(objectEvent: LobbyEvent?, filter: LobbyEventFilter): Boolean =
    when (filter) {
        LobbyEventFilter.None -> objectEvent == null
        LobbyEventFilter.All -> true
        is LobbyEventFilter.Event -> objectEvent == null || objectEvent == filter.event
    }

/** Human-readable label for the toolbar dropdown. */
fun lobbyEventFilterLabel(filter: LobbyEventFilter): String =
    when (filter) {
        LobbyEventFilter.None -> "None"
        LobbyEventFilter.All -> "All"
        is LobbyEventFilter.Event -> when (filter.event) {
            LobbyEvent.Christmas -> "Christmas"
            LobbyEvent.Valentine -> "Valentine"
            LobbyEvent.Easter -> "Easter"
            LobbyEvent.Halloween -> "Halloween"
            LobbyEvent.Sonic -> "Sonic"
            LobbyEvent.NewYear -> "New Year"
            LobbyEvent.Summer -> "Summer"
            LobbyEvent.WhiteDay -> "White Day"
            LobbyEvent.Wedding -> "Wedding"
            LobbyEvent.Fall -> "Fall"
            LobbyEvent.SpringDecoration -> "Spring Decorations"
            LobbyEvent.SummerDecoration -> "Summer Decorations"
            LobbyEvent.Spring -> "Spring"
        }
    }

fun lobbyObjectSeasonOk(obj: QuestObject, filter: LobbyEventFilter): Boolean {
    if (filter == LobbyEventFilter.All) return true
    val event = (filter as? LobbyEventFilter.Event)?.event
    // The client get_seasonal_event() normalizes event IDs 6 and 14 to none.
    val active = event != null && event != LobbyEvent.Sonic && event != LobbyEvent.Spring
    return when (obj.type) {
        ObjectType.LobbyPigeon -> {
            val season = obj.data.getInt(56)
            val crow = obj.data.getInt(60) > 0
            when {
                season <= 0 -> !active
                crow -> event == LobbyEvent.Halloween
                season == 1 -> event == LobbyEvent.Wedding
                else -> event == LobbyEvent.Valentine || event == LobbyEvent.WhiteDay
            }
        }
        ObjectType.ButterflyLobby, ObjectType.TreeLobby -> !active
        ObjectType.LobbyEventObjectRedAndWhiteCurtain ->
            event == LobbyEvent.SpringDecoration || event == LobbyEvent.SummerDecoration
        ObjectType.WeddingLobby -> event == LobbyEvent.Wedding
        else -> lobbyEventSeasonOk(obj.type.lobbyEvent, filter)
    }
}

/** Events offered for objects on the selected map. */
fun lobbyEventOptions(objects: List<QuestObject>): List<LobbyEventFilter> {
    val hasLobbyObjects = objects.any {
        it.type in setOf(ObjectType.LobbyPigeon, ObjectType.ButterflyLobby,
            ObjectType.LobbyEventObjectRedAndWhiteCurtain, ObjectType.WeddingLobby, ObjectType.TreeLobby)
    }
    val events = if (hasLobbyObjects) LobbyEvent.values().toList()
        else objects.mapNotNull { it.type.lobbyEvent }.distinct().sortedBy { it.ordinal }
    return buildList {
        add(LobbyEventFilter.None)
        events.forEach { add(LobbyEventFilter.Event(it)) }
        if (events.isNotEmpty()) add(LobbyEventFilter.All)
    }
}

/** Recompute pigeon visibility when either DAT parameter is edited. */
fun lobbyObjectSeasonCell(obj: QuestObjectModel, filter: LobbyEventFilter): Cell<Boolean> {
    if (obj.type != ObjectType.LobbyPigeon) return cell(lobbyObjectSeasonOk(obj.entity, filter))
    val season = obj.properties.value.firstOrNull { it.offset == 56 }
    val model = obj.properties.value.firstOrNull { it.offset == 60 }
    if (season == null || model == null) return cell(lobbyObjectSeasonOk(obj.entity, filter))
    return map(season.value, model.value) { _, _ -> lobbyObjectSeasonOk(obj.entity, filter) }
}
