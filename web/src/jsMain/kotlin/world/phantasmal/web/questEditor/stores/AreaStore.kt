package world.phantasmal.web.questEditor.stores

import world.phantasmal.psolib.Episode
import world.phantasmal.web.questEditor.loading.AreaAssetLoader
import world.phantasmal.web.questEditor.models.AreaModel
import world.phantasmal.web.questEditor.models.AreaVariantModel
import world.phantasmal.web.questEditor.models.RoomModel
import world.phantasmal.webui.stores.Store
import world.phantasmal.psolib.fileFormats.quest.getAreasForEpisode as getAreasForEpisodeLib

class AreaStore(private val areaAssetLoader: AreaAssetLoader) : Store() {
    private val areas: Map<Episode, List<AreaModel>> =
        Episode.entries.associateWith { episode ->
            getAreasForEpisodeLib(episode).map { area ->
                val variants = mutableListOf<AreaVariantModel>()
                val areaModel = AreaModel(area.id, area.name, area.bossArea, area.order, variants, episode)

                area.areaVariants.forEach { variant ->
                    variants.add(AreaVariantModel(variant.id, areaModel, episode))
                }

                areaModel
            }
        }

    fun getAreasForEpisode(episode: Episode): List<AreaModel> =
        areas.getValue(episode)

    fun getArea(episode: Episode, areaId: Int): AreaModel? =
        areas.getValue(episode).find { it.id == areaId }

    fun getVariant(episode: Episode, areaId: Int, variantId: Int): AreaVariantModel? =
        getArea(episode, areaId)?.areaVariants?.find { it.id == variantId }

    suspend fun getRoom(
        episode: Episode,
        variant: AreaVariantModel,
        roomId: Int,
    ): RoomModel? =
        getRooms(episode, variant).find { it.id == roomId }

    suspend fun getRooms(episode: Episode, variant: AreaVariantModel): List<RoomModel> =
        areaAssetLoader.loadRooms(episode, variant)

    fun getLoadedRooms(episode: Episode, variant: AreaVariantModel): List<RoomModel>? =
        areaAssetLoader.getCachedRooms(episode, variant)
}
