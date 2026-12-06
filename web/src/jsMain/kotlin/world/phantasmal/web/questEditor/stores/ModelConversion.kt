package world.phantasmal.web.questEditor.stores

import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.asm.BytecodeIr
import world.phantasmal.psolib.fileFormats.quest.DatEvent
import world.phantasmal.psolib.fileFormats.quest.DatEventAction
import world.phantasmal.psolib.fileFormats.quest.Quest
import world.phantasmal.psolib.fileFormats.quest.QuestChallengeData
import world.phantasmal.web.questEditor.models.*

fun convertQuestToModel(
    quest: Quest,
    getVariant: (Episode, mapAreaId: Int, mapVariation: Int) -> AreaVariantModel?,
    npcPlacementPolicy: NpcPlacementPolicy,
    floorMappingsFromScript: Boolean = true,
): QuestModel =
    QuestModel(
        quest.id,
        quest.language,
        quest.name,
        quest.shortDescription,
        quest.longDescription,
        quest.episode,
        npcPlacementPolicy,
        quest.npcs.mapTo(mutableListOf()) { QuestNpcModel(it, it.wave.toInt(), npcPlacementPolicy) },
        quest.objects.mapTo(mutableListOf()) { QuestObjectModel(it) },
        quest.events.mapTo(mutableListOf()) { event ->
            QuestEventModel(
                event.id,
                event.floorId,
                event.roomId.toInt(),
                event.wave.toInt(),
                event.delay.toInt(),
                event.unknown.toInt(),
                event.actions.mapTo(mutableListOf()) { action ->
                    when (action) {
                        is DatEventAction.ConstructObjects ->
                            QuestEventActionModel.ConstructObjects(
                                action.room.toInt(),
                                action.group.toInt()
                            )

                        is DatEventAction.SetSwitchFlag ->
                            QuestEventActionModel.SetSwitchFlag(action.switchFlag.toInt())

                        is DatEventAction.ClearSwitchFlag ->
                            QuestEventActionModel.ClearSwitchFlag(action.switchFlag.toInt())

                        is DatEventAction.TriggerEvent ->
                            QuestEventActionModel.TriggerEvent(action.eventId)

                        is DatEventAction.Nop,
                        is DatEventAction.ConstructEnemies,
                        is DatEventAction.ConstructEnemiesStop,
                        is DatEventAction.Unrecognized ->
                            QuestEventActionModel.Preserved(action)
                    }
                },
                event.cmWaveSettings,
                flags = event.flags.toInt(),
                eventType = event.eventType.toInt(),
                streamOffset = event.streamOffset,
                streamLayout = event.streamLayout,
            )
        },
        quest.datUnknowns,
        quest.challengeData.cmRandomSpawns.toMutableList(),
        quest.challengeData.cmMonsterMappings.toMutableList(),
        quest.challengeData.cmConfigPool.toMutableList(),
        quest.bytecodeIr,
        quest.shopItems,
        quest.floorMappings,
        getVariant,
        shiftJis = quest.shiftJis,
        bytecodeOffset = quest.bytecodeOffset,
        binFormat = quest.binFormat,
        version = quest.version,
        floorMappingsFromScript = floorMappingsFromScript,
        datLayout = quest.datLayout,
        binLayout = quest.binLayout,
        qstMetadata = quest.qstMetadata,
    )

/**
 * The returned [Quest] object will reference parts of [quest], so some changes to [quest] will be
 * reflected in the returned object and vice versa.
 *
 * @param bytecodeIrOverride Optional bytecodeIr to use instead of quest.bytecodeIr. Useful when
 *   you need bytecodeIr with source location information (e.g., for compatibility checking).
 */
fun convertQuestFromModel(quest: QuestModel, bytecodeIrOverride: BytecodeIr? = null): Quest =
    Quest(
        quest.id.value,
        quest.language.value,
        quest.name.value,
        quest.shortDescription.value,
        quest.longDescription.value,
        quest.episode,
        quest.objects.value.mapTo(mutableListOf()) { it.entity },
        quest.npcs.value.mapTo(mutableListOf()) { it.entity },
        quest.events.value.mapTo(mutableListOf()) { event ->
            DatEvent(
                event.id.value,
                event.roomId.value.toShort(),
                event.wave.value.id.toShort(),
                event.delay.value.toShort(),
                // The client stops at a terminal action, so any action after one would be silently
                // dead. Move terminal actions behind the rest (stable) instead of failing the
                // save: the user's intent is that the other actions run.
                event.actions.value.sortedBy { action ->
                    action is QuestEventActionModel.Preserved && action.isTerminal
                }.mapTo(mutableListOf()) { action ->
                    when (action) {
                        is QuestEventActionModel.ConstructObjects ->
                            DatEventAction.ConstructObjects(
                                action.room.value.toShort(),
                                action.group.value.toShort(),
                            )

                        is QuestEventActionModel.SetSwitchFlag ->
                            DatEventAction.SetSwitchFlag(action.switchFlag.value.toShort())

                        is QuestEventActionModel.ClearSwitchFlag ->
                            DatEventAction.ClearSwitchFlag(action.switchFlag.value.toShort())

                        is QuestEventActionModel.Preserved -> action.action

                        is QuestEventActionModel.TriggerEvent ->
                            DatEventAction.TriggerEvent(action.eventId.value)
                    }
                },
                event.floorId,
                event.unknown.toShort(),
                event.cmWaveSettings.value,
                event.flags.toShort(),
                event.eventType.toShort(),
                event.streamOffset,
                event.streamLayout,
            )
        },
        quest.datUnknowns.toMutableList(),
        challengeData = QuestChallengeData(
            cmRandomSpawns = quest.cmRandomSpawns.value.toMutableList(),
            cmMonsterMappings = quest.cmMonsterMappings.value.toMutableList(),
            cmConfigPool = quest.cmConfigPool.value.toMutableList(),
        ),
        bytecodeIrOverride ?: quest.bytecodeIr,
        quest.shopItems,
        quest.floorMappings,
        particleSpawns = quest.particleSpawns.value,
        scriptNpcSpawns = quest.scriptNpcSpawns.value,
        bytecodeOffset = quest.bytecodeOffset,
        shiftJis = quest.shiftJis,
        binFormat = quest.binFormat,
        version = quest.version,
        datLayout = quest.datLayout,
        binLayout = quest.binLayout,
        qstMetadata = quest.qstMetadata,
    )
