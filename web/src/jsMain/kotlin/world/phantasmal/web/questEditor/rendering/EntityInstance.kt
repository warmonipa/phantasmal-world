package world.phantasmal.web.questEditor.rendering

import world.phantasmal.core.disposable.Disposable
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.externals.three.Color
import world.phantasmal.web.externals.three.InstancedMesh
import world.phantasmal.web.externals.three.Object3D
import world.phantasmal.web.externals.three.PerspectiveCamera
import world.phantasmal.web.externals.three.Vector3
import world.phantasmal.web.core.instancesChanged
import world.phantasmal.web.questEditor.loading.entityTextureVariant
import world.phantasmal.web.questEditor.models.QuestEntityModel
import world.phantasmal.web.questEditor.models.QuestNpcModel
import world.phantasmal.web.questEditor.models.QuestObjectModel
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.tan

/** The wire symbol is 20 world units tall; 40 projected pixels leave about 28 visible pixels. */
internal fun logicSymbolScale(depth: Double, fovDegrees: Double, viewportHeight: Int): Double {
    if (depth <= 0.0 || viewportHeight <= 0) return 1.0
    val worldUnitsPerPixel = 2.0 * depth * tan(fovDegrees * PI / 360.0) / viewportHeight
    return (40.0 * worldUnitsPerPixel / 20.0).coerceAtLeast(1.0)
}

class EntityInstance(
    entity: QuestEntityModel<*, *>,
    mesh: InstancedMesh,
    instanceIndex: Int,
    modelChanged: (instanceIndex: Int) -> Unit,
) : Instance<QuestEntityModel<*, *>>(entity, mesh, instanceIndex) {
    private val symbolBillboard = if (mesh.name.startsWith("LogicSymbol")) Object3D() else null

    /** Uses the same instance matrix for drawing and raycast picking. */
    fun updateLogicSymbol(camera: PerspectiveCamera, viewportHeight: Int) {
        val billboard = symbolBillboard ?: return
        val position = entity.worldPosition.value
        camera.getWorldDirection(viewDirection)
        val depth = (position.x - camera.position.x) * viewDirection.x +
            (position.y + 12.0 - camera.position.y) * viewDirection.y +
            (position.z - camera.position.z) * viewDirection.z
        billboard.position.copy(position)
        val yaw = atan2(camera.position.x - position.x, camera.position.z - position.z)
        billboard.rotation.set(0.0, yaw - 0.45, 0.0)
        billboard.scale.asDynamic().setScalar(logicSymbolScale(depth, camera.fov, viewportHeight))
        billboard.updateMatrix()
        mesh.setMatrixAt(instanceIndex, billboard.matrix)
        mesh.instancesChanged()
        follower?.let {
            it.position.copy(position)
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
        if (entity.type == ObjectType.UnknownItem898) {
            obj.rotation.set(0.0, 0.0, 0.0)
        } else if (entity.type == ObjectType.PlayerSet) {
            obj.rotation.set(0.0, entity.worldRotation.value.y, 0.0)
        } else {
            obj.rotation.copy(entity.worldRotation.value)
        }
        obj.updateMatrix()
    }

    companion object {
        private val viewDirection = Vector3()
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
