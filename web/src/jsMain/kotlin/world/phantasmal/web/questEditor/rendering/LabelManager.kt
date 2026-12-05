package world.phantasmal.web.questEditor.rendering

import kotlinx.browser.window
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import mu.KotlinLogging
import world.phantasmal.cell.map
import world.phantasmal.cell.observeNow
import world.phantasmal.core.disposable.Disposable
import world.phantasmal.core.disposable.DisposableSupervisedScope
import world.phantasmal.core.disposable.Disposer
import world.phantasmal.psolib.Episode
import world.phantasmal.web.core.rendering.disposeObject3DResources
import world.phantasmal.web.externals.three.Group
import world.phantasmal.web.externals.three.Object3D
import world.phantasmal.web.questEditor.models.AreaVariantModel
import world.phantasmal.web.questEditor.models.QuestObjectModel
import world.phantasmal.web.questEditor.models.RoomModel
import world.phantasmal.web.questEditor.stores.AreaStore
import world.phantasmal.web.questEditor.stores.PlaybackVisualizationStore
import world.phantasmal.web.questEditor.stores.QuestEditorRenderState
import world.phantasmal.web.questEditor.stores.QuestEditorUiStore
import world.phantasmal.webui.DisposableContainer

private val logger = KotlinLogging.logger {}

/**
 * Manages room ID labels, door ID labels, and playback spawn labels.
 */
