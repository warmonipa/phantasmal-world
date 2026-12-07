package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.Episode

/** The meaning of an object ID in a particular game version and map area. */
data class ObjectSemanticVariant(
    val type: ObjectType,
    val name: String,
    val properties: List<EntityProp>,
    val fixedRangeRadius: Float? = null,
)

/**
 * GC pso-decomp ObjectFactoryTables names this TObjWarpBoss03; BB factory table 13 and
 * the verified DC v2 factory for floor 13 agree. DC v1 and PC v2 are assumed to share that lineage.
 */
fun resolveObjectSemanticVariant(
    type: ObjectType,
    @Suppress("UNUSED_PARAMETER") version: Version,
    episode: Episode,
    areaId: Int,
): ObjectSemanticVariant =
    if (type == ObjectType.Poison &&
        episode == Episode.I && areaId == 13
    ) {
        ObjectSemanticVariant(type, "Boss Warp", emptyList(), fixedRangeRadius = 20f)
    } else {
        ObjectSemanticVariant(type, type.uniqueName, type.properties)
    }
