package world.phantasmal.web.questEditor.rendering

import kotlinx.browser.document
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.w3c.dom.HTMLCanvasElement
import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.asm.BytecodeIr
import world.phantasmal.psolib.asm.DataSegment
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.compression.prs.prsCompress
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.asm.dataFlowAnalysis.ScriptNpcCreationOpcode
import world.phantasmal.psolib.asm.dataFlowAnalysis.ScriptNpcSpawn
import world.phantasmal.psolib.asm.dataFlowAnalysis.ScriptNpcTemplate
import world.phantasmal.psolib.fileFormats.quest.EntityType
import world.phantasmal.psolib.fileFormats.quest.NpcType
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.externals.three.BoxHelper
import world.phantasmal.web.externals.three.InstancedMesh
import world.phantasmal.web.externals.three.MeshBasicMaterial
import world.phantasmal.web.externals.three.PlaneGeometry
import world.phantasmal.web.externals.three.PerspectiveCamera
import world.phantasmal.web.externals.three.Vector3
import world.phantasmal.web.questEditor.loading.EntityAssetLoader
import world.phantasmal.web.questEditor.loading.EntityMeshLoader
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestModel
import world.phantasmal.web.test.createQuestNpcModel
import world.phantasmal.web.test.createQuestObjectModel
import kotlin.js.unsafeCast
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertSame
import kotlin.test.assertNotSame

class EntityMeshManagerTests : WebTestSuite {
    private fun boardPicture(pixel: Int): BytecodeIr {
        val xvr = Buffer.withSize(72).zero().apply {
            setInt(0, 0x54525658)
            setInt(4, 64)
            setInt(12, 6)
            setShort(20, 4)
            setShort(22, 4)
            setInt(24, 8)
            setInt(64, pixel)
        }
        return BytecodeIr(listOf(DataSegment(
            mutableListOf(38), prsCompress(xvr.cursor()).buffer())))
    }

    @Test
    fun board_picture_replacement_keeps_markers_and_releases_old_resources() = testAsync {
        val context = disposer.add(QuestRenderContext(
            document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
            PerspectiveCamera(),
        ))
        val loader = disposer.add(EntityAssetLoader(components.assetLoader))
        val selected = createQuestObjectModel(ObjectType.ImageBoard)
        val highlighted = createQuestObjectModel(ObjectType.ImageBoard)
        val quest = createQuestModel(
            objects = listOf(selected, highlighted), bytecodeIr = boardPicture(1))
        components.questEditorStore.setCurrentQuest(quest)
        val manager = disposer.add(EntityMeshManager(
            components.questEditorStore, components.questEditorUiStore,
            context, loader, imageBoardQuest = components.questEditorStore,
        ))
        manager.add(selected)
        manager.add(highlighted)
        awaitCondition { pictureMesh(context)?.count == 2 }
        components.questEditorStore.setSelectedEntity(selected)
        components.questEditorStore.setHighlightedEntity(highlighted)
        awaitCondition { selectionMarkers(context).count { it.visible } == 2 }

        val first = pictureMesh(context)!!
        var geometryDisposed = false
        var materialDisposed = false
        var textureDisposed = false
        first.geometry.asDynamic().addEventListener("dispose", { _: dynamic ->
            geometryDisposed = true
        })
        first.material.addEventListener("dispose", { _: dynamic ->
            materialDisposed = true
        })
        first.material.map.addEventListener("dispose", { _: dynamic ->
            textureDisposed = true
        })

        quest.setBytecodeIr(boardPicture(1))
        assertSame(first, pictureMesh(context), "unchanged bytes retain the mesh")
        assertEquals(2, selectionMarkers(context).count { it.visible })

        quest.setBytecodeIr(boardPicture(2))
        awaitCondition { pictureMesh(context)?.count == 2 && pictureMesh(context) !== first }
        assertNotSame(first, pictureMesh(context))
        assertEquals(2, selectionMarkers(context).count { it.visible })
        assertTrue(geometryDisposed && materialDisposed && textureDisposed)

        val second = pictureMesh(context)!!
        var questGeometryDisposed = false
        var questMaterialDisposed = false
        var questTextureDisposed = false
        second.geometry.asDynamic().addEventListener("dispose", { _: dynamic ->
            questGeometryDisposed = true
        })
        second.material.addEventListener("dispose", { _: dynamic ->
            questMaterialDisposed = true
        })
        second.material.map.addEventListener("dispose", { _: dynamic ->
            questTextureDisposed = true
        })
        manager.removeAll()
        components.questEditorStore.setCurrentQuest(createQuestModel())
        assertEquals(null, pictureMesh(context))
        assertTrue(questGeometryDisposed && questMaterialDisposed && questTextureDisposed)
    }

