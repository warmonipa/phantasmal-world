package world.phantasmal.web.questEditor.loading

import world.phantasmal.psolib.fileFormats.quest.ObjectType

/** Shared scene and palette asset selection. A family marks an editor-only hologram. */
internal data class ObjectMarkerSpec(
    val clientModel: ObjectType? = null,
    val family: MarkerFamily? = null,
    val scale: Double = 1.0,
    val clientPart: String? = null,
    val effectId: Int? = null,
    val question: Boolean = false,
) {
    val hologram: Boolean get() = family != null
    val color: Int? get() = family?.color
}

internal enum class MarkerFamily(val color: Int) {
    TRIGGER(0xF370FF), SENSOR(0x70FFDB), SOUND(0x5AB2F2),
    LIGHT(0xE6A8CC), HAZARD(0xFF4D97), EFFECT(0x4D4DFF),
    LOGIC(0xA6F25A), UNKNOWN(0xAEB8C8), COLLISION(0xFF9470),
}

internal object MarkerColors {
    const val LIGHT = 0xE6A8CC
    const val UNKNOWN = 0xAEB8C8
    const val NPC = 0x9C8FE0
}

private fun proxy(model: ObjectType, family: MarkerFamily, question: Boolean = false) =
    ObjectMarkerSpec(clientModel = model, family = family, question = question)
private fun real(model: ObjectType, scale: Double = 1.0, part: String? = null) =
    ObjectMarkerSpec(clientModel = model, scale = scale, clientPart = part)
private fun unknown() = proxy(ObjectType.EmptyTypeBox, MarkerFamily.UNKNOWN, question = true)