class LabelManager(
    private val questEditorStore: QuestEditorRenderState,
    private val questEditorUiStore: QuestEditorUiStore,
    private val playbackVisualizationStore: PlaybackVisualizationStore,
    private val renderContext: QuestRenderContext,
    private val areaStore: AreaStore,
) : DisposableContainer() {
    private val scope = addDisposable(DisposableSupervisedScope(this::class, Dispatchers.Main))
    val roomIdRenderer = RoomIdRenderer()

    private val roomIdLabels = mutableMapOf<Int, Group>()
    private var roomIdObserverDisposer = addDisposable(Disposer())
    private val doorIdLabels = mutableListOf<Group>()
    private val doorFlashTimers = mutableListOf<Int>()
    private val playbackLabels = mutableListOf<Group>()
    private var roomsDisposer: Disposable? = null

    init {
        observeNow(questEditorStore.currentAreaVariant) { areaVariant ->
            roomsDisposer?.dispose()
            roomsDisposer = null

            updateRoomIdLabels()
            updateDoorIdLabels()

            if (areaVariant != null) {
                roomsDisposer = areaVariant.rooms.observeNow { _ ->
                    updateRoomIdLabels()
                    updateDoorIdLabels()
                }
            }
        }
        observeNow(questEditorUiStore.showRoomIds) { _ ->
            updateRoomIdLabels()
        }
        observeNow(questEditorUiStore.showDoorIds) { _ ->
            updateDoorIdLabels()
        }
        observeNow(questEditorStore.selectedRoom) { _ ->
            updateRoomIdLabels()
        }

        observeNow(
            map(
                playbackVisualizationStore.playbackDoorIds,
                playbackVisualizationStore.playbackLockDoorIds,
                playbackVisualizationStore.playbackSpawnRoomIds,
                playbackVisualizationStore.playbackObjectRoomIds,
            ) { unlock, lock, spawn, objects -> PlaybackHighlights(unlock, lock, spawn, objects) }
        ) { highlights ->
            updateDoorIdLabels()
            updatePlaybackRoomLabels(highlights.spawnRoomIds, highlights.objectRoomIds)
        }
    }

    override fun dispose() {
        roomsDisposer?.dispose()
        roomsDisposer = null
        clearRoomIdLabels()
        clearDoorIdLabels()
        clearPlaybackLabels()
        super.dispose()
    }

    /**
     * Called before each render to update text scales for constant screen size.
     */
    fun beforeRender() {
        if (roomIdLabels.isNotEmpty()) {
            roomIdRenderer.updateTextScales(renderContext.camera, roomIdLabels.values)
        }
        if (doorIdLabels.isNotEmpty()) {
            roomIdRenderer.updateTextScales(renderContext.camera, doorIdLabels)
        }
        if (playbackLabels.isNotEmpty()) {
            roomIdRenderer.updateTextScales(renderContext.camera, playbackLabels)
        }
    }

    // ---- Room ID labels ----

    private fun updateRoomIdLabels() {
        clearRoomIdLabels()

        if (!questEditorUiStore.showRoomIds.value) {
            return
        }

        val currentAreaVariant = questEditorStore.currentAreaVariant.value ?: return
        val episode = currentAreaVariant.episode

        val rooms = currentAreaVariant.rooms.value
        if (rooms.isNotEmpty()) {
            createRoomLabelsForRooms(rooms, currentAreaVariant)
        } else {
            scope.launch {
                try {
                    if (questEditorStore.currentAreaVariant.value != currentAreaVariant) {
                        return@launch
                    }

                    val loadedRooms = areaStore.getRooms(episode, currentAreaVariant)

                    if (questEditorStore.currentAreaVariant.value != currentAreaVariant) {
                        return@launch
                    }

                    currentAreaVariant.setRooms(loadedRooms)

                    if (loadedRooms.isNotEmpty()) {
                        createRoomLabelsForRooms(loadedRooms, currentAreaVariant)
                    }
                } catch (e: Exception) {
                    logger.error(e) { "Failed to load rooms for area variant ${currentAreaVariant.area.name}" }
                }
            }
        }
    }

    private fun createRoomLabelsForRooms(
        rooms: List<RoomModel>,
        areaVariant: AreaVariantModel,
    ) {
        for (room in rooms) {
            val roomCenter = room.position
            val uniqueKey = "${areaVariant.area.id}_${areaVariant.id}_${room.id}".hashCode()

            createRoomIdLabelForRoom(
                uniqueKey,
                room.id,
                roomCenter.x.toFloat(),
                roomCenter.y.toFloat(),
                roomCenter.z.toFloat()
            )
        }
    }

    private fun createRoomIdLabelForRoom(
        uniqueKey: Int,
        roomId: Int,
        centerX: Float,
        centerY: Float,
        centerZ: Float,
    ) {
        val selectedRoom = questEditorStore.selectedRoom.value
        val isSelected = selectedRoom?.id == roomId

        val label = if (isSelected) {
            roomIdRenderer.createSelectedRoomIdLabel(centerX, centerY, centerZ, roomId)
        } else {
            roomIdRenderer.createRoomIdLabel(centerX, centerY, centerZ, roomId)
        }
        renderContext.helpers.add(label)
        roomIdLabels[uniqueKey] = label
    }

    private fun clearRoomIdLabels() {
        for (label in roomIdLabels.values) {
            renderContext.helpers.remove(label)
            renderContext.scene.remove(label)
            disposeObject3DResources(label)
        }
        roomIdLabels.clear()

        val toRemove = mutableListOf<Object3D>()
        renderContext.helpers.children.forEach { child ->
            if (child.name.startsWith("RoomIdLabel_") || child.name.startsWith("SelectedRoomIdLabel_")) {
                toRemove.add(child)
            }
        }
        for (obj in toRemove) {
            renderContext.helpers.remove(obj)
            disposeObject3DResources(obj)
        }

        roomIdObserverDisposer.disposeAll()
    }

    // ---- Door ID labels ----

    private fun updateDoorIdLabels() {
        clearDoorIdLabels()

        if (!questEditorUiStore.showDoorIds.value) return

        val quest = questEditorStore.currentQuest.value ?: return
        val area = questEditorStore.currentArea.value ?: return
        val areaVariant = questEditorStore.currentAreaVariant.value

        val unlockIds = playbackVisualizationStore.playbackDoorIds.value
        val lockIds = playbackVisualizationStore.playbackLockDoorIds.value

        for (obj in quest.objects.value) {
            if (!quest.entityBelongsToMap(
                    entityFloorId = obj.floorId,
                    mapEpisode = areaVariant?.episode ?: quest.episode,
                    mapAreaId = area.id,
                    mapVariation = areaVariant?.id,
                )
            ) continue

            val controlledIds = obj.controlledDoorIds()
                ?: obj.setSwitchFlag()?.let { it..it }
                ?: continue
            val doorIdValue = controlledIds.first
            val switchAmount = controlledIds.count()
            val doorIds = controlledIds.toSet()
            val matchedUnlockIds = doorIds.intersect(unlockIds)
            val matchedLockIds = doorIds.intersect(lockIds)
            val isAction = matchedUnlockIds.isNotEmpty() || matchedLockIds.isNotEmpty()

            val isFence = obj.isFenceObject()
            val rangeStr =
                if (switchAmount > 1) "$doorIdValue-${doorIdValue + switchAmount - 1}"
                else "$doorIdValue"
            val defaultLabel = when {
                obj.gateState() == null -> "Switch $rangeStr"
                isFence -> "Fence $rangeStr"
                else -> "Door $rangeStr"
            }

            val (text, color) = when {
                matchedUnlockIds.isNotEmpty() -> {
                    val ids = matchedUnlockIds.sorted().joinToString(",")
                    "Unlock $ids" to RoomIdRenderer.UNLOCK_COLOR
                }
                matchedLockIds.isNotEmpty() -> {
                    val ids = matchedLockIds.sorted().joinToString(",")
                    "Lock $ids" to RoomIdRenderer.LOCK_COLOR
                }
                else -> defaultLabel to RoomIdRenderer.DOOR_ID_COLOR
            }

            val pos = obj.worldPosition.value
            val label = roomIdRenderer.createDoorLabel(
                pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat(),
                text, color,
            )
            renderContext.helpers.add(label)
            doorIdLabels.add(label)

            if (isAction) {
                flashLabel(label)
            }
        }
    }

    private fun clearDoorIdLabels() {
        for (id in doorFlashTimers) window.clearTimeout(id)
        doorFlashTimers.clear()
        for (label in doorIdLabels) {
            renderContext.helpers.remove(label)
            disposeObject3DResources(label)
        }
        doorIdLabels.clear()
    }

    private fun flashLabel(label: Group) {
        val step = 150
        for (i in 1..4) {
            doorFlashTimers.add(window.setTimeout({
                label.visible = i % 2 == 0
            }, step * i))
        }
        doorFlashTimers.add(window.setTimeout({ label.visible = true }, step * 5))
    }

    // ---- Spawn labels ----

    private fun updatePlaybackRoomLabels(spawnRoomIds: Set<Int>, objectRoomIds: Set<Int>) {
        clearPlaybackLabels()

        if (spawnRoomIds.isEmpty() && objectRoomIds.isEmpty()) return

        val areaVariant = questEditorStore.currentAreaVariant.value
        val rooms = areaVariant
            ?.let { areaStore.getLoadedRooms(it.episode, it) }
            ?: emptyList()

        for (room in rooms) {
            val text = playbackRoomLabelText(room.id, spawnRoomIds, objectRoomIds)
            if (text != null) {
                val pos = room.position
                val label = roomIdRenderer.createPlaybackActionLabel(
                    pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat(),
                    text, RoomIdRenderer.SPAWN_COLOR,
                )
                renderContext.helpers.add(label)
                playbackLabels.add(label)
            }
        }
    }

    private fun clearPlaybackLabels() {
        for (label in playbackLabels) {
            renderContext.helpers.remove(label)
            disposeObject3DResources(label)
        }
        playbackLabels.clear()
    }

}

private data class PlaybackHighlights(
    val unlockDoorIds: Set<Int>,
    val lockDoorIds: Set<Int>,
    val spawnRoomIds: Set<Int>,
    val objectRoomIds: Set<Int>,
)

/**
 * The playback label of room [roomId]: "Spawn" for rooms where the event constructs enemies
 * (actions 0x09/0x0D), "Objects" for rooms where it constructs objects (action 0x08), or both.
 * Null when the event does nothing in that room.
 */
internal fun playbackRoomLabelText(
    roomId: Int,
    spawnRoomIds: Set<Int>,
    objectRoomIds: Set<Int>,
): String? {
    val parts = buildList {
        if (roomId in spawnRoomIds) add("Spawn")
        if (roomId in objectRoomIds) add("Objects")
    }
    return if (parts.isEmpty()) null else parts.joinToString(" + ")
}
