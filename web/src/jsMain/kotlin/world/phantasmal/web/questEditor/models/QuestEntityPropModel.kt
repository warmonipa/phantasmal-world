package world.phantasmal.web.questEditor.models

import world.phantasmal.psolib.fileFormats.ninja.angleToRad
import world.phantasmal.psolib.fileFormats.ninja.radToAngle
import world.phantasmal.psolib.fileFormats.quest.EntityProp
import world.phantasmal.psolib.fileFormats.quest.EntityPropType
import world.phantasmal.cell.Cell
import world.phantasmal.cell.MutableCell
import world.phantasmal.cell.mutableCell
import world.phantasmal.web.externals.three.Vector3

class QuestEntityPropModel(private val entity: QuestEntityModel<*, *>, prop: EntityProp) {
    private val _value: MutableCell<Any> = mutableCell(
        when (prop.type) {
            EntityPropType.I32 -> entity.entity.data.getInt(prop.offset)
            EntityPropType.F32 -> entity.entity.data.getFloat(prop.offset)
            EntityPropType.U16 -> entity.entity.data.getUShort(prop.offset).toInt()
            EntityPropType.I16 -> entity.entity.data.getShort(prop.offset).toInt()
            EntityPropType.Angle -> angleToRad(entity.entity.data.getInt(prop.offset))
        }
    )
    private val affectsModel: Boolean
    private val affectsRotation: Boolean
    private val affectsDestinationPosition: Boolean
    private val affectsDestinationRotationY: Boolean

    val name: String = prop.name
    val description: String? = prop.description
    val offset = prop.offset
    val type: EntityPropType = prop.type
    val value: Cell<Any> = _value

    /** Byte size of this prop's storage. */
    val sizeBytes: Int = when (type) {
        EntityPropType.U16, EntityPropType.I16 -> 2
        else -> 4
    }

    init {
        affectsRotation = overlaps(
            QuestEntityModel.ANGLE_FIELDS_OFFSET,
            QuestEntityModel.ANGLE_FIELDS_SIZE,
        )

        affectsModel = entity is QuestObjectModel &&
                entity.entity.modelOffset != -1 &&
                overlaps(entity.entity.modelOffset, 4)

        affectsDestinationPosition = entity is QuestObjectModel &&
                entity.entity.destinationPositionOffset != -1 &&
                overlaps(entity.entity.destinationPositionOffset, 12)

        affectsDestinationRotationY = entity is QuestObjectModel &&
                entity.entity.destinationRotationYOffset != -1 &&
                overlaps(entity.entity.destinationRotationYOffset, 4)
    }

    fun setValue(value: Any) {
        when (type) {
            EntityPropType.I32 -> {
                require(value is Int)
                entity.entity.data.setInt(offset, value)
            }
            EntityPropType.F32 -> {
                require(value is Float)
                entity.entity.data.setFloat(offset, value)
            }
            EntityPropType.U16 -> {
                require(value is Int)
                entity.entity.data.setShort(offset, (value and 0xFFFF).toShort())
            }
            EntityPropType.I16 -> {
                require(value is Int)
                entity.entity.data.setShort(offset, value.toShort())
            }
            EntityPropType.Angle -> {
                require(value is Float)
                entity.entity.data.setInt(offset, radToAngle(value))
            }
        }

        // 16-bit fields truncate, so show what is actually stored.
        if (type == EntityPropType.U16 || type == EntityPropType.I16) updateValue() else _value.value = value
        for (otherProp in entity.properties.value) {
            if (otherProp !== this && otherProp.overlaps(offset, sizeBytes)) {
                otherProp.updateValue()
            }
        }

        if (affectsRotation) {
            entity.syncRotationFromData()
            if (entity is QuestNpcModel && entity.entity.typeId.toInt() == 0x33 &&
                overlaps(32, 4)) entity.refreshResolvedType()
        }

        if (affectsModel) {
            (entity as QuestObjectModel).setModel(
                entity.entity.model,
                propagateToProps = false,
            )
        }

        if (affectsDestinationPosition) {
            (entity as QuestObjectModel).setDestinationPosition(
                Vector3(
                    entity.entity.destinationPositionX.toDouble(),
                    entity.entity.destinationPositionY.toDouble(),
                    entity.entity.destinationPositionZ.toDouble(),
                ),
                propagateToProps = false,
            )
        }

        if (affectsDestinationRotationY) {
            (entity as QuestObjectModel).setDestinationRotationY(
                entity.entity.destinationRotationY.toDouble(),
                propagateToProps = false,
            )
        }
    }

    fun updateValue() {
        _value.value = when (type) {
            EntityPropType.I32 -> entity.entity.data.getInt(offset)
            EntityPropType.F32 -> entity.entity.data.getFloat(offset)
            EntityPropType.U16 -> entity.entity.data.getUShort(offset).toInt()
            EntityPropType.I16 -> entity.entity.data.getShort(offset).toInt()
            EntityPropType.Angle -> angleToRad(entity.entity.data.getInt(offset))
        }
    }

    fun overlaps(offset: Int, size: Int): Boolean =
        this.offset < offset + size && this.offset + sizeBytes > offset
}
