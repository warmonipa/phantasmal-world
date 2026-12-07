package world.phantasmal.web.questEditor.rendering

import world.phantasmal.core.disposable.Disposable
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.externals.three.Color
import world.phantasmal.web.externals.three.InstancedMesh
import world.phantasmal.web.externals.three.Object3D
import world.phantasmal.web.questEditor.loading.entityTextureVariant
import world.phantasmal.web.questEditor.models.QuestEntityModel
import world.phantasmal.web.questEditor.models.QuestNpcModel
import world.phantasmal.web.questEditor.models.QuestObjectModel

class EntityInstance(
    entity: QuestEntityModel<*, *>,
    mesh: InstancedMesh,
    instanceIndex: Int,
    modelChanged: (instanceIndex: Int) -> Unit,
) : Instance<QuestEntityModel<*, *>>(entity, mesh, instanceIndex) {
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
        if (entity.type == ObjectType.LightCollision && entity is QuestObjectModel) {
            val channels = (40..48 step 4).map { offset -> entity.properties.value.first { it.offset == offset } }
            fun updateLightColor() {
                fun channel(index: Int): Double {
                    var value = channels[index].value.value as Float
                    if (value >= 10000f) value -= 10000f
                    return (if (value > 1f) value / 255f else value).coerceIn(0f, 1f).toDouble()
                }
                mesh.asDynamic().setColorAt(instanceIndex, Color(channel(0), channel(1), channel(2)))
                mesh.asDynamic().instanceColor.needsUpdate = true
            }
            updateLightColor()
            channels.forEach { channel -> addDisposables(channel.value.observeChange { updateLightColor() }) }
        }
        addDisposables(
            *observeEntityRenderKey(entity) { modelChanged(this.instanceIndex) }.toTypedArray(),
            entity.worldPosition.observeChange { updateMatrix() },
            entity.worldRotation.observeChange { updateMatrix() },
        )
    }

    override fun updateObjectMatrix(obj: Object3D) {
        obj.position.copy(entity.worldPosition.value)
        if (entity.type == ObjectType.PlayerSet) {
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