    @Test
    fun boards_without_a_picture_or_with_zero_scale_use_the_placeholder() = testAsync {
        val context = disposer.add(QuestRenderContext(
            document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
            PerspectiveCamera(),
        ))
        val loader = disposer.add(EntityAssetLoader(components.assetLoader))
        val board = createQuestObjectModel(ObjectType.ImageBoard)
        val emptyQuest = createQuestModel(objects = listOf(board))
        components.questEditorStore.setCurrentQuest(emptyQuest)
        val manager = disposer.add(EntityMeshManager(
            components.questEditorStore, components.questEditorUiStore,
            context, loader, imageBoardQuest = components.questEditorStore,
        ))
        manager.add(board)
        awaitCondition { context.entities.children.any {
            it.name.startsWith("LogicSymbol") && (it as? InstancedMesh)?.count == 1
        } }
        assertEquals(null, pictureMesh(context))

        manager.removeAll()
        board.properties.value.single { it.offset == 40 }.setValue(0f)
        val picturedQuest = createQuestModel(objects = listOf(board), bytecodeIr = boardPicture(1))
        components.questEditorStore.setCurrentQuest(picturedQuest)
        manager.add(board)
        awaitCondition { pictureMesh(context) != null }
        awaitCondition { context.entities.children.any {
            it.name.startsWith("LogicSymbol") && (it as? InstancedMesh)?.count == 1
        } }
        assertEquals(0, pictureMesh(context)?.count)
    }

    @Test
    fun first_board_added_after_quest_load_starts_picture_lookup() = testAsync {
        val context = disposer.add(QuestRenderContext(
            document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
            PerspectiveCamera(),
        ))
        val loader = disposer.add(EntityAssetLoader(components.assetLoader))
        val quest = createQuestModel(bytecodeIr = boardPicture(1))
        components.questEditorStore.setCurrentQuest(quest)
        val manager = disposer.add(EntityMeshManager(
            components.questEditorStore, components.questEditorUiStore,
            context, loader, imageBoardQuest = components.questEditorStore,
        ))
        assertEquals(null, pictureMesh(context))

        val board = createQuestObjectModel(ObjectType.ImageBoard)
        quest.addObject(board)
        manager.add(board)
        awaitCondition { pictureMesh(context)?.count == 1 }

        manager.remove(board)
        quest.removeEntity(board)
        assertEquals(null, pictureMesh(context))

        quest.addObject(board) // Undo of deletion.
        manager.add(board)
        awaitCondition { pictureMesh(context)?.count == 1 }
    }

    private fun pictureMesh(context: QuestRenderContext): InstancedMesh? =
        context.entities.children.filterIsInstance<InstancedMesh>()
            .singleOrNull { it.name == "ImageBoardPicture" }

    @Test
    fun a_cancelled_old_load_cannot_unregister_its_replacement() = testAsync {
        val context = disposer.add(
            QuestRenderContext(
                document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
                PerspectiveCamera(),
            )
        )
        val loader = ControlledEntityMeshLoader()
        val manager = disposer.add(
            EntityMeshManager(
                components.questEditorStore,
                components.questEditorUiStore,
                context,
                loader,
            )
        )
        val entity = createQuestObjectModel(ObjectType.Probe)

        manager.add(entity)
        loader.loadStarted.await()
        manager.removeAll()
        manager.add(entity)
        yield()

        manager.remove(entity)
        loader.completeLoad()
        withTimeout(5_000) {
            while (loader.mesh !in context.entities.children) yield()
        }

        assertEquals(0, loader.mesh.count)
        assertFalse(selectionMarkers(context).any { it.visible })
    }

