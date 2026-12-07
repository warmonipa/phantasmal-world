package world.phantasmal.web.questEditor.rendering

import mu.KotlinLogging
import world.phantasmal.cell.observeNow
import world.phantasmal.core.disposable.Disposer
import world.phantasmal.psolib.fileFormats.quest.EntityPropNames
import world.phantasmal.psolib.fileFormats.quest.ObjectRangeRadius
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.core.rendering.disposeObject3DResources
import world.phantasmal.web.externals.three.Object3D
import world.phantasmal.web.externals.three.BoxGeometry
import world.phantasmal.web.externals.three.Color
import world.phantasmal.web.externals.three.DoubleSide
import world.phantasmal.web.externals.three.Mesh
import world.phantasmal.web.externals.three.MeshBasicMaterial
import world.phantasmal.web.questEditor.models.QuestEntityModel
import world.phantasmal.web.questEditor.models.QuestEntityPropModel
import world.phantasmal.web.questEditor.models.QuestObjectModel
import world.phantasmal.web.questEditor.stores.QuestEditorRenderState
import world.phantasmal.webui.DisposableContainer
import world.phantasmal.webui.obj

private val logger = KotlinLogging.logger {}

/**
 * Manages range circle, collision rectangle, and room ID range visualizations
 * for the currently selected entity.
 */
