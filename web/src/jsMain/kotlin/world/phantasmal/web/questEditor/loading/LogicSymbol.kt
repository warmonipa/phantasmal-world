package world.phantasmal.web.questEditor.loading

import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.externals.three.*
import world.phantasmal.web.questEditor.loading.geometry.createSymbolGeometry

internal enum class LogicSymbol {
    Bolt, Code, Door, Speaker, Music, Bulb, Star, Cloud, Flame, Chat, Hourglass, Plate,
    Radar, Wall, Unknown, Trade, Menu, Warp, Box, Crosshair, Sparkle, Picture,
    Pin, Burst, LightningCloud, Camera, Map, Quicksand, PushZone, Fireball,
    ServiceCounter, CodeButton,
}

internal fun logicSymbol(type: ObjectType, bossWarp: Boolean = false): LogicSymbol = when (type.typeId?.toInt()) {
    8 -> LogicSymbol.Bolt
    18, 698 -> LogicSymbol.Code
    21 -> LogicSymbol.CodeButton
    14 -> LogicSymbol.Door
    6, 40, 41 -> LogicSymbol.Speaker
    66 -> LogicSymbol.Music
    4 -> LogicSymbol.Bulb
    17, 29, 30 -> LogicSymbol.Star
    7, 24 -> LogicSymbol.Cloud
    352 -> if (bossWarp) LogicSymbol.Warp else LogicSymbol.Cloud
    913 -> LogicSymbol.Flame
    33, 38 -> LogicSymbol.Chat
    37 -> LogicSymbol.Hourglass
    34 -> LogicSymbol.Plate
    23, 31 -> LogicSymbol.Radar
    9, 20 -> LogicSymbol.Wall
    87 -> LogicSymbol.Trade
    64 -> LogicSymbol.ServiceCounter
    384 -> LogicSymbol.Menu
    697 -> LogicSymbol.Warp
    32 -> LogicSymbol.Box
    35 -> LogicSymbol.Crosshair
    36 -> LogicSymbol.Sparkle
    26 -> LogicSymbol.Picture
    39 -> LogicSymbol.Pin
    83 -> LogicSymbol.Burst
    523 -> LogicSymbol.LightningCloud
    672 -> LogicSymbol.Camera
    424 -> LogicSymbol.Map
    903 -> LogicSymbol.Quicksand
    904 -> LogicSymbol.PushZone
    912 -> LogicSymbol.Fireball
    else -> LogicSymbol.Unknown
}


private val symbolAssets = mutableMapOf<LogicSymbol, dynamic>()

internal fun createLogicSymbol(type: ObjectType, bossWarp: Boolean = false): InstancedMesh {
    val symbol = logicSymbol(type, bossWarp)
    val assets = symbolAssets.getOrPut(symbol) { createSymbolGeometry(symbol.name) }
    return InstancedMesh(assets.geometry as BufferGeometry, assets.materials as Array<Material>, 1000).apply {
        count = 0
        name = "LogicSymbol${symbol.name}"
        frustumCulled = false
    }
}