    @Test
    fun script_created_npcs_load_their_template_player_model_while_dat_npcs_keep_the_stock_model() =
        testAsync {
            val context = disposer.add(
                QuestRenderContext(
                    document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
                    PerspectiveCamera(),
                )
            )
            val loader = TemplateRecordingMeshLoader()
            val manager = disposer.add(
                EntityMeshManager(
                    components.questEditorStore,
                    components.questEditorUiStore,
                    context,
                    loader,
                )
            )
            val spawn = ScriptNpcSpawn(
                ScriptNpcCreationOpcode.NpcCrptalk,
                x = 282, y = 0, z = 326, angle = 64,
                templateIndex = 32,
                npcSlot = 3,
                state = 0,
                executionFloorIds = setOf(0),
            )
            val scriptNpc = scriptNpcPreviewModels(listOf(spawn), setOf(0), createQuestModel()).single()
            val datNpc = createQuestNpcModel(NpcType.NpcHUmar, Episode.I)

            manager.add(scriptNpc)
            manager.add(datNpc)
            withTimeout(5_000) { while (loader.stockLoads == 0 || loader.templates.isEmpty()) yield() }

            assertEquals(listOf(32), loader.templates)
            assertEquals(1, loader.stockLoads)
        }

    @Test
    fun removing_all_entities_detaches_markers_and_disposal_removes_owned_scene_nodes() =
        testAsync {
            val context = disposer.add(
                QuestRenderContext(
                    document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
                    PerspectiveCamera(),
                )
            )
            val assetLoader = disposer.add(EntityAssetLoader(components.assetLoader))
            val manager = disposer.add(
                EntityMeshManager(
                    components.questEditorStore,
                    components.questEditorUiStore,
                    context,
                    assetLoader,
                )
            )
            val entity = createQuestObjectModel(ObjectType.Probe)

            manager.add(entity)
            components.questEditorStore.setSelectedEntity(entity)
            awaitVisibleSelectionMarker(context)

            manager.removeAll()

            assertFalse(selectionMarkers(context).any { it.visible })

            manager.add(entity)
            awaitVisibleSelectionMarker(context)
            manager.remove(entity)
            assertFalse(selectionMarkers(context).any { it.visible })

            manager.add(entity)
            awaitVisibleSelectionMarker(context)
            entity.setModel(1)
            assertFalse(selectionMarkers(context).any { it.visible })
            awaitVisibleSelectionMarker(context)

            assertTrue(context.entities.children.isNotEmpty())
            assertTrue(context.helpers.children.isNotEmpty())

            disposer.remove(manager)

            assertTrue(context.entities.children.isEmpty())
            assertTrue(context.helpers.children.isEmpty())
            assertEquals(emptyList(), selectionMarkers(context))
        }

    @Test
    fun deselecting_a_hovered_entity_restores_its_highlight_marker() = testAsync {
        val context = disposer.add(
            QuestRenderContext(
                document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
                PerspectiveCamera(),
            )
        )
        val assetLoader = disposer.add(EntityAssetLoader(components.assetLoader))
        val manager = disposer.add(
            EntityMeshManager(
                components.questEditorStore,
                components.questEditorUiStore,
                context,
                assetLoader,
            )
        )
        val entity = createQuestObjectModel(ObjectType.Probe)

        manager.add(entity)
        components.questEditorStore.setHighlightedEntity(entity)
        components.questEditorStore.setSelectedEntity(entity)
        awaitVisibleSelectionMarker(context)

        components.questEditorStore.setSelectedEntity(null)

        assertEquals(1, selectionMarkers(context).count { it.visible })
    }

    @Test
    fun selection_box_encloses_one_instance_of_a_shared_mesh() = testAsync {
        val context = disposer.add(
            QuestRenderContext(
                document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
                PerspectiveCamera(),
            )
        )
        val loader = GatedMeshLoader()
        val manager = disposer.add(
            EntityMeshManager(
                components.questEditorStore,
                components.questEditorUiStore,
                context,
                loader,
            )
        )
        val near = createQuestObjectModel(ObjectType.Probe)
        val far = createQuestObjectModel(ObjectType.Probe).apply {
            setPosition(Vector3(100.0, 0.0, 50.0))
        }

        manager.add(near)
        manager.add(far)
        awaitCondition { loader.meshFor(0)?.count == 2 }
        components.questEditorStore.setSelectedEntity(far)
        awaitVisibleSelectionMarker(context)

        // The box is built in the entity's local space and then follows the instance, so it must
        // enclose the model's geometry only, not every instance of the shared InstancedMesh.
        val geometry = selectionMarkers(context).first { it.visible }.asDynamic().geometry
        geometry.computeBoundingBox()
        val box = geometry.boundingBox

        assertEquals(-0.5, box.min.x.unsafeCast<Double>(), absoluteTolerance = 1e-6)
        assertEquals(0.5, box.max.x.unsafeCast<Double>(), absoluteTolerance = 1e-6)
        assertEquals(-0.5, box.min.y.unsafeCast<Double>(), absoluteTolerance = 1e-6)
        assertEquals(0.5, box.max.y.unsafeCast<Double>(), absoluteTolerance = 1e-6)
    }

