package world.phantasmal.web.questEditor.rendering

import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.core.loading.LoadingCache
import world.phantasmal.web.externals.three.Color
import world.phantasmal.web.externals.three.InstancedMesh
import world.phantasmal.web.externals.three.Object3D
import world.phantasmal.web.questEditor.loading.EntityMeshLoader
import world.phantasmal.web.questEditor.models.QuestObjectModel
import world.phantasmal.webui.DisposableContainer

/** Slot-coloured figure above the textured teleporter ring; the ring remains the pick target. */
internal class TelepipeLocationMannequins(
    private val context: QuestRenderContext,
    private val loader: EntityMeshLoader,
) : DisposableContainer() {
    private val container = addDisposable(LoadingCache<Int, TelepipeMannequinContainer>(
        { _ ->
            val mesh = loader.loadPlayerSetMesh()
            context.helpers.add(mesh)
            TelepipeMannequinContainer(mesh)
        },
        { loaded -> context.helpers.remove(loaded.mesh); loaded.dispose() },
    ))

    suspend fun add(entity: QuestObjectModel) {
        if (entity.type != ObjectType.TelepipeLocation) return
        val loaded = container.get(0)
        if (loaded.getInstance(entity) == null) loaded.addInstance(entity)
    }

    fun remove(entity: QuestObjectModel) { container.getIfPresentNow(0)?.removeInstance(entity) }
    fun clear() { container.getIfPresentNow(0)?.clearInstances() }
}

private class TelepipeMannequinContainer(mesh: InstancedMesh) :
    InstanceContainer<QuestObjectModel, TelepipeMannequinInstance>(mesh) {
    override fun createInstance(entity: QuestObjectModel, index: Int) =
        TelepipeMannequinInstance(entity, mesh, index)
}

private class TelepipeMannequinInstance(entity: QuestObjectModel, mesh: InstancedMesh, index: Int) :
    Instance<QuestObjectModel>(entity, mesh, index) {
    init {
        val slot = entity.properties.value.first { it.offset == 52 }
        fun updateColor() {
            mesh.asDynamic().setColorAt(instanceIndex, Color(playerSetColor((slot.value.value as Int).toFloat())))
            mesh.asDynamic().instanceColor.needsUpdate = true
        }
        updateColor()
        addDisposables(
            slot.value.observeChange { updateColor() },
            entity.worldPosition.observeChange { updateMatrix() },
            entity.worldRotation.observeChange { updateMatrix() },
        )
    }

    override fun updateObjectMatrix(obj: Object3D) {
        obj.position.copy(entity.worldPosition.value)
        obj.rotation.set(0.0, entity.worldRotation.value.y, 0.0)
        obj.updateMatrix()
    }
}
