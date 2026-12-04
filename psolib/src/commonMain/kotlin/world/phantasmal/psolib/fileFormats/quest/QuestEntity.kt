package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.fileFormats.Vec3

interface QuestEntity<Type : EntityType> {
    val type: Type

    /** Logical quest floor that owns this entity; this is not an Episode map-area ID. */
    var floorId: Int

    val data: Buffer

    /**
     * The DAT room number of the entity (+0x0C for objects and enemies; +0x08 for events). newserv and
     * pso-decomp call this field `room`; qedit and community decompilations call it "section". It is not
     * the player's Section ID colour.
     */
    var roomId: Short

    /**
     * Room-relative position.
     */
    var position: Vec3

    var rotation: Vec3

    /**
     * Set the room-relative position.
     */
    fun setPosition(x: Float, y: Float, z: Float)

    fun setRotation(x: Float, y: Float, z: Float)
}