internal fun objectMarkerSpec(type: ObjectType): ObjectMarkerSpec? = when (type) {
    ObjectType.PlayerSet -> proxy(ObjectType.ForestSwitch, MarkerFamily.LOGIC) // Scene uses HUmar.
    ObjectType.TelepipeLocation -> real(ObjectType.Teleporter, 0.35, "")
    ObjectType.Particle, ObjectType.Ep2Particle, ObjectType.ItemLight ->
        ObjectMarkerSpec(effectId = 0x1CA)
    ObjectType.EventCollision -> proxy(ObjectType.ForestSwitch, MarkerFamily.TRIGGER)
    ObjectType.TouchPlateObject -> proxy(ObjectType.ForestSwitch, MarkerFamily.SENSOR)
    ObjectType.CharaCollision, ObjectType.ScriptCollisionA ->
        proxy(ObjectType.ForestConsole, MarkerFamily.TRIGGER)
    ObjectType.ObjRoomID -> proxy(ObjectType.CavesSign1, MarkerFamily.TRIGGER)
    ObjectType.ScriptCollision, ObjectType.QuestCollision2 ->
        proxy(ObjectType.RicoMessagePod, MarkerFamily.TRIGGER)
    ObjectType.MapCollision -> proxy(ObjectType.EnemyBoxGrey, MarkerFamily.COLLISION)
    ObjectType.RadarCollision, ObjectType.ChatSensor, ObjectType.TempleMapDetect ->
        proxy(ObjectType.RuinsSensor, MarkerFamily.SENSOR)
    ObjectType.RadarHideCollision, ObjectType.LobbyGameMenuCollision,
    ObjectType.MenuActivation -> proxy(ObjectType.ForestConsole, MarkerFamily.SENSOR)
    ObjectType.BoxDetectObject -> proxy(ObjectType.EnemyBoxGrey, MarkerFamily.SENSOR)
    ObjectType.SymbolChatObject -> proxy(ObjectType.RicoMessagePod, MarkerFamily.SENSOR)
    ObjectType.Pioneer2InvisibleTouchplate -> proxy(ObjectType.RuinsSwitch, MarkerFamily.SENSOR)
    ObjectType.TargetableObject -> proxy(ObjectType.RuinsSensor, MarkerFamily.LOGIC)
    ObjectType.CountDownObject, ObjectType.LiveCamera ->
        proxy(ObjectType.ForestConsole, MarkerFamily.LOGIC)
    ObjectType.RadarIcon -> proxy(ObjectType.CavesSign1, MarkerFamily.SENSOR)
    ObjectType.InstaWarp -> proxy(ObjectType.QuestWarp, MarkerFamily.LOGIC)
    ObjectType.CcaAreaTeleporter, ObjectType.WarpInBarbaRayRoom,
    ObjectType.AreaWarpEndingJung -> proxy(ObjectType.TeleporterEp2, MarkerFamily.LOGIC)
    ObjectType.Camera, ObjectType.GBAStation ->
        proxy(ObjectType.LabComputerConsole, MarkerFamily.LOGIC)
    ObjectType.EnvSound -> proxy(ObjectType.LabComputerConsole, MarkerFamily.SOUND)
    ObjectType.EnvSoundEx -> proxy(ObjectType.RicoMessagePod, MarkerFamily.SOUND)
    ObjectType.EnvSoundGlobal -> proxy(ObjectType.ForestConsole, MarkerFamily.SOUND)
    ObjectType.BGMCollision -> proxy(ObjectType.CavesSign1, MarkerFamily.SOUND)
    ObjectType.LightCollision, ObjectType.Ep4LightSource,
    ObjectType.LensFlare, ObjectType.FloatingBlueLight ->
        proxy(ObjectType.WarningLightObject, MarkerFamily.LIGHT)
    ObjectType.LensFlare2 -> proxy(ObjectType.RicoMessagePod, MarkerFamily.LIGHT)
    ObjectType.StarLight2D -> proxy(ObjectType.RuinsSensor, MarkerFamily.LIGHT)
    ObjectType.FogCollision, ObjectType.EffectObject, ObjectType.Ep4TestParticle,
    ObjectType.Firework, ObjectType.LightningController ->
        proxy(ObjectType.WarningLightObject, MarkerFamily.EFFECT)
    ObjectType.FogCollisionSW -> proxy(ObjectType.RuinsSwitch, MarkerFamily.EFFECT)
    ObjectType.Poison -> proxy(ObjectType.WarningLightObject, MarkerFamily.HAZARD)
    ObjectType.Heat, ObjectType.PopupTrapNoTech ->
        proxy(ObjectType.PopupTrapsTechs, MarkerFamily.HAZARD)
    ObjectType.Rainbow, ObjectType.ImageBoard ->
        proxy(ObjectType.CavesSign1, MarkerFamily.EFFECT)
    ObjectType.FloatingSoul -> proxy(ObjectType.RicoMessagePod, MarkerFamily.EFFECT)
    ObjectType.WhiteBird -> real(ObjectType.FlyingWhiteBird)
    ObjectType.OrangeBird -> proxy(ObjectType.FlyingWhiteBird, MarkerFamily.EFFECT)
    ObjectType.Seagull -> proxy(ObjectType.FlyingWhiteBird, MarkerFamily.LOGIC)
    ObjectType.Butterfly -> real(ObjectType.BlueButterfly)
    ObjectType.BiwaMushi -> proxy(ObjectType.BlueButterfly, MarkerFamily.EFFECT)
    ObjectType.Ep4BossRockSpawner -> real(ObjectType.BigBrownRock)
    ObjectType.MainRagolTeleporterBattleInNextArea ->
        proxy(ObjectType.Teleporter, MarkerFamily.LOGIC)
    ObjectType.EnemyTypeBoxYellow -> proxy(ObjectType.EnemyBoxGrey, MarkerFamily.COLLISION)
    ObjectType.EnemyTypeBoxBlue -> proxy(ObjectType.EnemyBoxGrey, MarkerFamily.SENSOR)
    ObjectType.EmptyTypeBoxBlue -> proxy(ObjectType.EmptyTypeBox, MarkerFamily.SENSOR)
    ObjectType.Battery -> proxy(ObjectType.WarningLightObject, MarkerFamily.LOGIC)
    ObjectType.Ep4TestDoor -> real(ObjectType.Ep4TestDoor)
    ObjectType.TopOfSaintMillionEgg ->
        proxy(ObjectType.BigBlackRocks, MarkerFamily.UNKNOWN, question = true)
    ObjectType.Unknown, ObjectType.UnknownItem16, ObjectType.UnknownItem832,
    ObjectType.UnknownItem833, ObjectType.UnknownItem898, ObjectType.UnknownItem903,
    ObjectType.UnknownItem904, ObjectType.UnknownItem905, ObjectType.UnknownItem906 -> unknown()
    else -> null
}
