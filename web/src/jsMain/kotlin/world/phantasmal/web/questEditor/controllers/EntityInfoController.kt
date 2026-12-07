package world.phantasmal.web.questEditor.controllers

import world.phantasmal.cell.*
import world.phantasmal.cell.list.ListCell
import world.phantasmal.cell.list.emptyListCell
import world.phantasmal.cell.list.flatMapToList
import world.phantasmal.cell.list.listMap
import world.phantasmal.cell.list.filteredCell
import world.phantasmal.psolib.asm.dataFlowAnalysis.ScriptNpcInteractionKind
import world.phantasmal.psolib.asm.dataFlowAnalysis.scriptNpcTemplate
import world.phantasmal.core.math.degToRad
import world.phantasmal.core.math.radToDeg
import world.phantasmal.psolib.fileFormats.quest.EntityPropNames
import world.phantasmal.psolib.fileFormats.quest.EntityPropType
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.psolib.fileFormats.quest.Version
import world.phantasmal.psolib.fileFormats.quest.displayName
import world.phantasmal.web.core.euler
import world.phantasmal.web.externals.three.Euler
import world.phantasmal.web.externals.three.Vector3
import world.phantasmal.web.questEditor.commands.*
import world.phantasmal.web.questEditor.models.QuestEntityModel
import world.phantasmal.web.questEditor.models.QuestEntityPropModel
import world.phantasmal.web.questEditor.models.QuestNpcModel
import world.phantasmal.web.questEditor.models.QuestObjectModel
import world.phantasmal.web.questEditor.stores.AreaStore
import world.phantasmal.web.questEditor.stores.AsmStore
import world.phantasmal.web.questEditor.stores.QuestEditorStore
import world.phantasmal.web.questEditor.stores.QuestEditorUiStore
import world.phantasmal.webui.controllers.Controller
import kotlin.math.roundToInt

