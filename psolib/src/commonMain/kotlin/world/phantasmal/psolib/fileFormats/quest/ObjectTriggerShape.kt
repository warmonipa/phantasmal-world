package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.buffer.Buffer
import kotlin.math.abs

/** Geometry in object-local coordinates, except a box with [TriggerShape.Box.worldY]. */
sealed class TriggerShape {
    data class XzCircle(val radius: Float, val secondary: Boolean = false) : TriggerShape()
    data class Sphere(val radius: Float, val secondary: Boolean = false) : TriggerShape()
    data class Box(val halfX: Float, val minY: Float, val maxY: Float, val halfZ: Float, val worldY: Boolean = false) : TriggerShape()
    data class Walls(val halfX: Float, val minY: Float, val maxY: Float, val halfZ: Float) : TriggerShape()
    data class Quad(val halfWidth: Float, val halfHeight: Float) : TriggerShape()
}

enum class TriggerFamily(val color: Int) {
    Trigger(0x7293AC), Sound(0x6FA87C), Light(0xC9A253), Hazard(0x9B7FC2),
    Collision(0x9A9EA3), Radar(0x5FAFAF), Warp(0x6C8FD8), Unknown(0x8C8C8C),
}

/** Client-derived trigger geometry and explicitly identified legacy editor rules. */
object ObjectTriggerShape {
    fun isFogFamily(variant: ObjectSemanticVariant): Boolean =
        variant.fixedRangeRadius == null && variant.type in listOf(
            ObjectType.FogCollision, ObjectType.FogCollisionSW, ObjectType.Poison, ObjectType.Heat,
        )

    fun family(variant: ObjectSemanticVariant): TriggerFamily {
        if (variant.fixedRangeRadius != null) return TriggerFamily.Warp
        return when (variant.type.typeId?.toInt()) {
            8, 10, 11, 12, 13, 14, 15, 18, 21, 32, 33, 34, 35, 36, 37, 38, 64, 87, 339, 359, 384, 697, 698 -> TriggerFamily.Trigger
            6, 40, 41, 66 -> TriggerFamily.Sound
            4, 17, 22, 26, 29, 30, 83, 424, 523, 912 -> TriggerFamily.Light
            7, 24, 352, 903, 913 -> TriggerFamily.Hazard
            9, 20, 832, 833, 904, 905, 906 -> TriggerFamily.Collision
            23, 31, 39, 672 -> TriggerFamily.Radar
            else -> TriggerFamily.Unknown
        }
    }

    /** DAT fields whose changes affect geometry, including branch selectors. */
    fun parameterOffsets(variant: ObjectSemanticVariant): List<Int> {
        if (variant.fixedRangeRadius != null) return emptyList()
        return when (variant.type.typeId?.toInt()) {
            4 -> listOf(54)
            6, 40 -> listOf(48)
            9, 20 -> listOf(40, 44, 48)
            26 -> listOf(40, 44)
            903 -> listOf(40, 52)
            904, 905, 906 -> listOf(44, 60)
            7, 8, 10, 11, 12, 13, 14, 15, 18, 21, 22, 23, 24, 31, 32, 33, 34, 36, 38, 66, 87, 339, 352, 359, 384, 698, 913 -> listOf(40)
            else -> emptyList()
        }
    }

