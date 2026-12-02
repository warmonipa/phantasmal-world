package world.phantasmal.web.core.loading

import world.phantasmal.psolib.fileFormats.quest.ObjectType

internal fun originalObjectMaximumVariant(type: ObjectType): Int? = when (type) {
    ObjectType.SpiderPlant, ObjectType.Saw, ObjectType.LaserDetect, ObjectType.BeeHive,
    ObjectType.LobbyPigeon, ObjectType.ButterflyLobby,
    ObjectType.UnknownItem897, ObjectType.OozingDesertPlant, ObjectType.UnknownItem901,
    -> 1

    ObjectType.JungleDesign, ObjectType.Cactus, ObjectType.BigBrownRock, ObjectType.BigBlackRocks,
    ObjectType.WideGlassWallBreakable -> 2
    ObjectType.LittleCryotube -> 3
    else -> null
}

internal fun originalObjectVariant(type: ObjectType, model: Int?): Int? =
    originalObjectMaximumVariant(type)?.let { maximum ->
        val value = model ?: 0
        if (type == ObjectType.Cactus || type == ObjectType.BigBrownRock || type == ObjectType.BigBlackRocks) {
            // The client indexes unchecked; reject invalid indices instead of substituting a model.
            require(value in 0..maximum) { "Invalid model index $value for $type" }
            value
        } else if (type == ObjectType.LittleCryotube || type == ObjectType.WideGlassWallBreakable) {
            // The BB client uses the magnitude, limited to the four-element table.
            kotlin.math.abs(value.coerceIn(-maximum, maximum))
        } else {
            value.coerceIn(0, maximum)
        }
    }

internal fun originalObjectGeometrySuffix(type: ObjectType, model: Int?): String? =
    originalObjectVariant(type, model)?.let {
        if (it == 0 && type !in setOf(ObjectType.LittleCryotube, ObjectType.Saw, ObjectType.LaserDetect, ObjectType.Cactus, ObjectType.BigBrownRock, ObjectType.BigBlackRocks)) "" else "-$it"
    }

internal fun originalObjectTexturePath(type: ObjectType, model: Int?): String? = when (type) {
    ObjectType.LobbyPigeon,
    ObjectType.LobbyEventObjectRedAndWhiteCurtain,
    ObjectType.WeddingLobby,
    ObjectType.TreeLobby,
    -> "/objects/386.xvm" // Original obj_lobby_main.xvm.

    ObjectType.SpiderPlant, ObjectType.LaserDetect, ObjectType.BigBlackRocks, ObjectType.BeeHive,
    ObjectType.JungleDesign, ObjectType.LittleCryotube, ObjectType.WideGlassWallBreakable, ObjectType.BreakableBrownRock,
    ObjectType.DesertPlantHasCollision, ObjectType.UnknownItem897,
    ->
        "/objects/${type.typeId}.xvm"
    ObjectType.Saw -> "/objects/527-0.xvm"
    ObjectType.Cactus, ObjectType.BigBrownRock ->
        "/objects/${type.typeId}${originalObjectGeometrySuffix(type, model)}.xvm"
    ObjectType.ButterflyLobby, ObjectType.OozingDesertPlant, ObjectType.UnknownItem901 ->
        "/objects/${type.typeId}${originalObjectGeometrySuffix(type, model)}.xvm"
    else -> null
}
