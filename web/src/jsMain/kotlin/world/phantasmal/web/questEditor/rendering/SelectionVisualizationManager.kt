package world.phantasmal.web.questEditor.rendering

import world.phantasmal.cell.observeNow
import world.phantasmal.core.disposable.Disposer
import world.phantasmal.psolib.fileFormats.quest.ObjectTriggerShape
import world.phantasmal.psolib.fileFormats.quest.ObjectRangeRadius
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.psolib.fileFormats.quest.TriggerShape
import world.phantasmal.web.core.rendering.disposeObject3DResources
import world.phantasmal.web.externals.three.Object3D
import world.phantasmal.web.questEditor.models.QuestEntityModel
import world.phantasmal.web.questEditor.models.QuestObjectModel
import world.phantasmal.web.questEditor.stores.QuestEditorRenderState
import world.phantasmal.webui.DisposableContainer

/** Manages object range and selection visualizations. */
class SelectionVisualizationManager(
    private val questEditorStore: QuestEditorRenderState,
    private val renderContext: QuestRenderContext,
    private val roomIdRenderer: RoomIdRenderer,
) : DisposableContainer() {
    private val collisionRectRenderer = CollisionRectRenderer()
    private val rangeCircleRenderer = RangeCircleRenderer()
    private val roomIdDividerRenderer = RoomIdDividerRenderer(roomIdRenderer)
    private val observers = addDisposable(Disposer())
    private val visuals = mutableMapOf<QuestObjectModel, List<Object3D>>()
    private var visibleObjects: Set<QuestObjectModel> = emptySet()
    private var selectedFence: Object3D? = null

    init {
        observeNow(questEditorStore.selectedEntity) { updateSelected(it) }
        observeNow(questEditorStore.highlightedEntity) { refreshAll() }
    }

    fun setVisibleObjects(objects: Collection<QuestObjectModel>) {
        observers.disposeAll()
        visuals.keys.toList().forEach(::clear)
        visibleObjects = objects.toSet()
        for (entity in visibleObjects) {
            val variant = entity.semanticVariant(questEditorStore.currentQuest.value)
            val offsets = (if (entity.type == ObjectType.ObjRoomID) listOf(40, 44, 48, 56)
                else if (ObjectRangeRadius.supports(entity.type)) listOf(40)
                else ObjectTriggerShape.parameterOffsets(variant)) +
                if (entity.type == ObjectType.LaserFenceEx || entity.type == ObjectType.LaserSquareFenceEx)
                    listOf(44, 48) else emptyList()
            for (offset in offsets) {
                entity.properties.value.find { it.offset == offset }?.let { prop ->
                    observers.add(prop.value.observeNow { if (entity == questEditorStore.selectedEntity.value) updateSelected(entity) else refresh(entity) })
                }
            }
            observers.add(entity.worldPosition.observeNow { if (entity == questEditorStore.selectedEntity.value) updateSelected(entity) else refresh(entity) })
            val visualRotation = if (entity.type == ObjectType.ImageBoard)
                entity.worldRotation else entity.rotation
            observers.add(visualRotation.observeNow {
                if (entity == questEditorStore.selectedEntity.value) updateSelected(entity)
                else refresh(entity)
            })
            refresh(entity)
        }
        updateSelected(questEditorStore.selectedEntity.value)
    }

    private fun updateSelected(entity: QuestEntityModel<*, *>?) {
        refreshAll()
        selectedFence?.let { renderContext.helpers.remove(it); disposeObject3DResources(it) }
        selectedFence = null
        if (entity is QuestObjectModel && entity in visibleObjects &&
            (entity.type == ObjectType.LaserFenceEx || entity.type == ObjectType.LaserSquareFenceEx)) {
            val depth = entity.entity.data.getFloat(44)
            val length = entity.entity.data.getFloat(48)
            if (depth > 0f && length > 0f) {
                val pos = entity.worldPosition.value
                selectedFence = collisionRectRenderer.createCollisionRect(
                    pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat(), depth, length,
                    entity.rotation.value.y.toFloat(),
                ).also { renderContext.helpers.add(it) }
            }
        }
    }

    private fun refreshAll() = visuals.keys.toList().forEach(::refresh)

    private fun clear(entity: QuestObjectModel) {
        visuals.remove(entity)?.forEach { visual ->
            renderContext.helpers.remove(visual)
            disposeObject3DResources(visual)
        }
    }

    private fun refresh(entity: QuestObjectModel) {
        clear(entity)
        if (entity !in visibleObjects) return
        val variant = entity.semanticVariant(questEditorStore.currentQuest.value)
        val color = ObjectTriggerShape.family(variant).color
        val emphasized = questEditorStore.selectedEntity.value === entity ||
            questEditorStore.highlightedEntity.value === entity
        val pos = entity.worldPosition.value
        val objects = mutableListOf<Object3D>()
        if (entity.type == ObjectType.ObjRoomID && questEditorStore.selectedEntity.value === entity) {
            val rawRadius = entity.entity.data.getFloat(40)
            if (rawRadius > 0f) {
                objects += roomIdDividerRenderer.create(
                    pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat(), rawRadius * 10f,
                    entity.entity.data.getFloat(44).toInt(), entity.entity.data.getFloat(48).toInt(),
                    entity.entity.data.getInt(56),
                )
            }
        } else if (ObjectRangeRadius.supports(entity.type) && questEditorStore.selectedEntity.value === entity) {
            ObjectRangeRadius.radius(entity.type, entity.entity.data.getFloat(40))?.let { radius ->
                objects += rangeCircleRenderer.createRangeCircle(
                    pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat(), radius,
                    makeBolder = entity.type == ObjectType.ScriptCollision,
                )
            }
        } else if (!ObjectRangeRadius.supports(entity.type) && questEditorStore.selectedEntity.value === entity) {
            for (shape in ObjectTriggerShape.shapes(variant, entity.entity.data)) {
                objects += TriggerShapeRenderer.createShape(shape, color, true, ObjectTriggerShape.isFogFamily(variant)).apply {
                    position.set(pos.x, if (shape is TriggerShape.Box && shape.worldY) 0.0 else pos.y, pos.z)
                    if (shape is TriggerShape.Quad) {
                        val angles = entity.worldRotation.value
                        rotation.set(angles.x, angles.y, angles.z, "ZXY")
                    } else {
                        rotation.y = entity.rotation.value.y
                    }
                }
            }
        }
        objects.forEach { renderContext.helpers.add(it) }
        visuals[entity] = objects
    }

    override fun dispose() {
        observers.disposeAll()
        visuals.keys.toList().forEach(::clear)
        selectedFence?.let { renderContext.helpers.remove(it); disposeObject3DResources(it) }
        super.dispose()
    }

    fun beforeRender() {
        visuals.values.flatten().filterIsInstance<world.phantasmal.web.externals.three.Group>()
            .filter { it.name == "RoomIdDivider" }
            .forEach { roomIdRenderer.updateTextScales(renderContext.camera, listOf(it)) }
    }
}
