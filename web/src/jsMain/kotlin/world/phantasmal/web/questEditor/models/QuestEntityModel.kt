package world.phantasmal.web.questEditor.models

import world.phantasmal.cell.Cell
import world.phantasmal.cell.list.ListCell
import world.phantasmal.cell.list.mutableListCell
import world.phantasmal.cell.mutableCell
import world.phantasmal.cell.mutate
import world.phantasmal.psolib.fileFormats.quest.EntityType
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.psolib.fileFormats.quest.QuestEntity
import world.phantasmal.web.core.minus
import world.phantasmal.web.core.rendering.conversion.vec3ToEuler
import world.phantasmal.web.core.rendering.conversion.vec3ToThree
import world.phantasmal.web.core.timesAssign
import world.phantasmal.web.core.toEuler
import world.phantasmal.web.externals.three.Euler
import world.phantasmal.web.externals.three.Quaternion
import world.phantasmal.web.externals.three.Vector3
import kotlin.math.PI
import kotlin.math.abs

abstract class QuestEntityModel<Type : EntityType, Entity : QuestEntity<Type>>(
    /**
     * Don't modify the underlying entity directly because most of those modifications will not be
     * reflected in this model's properties.
     */
    val entity: Entity,
    roomInitialized: Boolean = false,
) {
    private val _roomId = mutableCell(entity.roomId.toInt())
    private val _room = mutableCell<RoomModel?>(null)
    private val _roomInitialized = mutableCell(roomInitialized)
    private val _position = mutableCell(vec3ToThree(entity.position))
    private val _worldPosition = mutableCell(_position.value)
    private val _rotation = mutableCell(
        if (entity.type.anglesAreParameters()) Euler(0.0, 0.0, 0.0, "ZXY")
        else spatialRotation(vec3ToEuler(entity.rotation))
    )
    private val _worldRotation = mutableCell(_rotation.value)

    val type: Type get() = entity.type

    /** Whether editor commands may mutate this entity. */
    open val isEditable: Boolean = true

    /** Logical quest floor; use the selected AreaVariantModel for actual map-area identity. */
    val floorId: Int get() = entity.floorId

    val roomId: Cell<Int> = _roomId

    val room: Cell<RoomModel?> = _room
    val roomInitialized: Cell<Boolean> = _roomInitialized

    /**
     * Room-relative position
     */
    val position: Cell<Vector3> = _position

    open val worldPosition: Cell<Vector3> = _worldPosition

    /**
     * Room-relative rotation
     */
    val rotation: Cell<Euler> = _rotation

    val worldRotation: Cell<Euler> = _worldRotation

    private val _properties = mutableListCell(*Array(type.properties.size) {
        QuestEntityPropModel(this, type.properties[it])
    })
    val properties: ListCell<QuestEntityPropModel> = _properties

    protected fun rebuildPropertiesForCurrentType() {
        _properties.replaceAll(List(type.properties.size) {
            QuestEntityPropModel(this, type.properties[it])
        })
    }

    open fun setRoomId(roomId: Int) {
        mutate {
            entity.roomId = roomId.toShort()
            _roomId.value = roomId

            if (roomId != _room.value?.id) {
                _room.value = null
            }
        }
    }

    fun setRoomInitialized() {
        _roomInitialized.value = true
    }

    /**
     * Detaches any previously bound [RoomModel] while preserving the entity's DAT [roomId]
     * and relative [position]/[rotation], recomputing world transform as unparented.
     */
    fun detachRoomKeepingRelativeTransform() {
        mutate {
            _room.value = null
            setPosition(position.value)
            setRotation(rotation.value)
            setRoomInitialized()
        }
    }

    /**
     * @param keepRelativeTransform If true, keep the entity's relative transform and update its
     * world transform. Otherwise, keep its world transform and update its relative transform.
     * Setting the room the entity is already in is a pure no-op for the transform, so that e.g.
     * finishing a drag inside the same room cannot rewrite the stored rotation bytes through a
     * world-to-relative round trip.
     */
    fun setRoom(room: RoomModel, keepRelativeTransform: Boolean = false) {
        mutate {
            val sameRoom = _room.value === room

            entity.roomId = room.id.toShort()
            _roomId.value = room.id

            _room.value = room

            if (sameRoom && !keepRelativeTransform) {
                // World and relative transform are already consistent for this room.
            } else if (keepRelativeTransform) {
                // Update world position and rotation by calling setPosition and setRotation with the
                // current position and rotation.
                setPosition(position.value)
                setRotation(rotation.value)
            } else {
                // Update relative position and rotation by calling setWorldPosition and
                // setWorldRotation with the current world position and rotation.
                setWorldPosition(worldPosition.value)
                setWorldRotation(worldRotation.value)
            }

            setRoomInitialized()
        }
    }

    fun setPosition(pos: Vector3) {
        mutate {
            entity.setPosition(pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat())

            _position.value = pos

            val room = room.value

            _worldPosition.value =
                if (room == null) pos
                else pos.clone().applyEuler(room.rotation).add(room.position)
        }
    }

    fun setWorldPosition(pos: Vector3) {
        mutate {
            val room = room.value

            val relPos =
                if (room == null) pos
                else (pos - room.position).applyEuler(room.inverseRotation)

            entity.setPosition(relPos.x.toFloat(), relPos.y.toFloat(), relPos.z.toFloat())

            _worldPosition.value = pos
            _position.value = relPos
        }
    }

    /**
     * False when the entity's angle fields are parameters (see
     * [ObjectType.anglesAreParameters]); it then has no rotation and rotation edits are no-ops.
     */
    val hasRotation: Boolean get() = !type.anglesAreParameters()

    private fun spatialRotation(rot: Euler): Euler = Euler(
        if (type.properties.any { it.offset == 28 }) 0.0 else rot.x,
        if (type.properties.any { it.offset == 32 }) 0.0 else rot.y,
        if (type.properties.any { it.offset == 36 }) 0.0 else rot.z,
        "ZXY",
    )

    private fun writeSpatialRotation(rot: Euler) {
        val parameterBytes = type.properties.mapNotNull { prop ->
            prop.offset.takeIf { it == 28 || it == 32 || it == 36 }
                ?.let { it to entity.data.getInt(it) }
        }
        entity.setRotation(rot.x.toFloat(), rot.y.toFloat(), rot.z.toFloat())
        for ((offset, value) in parameterBytes) entity.data.setInt(offset, value)
    }

    fun setRotation(rot: Euler) {
        if (!hasRotation) {
            mutate { updateRotationCells(Euler(0.0, 0.0, 0.0, "ZXY")) }
            return
        }

        mutate {
            floorModEuler(rot)

            val spatial = spatialRotation(rot)
            writeSpatialRotation(spatial)
            updateRotationCells(spatial)
            refreshAnglePropertyValues()
            onRotationDataChanged()
        }
    }

    protected open fun onRotationDataChanged() {}

    /**
     * Re-reads the rotation from the entity's data without writing back to it. For properties that
     * live in the angle fields (+0x1C to +0x24) and were edited directly.
     */
    fun syncRotationFromData() {
        if (!hasRotation) return

        mutate {
            updateRotationCells(spatialRotation(vec3ToEuler(entity.rotation)))
        }
    }

    private fun updateRotationCells(rot: Euler) {
        _rotation.value = rot

        val room = room.value

        if (room == null) {
            _worldRotation.value = rot
        } else {
            q1.setFromEuler(rot)
            q2.setFromEuler(room.rotation)
            q1 *= q2
            _worldRotation.value = floorModEuler(q1.toEuler())
        }
    }

    /** Properties that overlap the rotation (angle) fields follow rotation edits. */
    private fun refreshAnglePropertyValues() {
        for (prop in _properties.value) {
            if (prop.overlaps(ANGLE_FIELDS_OFFSET, ANGLE_FIELDS_SIZE)) prop.updateValue()
        }
    }

    fun setWorldRotation(rot: Euler) {
        if (!hasRotation) {
            mutate { updateRotationCells(Euler(0.0, 0.0, 0.0, "ZXY")) }
            return
        }

        mutate {
            floorModEuler(rot)

            val room = room.value

            val relRot = if (room == null) {
                rot
            } else {
                q1.setFromEuler(rot)
                q2.setFromEuler(room.rotation)
                q2.invert()
                q1 *= q2
                floorModEuler(q1.toEuler())
            }

            if (sameRotation(relRot, _rotation.value)) {
                // The re-derived local rotation is the stored one (e.g. both rooms have the same
                // rotation): keep the stored bytes, which may hold float bit patterns or
                // out-of-range angles that a quaternion round trip would rewrite.
                _worldRotation.value = rot
                return@mutate
            }

            val spatial = spatialRotation(relRot)
            writeSpatialRotation(spatial)
            if (type.properties.any { it.offset == 28 || it.offset == 32 || it.offset == 36 }) {
                updateRotationCells(spatial)
            } else {
                _worldRotation.value = rot
                _rotation.value = relRot
            }
            refreshAnglePropertyValues()
        }
    }

    /** True when both Euler angles describe the same rotation within float tolerance. */
    private fun sameRotation(a: Euler, b: Euler): Boolean {
        q1.setFromEuler(a)
        q2.setFromEuler(b)
        val dot = q1.x * q2.x + q1.y * q2.y + q1.z * q2.z + q1.w * q2.w
        return abs(dot) > 1.0 - SAME_ROTATION_EPSILON
    }

    companion object {
        /**
         * 1 - |dot| is about theta^2 / 8 for an angle difference theta, so 1e-11 means theta of about
         * 8.9e-6 rad, below the 16-bit angle step (9.6e-5 rad), so no real edit is ignored.
         */
        private const val SAME_ROTATION_EPSILON = 1e-11

        private fun EntityType.anglesAreParameters(): Boolean =
            this is ObjectType && anglesAreParameters

        /** The entity's three angle fields: +0x1C (x), +0x20 (y) and +0x24 (z). */
        const val ANGLE_FIELDS_OFFSET = 28
        const val ANGLE_FIELDS_SIZE = 12

        // These quaternions are used as temporary variables to avoid memory allocation.
        private val q1 = Quaternion()
        private val q2 = Quaternion()

        private fun floorModEuler(euler: Euler): Euler =
            euler.set(
                euler.x.mod(2 * PI),
                euler.y.mod(2 * PI),
                euler.z.mod(2 * PI),
            )
    }
}