sealed class EntityInfoPropModel(
    protected val store: QuestEditorStore,
    protected val prop: QuestEntityPropModel,
) {
    val label = prop.name + ":"
    val description: String? = prop.description
    private val selectedEntity = store.selectedEntity.value
    val isScriptLabel: Boolean = when (val entity = selectedEntity) {
        is QuestNpcModel -> prop.name == "Script label"
        is QuestObjectModel -> prop.offset == entity.entity.possibleScriptLabelOffset
        else -> false
    }
    val scriptLabelId: Cell<Int?> = when (val entity = selectedEntity) {
        is QuestNpcModel -> {
            if (!isScriptLabel) {
                nullCell()
            } else if (entity.scriptSpawn != null) {
                cell(
                    entity.scriptSpawn.interactions
                        .minWithOrNull(compareBy({ it.label }, { it.kind.ordinal }))
                        ?.label
                )
            } else {
                prop.value.map { it.toScriptLabelId() }
            }
        }
        is QuestObjectModel -> objectScriptLabelId(entity)
        else -> nullCell()
    }
    val canGoToScriptLabel: Cell<Boolean> = scriptLabelId.isNotNull()

    private fun objectScriptLabelId(entity: QuestObjectModel): Cell<Int?> {
        if (!isScriptLabel) return nullCell()

        val activation: Cell<*> = when (entity.type) {
            ObjectType.ChatSensor -> entity.rotation
            ObjectType.TalkLinkToSupport,
            ObjectType.QuestCollision2,
            -> entity.properties.value.find { it.offset == 56 }?.value ?: prop.value
            else -> prop.value
        }

        return activation.map { entity.entity.activeScriptLabel }
    }

    private fun Any.toScriptLabelId(): Int? = when (this) {
        is Number -> toDouble().let { if (it.isFinite()) it.roundToInt() else null }
        else -> null
    }

    protected fun setPropValue(prop: QuestEntityPropModel, value: Any) {
        store.selectedEntity.value?.let { entity ->
            store.executeAction(
                EditEntityPropCommand(
                    store,
                    entity,
                    prop,
                    value,
                    prop.value.value,
                )
            )
        }
    }

    class I32(
        store: QuestEditorStore,
        prop: QuestEntityPropModel,
        private val onActivateEventsWidget: () -> Unit = {},
    ) :
        EntityInfoPropModel(store, prop) {

        private val colorChoices: ColorChoices? = colorChoices(store, prop)

        /** Non-null when this property should render as a color select box. */
        val colorOptions: List<ColorOption>? = colorChoices?.options

        @Suppress("UNCHECKED_CAST")
        val value: Cell<Int> = if (isForestDoor(store)) {
            when (prop.name) {
                EntityPropNames.FOREST_DOOR_SWITCH_FLAG -> (prop.value as Cell<Int>).map { packedValue ->
                    if (packedValue == -1) packedValue else packedValue and 0xFF
                }
                EntityPropNames.FOREST_DOOR_NUMBER -> (prop.value as Cell<Int>).map { packedValue ->
                    (packedValue ushr 8) and 0xFF
                }
                else -> prop.value as Cell<Int>
            }
        } else {
            prop.value as Cell<Int>
        }

        val selectedColor: Cell<ColorOption?> =
            colorChoices?.let { choices -> value.map(choices::optionFor) } ?: cell(null)

        /** Smallest value the stored field can hold (16-bit props are narrower than an Int). */
        val min: Int = when (prop.type) {
            EntityPropType.U16 -> 0
            EntityPropType.I16 -> Short.MIN_VALUE.toInt()
            else -> Int.MIN_VALUE
        }

        /** Largest value the stored field can hold. */
        val max: Int = when (prop.type) {
            EntityPropType.U16 -> 0xFFFF
            EntityPropType.I16 -> Short.MAX_VALUE.toInt()
            else -> Int.MAX_VALUE
        }

        val showGoToEvent: Boolean = prop.name == "Event ID"

        val canGoToEvent: Cell<Boolean> = store.canGoToEvent(value)

        fun setValue(newValue: Int) {
            val value = newValue.coerceIn(min, max)
            val actualValue = if (isForestDoor(store)) {
                @Suppress("UNCHECKED_CAST")
                val originalValue = (prop.value as Cell<Int>).value
                when (prop.name) {
                    EntityPropNames.FOREST_DOOR_SWITCH_FLAG -> {
                        if (value == -1) value
                        else (originalValue and 0xFF.inv()) or (value and 0xFF)
                    }
                    EntityPropNames.FOREST_DOOR_NUMBER -> {
                        (originalValue and (0xFF shl 8).inv()) or ((value and 0xFF) shl 8)
                    }
                    else -> value
                }
            } else {
                value
            }
            setPropValue(prop, actualValue)
        }

        fun goToEvent() {
            if (!canGoToEvent.value) return

            // Make the event card visible before selecting it, so its selection observer can
            // reliably scroll the card into view.
            onActivateEventsWidget()
            store.goToEvent(value.value)
        }

        private fun isForestDoor(store: QuestEditorStore): Boolean {
            val entity = store.selectedEntity.value
            return entity is QuestObjectModel && entity.type == ObjectType.ForestDoor
        }
    }

    class F32(store: QuestEditorStore, prop: QuestEntityPropModel) :
        EntityInfoPropModel(store, prop) {

        private val colorChoices: ColorChoices? = colorChoices(store, prop)

        /** Non-null when this property should render as a color select box. */
        val colorOptions: List<ColorOption>? = colorChoices?.options

        val value: Cell<Double> =
            if (isScriptLabel &&
                (store.selectedEntity.value as? QuestNpcModel)?.scriptSpawn != null
            ) {
                scriptLabelId.map { (it ?: 0).toDouble() }
            } else {
                prop.value.map { (it as Float).toDouble() }
            }

        val selectedColor: Cell<ColorOption?> =
            colorChoices?.let { choices -> value.map { choices.optionFor(it.toInt()) } }
                ?: cell(null)

        fun setValue(value: Double) {
            setPropValue(prop, value.toFloat())
        }
    }

    class Angle(store: QuestEditorStore, prop: QuestEntityPropModel) :
        EntityInfoPropModel(store, prop) {

        val value: Cell<Double> = prop.value.map { radToDeg((it as Float).toDouble()) }

        fun setValue(value: Double) {
            setPropValue(prop, degToRad(value).toFloat())
        }
    }

    data class ColorOption(val value: Int, val name: String) {
        override fun toString(): String = name
    }

    /**
     * The colors a color parameter can select. [normalize] maps any raw value to the value of the
     * option the client renders, so out-of-range values still show a selection.
     */
    class ColorChoices(val options: List<ColorOption>, private val normalize: (Int) -> Int) {
        fun optionFor(value: Int): ColorOption? = normalize(value).let { v ->
            options.find { it.value == v }
        }
    }

    companion object {
        /** Laser fence colors as newserv's Map.cc names them; they match the laser textures. */
        val COLOR_OPTIONS = listOf(
            ColorOption(0, "Red"),
            ColorOption(1, "Cyan"),
            ColorOption(2, "Green"),
            ColorOption(3, "Magenta"),
        )

        // Fence colors are clamped to [0, 3].
        private val FENCE_COLORS = ColorChoices(COLOR_OPTIONS) { it.coerceIn(0, 3) }

        // Warp param6: 0 = blue, 1 = red.
        private val WARP_COLORS = ColorChoices(
            listOf(ColorOption(0, "Blue"), ColorOption(1, "Red")),
        ) { if (it == 0) 0 else 1 }

        // Ruins goal warp param6 is reversed: negative = red, zero or positive = blue.
        private val RUINS_WARP_COLORS = ColorChoices(
            listOf(ColorOption(0, "Blue"), ColorOption(-1, "Red")),
        ) { if (it < 0) -1 else 0 }

        private val WARP_COLOR_TYPES: Set<ObjectType> = setOf(
            ObjectType.Teleporter,
            ObjectType.QuestWarp,
            ObjectType.Epilogue,
            ObjectType.TeleporterEp2,
            ObjectType.WarpInBarbaRayRoom,
        )

        // ForestSwitch (TObjDoorKey) is left out: its param6 has ten unnamed colors.
        private val FENCE_COLOR_TYPES: Set<ObjectType> = setOf(
            ObjectType.LaserFence,
            ObjectType.LaserSquareFence,
            ObjectType.LaserFenceEx,
            ObjectType.LaserSquareFenceEx,
            ObjectType.ForestLaserFenceSwitch,
            ObjectType.RuinsFenceSwitch,
            ObjectType.RuinsLaserFence4x2,
            ObjectType.RuinsLaserFence6x2,
            ObjectType.RuinsLaserFence4x4,
            ObjectType.RuinsLaserFence6x4,
        )

        private fun colorChoices(store: QuestEditorStore, prop: QuestEntityPropModel): ColorChoices? {
            val type = (store.selectedEntity.value as? QuestObjectModel)?.type ?: return null

            return when {
                prop.name == "Color" && type in FENCE_COLOR_TYPES -> FENCE_COLORS
                prop.offset == 60 && type in WARP_COLOR_TYPES -> WARP_COLORS
                prop.offset == 60 && type == ObjectType.RuinsTeleporter -> RUINS_WARP_COLORS
                else -> null
            }
        }
    }
}

