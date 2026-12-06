package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.core.Success
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.test.LibTestSuite
import world.phantasmal.psolib.test.QUEST_RESOURCE_PREFIX
import world.phantasmal.psolib.test.assertDeepEquals
import world.phantasmal.psolib.test.readFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DatTests : LibTestSuite {
    @Test
    fun parse_quest_towards_the_future() = testAsync {
        val dat = parseDat(readFile("/quests/ep1/vr/towards the future (decompressed).dat"))

        assertEquals(277, dat.objs.size)
        assertEquals(216, dat.npcs.size)
    }

    /**
     * Parse a file, convert the resulting structure to DAT again and check whether the end result
     * is byte-for-byte equal to the original.
     */
    @Test
    fun parse_dat_and_write_dat() = testAsync {
        val origDat = readFile("/quests/ep1/vr/towards the future (decompressed).dat")
        val newDat = writeDat(parseDat(origDat)).cursor()
        origDat.seekStart(0)

        assertDeepEquals(origDat, newDat)
    }

    @Test
    fun dat_section_floor_is_independent_from_raw_record_floor_bytes() = testAsync {
        val dat = parseDat(readFile("/quests/ep1/vr/towards the future (decompressed).dat"))

        // The client selects quest floors from dat_table.floor_num. Official DAT records may keep
        // different values in ObjectSetEntry.floor (0x06) or EnemySetEntry.floor (0x08), so the
        // editor must not treat either embedded field as the entity's logical floor.
        assertTrue(
            dat.objs.any { it.floorId != it.data.getUShort(0x06).toInt() } ||
                dat.npcs.any { it.floorId != it.data.getUShort(0x08).toInt() },
            "Fixture should demonstrate that DAT section floor and raw record floor can differ.",
        )
    }

    /**
     * Parse a file, modify the resulting structure, convert it to DAT again and check whether the
     * end result is byte-for-byte equal to the original except for the bytes that should be
     * changed.
     */
    @Test
    fun parse_modify_write_dat() = testAsync {
        val origDat = readFile("/quests/ep1/vr/towards the future (decompressed).dat")
        val parsedDat = parseDat(origDat)
        origDat.seekStart(0)

        parsedDat.objs[9].data.setFloat(16, 13f)
        parsedDat.objs[9].data.setFloat(20, 17f)
        parsedDat.objs[9].data.setFloat(24, 19f)

        val newDat = writeDat(parsedDat).cursor()

        assertEquals(origDat.size, newDat.size)

        while (origDat.hasBytesLeft()) {
            if (origDat.position == 16 + 9 * OBJECT_BYTE_SIZE + 16) {
                origDat.seek(12)

                assertEquals(13f, newDat.float())
                assertEquals(17f, newDat.float())
                assertEquals(19f, newDat.float())
            } else {
                assertEquals(origDat.byte(), newDat.byte())
            }
        }
    }

    @Test
    fun parse_challenge_mode_quest_chl01() = testAsync {
        val qstResult = parseQstToQuest(readFile("$QUEST_RESOURCE_PREFIX/chl/ep1/1c1_e.qst"), lenient = true)
        assertTrue(qstResult is world.phantasmal.core.Success)
        val quest = qstResult.value.quest

        val dat = DatFile(
            objs = quest.objects.map { DatEntity(it.floorId, it.data) },
            npcs = quest.npcs.map { DatEntity(it.floorId, it.data) },
            events = quest.events,
            unknowns = quest.datUnknowns,
            cmRandomSpawns = quest.challengeData.cmRandomSpawns,
            cmConfigPool = quest.challengeData.cmConfigPool,
            cmMonsterMappings = quest.challengeData.cmMonsterMappings,
        )

        // Floor 1 should have 8 rooms with specific room IDs and entry counts.
        val floor1Spawns = dat.cmRandomSpawns.filter { it.floorId == 1 }
        assertEquals(8, floor1Spawns.size)
        assertEquals(listOf(2, 4, 5, 7, 8, 10, 11, 16), floor1Spawns.map { it.roomId })
        assertEquals(listOf(32, 32, 32, 32, 31, 23, 31, 27), floor1Spawns.map { it.entries.size })

        // Verify config pool is parsed (Table 5A).
        assertEquals(2, dat.cmConfigPool.size)
        assertEquals(12, dat.cmConfigPool[0].entries.size)
        // Config IDs should be sequential 1..12.
        assertEquals(
            (1..12).toList(),
            dat.cmConfigPool[0].entries.map { it.entryIndex.toInt() and 0xFFFF },
        )

        // Verify monster mappings are parsed (Table 5B).
        assertEquals(2, dat.cmMonsterMappings.size)
        assertEquals(11, dat.cmMonsterMappings[0].entries.size)
        assertEquals(13, dat.cmMonsterMappings[1].entries.size)
    }

    @Test
    fun challenge_mode_binary_layout_matches_client_structures() {
        val spawnEntry = DatCmRandomSpawnEntry(
            x = 1.25f,
            y = 2.5f,
            z = 3.75f,
            angleX = 0x10203040,
            angleY = 0x11213141,
            angleZ = 0x12223242,
            unknownA9 = 0x5152,
            unknownA10 = 0x6162,
        )
        val definition = DatCmConfigPoolEntry(
            param1 = 11.25f,
            param2 = 12.5f,
            param3 = 13.75f,
            param4 = 14.25f,
            param5 = 15.5f,
            param7 = 0x1112,
            param6 = 0x2122,
            entryIndex = 0x3132,
            unknown = 0x4142,
            minChildren = 0x5152,
            maxChildren = 0x6162,
        )
        val mapping = DatCmMonsterMappingEntry(
            monsterTypeIndex = 0x11,
            definitionIndex = 0x22,
            weight = 0x33,
            unknown = 0x44,
        )
        val dat = DatFile(
            objs = emptyList(),
            npcs = emptyList(),
            events = emptyList(),
            unknowns = emptyList(),
            cmRandomSpawns = listOf(DatCmRandomSpawn(7, 0x1234, mutableListOf(spawnEntry))),
            cmConfigPool = listOf(DatCmConfigPool(7, mutableListOf(definition))),
            cmMonsterMappings = listOf(DatCmMonsterMapping(7, mutableListOf(mapping))),
        )

        val bytes = writeDat(dat)

        // Type 4 header, room table, and RandomEnemyLocation (0x1C bytes).
        assertEquals(4, bytes.getInt(0))
        assertEquals(64, bytes.getInt(4))
        assertEquals(7, bytes.getInt(8))
        assertEquals(48, bytes.getInt(12))
        assertEquals(12, bytes.getInt(16))
        assertEquals(20, bytes.getInt(20))
        assertEquals(1, bytes.getInt(24))
        assertEquals(0x1234u, bytes.getUShort(28).toUInt())
        assertEquals(1u, bytes.getUShort(30).toUInt())
        assertEquals(0, bytes.getInt(32))
        assertEquals(1.25f, bytes.getFloat(36))
        assertEquals(2.5f, bytes.getFloat(40))
        assertEquals(3.75f, bytes.getFloat(44))
        assertEquals(0x10203040, bytes.getInt(48))
        assertEquals(0x11213141, bytes.getInt(52))
        assertEquals(0x12223242, bytes.getInt(56))
        assertEquals(0x5152u, bytes.getUShort(60).toUInt())
        assertEquals(0x6162u, bytes.getUShort(62).toUInt())

        // Type 5 header, RandomEnemyDefinition (0x20 bytes), and RandomEnemyWeight (4 bytes).
        assertEquals(5, bytes.getInt(64))
        assertEquals(68, bytes.getInt(68))
        assertEquals(7, bytes.getInt(72))
        assertEquals(52, bytes.getInt(76))
        assertEquals(16, bytes.getInt(80))
        assertEquals(48, bytes.getInt(84))
        assertEquals(1, bytes.getInt(88))
        assertEquals(1, bytes.getInt(92))
        assertEquals(11.25f, bytes.getFloat(96))
        assertEquals(12.5f, bytes.getFloat(100))
        assertEquals(13.75f, bytes.getFloat(104))
        assertEquals(14.25f, bytes.getFloat(108))
        assertEquals(15.5f, bytes.getFloat(112))
        assertEquals(0x1112u, bytes.getUShort(116).toUInt())
        assertEquals(0x2122u, bytes.getUShort(118).toUInt())
        assertEquals(0x3132u, bytes.getUShort(120).toUInt())
        assertEquals(0x4142u, bytes.getUShort(122).toUInt())
        assertEquals(0x5152u, bytes.getUShort(124).toUInt())
        assertEquals(0x6162u, bytes.getUShort(126).toUInt())
        assertEquals(0x11u, bytes.getUByte(128).toUInt())
        assertEquals(0x22u, bytes.getUByte(129).toUInt())
        assertEquals(0x33u, bytes.getUByte(130).toUInt())
        assertEquals(0x44u, bytes.getUByte(131).toUInt())

        // Parsing is checked independently from the raw writer layout above.
        val reparsed = parseDat(bytes.cursor())
        val parsedSpawn = reparsed.cmRandomSpawns.single().entries.single()
        assertEquals(spawnEntry.x, parsedSpawn.x)
        assertEquals(spawnEntry.y, parsedSpawn.y)
        assertEquals(spawnEntry.z, parsedSpawn.z)
        assertEquals(spawnEntry.angleX, parsedSpawn.angleX)
        assertEquals(spawnEntry.angleY, parsedSpawn.angleY)
        assertEquals(spawnEntry.angleZ, parsedSpawn.angleZ)
        assertEquals(spawnEntry.unknownA9, parsedSpawn.unknownA9)
        assertEquals(spawnEntry.unknownA10, parsedSpawn.unknownA10)

        val parsedDefinition = reparsed.cmConfigPool.single().entries.single()
        assertEquals(definition.param1, parsedDefinition.param1)
        assertEquals(definition.param2, parsedDefinition.param2)
        assertEquals(definition.param3, parsedDefinition.param3)
        assertEquals(definition.param4, parsedDefinition.param4)
        assertEquals(definition.param5, parsedDefinition.param5)
        assertEquals(definition.param7, parsedDefinition.param7)
        assertEquals(definition.param6, parsedDefinition.param6)
        assertEquals(definition.entryIndex, parsedDefinition.entryIndex)
        assertEquals(definition.unknown, parsedDefinition.unknown)
        assertEquals(definition.minChildren, parsedDefinition.minChildren)
        assertEquals(definition.maxChildren, parsedDefinition.maxChildren)

        val parsedMapping = reparsed.cmMonsterMappings.single().entries.single()
        assertEquals(mapping.monsterTypeIndex, parsedMapping.monsterTypeIndex)
        assertEquals(mapping.definitionIndex, parsedMapping.definitionIndex)
        assertEquals(mapping.weight, parsedMapping.weight)
        assertEquals(mapping.unknown, parsedMapping.unknown)
    }

    @Test
    fun challenge_writer_sorts_lookup_tables_and_preserves_patched_location_counts() {
        fun location(x: Float) = DatCmRandomSpawnEntry(x, 0f, 0f, 0, 0, 0, 0, 0)
        fun definition(index: Int) = DatCmConfigPoolEntry(
            0f, 0f, 0f, 0f, 0f, 0, 0, index.toShort(), 0, 0, 0,
        )

        val sorted = parseDat(writeDat(DatFile(
            objs = emptyList(),
            npcs = emptyList(),
            events = emptyList(),
            unknowns = emptyList(),
            cmRandomSpawns = listOf(
                DatCmRandomSpawn(1, 9, mutableListOf(location(9f))),
                DatCmRandomSpawn(1, 2, mutableListOf(location(2f))),
            ),
            cmConfigPool = listOf(DatCmConfigPool(1, mutableListOf(
                definition(9),
                definition(2),
            ))),
            cmMonsterMappings = listOf(DatCmMonsterMapping(1, mutableListOf())),
        )).cursor())

        assertEquals(listOf(2, 9), sorted.cmRandomSpawns.map { it.roomId })
        assertEquals(listOf(2f, 9f), sorted.cmRandomSpawns.map { it.entries.single().x })
        assertEquals(
            listOf(2, 9),
            sorted.cmConfigPool.single().entries.map { it.entryIndex.toInt() and 0xFFFF },
        )

        val patchedLocations = DatFile(
            objs = emptyList(),
            npcs = emptyList(),
            events = emptyList(),
            unknowns = emptyList(),
            cmRandomSpawns = listOf(DatCmRandomSpawn(
                1,
                2,
                MutableList(33) { location(it.toFloat()) },
            )),
            cmConfigPool = emptyList(),
            cmMonsterMappings = emptyList(),
        )
        val roundTrippedPatchedLocations = parseDat(writeDat(patchedLocations).cursor())
        assertEquals(33, roundTrippedPatchedLocations.cmRandomSpawns.single().entries.size)
        assertEquals(32f, roundTrippedPatchedLocations.cmRandomSpawns.single().entries.last().x)

        val unrepresentableLocationCount = DatCmRandomSpawn(
            floorId = 1,
            roomId = 2,
            entries = MutableList(CHALLENGE_MODE_MAX_RANDOM_LOCATIONS_PER_ROOM + 1) { location(0f) },
        )
        assertFailsWith<IllegalArgumentException> {
            writeDat(DatFile(
                objs = emptyList(),
                npcs = emptyList(),
                events = emptyList(),
                unknowns = emptyList(),
                cmRandomSpawns = listOf(unrepresentableLocationCount),
            ))
        }

        fun dat(
            spawns: List<DatCmRandomSpawn> = emptyList(),
            pools: List<DatCmConfigPool> = emptyList(),
            mappings: List<DatCmMonsterMapping> = emptyList(),
        ) = DatFile(
            objs = emptyList(), npcs = emptyList(), events = emptyList(), unknowns = emptyList(),
            cmRandomSpawns = spawns, cmConfigPool = pools, cmMonsterMappings = mappings,
        )

        assertFailsWith<IllegalArgumentException> {
            writeDat(dat(spawns = listOf(DatCmRandomSpawn(1, 0x10000, mutableListOf()))))
        }
        assertFailsWith<IllegalArgumentException> {
            writeDat(dat(pools = listOf(
                DatCmConfigPool(1, mutableListOf()),
                DatCmConfigPool(1, mutableListOf()),
            )))
        }
        assertFailsWith<IllegalArgumentException> {
            writeDat(dat(mappings = listOf(
                DatCmMonsterMapping(1, mutableListOf()),
                DatCmMonsterMapping(1, mutableListOf()),
            )))
        }
        assertFailsWith<IllegalArgumentException> {
            writeDat(dat(mappings = listOf(DatCmMonsterMapping(
                1,
                mutableListOf(DatCmMonsterMappingEntry(41, 1, 1, 0)),
            ))))
        }

        val unreachableInvalidType = parseDat(writeDat(dat(
            mappings = listOf(DatCmMonsterMapping(
                1,
                mutableListOf(DatCmMonsterMappingEntry(41, 1, 0, 0)),
            )),
        )).cursor())
        assertEquals(
            41,
            unreachableInvalidType.cmMonsterMappings.single()
                .entries.single().monsterTypeIndex.toInt() and 0xFF,
        )
    }

    @Test
    fun challenge_empty_rooms_survive_write_and_parse() {
        val dat = DatFile(
            objs = emptyList(),
            npcs = emptyList(),
            events = emptyList(),
            unknowns = emptyList(),
            cmRandomSpawns = listOf(
                DatCmRandomSpawn(1, 2, mutableListOf()),
                DatCmRandomSpawn(1, 9, mutableListOf()),
            ),
            cmConfigPool = emptyList(),
            cmMonsterMappings = emptyList(),
        )

        val reparsed = parseDat(writeDat(dat).cursor())

        assertEquals(listOf(2, 9), reparsed.cmRandomSpawns.map { it.roomId })
        assertTrue(reparsed.cmRandomSpawns.all { it.entries.isEmpty() })
    }

    @Test
    fun truncated_challenge_tables_are_skipped_without_throwing() {
        fun datWithSection(type: Int, bodySize: Int, initialize: Buffer.() -> Unit): Buffer {
            val buffer = Buffer.withSize(DAT_HEADER_SIZE + bodySize + DAT_HEADER_SIZE)
            buffer.setInt(0, type)
            buffer.setInt(4, DAT_HEADER_SIZE + bodySize)
            buffer.setInt(8, 1)
            buffer.setInt(12, bodySize)
            buffer.initialize()
            return buffer
        }

        val truncatedLocations = datWithSection(4, 12) {
            setInt(16, 12) // room table offset
            setInt(20, 20) // entries offset
            setInt(24, 1) // one room, but no room-table bytes
        }
        val parsedLocations = parseDat(truncatedLocations.cursor())
        assertTrue(parsedLocations.cmRandomSpawns.isEmpty())

        val truncatedDefinitions = datWithSection(5, 16) {
            setInt(16, 16) // definitions offset
            setInt(20, 48) // weights offset
            setInt(24, 1) // one definition, but no definition bytes
            setInt(28, 0)
        }
        val parsedDefinitions = parseDat(truncatedDefinitions.cursor())
        assertTrue(parsedDefinitions.cmConfigPool.isEmpty())
        assertTrue(parsedDefinitions.cmMonsterMappings.isEmpty())
    }

    /**
     * Parse a challenge mode QST, write the DAT portion back, and verify structural equality.
     */
    @Test
    fun parse_cm_dat_and_write_dat() = testAsync {
        val qstResult = parseQstToQuest(readFile("$QUEST_RESOURCE_PREFIX/chl/ep1/1c1_e.qst"), lenient = true)
        assertTrue(qstResult is world.phantasmal.core.Success)
        val quest = qstResult.value.quest

        val origDat = DatFile(
            objs = quest.objects.map { DatEntity(it.floorId, it.data) },
            npcs = quest.npcs.map { DatEntity(it.floorId, it.data) },
            events = quest.events,
            unknowns = quest.datUnknowns,
            cmRandomSpawns = quest.challengeData.cmRandomSpawns,
            cmConfigPool = quest.challengeData.cmConfigPool,
            cmMonsterMappings = quest.challengeData.cmMonsterMappings,
        )
        val reparsed = parseDat(writeDat(origDat).cursor())

        assertEquals(origDat.objs.size, reparsed.objs.size)
        assertEquals(origDat.npcs.size, reparsed.npcs.size)
        assertEquals(origDat.events.size, reparsed.events.size)
        assertEquals(origDat.cmRandomSpawns.size, reparsed.cmRandomSpawns.size)
        assertEquals(origDat.cmConfigPool.size, reparsed.cmConfigPool.size)
        assertEquals(origDat.cmMonsterMappings.size, reparsed.cmMonsterMappings.size)
    }


    // ---- Byte-exact round trip of event sections, section layout and trailing bytes ----

    private class Le {
        val out = mutableListOf<Byte>()
        fun b(vararg v: Int) = apply { v.forEach { out.add(it.toByte()) } }
        fun s(v: Int) = b(v and 0xFF, (v shr 8) and 0xFF)
        fun i(v: Int) = b(v and 0xFF, (v shr 8) and 0xFF, (v shr 16) and 0xFF, (v ushr 24) and 0xFF)
        fun bytes(v: ByteArray) = apply { v.forEach { out.add(it) } }
        fun toByteArray() = out.toByteArray()
    }

    private fun section(type: Int, floor: Int, body: ByteArray): ByteArray =
        Le().i(type).i(16 + body.size).i(floor).i(body.size).bytes(body).toByteArray()

    /** Event entry in the evt1 layout (20 bytes). */
    private fun evt1Entry(id: Int, flags: Int, eventType: Int, room: Int, wave: Int, delay: Int, hi: Int, offset: Int) =
        Le().i(id).s(flags).s(eventType).s(room).s(wave).s(delay).s(hi).i(offset).toByteArray()

    private fun eventsSection(
        floor: Int,
        entries: List<ByteArray>,
        stream: ByteArray,
        format: Int = 0,
        gap: ByteArray = ByteArray(0),
    ): ByteArray {
        val actionsOffset = 16 + 20 * entries.size + gap.size
        val body = Le().i(actionsOffset).i(0x10).i(entries.size).i(format)
        entries.forEach { body.bytes(it) }
        body.bytes(gap)
        body.bytes(stream)
        return section(3, floor, body.toByteArray())
    }

    private val terminator = ByteArray(16)

    private fun assertRoundTrips(dat: ByteArray) {
        val written = writeDat(parseDat(Buffer.fromByteArray(dat).cursor()))
        val actual = written.cursor().byteArray(written.size)
        assertEquals(dat.toList(), actual.toList())
    }

    @Test
    fun event_actions_nop_construct_enemies_and_stop_variant_survive_round_trip() = testAsync {
        // Event 0: nop, construct_enemies, trigger_event, stop.
        // Event 1: construct_enemies_stop, which ends the stream without a 0x01 byte.
        // Event 2: stream starts with a bare nop then stop.
        val stream = Le()
            .b(0x00).b(0x09).s(3).s(2).b(0x0C).i(7).b(0x01)       // offset 0, 12 bytes
            .b(0x0D).s(4).s(5)                                      // offset 12, 5 bytes
            .b(0x00).b(0x01)                                        // offset 17, 2 bytes
            .b(0xFF)                                                // pad to 4
            .toByteArray()
        val dat = eventsSection(
            2,
            listOf(
                evt1Entry(1, 0, 1, 3, 2, 0, 0, 0),
                evt1Entry(2, 0, 1, 4, 5, 0, 0, 12),
                evt1Entry(3, 0, 1, 4, 5, 0, 0, 17),
            ),
            stream,
        ) + terminator

        val parsed = parseDat(Buffer.fromByteArray(dat).cursor())
        val actions0 = parsed.events[0].actions
        assertEquals(3, actions0.size)
        assertTrue(actions0[0] is DatEventAction.Nop)
        val enemies = actions0[1] as DatEventAction.ConstructEnemies
        assertEquals(3, enemies.room.toInt())
        assertEquals(2, enemies.waveNumber.toInt())
        assertTrue(actions0[2] is DatEventAction.TriggerEvent)
        val stop = parsed.events[1].actions.single() as DatEventAction.ConstructEnemiesStop
        assertEquals(4, stop.room.toInt())
        assertEquals(5, stop.waveNumber.toInt())

        assertRoundTrips(dat)
    }

    @Test
    fun unrecognized_event_action_is_preserved_instead_of_dropping_following_bytes() = testAsync {
        // 0x7F is not a known action. Everything from it to the end of the stream must survive.
        val stream = Le().b(0x0A).s(5).b(0x7F, 0x11, 0x22, 0x33, 0x01).b(0xFF, 0xFF, 0xFF).toByteArray()
        val dat = eventsSection(1, listOf(evt1Entry(1, 0, 1, 0, 0, 0, 0, 0)), stream) + terminator

        val parsed = parseDat(Buffer.fromByteArray(dat).cursor())
        assertTrue(parsed.events.single().actions.last() is DatEventAction.Unrecognized)

        assertRoundTrips(dat)
    }

    @Test
    fun out_of_range_stream_offset_does_not_make_unrecognized_action_overrun() = testAsync {
        // Event 2's offset 0x1000 is outside the stream; it must not become the limit of event 1.
        val stream = Le().b(0x7F, 0x01, 0x02, 0x03).toByteArray()
        val dat = eventsSection(
            1,
            listOf(
                evt1Entry(1, 0, 1, 0, 0, 0, 0, 0),
                evt1Entry(2, 0, 1, 0, 0, 0, 0, 0x1000),
            ),
            stream,
        ) + terminator

        val parsed = parseDat(Buffer.fromByteArray(dat).cursor())
        val unrecognized = parsed.events[0].actions.single() as DatEventAction.Unrecognized
        assertEquals(listOf<Byte>(0x7F, 1, 2, 3), unrecognized.bytes.toList())
        assertTrue(parsed.events[1].actions.isEmpty())
    }

    @Test
    fun operand_truncated_by_end_of_stream_region_does_not_make_dat_unreadable() = testAsync {
        // trigger_event (0x0C) needs a 4 byte operand but only 2 bytes remain; the other events
        // are cut off after 0, 1 and 0 bytes of a 2 byte operand.
        for (stream in listOf(
            Le().b(0x0C, 0x01, 0x02).toByteArray(),
            Le().b(0x09, 0x01).toByteArray(),
            Le().b(0x0A).toByteArray(),
            Le().b(0x0D, 0x01, 0x00, 0x02).toByteArray(),
        )) {
            val dat = eventsSection(1, listOf(evt1Entry(1, 0, 1, 0, 0, 0, 0, 0)), stream) + terminator
            val parsed = parseDat(Buffer.fromByteArray(dat).cursor())
            assertEquals(1, parsed.events.size)
        }
    }

    @Test
    fun event_section_format_is_written_back_when_unedited_and_when_rewritten() = testAsync {
        // Format bytes (file order) 01 02 03 00: not 0 and not the challenge mode marker.
        val format = 0x00030201
        val dat = eventsSection(
            1,
            listOf(evt1Entry(1, 0, 1, 0, 0, 0, 0, 0)),
            Le().b(0x0A).s(1).b(0x01).toByteArray(),
            format,
        ) + terminator

        assertRoundTrips(dat)

        // Editing the event forces the compact rewrite, which must keep the format too.
        val parsed = parseDat(Buffer.fromByteArray(dat).cursor())
        parsed.events.single().actions.add(DatEventAction.SetSwitchFlag(2))
        val written = writeDat(parsed)
        assertEquals(
            listOf<Byte>(1, 2, 3, 0),
            (0 until 4).map { written.getByte(16 + 12 + it) },
        )
    }

    @Test
    fun event_flags_and_event_type_are_read_and_written_back() = testAsync {
        val dat = eventsSection(
            1,
            listOf(evt1Entry(1, 0x0004, 0, 0, 0, 0, 0, 0)),
            Le().b(0x01, 0xFF, 0xFF, 0xFF).toByteArray(),
        ) + terminator

        val event = parseDat(Buffer.fromByteArray(dat).cursor()).events.single()
        assertEquals(4, event.flags.toInt())
        assertEquals(0, event.eventType.toInt())

        assertRoundTrips(dat)
    }

    @Test
    fun new_events_default_to_flags_0_and_event_type_1() = testAsync {
        val event = DatEvent(1, 0, 0, 0, mutableListOf(), 1, 0)
        assertEquals(0, event.flags.toInt())
        assertEquals(1, event.eventType.toInt())

        val bytes = writeDat(DatFile(emptyList(), emptyList(), listOf(event), emptyList()))
        // Section header (16) + events header (16) + entry: flags at +4, event_type at +6.
        assertEquals(0, bytes.getShort(16 + 16 + 4).toInt())
        assertEquals(1, bytes.getShort(16 + 16 + 6).toInt())
    }

    @Test
    fun event_action_stream_layout_is_preserved_when_unedited() = testAsync {
        // Streams are not in event order, one is shared by two events and one starts inside
        // another; padding is 0xFF.
        val stream = Le()
            .b(0x0A).s(1).b(0x01)       // offset 0
            .b(0x0B).s(2).b(0x01)       // offset 4
            .b(0x0A).s(9).b(0x01)       // offset 8
            .b(0xFF)
            .toByteArray()
        val dat = eventsSection(
            3,
            listOf(
                evt1Entry(1, 0, 1, 0, 0, 0, 0, 8),
                evt1Entry(2, 0, 1, 0, 0, 0, 0, 0),
                evt1Entry(3, 0, 1, 0, 0, 0, 0, 4),
                evt1Entry(4, 0, 1, 0, 0, 0, 0, 0),
                evt1Entry(5, 0, 1, 0, 0, 0, 0, 3),
            ),
            stream,
        ) + terminator

        assertRoundTrips(dat)
    }

    @Test
    fun editing_an_event_action_rewrites_the_stream_compactly_and_reparses() = testAsync {
        val stream = Le().b(0x0A).s(1).b(0x01).b(0x0A).s(2).b(0x01).b(0xFF).toByteArray()
        val dat = eventsSection(
            3,
            listOf(
                evt1Entry(1, 0, 1, 0, 0, 0, 0, 4),
                evt1Entry(2, 0, 1, 0, 0, 0, 0, 0),
            ),
            stream,
        ) + terminator

        val parsed = parseDat(Buffer.fromByteArray(dat).cursor())
        parsed.events[0].actions.add(DatEventAction.ConstructEnemies(5, 6))

        val reparsed = parseDat(writeDat(parsed).cursor())
        assertEquals(2, reparsed.events[0].actions.size)
        assertTrue(reparsed.events[0].actions[1] is DatEventAction.ConstructEnemies)
        assertEquals(1, reparsed.events[1].actions.size)
        assertEquals(0, reparsed.events[0].flags.toInt())
        assertEquals(1, reparsed.events[0].eventType.toInt())
        assertEquals(1, reparsed.events[0].id)
    }

    @Test
    fun last_action_stream_without_stop_byte_and_padding_round_trips_byte_exact() = testAsync {
        // N1: the stream `0A 05 00` runs to the very end of the section, no 0x01, no padding.
        val dat = eventsSection(
            1,
            listOf(evt1Entry(1, 0, 1, 0, 0, 0, 0, 0)),
            Le().b(0x0A).s(5).toByteArray(),
        ) + terminator

        assertRoundTrips(dat)
    }

    @Test
    fun event_section_with_gap_before_action_streams_keeps_format_and_bytes() = testAsync {
        // N2: 8 bytes sit between the entry table and the action streams.
        val format = 0x00030201
        val gap = byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, 0x08)
        val dat = eventsSection(
            1,
            listOf(evt1Entry(1, 0, 1, 0, 0, 0, 0, 0)),
            Le().b(0x0A).s(1).b(0x01).toByteArray(),
            format,
            gap,
        ) + terminator

        assertRoundTrips(dat)

        // When an edit forces the compact rewrite, the format bytes must still be written.
        val parsed = parseDat(Buffer.fromByteArray(dat).cursor())
        parsed.events.single().actions.add(DatEventAction.SetSwitchFlag(2))
        val written = writeDat(parsed)
        assertEquals(
            listOf<Byte>(1, 2, 3, 0),
            (0 until 4).map { written.getByte(16 + 12 + it) },
        )
        assertEquals(2, parseDat(written.cursor()).events.single().actions.size)
    }

    @Test
    fun bytes_after_construct_enemies_stop_survive_compact_rewrite() = testAsync {
        // N3: event 1's stream continues after the 0x0D action; editing event 2 forces the
        // compact rewrite and event 1's bytes must be kept in full.
        val event1 = Le().b(0x0D).s(1).s(2).b(0x0A).s(7).b(0x01).toByteArray()
        val stream = Le().bytes(event1).b(0x0A).s(3).b(0x01).b(0xFF, 0xFF, 0xFF).toByteArray()
        val dat = eventsSection(
            1,
            listOf(
                evt1Entry(1, 0, 1, 0, 0, 0, 0, 0),
                evt1Entry(2, 0, 1, 0, 0, 0, 0, event1.size),
            ),
            stream,
        ) + terminator

        assertRoundTrips(dat)

        val parsed = parseDat(Buffer.fromByteArray(dat).cursor())
        parsed.events[1].actions.add(DatEventAction.SetSwitchFlag(9))
        val written = writeDat(parsed)

        // Section header (16) + events header (16) + two 20 byte entries.
        val streamStart = 16 + 16 + 40
        assertEquals(
            event1.toList(),
            (0 until event1.size).map { written.getByte(streamStart + it) },
        )
        val reparsed = parseDat(written.cursor())
        assertEquals(2, reparsed.events[1].actions.size)
    }

    @Test
    fun encoding_moves_terminal_actions_to_the_end() = testAsync {
        // N4
        val event = DatEvent(
            1, 0, 0, 0,
            mutableListOf(
                DatEventAction.ConstructEnemiesStop(1, 2),
                DatEventAction.SetSwitchFlag(5),
            ),
            1, 0,
        )

        val reparsed = parseDat(
            writeDat(DatFile(emptyList(), emptyList(), listOf(event), emptyList())).cursor(),
        ).events.single()

        assertEquals(2, reparsed.actions.size)
        assertEquals(5, (reparsed.actions[0] as DatEventAction.SetSwitchFlag).switchFlag.toInt())
        assertTrue(reparsed.actions[1] is DatEventAction.ConstructEnemiesStop)
        // The input list is not reordered.
        assertTrue(event.actions[0] is DatEventAction.ConstructEnemiesStop)
    }

    @Test
    fun empty_sections_section_order_and_trailing_bytes_survive_round_trip() = testAsync {
        val obj = ByteArray(OBJECT_BYTE_SIZE) { (it + 1).toByte() }
        val npc = ByteArray(NPC_BYTE_SIZE) { (it + 2).toByte() }
        val dat = section(2, 4, npc) +
            section(1, 0, obj) +
            section(1, 7, ByteArray(0)) +                      // empty object section
            section(2, 7, ByteArray(0)) +                      // empty npc section
            eventsSection(13, emptyList(), ByteArray(0)) +     // empty event section
            section(1, 4, obj) +
            terminator +
            byteArrayOf(1, 2, 3, 4, 5)                         // data after the terminator

        assertRoundTrips(dat)
    }

    @Test
    fun parsed_dat_records_its_layout() = testAsync {
        val datBytes = readFile("/quests/ep1/vr/towards the future (decompressed).dat")
        val original = datBytes.byteArray(datBytes.size)
        val parsed = parseDat(Buffer.fromByteArray(original).cursor())
        assertTrue(parsed.layout != null)
        assertRoundTrips(original)
    }

    @Test
    fun negative_event_count_is_read_as_zero_events_and_written_back_unchanged() = testAsync {
        // The old parser read repeat(-1) = 0 events. The section header says actionsOffset = 16,
        // 0x10, eventCount = -1, format = 0, followed by a stray 01 FF FF FF.
        val body = Le().i(16).i(0x10).i(-1).i(0).b(0x01, 0xFF, 0xFF, 0xFF).toByteArray()
        val dat = section(3, 1, body) + terminator

        val parsed = parseDat(Buffer.fromByteArray(dat).cursor())
        assertEquals(0, parsed.events.size)

        assertRoundTrips(dat)
    }

    @Test
    fun huge_or_minimal_event_counts_do_not_make_dat_unreadable() = testAsync {
        for (count in listOf(Int.MIN_VALUE, -100, 0x7FFFFFFF, 0x0CCCCCCD)) {
            val body = Le().i(16).i(0x10).i(count).i(0).b(0x01, 0xFF, 0xFF, 0xFF).toByteArray()
            val dat = section(3, 1, body) + terminator
            // Must not throw while parsing. Writing must not throw either.
            val parsed = try {
                parseDat(Buffer.fromByteArray(dat).cursor())
            } catch (e: Throwable) {
                if (count > 0) continue // Claimed entries that aren't there: old parser threw too.
                throw e
            }
            writeDat(parsed)
        }
    }

    // ---- Repeated edit + save must not grow the file ----

    private enum class StreamEnd { StopByte, Construct0D, Unrecognized, NoTerminator }

    private fun cmEntry(id: Int, offset: Int) =
        Le().i(id).s(0).s(1).s(1).s(2).s(0).s(0).i(0x00030201).i(offset).toByteArray()

    /** A one or two event DAT; the last event's stream ends the way [end] says. */
    private fun growthDat(end: StreamEnd, challenge: Boolean, padding: Int, events: Int): ByteArray {
        val padByte = if (challenge) 0x00 else 0xFF
        val first = Le().b(0x0A).s(3).b(0x01).toByteArray()
        val last = when (end) {
            StreamEnd.StopByte -> Le().b(0x0A).s(5).b(0x01).toByteArray()
            StreamEnd.Construct0D -> Le().b(0x0D).s(1).s(2).toByteArray()
            StreamEnd.Unrecognized -> Le().b(0x7F, 0x05).toByteArray()
            StreamEnd.NoTerminator -> Le().b(0x0A).s(5).toByteArray()
        }
        val stream = (if (events == 2) first else ByteArray(0)) + last +
            ByteArray(padding) { padByte.toByte() }
        val entrySize = if (challenge) 24 else 20
        val offsets = if (events == 2) listOf(0, first.size) else listOf(0)
        val body = Le().i(16 + entrySize * events).i(0x10).i(events)
        if (challenge) body.b('e'.code, 'v'.code, 't'.code, 0x32) else body.i(0)
        offsets.forEachIndexed { i, off ->
            body.bytes(if (challenge) cmEntry(i + 1, off) else evt1Entry(i + 1, 0, 1, 1, 2, 0, 0, off))
        }
        body.bytes(stream)
        return section(3, 1, body.toByteArray()) + terminator
    }

    private fun save(dat: DatFile): ByteArray = writeDat(dat).let { it.cursor().byteArray(it.size) }

    private fun load(bytes: ByteArray): DatFile = parseDat(Buffer.fromByteArray(bytes).cursor())

    /**
     * Applies [apply] then [undo] to the DAT, saving and re-parsing after each, [rounds] times.
     * From the second round on every save must equal the same round's save before.
     */
    private fun assertEditCycleIsStable(
        label: String,
        start: ByteArray,
        rounds: Int,
        apply: (DatFile) -> Unit,
        undo: (DatFile) -> Unit,
    ) {
        var dat = load(start)
        var firstWith: List<Byte>? = null
        var firstWithout: List<Byte>? = null
        for (round in 0 until rounds) {
            apply(dat)
            val with = save(dat)
            dat = load(with)
            undo(dat)
            val without = save(dat)
            dat = load(without)

            if (round == 1) {
                firstWith = with.toList()
                firstWithout = without.toList()
            } else if (round > 1) {
                assertEquals(firstWith, with.toList(), "$label: with-edit bytes changed in round $round")
                assertEquals(
                    firstWithout, without.toList(),
                    "$label: without-edit bytes changed in round $round",
                )
            }
        }
    }

    /** An edit that adds a fresh action in front of event [index]'s actions, and its undo. */
    private fun addTo(index: Int, make: () -> DatEventAction): Pair<(DatFile) -> Unit, (DatFile) -> Unit> =
        Pair(
            { d -> d.events[index.coerceAtMost(d.events.size - 1)].actions.add(0, make()) },
            { d -> d.events[index.coerceAtMost(d.events.size - 1)].actions.removeAt(0) },
        )

    @Test
    fun repeated_edit_and_save_does_not_grow_the_event_section() = testAsync {
        withQuietDatLogging {
            var cases = 0
            for (end in StreamEnd.values()) for (challenge in listOf(false, true)) {
                for (padding in 0..7) for (events in 1..2) {
                    val start = growthDat(end, challenge, padding, events)
                    val label = "end=$end cm=$challenge pad=$padding events=$events"
                    assertRoundTrips(start) // Unedited stays byte-exact, padding included.
                    for (target in 0 until events) {
                        // add and remove a Nop
                        addTo(target) { DatEventAction.Nop() }.let { (a, u) ->
                            assertEditCycleIsStable("$label nop@$target", start, 6, a, u)
                        }
                        // add and remove a set_switch_flag
                        addTo(target) { DatEventAction.SetSwitchFlag(9) }.let { (a2, u2) ->
                            assertEditCycleIsStable("$label switch@$target", start, 6, a2, u2)
                        }
                        // change only the delay
                        assertEditCycleIsStable(
                            "$label delay@$target", start, 6,
                            { d -> d.events[target].delay = (d.events[target].delay + 1).toShort() },
                            { d -> d.events[target].delay = (d.events[target].delay - 1).toShort() },
                        )
                        cases++
                    }
                }
            }
            assertTrue(cases > 0)
        }
    }

    @Test
    fun repeated_edit_and_save_is_stable_for_every_action_type_and_stream_end() = testAsync {
        withQuietDatLogging {
            // Start streams ending in each action type, with and without a 0x01 stop byte.
            val endings = listOf(
                "nop" to Le().b(0x00),
                "construct_objects" to Le().b(0x08).s(1).s(2),
                "construct_enemies" to Le().b(0x09).s(1).s(2),
                "set_switch" to Le().b(0x0A).s(7),
                "clear_switch" to Le().b(0x0B).s(7),
                "trigger" to Le().b(0x0C).i(7),
                "enemies_stop" to Le().b(0x0D).s(1).s(2),
                "enemies_stop+tail" to Le().b(0x0D).s(1).s(2).b(0x0A).s(7).b(0x01),
                "unrecognized" to Le().b(0x7F, 0x05),
                "unrecognized+tail" to Le().b(0x7F, 0x05, 0x01),
                "ff" to Le().b(0xFF),
            )
            val adds = listOf<() -> DatEventAction>(
                { DatEventAction.Nop() },
                { DatEventAction.ConstructObjects(3, 4) },
                { DatEventAction.ConstructEnemies(3, 4) },
                { DatEventAction.SetSwitchFlag(9) },
                { DatEventAction.ClearSwitchFlag(9) },
                { DatEventAction.TriggerEvent(5) },
            )
            for (challenge in listOf(false, true)) for ((name, ending) in endings) {
                for (stop in listOf(false, true)) for (padding in listOf(0, 1, 3)) {
                    val padByte = if (challenge) 0x00 else 0xFF
                    val stream = ending.toByteArray() + (if (stop) byteArrayOf(1) else ByteArray(0)) +
                        ByteArray(padding) { padByte.toByte() }
                    val entrySize = if (challenge) 24 else 20
                    val body = Le().i(16 + entrySize).i(0x10).i(1)
                    if (challenge) body.b('e'.code, 'v'.code, 't'.code, 0x32) else body.i(0)
                    body.bytes(if (challenge) cmEntry(1, 0) else evt1Entry(1, 0, 1, 1, 2, 0, 0, 0))
                    body.bytes(stream)
                    val start = section(3, 1, body.toByteArray()) + terminator
                    assertRoundTrips(start)
                    for ((i, make) in adds.withIndex()) {
                        val (a, u) = addTo(0, make)
                        assertEditCycleIsStable("cm=$challenge $name stop=$stop pad=$padding add#$i", start, 6, a, u)
                    }
                }
            }
        }
    }
}

internal expect fun withQuietDatLogging(block: () -> Unit)
