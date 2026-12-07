package world.phantasmal.psolib.fileFormats.quest

/**
 * Converts an object's radius parameter to the effective radius. Most radii are at offset 40;
 * [parameterOffset] covers the exceptions. Scaled and delta formulas follow the object tables.
 */
object ObjectRangeRadius {
    fun parameterOffset(variant: ObjectSemanticVariant): Int? =
        if (variant.fixedRangeRadius != null) null else parameterOffset(variant.type)

    fun radius(variant: ObjectSemanticVariant, rawParameter: Float?): Float? =
        variant.fixedRangeRadius ?: rawParameter?.let { radius(variant.type, it) }

    /** Byte offset of a radius parameter, when the object has one. */
    fun parameterOffset(type: ObjectType): Int? = when (type) {
        ObjectType.EnvSound -> 48
        ObjectType.LightCollision -> 54
        else -> if (supportsParam1(type)) 40 else null
    }

    /** Whether [type] has a radius that can be shown as a range circle. */
    fun supports(type: ObjectType): Boolean = parameterOffset(type) != null

    private fun supportsParam1(type: ObjectType): Boolean = when (type) {
        ObjectType.ScriptCollisionA,
        ObjectType.RadarCollision,
        ObjectType.RadarHideCollision,
        ObjectType.BoxDetectObject,
        ObjectType.SymbolChatObject,
        ObjectType.ChatSensor,
        ObjectType.Pioneer2InvisibleTouchplate,
        ObjectType.LobbyGameMenuCollision,
        ObjectType.QuestCollision2,
        ObjectType.BGMCollision,
        ObjectType.FogCollision,
        ObjectType.FogCollisionSW,
        ObjectType.EffectObject,
        ObjectType.Poison,
        ObjectType.Heat,
        ObjectType.UnknownItem903,
        -> true

        else -> supportsExisting(type)
    }

    /** Existing radius-bearing static objects. */
    private fun supportsExisting(type: ObjectType): Boolean = when (type) {
        ObjectType.EventCollision,
        ObjectType.ScriptCollision,
        ObjectType.ElementalTrap,
        ObjectType.StatusTrap,
        ObjectType.HealTrap,
        ObjectType.LargeElementalTrap,
        ObjectType.PopupTrapNoTech,
        ObjectType.PopupTrapsTechs,
        ObjectType.RuinsPillarTrap,
        ObjectType.TouchPlateObject,
        ObjectType.Sensor,
        ObjectType.ItemLight,
        ObjectType.LensFlare,
        ObjectType.ObjRoomID,
        -> true

        else -> false
    }

    /**
     * The effective radius in game units for the raw radius parameter of [type], or null when
     * the object has no (positive) finite radius to draw.
     */
    fun radius(type: ObjectType, param1: Float): Float? {
        val radius = when (type) {
            ObjectType.EventCollision,
            ObjectType.ScriptCollision,
            ObjectType.ScriptCollisionA,
            ObjectType.RadarCollision,
            ObjectType.RadarHideCollision,
            ObjectType.BoxDetectObject,
            ObjectType.SymbolChatObject,
            ObjectType.ChatSensor,
            ObjectType.Pioneer2InvisibleTouchplate,
            ObjectType.LobbyGameMenuCollision,
            ObjectType.QuestCollision2,
            ObjectType.BGMCollision,
            ObjectType.FogCollision,
            ObjectType.FogCollisionSW,
            ObjectType.EffectObject,
            ObjectType.Heat,
            ObjectType.EnvSound,
            ObjectType.UnknownItem903,
            -> param1

            ObjectType.Poison -> kotlin.math.abs(param1)

            ObjectType.LightCollision -> kotlin.math.abs(param1) * 5f

            ObjectType.ElementalTrap,
            ObjectType.StatusTrap,
            ObjectType.HealTrap,
            ObjectType.PopupTrapsTechs,
            ObjectType.RuinsPillarTrap,
            -> param1 / 2f + 30f

            ObjectType.PopupTrapNoTech -> kotlin.math.abs(param1 / 2f + 30f)

            ObjectType.LargeElementalTrap -> param1 / 2f + 60f
            ObjectType.TouchPlateObject -> param1 + 10f
            ObjectType.Sensor -> maxOf(0f, param1 + 50f)
            ObjectType.ItemLight -> if (param1 < 0f) 30f else param1

            // A negative lens flare radius means "visible everywhere".
            ObjectType.LensFlare -> if (param1 < 0f) return null else param1 * 10f
            ObjectType.ObjRoomID -> param1 * 10f

            else -> return null
        }

        return if (radius > 0f && radius.isFinite()) radius else null
    }
}
