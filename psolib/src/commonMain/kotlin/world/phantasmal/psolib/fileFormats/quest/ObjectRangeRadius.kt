package world.phantasmal.psolib.fileFormats.quest

/**
 * Converts the raw radius-like parameter (param1, stored at offset 40) of an object to the radius
 * the game actually uses. Several objects store a delta or a scaled value rather than the radius
 * itself; the formulas come from newserv's object tables (Map.cc).
 */
object ObjectRangeRadius {
    /** Whether [type] has a radius parameter at offset 40 that can be shown as a range circle. */
    fun supports(type: ObjectType): Boolean = when (type) {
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
     * The effective radius in game units for the raw [param1] of an object of [type], or null when
     * the object has no (positive) finite radius to draw.
     */
    fun radius(type: ObjectType, param1: Float): Float? {
        val radius = when (type) {
            ObjectType.EventCollision,
            ObjectType.ScriptCollision,
            -> param1

            ObjectType.ElementalTrap,
            ObjectType.StatusTrap,
            ObjectType.HealTrap,
            ObjectType.PopupTrapNoTech,
            ObjectType.PopupTrapsTechs,
            ObjectType.RuinsPillarTrap,
            -> param1 / 2f + 30f

            ObjectType.LargeElementalTrap -> param1 / 2f + 60f
            ObjectType.TouchPlateObject -> param1 + 10f
            ObjectType.Sensor -> maxOf(0f, param1 + 50f)
            ObjectType.ItemLight -> if (param1 < 0f) 30f else param1

            // A negative lens flare radius means "visible everywhere".
            ObjectType.LensFlare -> if (param1 < 0f) return null else param1 * 10f
            ObjectType.ObjRoomID -> param1 * 10f

            else -> return null
        }

        return if (radius > 0f) radius else null
    }
}