    fun shapes(variant: ObjectSemanticVariant, data: Buffer): List<TriggerShape> {
        variant.fixedRangeRadius?.let { return listOf(TriggerShape.XzCircle(it)) }
        val id = variant.type.typeId?.toInt()
        fun f(offset: Int) = data.getFloat(offset)
        fun circle(radius: Float, secondary: Boolean = false): List<TriggerShape> =
            if (radius.isFinite() && radius > 0f) listOf(TriggerShape.XzCircle(radius, secondary)) else emptyList()
        fun sphere(radius: Float): List<TriggerShape> =
            if (radius.isFinite() && radius > 0f) listOf(TriggerShape.Sphere(radius)) else emptyList()
        return when (id) {
            // TObjLight.cpp:136–191, signed halfword radius.
            4 -> circle(abs(data.getShort(54).toFloat() * 5f))
            // TObjEnvSound.cpp:92–96; TObjEnvSoundGlobal.cpp:169–205.
            6 -> sphere(if (f(48) <= 0f) 200f else f(48))
            40 -> circle(if (f(48) <= 0f) 200f else f(48))
            // text_80153A7C.cpp:163–183; TObjRaderCol.cpp:27–110; TOSwitchItem.cpp:77–151;
            // TOKeyCave01.cpp; TOSwitchAttack.cpp:24–29; TOChatSensor_8015AC80.cpp:42–54;
            // TObjTradeCollision.cpp:49–70; BB C:411557–411687.
            7, 24, 352, 913 -> sphere(abs(f(40)))
            23, 32, 33, 36, 38, 87 -> circle(abs(f(40)))
            // TObjEvtCollision.cpp:67–82; TObjQuestColBase_80196BFC.cpp:105–134;
            // PE 00663400; TObjBgmCol.cpp:12–53; TObjInfoCol.cpp:36–70.
            8, 18, 21, 31, 66, 384, 698 -> sphere(abs(f(40)))
            // TObjCollision.cpp:60–74; TObjPlayer_801542CC.cpp:522–591.
            9 -> if (f(48) >= 0f) circle(f(40)) else {
                val z = f(40); val x = f(44)
                if (x.isFinite() && z.isFinite() && x > 0f && z > 0f)
                    listOf(TriggerShape.Box(x, -50f, 50f, z, worldY = true)) else emptyList()
            }
            // legacy editor rule, not re-verified against client code (outside research-final scope)
            10, 11, 12, 339, 359 -> circle(f(40) / 2f + 30f)
            13 -> circle(f(40) / 2f + 60f)
            15 -> circle(maxOf(0f, f(40) + 50f))
            // TObjRoomId.cpp:139–169. The formal range is rendered with its divider.
            14 -> emptyList()
            // BB C:525445–525672, four sides only.
            20 -> {
                val x = f(40); val y = f(44); val z = f(48)
                if (x.isFinite() && y.isFinite() && z.isFinite() && x > 0f && y > 0f && z > 0f)
                    listOf(TriggerShape.Walls(x / 2f, 0f, y, z / 2f)) else emptyList()
            }
            // TObjItemLight.cpp:30–48,73–79.
            22 -> circle(if (f(40) < 0f) 30f else f(40))
            // TObjSinBoard.cpp:65–103; DOL 80445FA0.
            26 -> {
                val x = abs(f(40)) * 10f; val y = abs(f(44)) * 10f
                if (x.isFinite() && y.isFinite() && x > 0f && y > 0f) listOf(TriggerShape.Quad(x, y)) else emptyList()
            }
            // TOKeyCave01.cpp:268–289.
            34 -> sphere(abs(f(40) + 10f))
            // TOAttackableCol.cpp:360–394.
            35 -> circle(5f)
            // TShopGenerator.cpp:91–115.
            64 -> sphere(20f)
            // TOTrapAncient02.cpp:1015–1024: the search center is runtime state.
            340 -> emptyList()
            // BB C:287272–287340.
            424 -> circle(20f)
            // TObjWarpBase.cpp:65–76.
            697 -> circle(10f)
            // BB C:473968–474109; inner radius derives from a signed int.
            903 -> circle(abs(data.getInt(52).toFloat() / 100f)) + circle(abs(f(40) * 0.5f), true)
            // BB C:497344–497508, 498811–499037, 479120–479206; box bounds unknown.
            904, 905, 906 -> if (data.getInt(60) != 0) sphere(f(44)) else emptyList()
            // PE 009C9EC4 describes a moving child, not the controller position.
            else -> emptyList()
        }
    }
}
