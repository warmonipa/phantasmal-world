package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.Episode

/** newserv `clamp(param6, 0, 2)`: Booma, Shark, Dimenian, Boota and Goran families. */
private fun variantClamped(param6: Int): Int = param6.coerceIn(0, 2)

// TODO: detect Mothmant, St. Rappy, Hallo Rappy, Egg Rappy, Death Gunner, Bulk and Recon.
fun npcTypeFromQuestNpc(npc: QuestNpc): NpcType {
    val episode = npc.episode
    val special = npc.special
    // param6 (offset 64), the variant selector. The client reads it differently per enemy; see the
    // helpers below (rules from newserv Map.cc enemy definitions).
    val skin = npc.skin
    // NPC types depend on the actual selected map area, not the logical DAT floor.
    // This ensures correct type identification for quests using map_designate instructions
    val areaId = npc.mapAreaId

    return when (npc.typeId.toInt()) {
        0x001 -> NpcType.FemaleBase
        0x002 -> NpcType.FemaleChild
        0x003 -> NpcType.FemaleDwarf
        0x004 -> NpcType.FemaleFat
        0x005 -> NpcType.FemaleMacho
        0x006 -> NpcType.FemaleOld
        0x007 -> NpcType.FemaleTall
        0x008 -> NpcType.MaleBase
        0x009 -> NpcType.MaleChild
        0x00A -> NpcType.MaleDwarf
        0x00B -> NpcType.MaleFat
        0x00C -> NpcType.MaleMacho
        0x00D -> NpcType.MaleOld
        0x00E -> NpcType.MaleTall
        0x019 -> NpcType.BlueSoldier
        0x01A -> NpcType.RedSoldier
        0x01B -> NpcType.Principal
        0x01C -> NpcType.Tekker
        0x01D -> NpcType.GuildLady
        0x01E -> NpcType.Scientist
        0x01F -> NpcType.Nurse
        0x020 -> NpcType.Irene
        0x021 -> NpcType.NpcHUmar
        0x022 -> NpcType.NpcHUnewearl
        0x024 -> NpcType.NpcRAmar
        0x025 -> NpcType.NpcRAcast
        0x026 -> NpcType.NpcRAcaseal
        0x027 -> NpcType.NpcFOmarl
        0x028 -> NpcType.NpcFOnewm
        0x029 -> NpcType.NpcFOnewearl
        0x02B -> NpcType.NpcHUnewearl2
        0x02C -> NpcType.NpcHUcast
        0x02D -> NpcType.NpcRAmar2
        0x030 -> NpcType.NpcFOmarl2
        0x031 -> NpcType.NpcFOnewm2
        0x032 -> NpcType.NpcFOnewearl2
        0x033 -> {
            val subtype = npc.data.getInt(32)
            val mapId = getMapId(episode, areaId) ?: 0
            resolveStageNpc(mapId, subtype) ?: NpcType.NpcEnemy
        }
        0x045 -> NpcType.NpcLappy
        0x046 -> NpcType.NpcMoja
        0x040 -> when (if (skin >= 1) 1 else 0) {
            0 -> if (episode == Episode.II) NpcType.Hildebear2 else NpcType.Hildebear
            else -> if (episode == Episode.II) NpcType.Hildeblue2 else NpcType.Hildeblue
        }
        // newserv Map.cc: Blue Burst reads only the lowest bit in every episode; other versions
        // treat any nonzero value as rare. Quests of unknown version are assumed to be Blue Burst.
        0x041 -> when (if ((if (npc.version == Version.BB_V4) skin and 1 else skin) != 0) 1 else 0) {
            0 -> when (episode) {
                Episode.I -> NpcType.RagRappy
                Episode.II -> NpcType.RagRappy2
                Episode.IV -> NpcType.SandRappy
            }
            else -> when (episode) {
                Episode.I -> NpcType.AlRappy
                Episode.II -> NpcType.LoveRappy
                Episode.IV -> NpcType.DelRappy
            }
        }
        0x042 -> if (episode == Episode.II) NpcType.Monest2 else NpcType.Monest
        0x043 -> when (special) {
            true -> if (episode == Episode.II) NpcType.BarbarousWolf2 else NpcType.BarbarousWolf
            false -> if (episode == Episode.II) NpcType.SavageWolf2 else NpcType.SavageWolf
        }
        0x044 -> when (variantClamped(skin)) {
            0 -> NpcType.Booma
            1 -> NpcType.Gobooma
            else -> NpcType.Gigobooma
        }
        0x060 -> if (episode == Episode.II) NpcType.GrassAssassin2 else NpcType.GrassAssassin
        0x061 -> when {
            areaId == 17 -> NpcType.DelLily  // Tower (EP2 area 17)
            special -> if (episode == Episode.II) NpcType.NarLily2 else NpcType.NarLily
            else -> if (episode == Episode.II) NpcType.PoisonLily2 else NpcType.PoisonLily
        }
        0x062 -> NpcType.NanoDragon
        0x063 -> when (variantClamped(skin)) {
            0 -> NpcType.EvilShark
            1 -> NpcType.PalShark
            else -> NpcType.GuilShark
        }
        // Non-BB clients force Pouilly with param7 (offset 66) bit 0; no client reads param2. On
        // Blue Burst the rare is rolled by the server, so a quest data entry is always Pofuilly.
        0x064 -> if (npc.version != Version.BB_V4 && (npc.data.getShort(66).toInt() and 1) != 0) {
            NpcType.PouillySlime
        } else {
            NpcType.PofuillySlime
        }
        0x065 -> if (episode == Episode.II) NpcType.PanArms2 else NpcType.PanArms
        0x080 -> when (if (skin != 0) 1 else 0) {
            0 -> if (episode == Episode.II) NpcType.Dubchic2 else NpcType.Dubchic
            else -> if (episode == Episode.II) NpcType.Gilchic2 else NpcType.Gilchic
        }
        0x081 -> if (episode == Episode.II) NpcType.Garanz2 else NpcType.Garanz
        0x082 -> if (special) NpcType.SinowGold else NpcType.SinowBeat
        0x083 -> NpcType.Canadine
        0x084 -> NpcType.Canane
        0x085 -> if (episode == Episode.II) NpcType.Dubswitch2 else NpcType.Dubswitch
        0x0A0 -> if (episode == Episode.II) NpcType.Delsaber2 else NpcType.Delsaber
        0x0A1 -> if (episode == Episode.II) NpcType.ChaosSorcerer2 else NpcType.ChaosSorcerer
        0x0A2 -> NpcType.DarkGunner
        0x0A3 -> NpcType.DarkGunnerCenter
        0x0A4 -> NpcType.ChaosBringer
        0x0A5 -> if (episode == Episode.II) NpcType.DarkBelra2 else NpcType.DarkBelra
        0x0A6 -> when (variantClamped(skin)) {
            0 -> if (episode == Episode.II) NpcType.Dimenian2 else NpcType.Dimenian
            1 -> if (episode == Episode.II) NpcType.LaDimenian2 else NpcType.LaDimenian
            else -> if (episode == Episode.II) NpcType.SoDimenian2 else NpcType.SoDimenian
        }
        0x0A7 -> NpcType.Bulclaw
        0x0A8 -> NpcType.Claw
        0x0A9 -> NpcType.NpcBringer
        0x0C0 -> if (episode == Episode.II) NpcType.GalGryphon else NpcType.Dragon
        0x0C1 -> NpcType.DeRolLe
        0x0C2 -> NpcType.VolOptPart1
        0x0C3 -> NpcType.VolOptPart1Sub
        0x0C4 -> NpcType.VolOptCore
        0x0C5 -> NpcType.VolOptPart2
        0x0C6 -> NpcType.VolOptMonitor
        0x0C7 -> NpcType.VolOptHiraisin
        0x0C8 -> NpcType.DarkFalz
        0x0CA -> NpcType.OlgaFlow
        0x0CB -> NpcType.BarbaRay
        0x0CC -> NpcType.GolDragon
        0x0D0 -> NpcType.Kenkyu
        0x0D1 -> NpcType.Soutokufu
        0x0D2 -> NpcType.Hosa
        0x0D3 -> NpcType.KenkyuFemale
        0x0D4 -> when (if (skin > 0) 1 else 0) {
            0 -> NpcType.SinowBerill
            else -> NpcType.SinowSpigell
        }
        0x0D5 -> when (if (skin > 0) 1 else 0) {
            0 -> NpcType.Merillia
            else -> NpcType.Meriltas
        }
        0x0D6 -> when (skin) {
            1 -> NpcType.Merikle
            2 -> NpcType.Mericus
            // 0, and the "Mericarand" values (negative or > 2) that the client randomizes.
            else -> NpcType.Mericarol
        }
        0x0D7 -> when (if (skin > 0) 1 else 0) {
            0 -> NpcType.UlGibbon
            else -> NpcType.ZolGibbon
        }
        0x0D8 -> NpcType.Gibbles
        0x0D9 -> NpcType.Gee
        0x0DA -> NpcType.GiGue
        0x0DB -> NpcType.Deldepth
        0x0DC -> NpcType.Delbiter
        0x0DD -> when (if (skin > 0) 1 else 0) {
            0 -> NpcType.Dolmolm
            else -> NpcType.Dolmdarl
        }
        0x0DE -> NpcType.Morfos
        0x0DF -> NpcType.Recobox
        0x0E0 -> when {
            areaId == 17 -> NpcType.Epsilon  // Tower (EP2 area 17)
            skin <= 0 -> NpcType.SinowZoa
            else -> NpcType.SinowZele
        }
        0x0E1 -> NpcType.IllGill
        // Omnispawn explicit (Ephinea) pseudo-types that force one side of an area/skin-gated
        // shared family. The type itself is the discriminator, so skin/area are ignored here.
        0x0E2 -> NpcType.SinowZoaOmni      // shared 0xE0 forced to the Sinow Zoa side
        0x0E3 -> NpcType.EpsilonOmni       // shared 0xE0 forced to the Epsilon side
        0x0E4 -> NpcType.PoisonLilyOmni    // shared 0x61 forced to normal (Poison) Lily
        0x0E5 -> NpcType.DelLilyOmni       // shared 0x61 forced to Del Lily
        0x0F0 -> NpcType.Hosa2
        0x0F1 -> NpcType.ItemShop
        0x0F2 -> NpcType.DefaultFomar
        0x0F3 -> NpcType.Karen
        0x0F4 -> NpcType.Leo
        0x0F5 -> NpcType.Pagini
        0x0F6 -> NpcType.Unknown246
        0x0F7 -> NpcType.Nol
        0x0F8 -> NpcType.Elly
        0x0F9 -> NpcType.Unknown249
        0x0FA -> NpcType.ItemShop2
        0x0FB -> NpcType.WeaponShop
        0x0FC -> NpcType.SecurityGuard
        0x0FD -> NpcType.HuntersGuild
        0x0FE -> NpcType.Nurse2
        0x0FF -> NpcType.Unknown255
        0x100 -> NpcType.Momoka
        0x110 -> NpcType.Astark
        0x111 -> if (special) NpcType.Yowie else NpcType.SatelliteLizard
        0x112 -> when (skin and 1) {
            0 -> NpcType.MerissaA
            else -> NpcType.MerissaAA
        }
        0x113 -> NpcType.Girtablulu
        0x114 -> when (skin and 1) {
            0 -> NpcType.Zu
            else -> NpcType.Pazuzu
        }
        0x115 -> when (variantClamped(skin)) {
            0 -> NpcType.Boota
            1 -> NpcType.ZeBoota
            else -> NpcType.BaBoota
        }
        0x116 -> when (skin and 1) {
            0 -> NpcType.Dorphon
            else -> NpcType.DorphonEclair
        }
        0x117 -> when (variantClamped(skin)) {
            0 -> NpcType.Goran
            1 -> NpcType.PyroGoran
            else -> NpcType.GoranDetonator
        }
        0x118 -> NpcType.Rupika
        0x119 -> when {
            special -> NpcType.Kondrieu
            (skin and 1) == 0 -> NpcType.SaintMilion
            else -> NpcType.Shambertin
        }
        else -> NpcType.Unknown
    }
}

/**
 * Whether a quest of [version] can contain this type. Blue Burst rolls Pouilly Slime on the
 * server, so a quest cannot force it there.
 */
fun NpcType.isAvailableIn(version: Version): Boolean =
    !(this == NpcType.PouillySlime && version == Version.BB_V4)