    @Test
    fun entity_rejected_by_a_full_mesh_is_added_after_its_model_changes() = testAsync {
        val context = disposer.add(
            QuestRenderContext(
                document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
                PerspectiveCamera(),
            )
        )
        val loader = SingleInstanceMeshLoader()
        val manager = disposer.add(
            EntityMeshManager(
                components.questEditorStore,
                components.questEditorUiStore,
                context,
                loader,
            )
        )
        val occupant = createQuestObjectModel(ObjectType.Probe)
        val rejected = createQuestObjectModel(ObjectType.Probe)

        manager.add(occupant)
        awaitCondition { loader.meshFor(0)?.count == 1 }
        manager.add(rejected)
        // Let the rejected entity's load finish against the full model-0 mesh.
        repeat(10) { yield() }
        assertEquals(1, loader.meshFor(0)?.count)

        rejected.setModel(1)

        awaitCondition { loader.meshFor(1)?.count == 1 }
    }

    @Test
    fun removed_rejected_entity_is_not_added_after_its_model_changes() = testAsync {
        val context = disposer.add(
            QuestRenderContext(
                document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
                PerspectiveCamera(),
            )
        )
        val loader = SingleInstanceMeshLoader()
        val manager = disposer.add(
            EntityMeshManager(
                components.questEditorStore,
                components.questEditorUiStore,
                context,
                loader,
            )
        )
        val occupant = createQuestObjectModel(ObjectType.Probe)
        val rejected = createQuestObjectModel(ObjectType.Probe)

        manager.add(occupant)
        awaitCondition { loader.meshFor(0)?.count == 1 }
        manager.add(rejected)
        repeat(10) { yield() }

        manager.remove(rejected)
        rejected.setModel(1)
        repeat(10) { yield() }

        assertEquals(null, loader.meshFor(1))
    }

    @Test
    fun model_change_during_a_mesh_load_uses_the_latest_model() = testAsync {
        val context = disposer.add(
            QuestRenderContext(
                document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
                PerspectiveCamera(),
            )
        )
        val loader = GatedMeshLoader()
        val manager = disposer.add(
            EntityMeshManager(
                components.questEditorStore,
                components.questEditorUiStore,
                context,
                loader,
            )
        )
        val entity = createQuestObjectModel(ObjectType.Probe)

        manager.add(entity)
        awaitCondition { loader.meshFor(0)?.count == 1 }

        val model1Gate = loader.gate(1)
        entity.setModel(1)
        awaitCondition { loader.loadStarted(1) }
        entity.setModel(2)
        model1Gate.complete(Unit)

        awaitCondition { loader.meshFor(2)?.count == 1 }
        assertEquals(0, loader.meshFor(0)?.count)
        assertEquals(0, loader.meshFor(1)?.count ?: 0)

        manager.remove(entity)

        assertEquals(0, loader.meshFor(2)?.count)
        assertEquals(0, loader.meshFor(1)?.count ?: 0)
    }

    @Test
    fun editing_a_warp_color_moves_it_to_the_matching_texture_variant() = testAsync {
        val context = disposer.add(
            QuestRenderContext(
                document.createElement("canvas").unsafeCast<HTMLCanvasElement>(),
                PerspectiveCamera(),
            )
        )
        val loader = VariantMeshLoader()
        val manager = disposer.add(
            EntityMeshManager(
                components.questEditorStore,
                components.questEditorUiStore,
                context,
                loader,
            )
        )
        val warp = createQuestObjectModel(ObjectType.Teleporter)
        val color = warp.properties.value.single { it.offset == 60 }
        color.setValue(1)

        manager.add(warp)
        awaitCondition { loader.meshFor(1)?.count == 1 }

        color.setValue(0)
        awaitCondition { loader.meshFor(0)?.count == 1 }
        assertEquals(0, loader.meshFor(1)?.count)

        // Any nonzero param6 renders red, so it shares the red mesh.
        color.setValue(5)
        awaitCondition { loader.meshFor(1)?.count == 1 }
        assertEquals(0, loader.meshFor(0)?.count)
    }

