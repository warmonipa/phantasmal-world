package world.phantasmal.web.questEditor.models

import world.phantasmal.cell.Cell
import world.phantasmal.cell.mutableCell
import world.phantasmal.psolib.fileFormats.quest.DatEventAction

sealed class QuestEventActionModel {
    abstract val shortName: String

    /**
     * Event action 0x08, newserv `construct_objects(room, group)` (qedit calls the room "section").
     * Constructs the objects in [room] whose group equals [group].
     */
    class ConstructObjects(room: Int, group: Int) : QuestEventActionModel() {
        private val _room = mutableCell(room)
        private val _group = mutableCell(group)

        override val shortName = SHORT_NAME
        val room: Cell<Int> = _room
        val group: Cell<Int> = _group

        fun setRoom(room: Int) {
            _room.value = room
        }

        fun setGroup(group: Int) {
            _group.value = group
        }

        companion object {
            const val SHORT_NAME = "Construct objects"
        }
    }

    /**
     * Event actions 0x0A and 0x0B, newserv `set_switch_flag(id)` and `clear_switch_flag(id)`.
     */
    sealed class SwitchFlagAction(switchFlag: Int) : QuestEventActionModel() {
        private val _switchFlag = mutableCell(switchFlag)

        val switchFlag: Cell<Int> = _switchFlag

        fun setSwitchFlag(switchFlag: Int) {
            _switchFlag.value = switchFlag
        }
    }

    class SetSwitchFlag(switchFlag: Int) : SwitchFlagAction(switchFlag) {
        override val shortName = SHORT_NAME

        companion object {
            const val SHORT_NAME = "Set switch flag"
        }
    }

    class ClearSwitchFlag(switchFlag: Int) : SwitchFlagAction(switchFlag) {
        override val shortName = SHORT_NAME

        companion object {
            const val SHORT_NAME = "Clear switch flag"
        }
    }

    class TriggerEvent(eventId: Int) : QuestEventActionModel() {
        private val _eventId = mutableCell(eventId)

        override val shortName = SHORT_NAME
        val eventId: Cell<Int> = _eventId

        fun setEventId(eventId: Int) {
            _eventId.value = eventId
        }

        companion object {
            const val SHORT_NAME = "Event"
        }
    }

    /**
     * An action the editor can show but not edit: nop (0x00), construct_enemies (0x09),
     * construct_enemies_stop (0x0D) and action codes it doesn't know. Kept so saving never drops
     * them; the wrapped [action] is written back as is.
     */
    class Preserved(val action: DatEventAction) : QuestEventActionModel() {
        override val shortName: String = when (action) {
            is DatEventAction.Nop -> "No-op"
            is DatEventAction.ConstructEnemies -> "Construct enemies"
            is DatEventAction.ConstructEnemiesStop -> "Construct enemies (last action)"
            is DatEventAction.Unrecognized -> "Unknown action"
            else -> "Action"
        }

        /** Readable one-line description, e.g. for the playback text. */
        val description: String = when (action) {
            is DatEventAction.Nop -> "No-op"
            is DatEventAction.ConstructEnemies ->
                "Construct enemies (Room ${action.room}, Wave number ${action.waveNumber})"
            is DatEventAction.ConstructEnemiesStop ->
                "Construct enemies (last action) (Room ${action.room}, Wave number ${action.waveNumber})"
            is DatEventAction.Unrecognized -> "Unknown action (${action.bytes.size} bytes)"
            else -> "Action"
        }

        /**
         * Whether the game client stops executing the action list at this action, so nothing
         * after it ever runs: construct_enemies_stop (0x0D) and unknown actions (whose bytes run
         * to the end of the stream).
         */
        val isTerminal: Boolean
            get() = action is DatEventAction.ConstructEnemiesStop ||
                    action is DatEventAction.Unrecognized
    }
}