class EntityInfoController(
    private val areaStore: AreaStore,
    private val questEditorStore: QuestEditorStore,
    private val questEditorUiStore: QuestEditorUiStore,
    private val asmStore: AsmStore,
    private val onActivateAsmEditor: () -> Unit = {},
    private val onActivateEventsWidget: () -> Unit = {},
) : Controller() {
    val unavailable: Cell<Boolean> = questEditorStore.selectedEntity.isNull()
    val enabled: Cell<Boolean> = questEditorStore.questEditingEnabled
    val editingEnabled: Cell<Boolean> =
        map(enabled, questEditorStore.selectedEntity) { en, entity ->
            en && entity?.isEditable == true
        }

    private val scriptSpawn = questEditorStore.selectedEntity.map { entity ->
        (entity as? QuestNpcModel)?.scriptSpawn
    }
    val scriptInfoHidden: Cell<Boolean> = scriptSpawn.map { it == null }
    val scriptSource: Cell<String> =
        map(scriptSpawn, questEditorStore.currentQuest) { spawn, quest ->
            if (spawn == null) "" else buildString {
                append(spawn.opcode.mnemonicFor(quest?.version ?: world.phantasmal.psolib.fileFormats.quest.Version.BB_V4))
                append(" (0x")
                append(spawn.opcode.code.toString(16).uppercase())
                append(')')
            }
        }
    val scriptTemplate: Cell<String> = scriptSpawn.map { spawn ->
        if (spawn == null) "" else {
            val name = scriptNpcTemplate(spawn.templateIndex)?.name ?: "Unknown"
            "$name (${spawn.templateIndex})"
        }
    }
    val scriptInteractions: Cell<List<ScriptInteractionInfo>> = scriptSpawn.map { spawn ->
        spawn?.interactions.orEmpty()
            .sortedWith(compareBy({ it.label }, { it.kind.ordinal }))
            .map { interaction ->
                ScriptInteractionInfo(
                    interaction.label,
                    when (interaction.kind) {
                        ScriptNpcInteractionKind.Target -> "Target"
                        ScriptNpcInteractionKind.Talk -> "Talk"
                    },
                )
            }
    }
    val scriptInteractionDetailsHidden: Cell<Boolean> = scriptSpawn.map { spawn ->
        spawn == null || spawn.interactions.size == 1
    }

    /**
     * Raw type ID at offset 0 of the entity data. Editable for NPCs; editing it changes the
     * resolved [world.phantasmal.psolib.fileFormats.quest.NpcType].
     */
    val typeId: Cell<Int> = questEditorStore.selectedEntity.flatMap { entity ->
        when (entity) {
            is QuestNpcModel -> entity.typeId
            is QuestObjectModel -> cell(entity.entity.typeId.toInt())
            else -> zeroIntCell()
        }
    }

    /** Only NPC type IDs are editable; object type IDs stay read-only. */
    val typeIdEnabled: Cell<Boolean> =
        map(editingEnabled, questEditorStore.selectedEntity) { en, entity ->
            en && entity is QuestNpcModel
        }

    val type: Cell<String> = questEditorStore.selectedEntity.flatMap { entity ->
        when (entity) {
            // Re-resolve the kind when the raw type ID or effective map changes.
            is QuestNpcModel -> entity.resolvedTypeRevision.map {
                when {
                    entity.isScriptCreated -> "NPC (Script)"
                    entity.type.enemy -> "Enemy"
                    else -> "NPC"
                }
            }
            null -> cell("")
            else -> cell("Object")
        }
    }

    val name: Cell<String> = questEditorStore.selectedEntity.flatMap { entity ->
        when (entity) {
            // Re-resolve the name when the raw type ID or effective map changes, or the Ultimate
            // toggle flips (NPCs like Sinow Beat → Sinow Blue are renamed on Ultimate).
            is QuestNpcModel ->
                map(entity.resolvedTypeRevision, questEditorUiStore.ultimate) { _, ult ->
                    entity.type.displayName(ult)
                }
            is QuestObjectModel -> questEditorStore.currentQuest.map { quest ->
                entity.semanticVariant(quest).name
            }
            null -> cell("")
            else -> questEditorUiStore.ultimate.map { ult -> entity.type.displayName(ult) }
        }
    }

    /** DAT object `group` (newserv name, +0x0A). */
    val group: Cell<String> = questEditorStore.selectedEntity
        .map { entity ->
            if (entity is QuestObjectModel) entity.entity.group.toString() else ""
        }

    val groupHidden: Cell<Boolean> = questEditorStore.selectedEntity.map { it !is QuestObjectModel }

    val roomId: Cell<Int> = questEditorStore.selectedEntity
        .flatMap { it?.roomId ?: zeroIntCell() }

    val waveId: Cell<Int> = questEditorStore.selectedEntity
        .flatMap { entity ->
            if (entity is QuestNpcModel) {
                entity.wave.map { it.id }
            } else {
                zeroIntCell()
            }
        }

    val waveHidden: Cell<Boolean> = questEditorStore.selectedEntity.map { it !is QuestNpcModel }

    private val pos: Cell<Vector3> =
        questEditorStore.selectedEntity.flatMap { it?.position ?: DEFAULT_POSITION }
    val posX: Cell<Double> = pos.map { it.x }
    val posY: Cell<Double> = pos.map { it.y }
    val posZ: Cell<Double> = pos.map { it.z }

    private val worldPos: Cell<Vector3> =
        questEditorStore.selectedEntity.flatMap { it?.worldPosition ?: DEFAULT_POSITION }
    val worldPosX: Cell<Double> = worldPos.map { it.x }
    val worldPosY: Cell<Double> = worldPos.map { it.y }
    val worldPosZ: Cell<Double> = worldPos.map { it.z }

    private val rot: Cell<Euler> =
        questEditorStore.selectedEntity.flatMap { it?.rotation ?: DEFAULT_ROTATION }
    val rotX: Cell<Double> = rot.map { radToDeg(it.x) }
    val rotY: Cell<Double> = rot.map { radToDeg(it.y) }
    val rotZ: Cell<Double> = rot.map { radToDeg(it.z) }

    /** True when the selected entity has no rotation (its angle fields are parameters). */
    val rotationHidden: Cell<Boolean> =
        questEditorStore.selectedEntity.map { it != null && !it.hasRotation }

    val rotationXHidden: Cell<Boolean> = rotationAxisHidden(28)
    val rotationYHidden: Cell<Boolean> = rotationAxisHidden(32)
    val rotationZHidden: Cell<Boolean> = rotationAxisHidden(36)

    private fun rotationAxisHidden(offset: Int): Cell<Boolean> =
        questEditorStore.selectedEntity.map { entity ->
            entity != null && (!entity.hasRotation || entity.type.properties.any { it.offset == offset })
        }

    val boxItemEditor: Cell<BoxItemEditorModel?> = questEditorStore.selectedEntity.map { entity ->
        if (entity is QuestObjectModel && BoxItemEditorModel.supports(entity.type)) {
            BoxItemEditorModel(questEditorStore, entity)
        } else null
    }

    val props: ListCell<EntityInfoPropModel> =
        flatMapToList(questEditorStore.selectedEntity, questEditorStore.currentQuest) { entity, quest ->
            entity?.properties?.filteredCell { prop ->
                val ordinary = entity !is QuestObjectModel || !BoxItemEditorModel.supports(entity.type) ||
                    prop.offset !in 52..60 ||
                    (entity.type == ObjectType.DesertFixedTypeBoxBreakableCrystals && prop.offset == 52)
                val semantic = entity !is QuestObjectModel ||
                    entity.semanticVariant(quest).properties.any { it.offset == prop.offset }
                if (ordinary && semantic && entity is QuestObjectModel &&
                    entity.type == ObjectType.DesertFixedTypeBoxBreakableCrystals && prop.offset == 52
                ) {
                    entity.properties.value.single { it.offset == 40 }.value.map { !BoxItemEditorModel.isDesertItemMode(it as Float) }
                } else cell(ordinary && semantic)
            }?.listMap(::toInfoPropModel) ?: emptyListCell()
        }

    private fun toInfoPropModel(prop: QuestEntityPropModel): EntityInfoPropModel =
        when (prop.type) {
            EntityPropType.I32 -> EntityInfoPropModel.I32(
                questEditorStore,
                prop,
                onActivateEventsWidget,
            )
            EntityPropType.U16, EntityPropType.I16 -> EntityInfoPropModel.I32(
                questEditorStore,
                prop,
                onActivateEventsWidget,
            )
            EntityPropType.F32 -> EntityInfoPropModel.F32(questEditorStore, prop)
            EntityPropType.Angle -> EntityInfoPropModel.Angle(questEditorStore, prop)
        }

    fun focused() {
        questEditorStore.makeMainUndoCurrent()
    }

    fun goToScriptLabel(labelId: Int) {
        val range = asmStore.findLabelRange(labelId) ?: return
        onActivateAsmEditor()
        asmStore.goToLabelRange(range)
    }

    suspend fun setRoomId(roomId: Int) {
        if (!editingEnabled.value) return
        questEditorStore.currentQuest.value?.let { quest ->
            questEditorStore.selectedEntity.value?.let { entity ->
                val variant = quest.floorToVariantMap[entity.floorId]
                    ?: quest.areaVariants.value.firstOrNull { it.area.id == entity.floorId }
                    ?: return
                val room = areaStore.getRoom(
                    variant.episode,
                    variant,
                    roomId,
                )
                questEditorStore.executeAction(
                    EditEntityRoomCommand(
                        questEditorStore,
                        entity,
                        roomId,
                        room,
                        entity.roomId.value,
                        entity.room.value,
                    )
                )
            }
        }
    }

    fun setWaveId(waveId: Int) {
        if (!editingEnabled.value) return
        (questEditorStore.selectedEntity.value as? QuestNpcModel)?.let { npc ->
            questEditorStore.executeAction(
                EditEntityPropertyCommand(
                    questEditorStore,
                    "Edit ${npc.type.simpleName} wave",
                    npc,
                    QuestNpcModel::setWaveId,
                    waveId,
                    npc.wave.value.id,
                )
            )
        }
    }

    fun setTypeId(typeId: Int) {
        if (!editingEnabled.value) return
        (questEditorStore.selectedEntity.value as? QuestNpcModel)?.let { npc ->
            questEditorStore.executeAction(
                EditEntityPropertyCommand(
                    questEditorStore,
                    "Edit ${npc.type.simpleName} type ID",
                    npc,
                    QuestNpcModel::setTypeId,
                    typeId,
                    npc.typeId.value,
                )
            )
        }
    }

    fun setPosX(x: Double) {
        questEditorStore.selectedEntity.value?.let { entity ->
            val pos = entity.position.value
            setPos(entity, x, pos.y, pos.z)
        }
    }

    fun setPosY(y: Double) {
        questEditorStore.selectedEntity.value?.let { entity ->
            val pos = entity.position.value
            setPos(entity, pos.x, y, pos.z)
        }
    }

    fun setPosZ(z: Double) {
        questEditorStore.selectedEntity.value?.let { entity ->
            val pos = entity.position.value
            setPos(entity, pos.x, pos.y, z)
        }
    }

    private fun setPos(entity: QuestEntityModel<*, *>, x: Double, y: Double, z: Double) {
        if (!editingEnabled.value) return

        questEditorStore.executeAction(
            TranslateEntityCommand(
                questEditorStore,
                entity,
                newRoom = null,
                oldRoom = null,
                newPosition = Vector3(x, y, z),
                oldPosition = entity.position.value,
                world = false,
            )
        )
    }

    fun setWorldPosX(x: Double) {
        questEditorStore.selectedEntity.value?.let { entity ->
            val pos = entity.worldPosition.value
            setWorldPos(entity, x, pos.y, pos.z)
        }
    }

    fun setWorldPosY(y: Double) {
        questEditorStore.selectedEntity.value?.let { entity ->
            val pos = entity.worldPosition.value
            setWorldPos(entity, pos.x, y, pos.z)
        }
    }

    fun setWorldPosZ(z: Double) {
        questEditorStore.selectedEntity.value?.let { entity ->
            val pos = entity.worldPosition.value
            setWorldPos(entity, pos.x, pos.y, z)
        }
    }

    private fun setWorldPos(entity: QuestEntityModel<*, *>, x: Double, y: Double, z: Double) {
        if (!editingEnabled.value) return

        questEditorStore.executeAction(
            TranslateEntityCommand(
                questEditorStore,
                entity,
                newRoom = null,
                oldRoom = null,
                newPosition = Vector3(x, y, z),
                oldPosition = entity.worldPosition.value,
                world = true,
            )
        )
    }

    fun setRotX(x: Double) {
        questEditorStore.selectedEntity.value?.let { entity ->
            val rot = entity.rotation.value
            setRot(entity, degToRad(x), rot.y, rot.z)
        }
    }

    fun setRotY(y: Double) {
        questEditorStore.selectedEntity.value?.let { entity ->
            val rot = entity.rotation.value
            setRot(entity, rot.x, degToRad(y), rot.z)
        }
    }

    fun setRotZ(z: Double) {
        questEditorStore.selectedEntity.value?.let { entity ->
            val rot = entity.rotation.value
            setRot(entity, rot.x, rot.y, degToRad(z))
        }
    }

    private fun setRot(entity: QuestEntityModel<*, *>, x: Double, y: Double, z: Double) {
        if (!editingEnabled.value || !entity.hasRotation) return

        questEditorStore.executeAction(
            RotateEntityCommand(
                questEditorStore,
                entity,
                euler(x, y, z),
                entity.rotation.value,
                world = false,
            )
        )
    }

    companion object {
        private val DEFAULT_POSITION = cell(Vector3(0.0, 0.0, 0.0))
        private val DEFAULT_ROTATION = cell(euler(0.0, 0.0, 0.0))
    }

    data class ScriptInteractionInfo(val label: Int, val kind: String)
}
