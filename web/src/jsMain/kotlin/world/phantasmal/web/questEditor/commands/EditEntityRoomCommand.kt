package world.phantasmal.web.questEditor.commands

import world.phantasmal.web.core.commands.Command
import world.phantasmal.web.questEditor.models.QuestEntityModel
import world.phantasmal.web.questEditor.models.RoomModel
import world.phantasmal.web.questEditor.stores.QuestEditorStore

class EditEntityRoomCommand(
    private val questEditorStore: QuestEditorStore,
    private val entity: QuestEntityModel<*, *>,
    private val newRoomId: Int,
    private val newRoom: RoomModel?,
    private val oldRoomId: Int,
    private val oldRoom: RoomModel?,
) : Command {
    override val description: String = "Edit ${entity.type.simpleName} room"

    init {
        require(newRoom == null || newRoomId == newRoom.id)
        require(oldRoom == null || oldRoomId == oldRoom.id)
    }

    override fun execute() {
        if (newRoom != null) {
            questEditorStore.setEntityRoom(entity, newRoom)
        } else {
            questEditorStore.setEntityRoomId(entity, newRoomId)
        }
    }

    override fun undo() {
        if (oldRoom != null) {
            questEditorStore.setEntityRoom(entity, oldRoom)
        } else {
            questEditorStore.setEntityRoomId(entity, oldRoomId)
        }
    }
}
