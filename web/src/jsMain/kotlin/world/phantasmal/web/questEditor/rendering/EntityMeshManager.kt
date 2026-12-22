package world.phantasmal.web.questEditor.rendering

import kotlinx.coroutines.*
import mu.KotlinLogging
import org.khronos.webgl.Float32Array
import world.phantasmal.cell.observeNow
import world.phantasmal.cell.observe
import world.phantasmal.core.disposable.Disposable
import world.phantasmal.core.disposable.DisposableSupervisedScope
import world.phantasmal.core.disposable.Disposer
import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.psolib.fileFormats.ninja.XvrTexture
import world.phantasmal.psolib.asm.dataFlowAnalysis.ScriptNpcTemplate
import world.phantasmal.psolib.asm.dataFlowAnalysis.scriptNpcTemplate
import world.phantasmal.psolib.fileFormats.quest.EntityType
import world.phantasmal.psolib.fileFormats.quest.NpcType
import world.phantasmal.web.core.loading.LoadingCache
import world.phantasmal.web.core.rendering.disposeObject3DResources
import world.phantasmal.web.externals.three.*
import world.phantasmal.web.questEditor.loading.EntityMeshLoader
import world.phantasmal.psolib.fileFormats.quest.imageBoardImage
import world.phantasmal.web.questEditor.loading.entityTextureVariant
import world.phantasmal.web.questEditor.models.*
import world.phantasmal.web.questEditor.stores.QuestEntitySelectionState
import world.phantasmal.web.questEditor.stores.QuestDocumentState
import world.phantasmal.web.questEditor.stores.QuestEditorUiStore
import world.phantasmal.webui.DisposableContainer
import world.phantasmal.webui.obj

private val logger = KotlinLogging.logger {}

internal fun cryotubeRenderVariant(episode: Episode?, areaId: Int?): Int =
    if (episode == Episode.II && areaId == 11) 1 else 0

