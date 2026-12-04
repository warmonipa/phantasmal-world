package world.phantasmal.web.questEditor.models

import world.phantasmal.cell.list.ListCell
import world.phantasmal.cell.list.mutableListCell
import world.phantasmal.core.requireNonNegative
import world.phantasmal.psolib.Episode

class AreaVariantModel(val id: Int, val area: AreaModel, val episode: Episode) {
    private val _rooms = mutableListCell<RoomModel>()

    val name: String = area.name

    val rooms: ListCell<RoomModel> = _rooms

    init {
        requireNonNegative(id, "id")
    }

    fun setRooms(rooms: List<RoomModel>) {
        _rooms.replaceAll(rooms)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || this::class.js != other::class.js) return false
        other as AreaVariantModel
        return id == other.id && area.id == other.area.id && episode == other.episode
    }

    override fun hashCode(): Int {
        var result = id
        result = 31 * result + area.hashCode()
        result = 31 * result + episode.hashCode()
        return result
    }
}
