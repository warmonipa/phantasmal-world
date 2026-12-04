package world.phantasmal.web.questEditor.models

import world.phantasmal.cell.Cell
import world.phantasmal.cell.mutableCell
import world.phantasmal.psolib.fileFormats.quest.DatCmRandomSpawnEntry
import world.phantasmal.web.core.euler
import world.phantasmal.web.core.timesAssign
import world.phantasmal.web.core.toEuler
import world.phantasmal.web.externals.three.Quaternion
import world.phantasmal.web.externals.three.Vector3

/**
 * Model representing a challenge mode random monster spawn point.
 * These are visualized but not selectable/editable.
 */
class ChallengeMonsterSpawnModel(
    /** Logical quest floor containing this Challenge Mode spawn. */
    val floorId: Int,
    val roomId: Int,
    val entry: DatCmRandomSpawnEntry,
    room: RoomModel?,
) {
    private val _position = mutableCell(calculateWorldPosition(entry, room))

    private val _rotation = mutableCell(calculateWorldRotation(entry, room))

    val position: Cell<Vector3> = _position
    val rotation: Cell<Vector3> = _rotation

    companion object {
        private const val SCALE_FACTOR = 2.0 * kotlin.math.PI / 65536.0

        /**
         * Calculate world position from room-relative position.
         * Uses the same transformation as QuestEntityModel: applyEuler + add position
         */
        private fun calculateWorldPosition(
            entry: DatCmRandomSpawnEntry,
            room: RoomModel?
        ): Vector3 {
            // Room-relative position
            val localPos = Vector3(
                entry.x.toDouble(),
                entry.y.toDouble(),
                entry.z.toDouble(),
            )

            if (room == null) {
                // If no room, use local coordinates directly
                return localPos
            }

            // Apply room transformation the same way as normal entities:
            // 1. Apply Euler rotation
            // 2. Add room position
            return localPos.clone().applyEuler(room.rotation).add(room.position)
        }

        private fun calculateWorldRotation(
            entry: DatCmRandomSpawnEntry,
            room: RoomModel?,
        ): Vector3 {
            val localRotation = euler(
                entry.angleX.toDouble() * SCALE_FACTOR,
                entry.angleY.toDouble() * SCALE_FACTOR,
                entry.angleZ.toDouble() * SCALE_FACTOR,
            )
            if (room == null) {
                return Vector3(localRotation.x, localRotation.y, localRotation.z)
            }

            // Position is transformed by the room first, so orientation is room * local too.
            val worldRotation = Quaternion().setFromEuler(room.rotation)
            worldRotation *= Quaternion().setFromEuler(localRotation)
            val euler = worldRotation.toEuler()
            return Vector3(euler.x, euler.y, euler.z)
        }
    }
}