class EntityMeshManager(
    private val questEditorStore: QuestEntitySelectionState,
    private val questEditorUiStore: QuestEditorUiStore,
    private val renderContext: QuestRenderContext,
    private val entityMeshLoader: EntityMeshLoader,
    private val currentArea: () -> AreaModel? = { null },
    private val imageBoardQuest: QuestDocumentState? = null,
) : DisposableContainer() {
    private val scope = addDisposable(DisposableSupervisedScope(this::class, Dispatchers.Main))

    private val playerSetMarkers = PlayerSetMarkers(renderContext)
    private val telepipeMannequins = addDisposable(TelepipeLocationMannequins(renderContext, entityMeshLoader))
    private val imageBoardRevisionObserver = addDisposable(Disposer())
    private val imageBoardEntities = mutableSetOf<QuestEntityModel<*, *>>()
    private var imageBoardContainer: EntityInstanceContainer? = null
    private var imageBoardDecodedQuest: QuestModel? = null
    private var imageBoardLookupDone = false
    private var decodedBoardImage: XvrTexture? = null

    private val directionIndicators = addDisposable(
        EntityDirectionIndicatorContainer(questEditorUiStore.showEntityDirections).also {
            renderContext.helpers.add(it.mesh)
        }
    )

    /**
     * Contains one [EntityInstanceContainer] per [EntityType] and model.
     */
    private val entityMeshCache = addDisposable(
        LoadingCache<TypeAndModel, EntityInstanceContainer>(
            { (type, model, ultimate, renderVariant, scriptNpcTemplate) ->
                val mesh = if (type == ObjectType.PlayerSet) {
                    entityMeshLoader.loadPlayerSetMesh()
                } else if (scriptNpcTemplate != null && type is NpcType) {
                    entityMeshLoader.loadScriptNpcMesh(scriptNpcTemplate, type, ultimate)
                } else {
                    entityMeshLoader.loadInstancedMesh(
                        type,
                        model,
                        ultimate,
                        renderVariant,
                    )
                }
                // Live particles come from ParticleMarkerManager. The fixed-effect mesh is only
                // a palette thumbnail and must not appear on top of the instance emitter.
                if (type == ObjectType.Particle || type == ObjectType.Ep2Particle ||
                    type == ObjectType.Ep4LightSource ||
                    type == ObjectType.ItemLight) mesh.visible = false
                renderContext.entities.add(mesh)
                EntityInstanceContainer(mesh, modelChanged = { entity ->
                    // When an entity's model changes, add it again. At this point it has already
                    // been removed from its previous EntityInstancedMesh.
                    detachMarkersFor(entity)
                    add(entity)
                })
            },
            { container ->
                renderContext.entities.remove(container.mesh)
                container.dispose()
            },
        )
    )

    /**
     * Warp destinations.
     */
    private val destinationInstanceContainer = addDisposable(
        DestinationInstanceContainer().also {
            renderContext.entities.add(it.mesh)
        }
    )

    // Lines between warps and their destination.
    private val warpLineBufferAttribute = Float32BufferAttribute(Float32Array(6), 3)
    private val warpLines =
        LineSegments(
            BufferGeometry().setAttribute("position", warpLineBufferAttribute),
            LineBasicMaterial(obj {
                color = DestinationInstanceContainer.COLOR
            })
        ).also {
            it.visible = false
            it.frustumCulled = false
            renderContext.helpers.add(it)
        }
    private var warpLineDisposer = addDisposable(Disposer())

    /**
     * Entity meshes that are currently being loaded.
     */
    private val loadingEntities = mutableMapOf<QuestEntityModel<*, *>, Job>()

    /**
     * Entities rejected by a full [EntityInstanceContainer], with the observers that add them again
     * once a model or type change selects a different container.
     */
    private val rejectedEntities = mutableMapOf<QuestEntityModel<*, *>, List<Disposable>>()

    private var highlightedEntityInstance: EntityInstance? = null
    private var selectedEntityInstance: EntityInstance? = null

    /**
     * Bounding box around the highlighted entity.
     */
    private val highlightedBox = BoxHelper(color = Color(.7, .7, .7)).apply {
        visible = false
        renderContext.scene.add(this)
    }

    /**
     * Bounding box around the selected entity.
     */
    private val selectedBox = BoxHelper(color = Color(.9, .9, .9)).apply {
        visible = false
        renderContext.scene.add(this)
    }

    init {
        imageBoardQuest?.let { document ->
            observeNow(document.currentQuest) { quest ->
                imageBoardRevisionObserver.disposeAll()
                if (quest == null) updateImageBoard(null)
                else {
                    imageBoardRevisionObserver.add(quest.bytecodeRevision.observe {
                        updateImageBoard(quest)
                    })
                    imageBoardRevisionObserver.add(quest.objects.observe {
                        updateImageBoard(quest, inspectImage = false)
                    })
                    updateImageBoard(quest)
                }
            }
        }
        observeNow(questEditorStore.highlightedEntity) { entity ->
            // getEntityInstance can return null at this point because the entity mesh might not be
            // loaded yet.
            markHighlighted(entity?.let(::getEntityInstance))
        }

        observeNow(questEditorStore.selectedEntity) { entity ->
            // getEntityInstance can return null at this point because the entity mesh might not be
            // loaded yet.
            markSelected(entity?.let(::getEntityInstance))
            // Selection takes precedence over highlighting. Re-evaluate highlighting when that
            // precedence changes so deselecting a hovered entity restores its highlight marker.
            markHighlighted(
                questEditorStore.highlightedEntity.value?.let(::getEntityInstance)
            )
        }
    }

    private fun updateImageBoard(quest: QuestModel?, inspectImage: Boolean = true) {
        val hasBoards = quest?.objects?.value?.any { it.type == ObjectType.ImageBoard } == true
        if (!hasBoards && quest === imageBoardDecodedQuest &&
            !imageBoardLookupDone && imageBoardContainer == null) return
        if (hasBoards && !inspectImage && quest === imageBoardDecodedQuest &&
            imageBoardLookupDone) return
        val image = if (hasBoards) imageBoardImage(quest!!.bytecodeIr) else null
        if (quest === imageBoardDecodedQuest && hasBoards && imageBoardLookupDone &&
            sameImage(image, decodedBoardImage)) return
        imageBoardDecodedQuest = quest
        imageBoardLookupDone = hasBoards
        decodedBoardImage = image
        val entities = imageBoardEntities.toList()
        entities.forEach(::remove)
        imageBoardContainer?.let { old ->
            renderContext.entities.remove(old.mesh)
            old.dispose()
        }
        imageBoardContainer = null
        if (image != null) {
            try {
                val mesh = createImageBoardMesh(image)
                renderContext.entities.add(mesh)
                imageBoardContainer = EntityInstanceContainer(mesh) { entity ->
                    detachMarkersFor(entity)
                    add(entity)
                }
            } catch (e: Exception) {
                logger.warn(e) { "Image Board picture could not be rendered." }
            }
        }
        entities.forEach(::add)
    }

    private fun sameImage(a: XvrTexture?, b: XvrTexture?): Boolean {
        if (a == null || b == null) return a == null && b == null
        if (a.width != b.width || a.height != b.height || a.format != b.format ||
            a.size != b.size || a.data.size != b.data.size) return false
        for (i in 0 until a.data.size) if (a.data.getByte(i) != b.data.getByte(i)) return false
        return true
    }

    private fun validImageBoardScale(entity: QuestEntityModel<*, *>): Boolean {
        val board = entity as? QuestObjectModel ?: return false
        val x = board.entity.data.getFloat(40)
        val y = board.entity.data.getFloat(44)
        return x.isFinite() && y.isFinite() && x != 0f && y != 0f
    }

    override fun dispose() {
        removeAll()
        imageBoardContainer?.let { container ->
            renderContext.entities.remove(container.mesh)
            container.dispose()
        }
        imageBoardContainer = null
        playerSetMarkers.dispose()
        renderContext.helpers.remove(directionIndicators.mesh)
        renderContext.entities.remove(destinationInstanceContainer.mesh)
        renderContext.helpers.remove(warpLines)
        renderContext.scene.remove(highlightedBox)
        renderContext.scene.remove(selectedBox)
        disposeObject3DResources(warpLines)
        disposeObject3DResources(highlightedBox)
        disposeObject3DResources(selectedBox)
        super.dispose()
    }

    fun add(entity: QuestEntityModel<*, *>) {
        if (entity.type == ObjectType.ImageBoard) {
            imageBoardEntities.add(entity)
            imageBoardQuest?.currentQuest?.value?.let { quest ->
                if (imageBoardDecodedQuest !== quest) updateImageBoard(quest)
            }
        }
        if (entity.type != ObjectType.PlayerSet && directionIndicators.getInstance(entity) == null) {
            directionIndicators.addInstance(entity)
        }

        if (entity !in loadingEntities) {
            val loadingJob = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    // The render key can change while the mesh loads. No instance observes the
                    // entity yet, so load again until the loaded mesh matches the current key.
                    var key = renderKey(entity)
                    var entityInstancedMesh = entityMeshCache.get(key)

                    while (renderKey(entity) != key) {
                        key = renderKey(entity)
                        entityInstancedMesh = entityMeshCache.get(key)
                    }

                    val board = if (entity.type == ObjectType.ImageBoard &&
                        validImageBoardScale(entity)) imageBoardContainer else null
                    val instance = (board ?: entityInstancedMesh).addInstance(entity)

                    if (instance == null) {
                        retryAfterRenderKeyChange(entity)
                        return@launch
                    }

                    if (entity is QuestObjectModel) playerSetMarkers.add(entity)
                    if (entity is QuestObjectModel) telepipeMannequins.add(entity)

                    if (entity == questEditorStore.selectedEntity.value) {
                        markSelected(instance)
                    } else if (entity == questEditorStore.highlightedEntity.value) {
                        markHighlighted(instance)
                    }

                    if (entity is QuestObjectModel && entity.hasDestination) {
                        destinationInstanceContainer.addInstance(entity)
                    }
                } catch (e: CancellationException) {
                    logger.trace(e) {
                        "Mesh loading for entity of type ${entity.type} cancelled."
                    }
                } catch (e: Throwable) {
                    logger.error(e) {
                        "Couldn't load mesh for entity of type ${entity.type}."
                    }
                } finally {
                    if (loadingEntities[entity] === coroutineContext.job) {
                        loadingEntities.remove(entity)
                    }
                }
            }
            loadingEntities[entity] = loadingJob
            loadingJob.start()
        }
    }

    fun remove(entity: QuestEntityModel<*, *>) {
        imageBoardEntities.remove(entity)
        loadingEntities.remove(entity)?.cancel("Removed.")
        forgetRejection(entity)

        detachMarkersFor(entity)
        directionIndicators.removeInstance(entity)
        if (entity is QuestObjectModel) playerSetMarkers.remove(entity)
        if (entity is QuestObjectModel) telepipeMannequins.remove(entity)

        entityMeshCache.getIfPresentNow(renderKey(entity))?.removeInstance(entity)
        imageBoardContainer?.removeInstance(entity)

        if (entity is QuestObjectModel && entity.hasDestination) {
            destinationInstanceContainer.removeInstance(entity)
        }

    }

    fun beforeRender() {
        val camera = renderContext.camera as? PerspectiveCamera ?: return
        entityMeshCache.loadedValues.forEach { it.updateLogicSymbols(camera) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun removeAll() {
        loadingEntities.values.forEach { it.cancel("Removed.") }
        loadingEntities.clear()
        rejectedEntities.values.forEach { observers -> observers.forEach(Disposable::dispose) }
        rejectedEntities.clear()

        markSelected(null)
        markHighlighted(null)
        entityMeshCache.loadedValues.forEach(EntityInstanceContainer::clearInstances)
        imageBoardContainer?.clearInstances()
        imageBoardEntities.clear()

        destinationInstanceContainer.clearInstances()
        directionIndicators.clearInstances()
        playerSetMarkers.clear()
        telepipeMannequins.clear()
    }

    private fun retryAfterRenderKeyChange(entity: QuestEntityModel<*, *>) {
        forgetRejection(entity)
        rejectedEntities[entity] = observeEntityRenderKey(entity) {
            forgetRejection(entity)
            add(entity)
        }
    }

    private fun forgetRejection(entity: QuestEntityModel<*, *>) {
        rejectedEntities.remove(entity)?.forEach(Disposable::dispose)
    }

    private fun detachMarkersFor(entity: QuestEntityModel<*, *>) {
        if (selectedEntityInstance?.entity === entity) {
            markSelected(null)
        }
        if (highlightedEntityInstance?.entity === entity) {
            markHighlighted(null)
        }
    }

    private fun markHighlighted(instance: EntityInstance?) {
        if (instance == selectedEntityInstance) {
            highlightedEntityInstance?.follower = null
            highlightedEntityInstance = null
            highlightedBox.visible = false
        } else {
            attachBoxHelper(
                highlightedBox,
                highlightedEntityInstance,
                instance,
            )
            highlightedEntityInstance = instance
        }
    }

    private fun markSelected(instance: EntityInstance?) {
        if (instance == highlightedEntityInstance) {
            highlightedBox.visible = false
            highlightedEntityInstance = null
        }

        attachBoxHelper(selectedBox, selectedEntityInstance, instance)
        attachWarpLine(instance)
        selectedEntityInstance = instance
    }

    private fun attachBoxHelper(
        box: BoxHelper,
        oldInstance: EntityInstance?,
        newInstance: EntityInstance?,
    ) {
        box.visible = newInstance != null

        if (oldInstance == newInstance) return

        oldInstance?.follower = null

        if (newInstance != null) {
            // Size the box from the model's geometry; the follower then applies the instance's
            // transform. three.js r151+ gives InstancedMesh its own bounding box enclosing every
            // instance, which Box3.setFromObject prefers over the geometry's.
            box.setFromObject(Mesh(newInstance.mesh.geometry))
            newInstance.follower = box
            box.visible = true
        }
    }

    private fun attachWarpLine(newInstance: EntityInstance?) {
        warpLineDisposer.disposeAll()
        warpLines.visible = false

        if (newInstance != null &&
            newInstance.entity is QuestObjectModel &&
            newInstance.entity.hasDestination
        ) {
            warpLineDisposer.add(newInstance.entity.worldPosition.observeNow {
                warpLineBufferAttribute.setXYZ(0, it.x, it.y, it.z)
                warpLineBufferAttribute.needsUpdate = true
            })
            warpLineDisposer.add(newInstance.entity.destinationPosition.observeNow {
                warpLineBufferAttribute.setXYZ(1, it.x, it.y, it.z)
                warpLineBufferAttribute.needsUpdate = true
            })
            warpLines.visible = true
        }
    }

    private fun getEntityInstance(entity: QuestEntityModel<*, *>): EntityInstance? =
        imageBoardContainer?.getInstance(entity)
            ?: entityMeshCache.getIfPresentNow(renderKey(entity))?.getInstance(entity)

    private fun renderKey(entity: QuestEntityModel<*, *>): TypeAndModel =
        TypeAndModel(
            type = entity.type,
            model = (entity as? QuestObjectModel)?.model?.value,
            ultimate = questEditorUiStore.ultimate.value,
            renderVariant = entityRenderVariant(entity),
            scriptNpcTemplate = (entity as? QuestNpcModel)?.scriptSpawn
                ?.let { scriptNpcTemplate(it.templateIndex) },
        )

    private data class TypeAndModel(
        val type: EntityType,
        val model: Int?,
        val ultimate: Boolean,
        val renderVariant: Int?,
        /** Set for script-created NPCs, which render as player characters. */
        val scriptNpcTemplate: ScriptNpcTemplate?,
    )

    private fun entityRenderVariant(entity: QuestEntityModel<*, *>): Int? =
        if (entity is QuestObjectModel) {
            if ((entity.type == ObjectType.LittleCryotube || entity.type == ObjectType.WideGlassWallBreakable)) {
                val area = currentArea()
                cryotubeRenderVariant(area?.episode, area?.id)
            } else if (entity.type == ObjectType.Poison && currentArea()?.id == 13) -13
            else entityTextureVariant(entity.type)?.variantOf(entity.entity)
        } else {
            null
        }

}
