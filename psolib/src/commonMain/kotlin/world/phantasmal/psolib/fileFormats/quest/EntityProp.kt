package world.phantasmal.psolib.fileFormats.quest

/**
 * Represents an entity type-specific property for accessing ambiguous parts of the entity data.
 */
class EntityProp(
    val name: String,
    val offset: Int,
    val type: EntityPropType,
    /** What the value means, for when the short [name] can't say it all. */
    val description: String? = null,
)

enum class EntityPropType {
    I32,
    F32,

    /**
     * Unsigned 16-bit integer. Used for entities like Symbol Chat Object that
     * pack two independent values into a single 32-bit slot.
     */
    U16,

    /**
     * Signed 16-bit integer. Used for the two 16-bit parameters of an enemy (param6 and param7)
     * that share one 32-bit slot, so editing one cannot disturb the other.
     */
    I16,

    /**
     * Signed 32-bit integer that represents an angle. 0x10000 is 360°.
     */
    Angle,
}

/**
 * Property names that other code looks up by name. Definitions and consumers share these constants
 * so a rename cannot silently break the lookup.
 */
object EntityPropNames {
    /** ForestDoor: low byte of the packed door value (param4). */
    const val FOREST_DOOR_SWITCH_FLAG = "Switch flag"

    /** ForestDoor: second byte of the packed door value (param4). */
    const val FOREST_DOOR_NUMBER = "Door number"

    /** LaserFenceEx / LaserSquareFenceEx: newserv collision_depth / 2. */
    const val COLLISION_HALF_DEPTH = "Collision half-depth"

    /** LaserFenceEx / LaserSquareFenceEx: newserv collision_length / 2. */
    const val COLLISION_HALF_LENGTH = "Collision half-length"

    /** SymbolChatObject: entry index of symbol chat [slot] (1 to 3). */
    fun symbolChatId(slot: Int): String = "Symbol chat $slot"

    /** SymbolChatObject: switch flag of symbol chat [slot] (1 to 3). */
    fun symbolChatSwitchFlag(slot: Int): String = "Symbol chat $slot switch flag"
}