class SelectionVisualizationManager(
    private val questEditorStore: QuestEditorRenderState,
    private val renderContext: QuestRenderContext,
    private val roomIdRenderer: RoomIdRenderer,
) : DisposableContainer() {
    private val rangeCircleRenderer = RangeCircleRenderer()
    private val collisionRectRenderer = CollisionRectRenderer()

    private var selectedEntityRangeCircle: Object3D? = null
    private var selectedEntityCollisionRect: Object3D? = null
    private var rangeCircleObserverDisposer = addDisposable(Disposer())
    private val visibleRangeObservers = addDisposable(Disposer())
    private val visibleRanges = mutableMapOf<QuestObjectModel, List<Object3D>>()
    private var visibleObjects: Set<QuestObjectModel> = emptySet()

    init {
        observeNow(questEditorStore.selectedEntity, ::updateForSelectedEntity)
        observeNow(questEditorStore.highlightedEntity) { refreshVisibleRangeFills() }
    }

    private fun updateForSelectedEntity(entity: QuestEntityModel<*, *>?) {
        clearAll()
        refreshVisibleRangeFills()

        if (entity !is QuestObjectModel || entity !in visibleObjects) return

        if (entity.type == ObjectType.ObjRoomID) {
            createRoomIdRangeForSelectedEntity(entity)
        }

        if (entity.type == ObjectType.LaserFenceEx ||
            entity.type == ObjectType.LaserSquareFenceEx
        ) {
            createCollisionRectForEntity(entity)
        }
    }

    fun setVisibleObjects(objects: Collection<QuestObjectModel>) {
        visibleRangeObservers.disposeAll()
        visibleRanges.keys.toList().forEach(::clearVisibleRange)
        visibleObjects = objects.toSet()
        for (entity in visibleObjects) {
            val variant = entity.semanticVariant(questEditorStore.currentQuest.value)
            val offsets = if (isBoxVolume(entity.type)) listOf(40, 44, 48)
                          else listOfNotNull(ObjectRangeRadius.parameterOffset(variant))
            if (offsets.isEmpty() && variant.fixedRangeRadius == null) continue
            for (offset in offsets) {
                entity.properties.value.find { it.offset == offset }?.let { prop ->
                    visibleRangeObservers.add(prop.value.observeNow { refreshVisibleRange(entity) })
                }
            }
            visibleRangeObservers.add(entity.worldPosition.observeNow { refreshVisibleRange(entity) })
            if (isBoxVolume(entity.type)) {
                visibleRangeObservers.add(entity.rotation.observeNow { refreshVisibleRange(entity) })
            }
        }
        updateForSelectedEntity(questEditorStore.selectedEntity.value)
    }

    override fun dispose() {
        visibleRangeObservers.disposeAll()
        visibleRanges.keys.toList().forEach(::clearVisibleRange)
        clearAll()
        super.dispose()
    }

    private fun clearVisibleRange(entity: QuestObjectModel) {
        visibleRanges.remove(entity)?.forEach { visual ->
            renderContext.helpers.remove(visual)
            disposeObject3DResources(visual)
        }
    }

    private fun refreshVisibleRange(entity: QuestObjectModel) {
        clearVisibleRange(entity)
        if (entity !in visibleObjects) return
        if (isBoxVolume(entity.type)) {
            createVisibleBox(entity)?.let { box ->
                renderContext.helpers.add(box)
                visibleRanges[entity] = listOf(box)
            }
            return
        }
        val variant = entity.semanticVariant(questEditorStore.currentQuest.value)
        val offset = ObjectRangeRadius.parameterOffset(variant)
        val raw = offset?.let { entity.properties.value.find { prop -> prop.offset == it }?.value?.value as? Number }
        val radius = ObjectRangeRadius.radius(variant, raw?.toFloat()) ?: return
        val pos = entity.worldPosition.value
        val visuals = mutableListOf<Object3D>()
        visuals += rangeCircleRenderer.createRangeCircle(
            pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat(), radius,
            color = 0x7293AC,
            opacity = 0.18,
            elevation = 0.4f,
            alwaysOnTop = false,
        )
        if (questEditorStore.selectedEntity.value === entity || questEditorStore.highlightedEntity.value === entity) {
            visuals += rangeCircleRenderer.createRangeFill(
                pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat(), radius,
            )
        }
        visuals.forEach { renderContext.helpers.add(it) }
        visibleRanges[entity] = visuals
    }

    private fun isBoxVolume(type: ObjectType): Boolean = type == ObjectType.MapCollision ||
        type == ObjectType.UnknownItem904 || type == ObjectType.UnknownItem905 ||
        type == ObjectType.UnknownItem906 || type == ObjectType.Firework

    private fun createVisibleBox(entity: QuestObjectModel): Object3D? {
        fun value(offset: Int): Double? = (entity.properties.value.find { it.offset == offset }
            ?.value?.value as? Number)?.toDouble()?.takeIf { it > 0.0 && it.isFinite() }
        val (width, height, depth) = when (entity.type) {
            ObjectType.MapCollision -> Triple(value(40), value(44), value(48))
            ObjectType.UnknownItem904 -> Triple(value(40), value(44)?.times(2.0), value(48))
            ObjectType.Firework -> Triple(value(40)?.times(2.0), value(44), value(48)?.times(2.0))
            else -> Triple(10.0, 10.0, 10.0) // 905/906 expose no dimensions.
        }
        if (width == null || height == null || depth == null) return null
        val pos = entity.worldPosition.value
        return Mesh(BoxGeometry(width, height, depth), MeshBasicMaterial(obj {
            color = Color(0x7293AC)
            wireframe = true
            transparent = true
            opacity = 0.26
            side = DoubleSide
        })).apply {
            position.set(pos.x, pos.y + height / 2.0, pos.z)
            rotation.y = entity.rotation.value.y
            name = "ObjectVolume"
        }
    }

    private fun refreshVisibleRangeFills() {
        visibleRanges.keys.toList().forEach(::refreshVisibleRange)
    }

    private fun clearAll() {
        selectedEntityRangeCircle?.let { circle ->
            renderContext.helpers.remove(circle)
            disposeObject3DResources(circle)
        }
        selectedEntityRangeCircle = null
        selectedEntityCollisionRect?.let { rect ->
            renderContext.helpers.remove(rect)
            disposeObject3DResources(rect)
        }
        selectedEntityCollisionRect = null
        rangeCircleObserverDisposer.disposeAll()
    }

    // ---- Collision rectangle (LaserFenceEx / LaserSquareFenceEx) ----

    private fun createCollisionRectForEntity(entity: QuestObjectModel) {
        val halfDepthProp = entity.properties.value.find { it.name == EntityPropNames.COLLISION_HALF_DEPTH }
        val halfLengthProp = entity.properties.value.find { it.name == EntityPropNames.COLLISION_HALF_LENGTH }
        if (halfLengthProp == null || halfDepthProp == null) return

        val halfLength = halfLengthProp.value.value as? Float ?: return
        val halfDepth = halfDepthProp.value.value as? Float ?: return

        if (halfLength > 0 && halfDepth > 0) {
            createAndDisplayCollisionRect(entity, halfDepth, halfLength)
        }

        rangeCircleObserverDisposer.add(halfLengthProp.value.observeNow { _ ->
            if (questEditorStore.selectedEntity.value == entity) {
                recreateCollisionRect(entity, halfDepthProp, halfLengthProp)
            }
        })
        rangeCircleObserverDisposer.add(halfDepthProp.value.observeNow { _ ->
            if (questEditorStore.selectedEntity.value == entity) {
                recreateCollisionRect(entity, halfDepthProp, halfLengthProp)
            }
        })

        rangeCircleObserverDisposer.add(entity.worldPosition.observeNow { pos ->
            if (questEditorStore.selectedEntity.value == entity && selectedEntityCollisionRect != null) {
                val rot = entity.rotation.value
                collisionRectRenderer.updateCollisionRect(
                    selectedEntityCollisionRect!!,
                    pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat(),
                    rot.y.toFloat(),
                )
            }
        })
        rangeCircleObserverDisposer.add(entity.rotation.observeNow { rot ->
            if (questEditorStore.selectedEntity.value == entity && selectedEntityCollisionRect != null) {
                val pos = entity.worldPosition.value
                collisionRectRenderer.updateCollisionRect(
                    selectedEntityCollisionRect!!,
                    pos.x.toFloat(), pos.y.toFloat(), pos.z.toFloat(),
                    rot.y.toFloat(),
                )
            }
        })
    }

    /**
     * [halfDepth] is transverse to the lasers (local X); [halfLength] is parallel to them
     * (local Z), matching the walkthrough planner's assumption that fences span local Z.
     */
    private fun createAndDisplayCollisionRect(
        entity: QuestObjectModel,
        halfDepth: Float,
        halfLength: Float,
    ) {
        val position = entity.worldPosition.value
        val rotation = entity.rotation.value
        val rect = collisionRectRenderer.createCollisionRect(
            position.x.toFloat(),
            position.y.toFloat(),
            position.z.toFloat(),
            halfDepth,
            halfLength,
            rotation.y.toFloat(),
        )
        renderContext.helpers.add(rect)
        selectedEntityCollisionRect = rect
    }

    private fun recreateCollisionRect(
        entity: QuestObjectModel,
        halfDepthProp: QuestEntityPropModel,
        halfLengthProp: QuestEntityPropModel,
    ) {
        selectedEntityCollisionRect?.let { rect ->
            renderContext.helpers.remove(rect)
            disposeObject3DResources(rect)
        }
        selectedEntityCollisionRect = null

        val halfLength = halfLengthProp.value.value as? Float ?: return
        val halfDepth = halfDepthProp.value.value as? Float ?: return
        if (halfLength > 0 && halfDepth > 0) {
            createAndDisplayCollisionRect(entity, halfDepth, halfLength)
        }
    }

    // ---- Room ID range (ObjRoomID, param1) ----

    private fun createRoomIdRangeForSelectedEntity(entity: QuestObjectModel) {
        try {
            val radiusDividedByTen = entity.entity.data.getFloat(40)

            if (radiusDividedByTen > 0.0f) {
                val position = entity.worldPosition.value

                val visualization = roomIdRenderer.createRoomIdRangeVisualization(
                    position.x.toFloat(),
                    position.y.toFloat(),
                    position.z.toFloat(),
                    radiusDividedByTen
                )

                renderContext.helpers.add(visualization)
                selectedEntityRangeCircle = visualization

                rangeCircleObserverDisposer.add(entity.worldPosition.observeNow { newPosition ->
                    if (questEditorStore.selectedEntity.value == entity && selectedEntityRangeCircle != null) {
                        selectedEntityRangeCircle!!.position.set(
                            newPosition.x,
                            newPosition.y,
                            newPosition.z
                        )
                    }
                })

                logger.debug { "Created room ID range visualization for selected ObjRoomID at (${position.x}, ${position.y}, ${position.z}) with radius ${radiusDividedByTen * 10.0f}" }
            }
        } catch (e: Exception) {
            logger.error(e) { "Failed to create room ID range visualization for selected ObjRoomID entity" }
        }
    }
}
