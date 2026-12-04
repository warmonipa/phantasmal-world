package world.phantasmal.web.questEditor.models

import world.phantasmal.cell.Cell
import world.phantasmal.cell.list.ListCell
import world.phantasmal.cell.list.mutableListCell
import world.phantasmal.cell.list.dependingOnElements
import world.phantasmal.cell.map
import world.phantasmal.cell.mutableCell
import world.phantasmal.psolib.fileFormats.quest.DatEventStreamLayout

class QuestEventModel(
    id: Int,
    /** Logical quest floor containing the event. */
    val floorId: Int,
    /** The DAT event room (+0x08; qedit calls it "section"), not the player's Section ID colour. */
    roomId: Int,
    waveId: Int,
    delay: Int,
    /** DAT event +0x0E: high 16 bits of the evt1 delay, or the evt2 `max_delay`. */
    val unknown: Int,
    actions: MutableList<QuestEventActionModel>,
    cmWaveSettings: Int? = null,
    /** Source Event2 ID when this model is a seed-materialized, read-only Event1 preview. */
    val challengeSourceEventId: Int? = null,
    /** DAT event +0x04 (newserv `flags`), kept so saving writes the original value back. */
    val flags: Int = 0,
    /** DAT event +0x06 (newserv `event_type`). */
    val eventType: Int = 1,
    /** Original action stream position and area, see [DatEventStreamLayout]. */
    val streamOffset: Int = 0,
    val streamLayout: DatEventStreamLayout? = null,
) {
    private val _id = mutableCell(id)
    private val _roomId = mutableCell(roomId)
    private val _waveId = mutableCell(waveId)
    private val _delay = mutableCell(delay)
    private val _actions = mutableListCell(actions)
    private val _cmWaveSettings = mutableCell(cmWaveSettings)

    val id: Cell<Int> = _id
    val roomId: Cell<Int> = _roomId
    val wave: Cell<WaveModel> = map(_waveId, _roomId) { id, roomId ->
        WaveModel(id, floorId, roomId)
    }
    val delay: Cell<Int> = _delay
    val actions: ListCell<QuestEventActionModel> = _actions
    val cmWaveSettings: Cell<Int?> = _cmWaveSettings

    /** Invalidates derived walkthroughs after any nested event/action edit. */
    val walkthroughRevision: Cell<Unit> = map(
        _id,
        _roomId,
        _waveId,
        _actions.dependingOnElements { action ->
            when (action) {
                is QuestEventActionModel.ConstructObjects ->
                    arrayOf(action.room, action.group)
                is QuestEventActionModel.SwitchFlagAction -> arrayOf(action.switchFlag)
                is QuestEventActionModel.Preserved -> emptyArray()
                is QuestEventActionModel.TriggerEvent -> arrayOf(action.eventId)
            }
        },
    ) { _, _, _, _ -> }

    // Challenge mode wave settings - decoded from cmWaveSettings
    val cmMinEnemies: Cell<Int> = _cmWaveSettings.map { it?.let { v -> v and 0xFF } ?: 0 }
    val cmMaxEnemies: Cell<Int> = _cmWaveSettings.map { it?.let { v -> (v shr 8) and 0xFF } ?: 0 }
    val cmMaxWaves: Cell<Int> = _cmWaveSettings.map { it?.let { v -> (v ushr 16) and 0xFF } ?: 0 }
    val cmWaveExtension: Cell<Int> = _cmWaveSettings.map { it?.let { v -> (v ushr 24) and 0xFF } ?: 0 }

    fun setId(id: Int) {
        _id.value = id
    }

    fun setRoomId(roomId: Int) {
        _roomId.value = roomId
    }

    fun setWaveId(waveId: Int) {
        _waveId.value = waveId
    }

    fun setDelay(delay: Int) {
        _delay.value = delay
    }

    fun setCmMinEnemies(value: Int) {
        val current = _cmWaveSettings.value ?: 0
        _cmWaveSettings.value = (current and 0xFFFFFF00.toInt()) or (value and 0xFF)
    }

    fun setCmMaxEnemies(value: Int) {
        val current = _cmWaveSettings.value ?: 0
        _cmWaveSettings.value = (current and 0xFFFF00FF.toInt()) or ((value and 0xFF) shl 8)
    }

    fun setCmMaxWaves(value: Int) {
        val current = _cmWaveSettings.value ?: 0
        _cmWaveSettings.value = (current and 0xFF00FFFF.toInt()) or ((value and 0xFF) shl 16)
    }

    fun setCmWaveExtension(value: Int) {
        val current = _cmWaveSettings.value ?: 0
        _cmWaveSettings.value = (current and 0x00FFFFFF) or ((value and 0xFF) shl 24)
    }

    /**
     * Appends [action], but in front of a trailing terminal action (see
     * [QuestEventActionModel.Preserved.isTerminal]): the client stops at that action, so anything
     * after it would never run.
     */
    fun addAction(action: QuestEventActionModel) {
        val last = _actions.value.lastOrNull()
        if (last is QuestEventActionModel.Preserved && last.isTerminal) {
            _actions.add(_actions.value.size - 1, action)
        } else {
            _actions.add(action)
        }
    }

    fun addAction(index: Int, action: QuestEventActionModel) {
        _actions.add(index, action)
    }

    fun removeAction(action: QuestEventActionModel) {
        _actions.remove(action)
    }
}
