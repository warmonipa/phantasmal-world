package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.fileFormats.Vec3
import world.phantasmal.psolib.fileFormats.ninja.angleToRad
import world.phantasmal.psolib.fileFormats.ninja.radToAngle
import kotlin.math.PI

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

/**
 * Wraps a radian value into [0, 2 PI) exactly like the editor does when it loads a rotation
 * (double precision floor-mod, then back to Float).
 */
internal fun wrapRadians(rad: Float): Float = rad.toDouble().mod(2 * PI).toFloat()

/**
 * Writes an angle field, except when the new value is not a real change:
 * - it is what the stored value reads back as (the stored int converted with [angleToRad], with or
 *   without [wrapRadians]), so writing back an unedited rotation never alters the bytes (some
 *   objects store float bit patterns in the angle fields, which lose precision as a Float); or
 * - it is congruent to the stored one modulo 0x10000 (the same rotation).
 */
internal fun Buffer.setAngleKeepingCongruent(offset: Int, rad: Float) {
    val stored = getInt(offset)
    val storedRad = angleToRad(stored)
    // wrapRadians is not idempotent for a few stored values (the Float result can exceed 2 PI as a
    // Double and wrap again to ~0), and the editor re-wraps on every setRoom(keep), so accept every
    // value repeated wrapping produces.
    var wrapped = storedRad
    if (rad == wrapped) return
    // Exhaustive search over all int32 shows wrapRadians reaches a fixed point within 2 iterations (3 is margin).
    repeat(3) {
        wrapped = wrapRadians(wrapped)
        if (rad == wrapped) return
    }
    val angle = radToAngle(rad)
    if ((angle - stored) and 0xFFFF != 0) {
        setInt(offset, angle)
    }
}