    private suspend fun awaitVisibleSelectionMarker(context: QuestRenderContext) {
        withTimeout(5_000) {
            while (selectionMarkers(context).none { it.visible }) yield()
        }
    }

    private fun selectionMarkers(context: QuestRenderContext): List<BoxHelper> =
        context.scene.children.filterIsInstance<BoxHelper>()

    private suspend fun awaitCondition(condition: () -> Boolean) {
        withTimeout(5_000) {
            while (!condition()) yield()
        }
    }

    /** Gives every model its own mesh; loads of gated models wait until their gate completes. */
    private class GatedMeshLoader : EntityMeshLoader {
        private val meshes = mutableMapOf<Int?, InstancedMesh>()
        private val gates = mutableMapOf<Int?, CompletableDeferred<Unit>>()
        private val startedLoads = mutableSetOf<Int?>()

        fun meshFor(model: Int?): InstancedMesh? = meshes[model]

        fun gate(model: Int?): CompletableDeferred<Unit> =
            CompletableDeferred<Unit>().also { gates[model] = it }

        fun loadStarted(model: Int?): Boolean = model in startedLoads

        override suspend fun loadInstancedMesh(
            type: EntityType,
            model: Int?,
            ultimate: Boolean,
            renderVariant: Int?,
        ): InstancedMesh {
            startedLoads.add(model)
            gates[model]?.await()
            return meshes.getOrPut(model) {
                InstancedMesh(PlaneGeometry(), MeshBasicMaterial(), 10).apply { count = 0 }
            }
        }
    }

    private class TemplateRecordingMeshLoader : EntityMeshLoader {
        val templates = mutableListOf<Int>()
        var stockLoads = 0

        override suspend fun loadInstancedMesh(
            type: EntityType,
            model: Int?,
            ultimate: Boolean,
            renderVariant: Int?,
        ): InstancedMesh {
            stockLoads++
            return InstancedMesh(PlaneGeometry(), MeshBasicMaterial(), 10).apply { count = 0 }
        }

        override suspend fun loadScriptNpcMesh(
            template: ScriptNpcTemplate,
            fallbackType: NpcType,
            ultimate: Boolean,
        ): InstancedMesh {
            templates.add(template.index)
            return InstancedMesh(PlaneGeometry(), MeshBasicMaterial(), 10).apply { count = 0 }
        }
    }

    /** Gives every render variant its own mesh. */
    private class VariantMeshLoader : EntityMeshLoader {
        private val meshes = mutableMapOf<Int?, InstancedMesh>()

        fun meshFor(variant: Int?): InstancedMesh? = meshes[variant]

        override suspend fun loadInstancedMesh(
            type: EntityType,
            model: Int?,
            ultimate: Boolean,
            renderVariant: Int?,
        ): InstancedMesh =
            meshes.getOrPut(renderVariant) {
                InstancedMesh(PlaneGeometry(), MeshBasicMaterial(), 10).apply { count = 0 }
            }
    }

    /** Gives every model its own mesh with room for exactly one instance. */
    private class SingleInstanceMeshLoader : EntityMeshLoader {
        private val meshes = mutableMapOf<Int?, InstancedMesh>()

        fun meshFor(model: Int?): InstancedMesh? = meshes[model]

        override suspend fun loadInstancedMesh(
            type: EntityType,
            model: Int?,
            ultimate: Boolean,
            renderVariant: Int?,
        ): InstancedMesh =
            meshes.getOrPut(model) {
                InstancedMesh(PlaneGeometry(), MeshBasicMaterial(), 1).apply { count = 0 }
            }
    }

    private class ControlledEntityMeshLoader : EntityMeshLoader {
        val loadStarted = CompletableDeferred<Unit>()
        val mesh = InstancedMesh(PlaneGeometry(), MeshBasicMaterial(), 10).apply { count = 0 }
        private val loadResult = CompletableDeferred<InstancedMesh>()

        override suspend fun loadInstancedMesh(
            type: EntityType,
            model: Int?,
            ultimate: Boolean,
            renderVariant: Int?,
        ): InstancedMesh {
            loadStarted.complete(Unit)
            return loadResult.await()
        }

        fun completeLoad() {
            loadResult.complete(mesh)
        }
    }
}
