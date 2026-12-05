package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.fileFormats.Vec3
import world.phantasmal.psolib.fileFormats.ninja.angleToRad
import world.phantasmal.psolib.fileFormats.ninja.radToAngle
import kotlin.math.roundToInt

class QuestNpc(
    var episode: Episode,
    override var floorId: Int,
    override val data: Buffer,
) : QuestEntity<NpcType> {
    /**
     * Actual Episode map-area ID selected for [floorId]. This can differ from [floorId] when a
     * designation opcode maps a logical floor to another map (for example, an EP4 quest using Lab).
     * NPC type resolution uses this value.
     */
    var mapAreaId: Int = floorId

    /**
     * Game version of the quest this NPC belongs to. Some param6 rules differ per version (Rappy
     * rare detection). Defaults to Blue Burst, the editor's primary target.
     */
    var version: Version = Version.BB_V4

    constructor(
        type: NpcType,
        episode: Episode,
        floorId: Int,
        wave: Short,
        version: Version = Version.BB_V4,
    ) : this(episode, floorId, Buffer.withSize(NPC_BYTE_SIZE)) {
        this.version = version
        setNpcDefaultData(type, data)
        this.type = type
        // The caller's logical floor takes precedence over the default chosen for the NPC type.
        this.floorId = floorId
        this.wave = wave
        this.wave2 = wave.toInt()
    }

    var typeId: Short
        get() = data.getShort(0)
        set(value) {
            data.setShort(0, value)
        }

    override var type: NpcType
        get() = npcTypeFromQuestNpc(this)
        set(value) {
            value.episode?.let { episode = it }
            typeId = (value.typeId ?: 0).toShort()

            when (value) {
                NpcType.SaintMilion,
                NpcType.SavageWolf,
                NpcType.BarbarousWolf,
                NpcType.PoisonLily,
                NpcType.NarLily,
                NpcType.PoisonLily2,
                NpcType.NarLily2,
                NpcType.SavageWolf2,
                NpcType.BarbarousWolf2,
                NpcType.Kondrieu,
                NpcType.Shambertin,
                NpcType.SinowBeat,
                NpcType.SinowGold,
                NpcType.SatelliteLizard,
                NpcType.Yowie,
                -> special = value.special ?: false

                else -> {
                    // Do nothing.
                }
            }

            when (value) {
                // Non-BB clients force Pouilly with param7 bit 0. Blue Burst ignores the field
                // (server-side rarity), so bytes stay untouched there.
                NpcType.PofuillySlime, NpcType.PouillySlime -> if (version != Version.BB_V4) {
                    val p7 = data.getShort(66).toInt()
                    val forced = if (value == NpcType.PouillySlime) p7 or 1 else p7 and 1.inv()
                    data.setShort(66, forced.toShort())
                }

                else -> {}
            }

            skin = value.skin ?: 0

            if (value.areaIds.isNotEmpty() && mapAreaId !in value.areaIds) {
                mapAreaId = value.areaIds.first()
            }
        }

    /** DAT room (+0x0C; qedit calls it "section"). Offset 0x02 is newserv `set_flags`: runtime state, unused in DAT files. */
    override var roomId: Short
        get() = data.getShort(12)
        set(value) {
            data.setShort(12, value)
        }

    /** newserv `wave_number` (+0x0E). */
    var wave: Short
        get() = data.getShort(14)
        set(value) {
            data.setShort(14, value)
        }

    /**
     * newserv `wave_number2` (+0x10, u16). The two bytes after it (+0x12) are newserv `unused`;
     * they are not modelled and stay in [data] untouched.
     */
    var wave2: Int
        get() = data.getUShort(16).toInt()
        set(value) {
            data.setShort(16, value.toShort())
        }

    override var position: Vec3
        get() = Vec3(data.getFloat(20), data.getFloat(24), data.getFloat(28))
        set(value) {
            setPosition(value.x, value.y, value.z)
        }

    override var rotation: Vec3
        get() = Vec3(
            angleToRad(data.getInt(32)),
            angleToRad(data.getInt(36)),
            angleToRad(data.getInt(40)),
        )
        set(value) {
            setRotation(value.x, value.y, value.z)
        }

    /**
     * Only seems to be valid for non-enemies.
     */
    var id: Int
        get() = data.getFloat(56).safeRoundToInt()
        set(value) {
            data.setFloat(56, value.toFloat())
        }

    /**
     * Only seems to be valid for non-enemies.
     */
    var scriptLabel: Int
        get() = data.getFloat(60).safeRoundToInt()
        set(value) {
            data.setFloat(60, value.toFloat())
        }

    /**
     * newserv `param6` (+0x40, int16). The int16 at +0x42 (`param7`, e.g. group ID) is independent
     * and is never touched by this property.
     */
    var skin: Int
        get() = data.getShort(64).toInt()
        set(value) {
            data.setShort(64, value.toShort())
        }

    var special: Boolean
        get() = data.getFloat(48).safeRoundToInt() == 1
        set(value) {
            data.setFloat(48, if (value) 1f else 0f)
        }

    init {
        require(data.size == NPC_BYTE_SIZE) {
            "Data size should be $NPC_BYTE_SIZE but was ${data.size}."
        }
    }

    override fun setPosition(x: Float, y: Float, z: Float) {
        data.setFloat(20, x)
        data.setFloat(24, y)
        data.setFloat(28, z)
    }

    override fun setRotation(x: Float, y: Float, z: Float) {
        data.setAngleKeepingCongruent(32, x)
        data.setAngleKeepingCongruent(36, y)
        data.setAngleKeepingCongruent(40, z)
    }
}
