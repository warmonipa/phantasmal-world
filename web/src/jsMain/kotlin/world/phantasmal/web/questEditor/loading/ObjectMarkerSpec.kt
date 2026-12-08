package world.phantasmal.web.questEditor.loading

import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.core.models.ObjectVisualClass
import world.phantasmal.web.core.models.objectVisualClass

/** The visual source used by both placed objects and Objects palette thumbnails. */
internal enum class ObjectMarkerSpec { NativeModel, Particle, Logic, Telepipe }

internal fun objectMarkerSpec(type: ObjectType): ObjectMarkerSpec? = when (type) {
    ObjectType.MainRagolTeleporterBattleInNextArea,
    ObjectType.Rainbow,
    ObjectType.FloatingBlueLight,
    ObjectType.PopupTrapNoTech,
    ObjectType.EnemyTypeBoxYellow,
    ObjectType.EnemyTypeBoxBlue,
    ObjectType.EmptyTypeBoxBlue,
    ObjectType.Camera,
    ObjectType.CcaAreaTeleporter,
    ObjectType.WhiteBird,
    ObjectType.OrangeBird,
    ObjectType.BiwaMushi,
    ObjectType.Seagull,
    ObjectType.WarpInBarbaRayRoom,
    ObjectType.GBAStation,
    ObjectType.AreaWarpEndingJung,
    ObjectType.UnknownItem898,
    ObjectType.Ep4TestDoor,
    ObjectType.TopOfSaintMillionEgg,
    ObjectType.Ep4BossRockSpawner,
    -> ObjectMarkerSpec.NativeModel

    ObjectType.Particle, ObjectType.Ep2Particle, ObjectType.Ep4LightSource,
    ObjectType.ItemLight -> ObjectMarkerSpec.Particle

    ObjectType.TelepipeLocation -> ObjectMarkerSpec.Telepipe

    else -> if (objectVisualClass(type) == ObjectVisualClass.StaticModel) null
            else ObjectMarkerSpec.Logic
}
