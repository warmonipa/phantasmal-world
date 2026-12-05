package world.phantasmal.web.questEditor.stores

import world.phantasmal.cell.Cell
import world.phantasmal.cell.MutableCell
import world.phantasmal.cell.mutableCell
import world.phantasmal.webui.stores.Store

class PlaybackVisualizationStore : Store() {
    private val _playbackActionText: MutableCell<String> = mutableCell("")
    private val _playbackDoorIds: MutableCell<Set<Int>> = mutableCell(emptySet())
    private val _playbackLockDoorIds: MutableCell<Set<Int>> = mutableCell(emptySet())
    private val _playbackSpawnRoomIds: MutableCell<Set<Int>> = mutableCell(emptySet())
    private val _playbackObjectRoomIds: MutableCell<Set<Int>> = mutableCell(emptySet())

    val playbackActionText: Cell<String> = _playbackActionText
    val playbackDoorIds: Cell<Set<Int>> = _playbackDoorIds
    val playbackLockDoorIds: Cell<Set<Int>> = _playbackLockDoorIds

    /** Rooms in which the current event constructs enemies (actions 0x09 and 0x0D). */
    val playbackSpawnRoomIds: Cell<Set<Int>> = _playbackSpawnRoomIds

    /** Rooms in which the current event constructs objects (action 0x08). */
    val playbackObjectRoomIds: Cell<Set<Int>> = _playbackObjectRoomIds

    fun setPlaybackActionText(text: String) {
        _playbackActionText.value = text
    }

    fun setPlaybackDoorIds(doorIds: Set<Int>) {
        _playbackDoorIds.value = doorIds
    }

    fun setPlaybackLockDoorIds(lockDoorIds: Set<Int>) {
        _playbackLockDoorIds.value = lockDoorIds
    }

    fun setPlaybackSpawnRoomIds(roomIds: Set<Int>) {
        _playbackSpawnRoomIds.value = roomIds
    }

    fun setPlaybackObjectRoomIds(roomIds: Set<Int>) {
        _playbackObjectRoomIds.value = roomIds
    }
}
