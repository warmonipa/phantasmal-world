package world.phantasmal.web.questEditor.rendering

import world.phantasmal.core.disposable.Disposable
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.externals.three.Color
import world.phantasmal.web.externals.three.InstancedMesh
import world.phantasmal.web.externals.three.Object3D
import world.phantasmal.web.externals.three.PerspectiveCamera
import world.phantasmal.web.externals.three.Euler
import world.phantasmal.web.externals.three.Quaternion
import world.phantasmal.web.externals.three.Vector3
import world.phantasmal.web.core.instancesChanged
import world.phantasmal.web.questEditor.loading.entityTextureVariant
import world.phantasmal.web.questEditor.loading.geometry.logicSymbolDoorLift
import world.phantasmal.web.questEditor.models.QuestEntityModel
import world.phantasmal.web.questEditor.models.QuestNpcModel
import world.phantasmal.web.questEditor.models.QuestObjectModel
import kotlin.math.atan2
import kotlin.math.PI
import kotlin.math.sqrt

class EntityInstance(
    entity: QuestEntityModel<*, *>,
    mesh: InstancedMesh,
    instanceIndex: Int,
    modelChanged: (instanceIndex: Int) -> Unit,
) : Instance<QuestEntityModel<*, *>>(entity, mesh, instanceIndex) {
    private val symbolBillboard = if (mesh.name.startsWith("LogicSymbol")) Object3D() else null

    /** Uses the same instance matrix for drawing and raycast picking. */
    fun updateLogicSymbol(camera: PerspectiveCamera) {
        val billboard = symbolBillboard ?: return
        val position = entity.worldPosition.value
        billboard.position.copy(position)
        val yaw = atan2(camera.position.x - position.x, camera.position.z - position.z)
        val horizontalDistance = sqrt((camera.position.x - position.x) * (camera.position.x - position.x) +
            (camera.position.z - position.z) * (camera.position.z - position.z))
        val pitch = (atan2(camera.position.y - position.y, horizontalDistance) * 0.6)
            .coerceIn(-PI / 4, PI / 4)
        billboard.quaternion.copy(
            Quaternion().setFromEuler(Euler(0.0, yaw, 0.0))
                .multiply(Quaternion().setFromEuler(Euler(-pitch, 0.0, 0.0)))
                .multiply(Quaternion().setFromEuler(Euler(0.0, -0.45, 0.0)))
        )
        if (mesh.name == "LogicSymbolDoor") {
            val lift = Vector3(0.0, logicSymbolDoorLift, 0.0)
            billboard.position.add(lift).sub(lift.applyQuaternion(billboard.quaternion))
        }
        billboard.updateMatrix()
        mesh.setMatrixAt(instanceIndex, billboard.matrix)
        mesh.instancesChanged()
        follower?.let {
            it.position.copy(billboard.position)
            it.quaternion.copy(billboard.quaternion)
            it.scale.copy(billboard.scale)
        }
    }
    init {
        if (entity.type == ObjectType.PlayerSet && entity is QuestObjectModel &&
            mesh.userData.asDynamic().playerSetFallback != true) {
            val slot = entity.properties.value.first { it.offset == 40 }
            fun updateColor() {
                mesh.asDynamic().setColorAt(this.instanceIndex, Color(playerSetColor(slot.value.value as Float)))
                mesh.asDynamic().instanceColor.needsUpdate = true
            }
            updateColor()
            addDisposables(slot.value.observeChange { updateColor() })
        }
        addDisposables(
            *observeEntityRenderKey(entity) { modelChanged(this.instanceIndex) }.toTypedArray(),
            entity.worldPosition.observeChange { updateMatrix() },
            entity.worldRotation.observeChange { updateMatrix() },
        )
    }

    override fun updateObjectMatrix(obj: Object3D) {
        obj.position.copy(entity.worldPosition.value)
        obj.scale.set(1.0, 1.0, 1.0)
        if (mesh.name == "ImageBoardPicture" && entity is QuestObjectModel) {
            val data = entity.entity.data
            obj.scale.set(
                data.getFloat(40).toDouble(),
                data.getFloat(44).toDouble(),
                data.getFloat(48).toDouble().takeIf { it.isFinite() && it != 0.0 } ?: 1.0,
            )
        }
        if (entity.type == ObjectType.UnknownItem898) {
            obj.rotation.set(0.0, 0.0, 0.0)
        } else if (entity.type == ObjectType.PlayerSet) {
            obj.rotation.set(0.0, entity.worldRotation.value.y, 0.0)
        } else {
            obj.rotation.copy(entity.worldRotation.value)
        }
        obj.updateMatrix()
    }

}

/**
 * Observes the entity state that determines which [EntityInstanceContainer] renders [entity].
 */
internal fun observeEntityRenderKey(
    entity: QuestEntityModel<*, *>,
    changed: () -> Unit,
): List<Disposable> = buildList {
    if (entity is QuestObjectModel) {
        add(entity.model.observeChange { changed() })
        if (entity.type == ObjectType.ImageBoard) {
            for (offset in listOf(40, 44, 48)) {
                entity.properties.value.firstOrNull { it.offset == offset }
                    ?.let { property -> add(property.value.observeChange { changed() }) }
            }
        }

        entityTextureVariant(entity.type)?.let { variant ->
            entity.properties.value
                .firstOrNull { it.offset == variant.paramOffset }
                ?.let { property -> add(property.value.observeChange { changed() }) }
        }
    }

    // A raw type-ID edit or effective-map change can alter the resolved NPC type.
    if (entity is QuestNpcModel) {
        add(entity.resolvedTypeRevision.observeChange { changed() })
    }
}
