package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.compression.prs.prsCompress
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.test.LibTestSuite
import world.phantasmal.psolib.test.assertDeepEquals
import world.phantasmal.psolib.test.readFile
import world.phantasmal.psolib.test.testWithQeditBbQuests
import world.phantasmal.psolib.test.testWithTetheallaQuests
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import world.phantasmal.core.Success

class QstTests : LibTestSuite {
    @Test
    fun qst_container_breaks_equal_script_scores_without_changing_loose_detection() {
        val bin = writeBin(BinFile(
            format = BinFormat.DC_GC, questId = 1, language = 1,
            questName = "Tie", shortDescription = "", longDescription = "",
            bytecode = Buffer.fromByteArray(byteArrayOf()),
            labelOffsets = intArrayOf(), shopItems = UIntArray(0),
        ))
        val dat = writeDat(DatFile(mutableListOf(), mutableListOf(), emptyList(), emptyList()))
        val loose = parseBinDatToQuestAutoDetect(bin.cursor(), dat.cursor()).unwrap()
        assertEquals(Version.GC_V3, loose.quest.version)
        val files = listOf(
            QstContainedFile(1, "tie.bin", "Tie", prsCompress(bin.cursor()).buffer()),
            QstContainedFile(1, "tie.dat", "Tie", prsCompress(dat.cursor()).buffer()),
        )
        val qst = writeQst(QstContent(Version.DC_V2, true, files))
        assertEquals(Version.DC_V2, parseQstToQuest(qst.cursor()).unwrap().quest.version)
    }

    @Test
    fun qst_container_does_not_override_a_better_script_score() {
        val bin = writeBin(BinFile(
            format = BinFormat.DC_GC, questId = 1, language = 1,
            questName = "Score", shortDescription = "", longDescription = "",
            bytecode = Buffer.fromByteArray(byteArrayOf(0x49)),
            labelOffsets = intArrayOf(0), shopItems = UIntArray(0),
        ))
        val dat = writeDat(DatFile(mutableListOf(), mutableListOf(), emptyList(), emptyList()))
        assertEquals(Version.DC_V2, parseBinDatToQuestAutoDetect(bin.cursor(), dat.cursor()).unwrap().quest.version)
        val files = listOf(
            QstContainedFile(1, "score.bin", "Score", prsCompress(bin.cursor()).buffer()),
            QstContainedFile(1, "score.dat", "Score", prsCompress(dat.cursor()).buffer()),
        )
        assertEquals(Version.DC_V2, parseQstToQuest(
            writeQst(QstContent(Version.GC_V3, true, files)).cursor(),
        ).unwrap().quest.version)
    }

    @Test
    fun parse_a_GC_quest() = testAsync {
        val cursor = readFile("/quests/ep1/recovery/lost heat sword (gc).qst")
        val qst = parseQst(cursor).unwrap()

        assertEquals(Version.GC_V3, qst.version)
        assertTrue(qst.online)
        assertEquals(2, qst.files.size)
        assertEquals(58, qst.files[0].id)
        assertEquals("quest58.bin", qst.files[0].filename)
        assertEquals("PSO/Lost HEAT SWORD", qst.files[0].questName)
        assertEquals(58, qst.files[1].id)
        assertEquals("quest58.dat", qst.files[1].filename)
        assertEquals("PSO/Lost HEAT SWORD", qst.files[1].questName)
    }

    /**
     * Parse a file, convert the resulting structure to QST again and check whether the end result
     * is byte-for-byte equal to the original.
     */
    @Test
    fun parseQst_and_writeQst_with_all_tethealla_quests() = testAsync {
        testWithTetheallaQuests { path, _ ->
            if (EXCLUDED.any { it in path }) return@testWithTetheallaQuests

            try {
                val origQst = readFile(path)
                val parsedQst = parseQst(origQst).unwrap()
                val newQst = writeQst(parsedQst)
                origQst.seekStart(0)

                assertDeepEquals(origQst, newQst.cursor())
            } catch (e: Throwable) {
                throw Exception("""Failed for "$path": ${e.message}""", e)
            }
        }
    }

    /**
     * Byte-for-byte parseQst -> writeQst round-trip across the qedit Wiki BB
     * corpus (145 quests). Mirrors the Tethealla sweep above.
     */
    @Test
    fun parseQst_and_writeQst_with_all_qedit_bb_quests() = testAsync {
        testWithQeditBbQuests { path, _ ->
            if (QEDIT_EXCLUDED.any { it in path }) return@testWithQeditBbQuests

            try {
                val origQst = readFile(path)
                val parsedQst = parseQst(origQst).unwrap()
                val newQst = writeQst(parsedQst)
                origQst.seekStart(0)

                assertDeepEquals(origQst, newQst.cursor())
            } catch (e: Throwable) {
                throw Exception("""Failed for "$path": ${e.message}""", e)
            }
        }
    }

    @Test
    fun download_cipher_matches_known_gc_payload() {
        val encrypted = Buffer.fromByteArray(byteArrayOf(0x97.toByte(), 0x8d.toByte(), 0xfa.toByte(), 0xf7.toByte(), 0x7a, 0xba.toByte(), 0xf8.toByte(), 0x43))
        cryptDlq(encrypted, 0x4ebffe83)
        assertDeepEquals(Buffer.fromByteArray(byteArrayOf(0x3f, 0xd4.toByte(), 0x01, 0x00, 0x00, 0xec.toByte(), 0x06, 0x0c)), encrypted)
    }

    @Test
    fun written_chunks_have_transfer_command_headers() {
        val data = Buffer.fromByteArray(byteArrayOf(1, 2, 3))
        for (version in Version.entries) {
            for (online in listOf(true, false)) {
                val qst = writeQst(QstContent(version, online, listOf(
                    QstContainedFile(1, "quest.dat", "Quest", data),
                    QstContainedFile(1, "quest.bin", "Quest", data),
                )))
                val offset = if (version == Version.BB_V4) 2 * 88 else 2 * 60
                val command = if (online) 0x13 else 0xA7
                if (version == Version.BB_V4) {
                    assertEquals(0x041C, qst.getUShort(offset).toInt())
                    assertEquals(command, qst.getUShort(offset + 2).toInt())
                } else if (version == Version.PC_NTE || version == Version.PC_V2) {
                    assertEquals(0x0418, qst.getUShort(offset).toInt())
                    assertEquals(command, qst.getUByte(offset + 2).toInt())
                } else {
                    assertEquals(command, qst.getUByte(offset).toInt())
                    assertEquals(0x0418, qst.getUShort(offset + 2).toInt())
                }
            }
        }
    }

    @Test
    fun exact_multiple_payloads_get_a_short_terminal_chunk_without_changing_source() {
        val data = Buffer.fromByteArray(ByteArray(1024) { it.toByte() })
        for (version in listOf(Version.DC_V2, Version.GC_V3, Version.PC_V2, Version.BB_V4)) {
            for (online in listOf(true, false)) {
                val qst = writeQst(QstContent(version, online, listOf(
                    QstContainedFile(1, "quest.bin", "Quest", data),
                    QstContainedFile(1, "quest.dat", "Quest", data),
                ), terminalChunkForExactMultiple = true))
                val headerSize = if (version == Version.BB_V4) 88 else 60
                val chunkSize = if (version == Version.BB_V4) 1056 else 1048
                val firstChunk = headerSize * 2
                assertEquals(firstChunk + chunkSize * 4, qst.size)
                assertEquals(1025, qst.getInt(if (version == Version.BB_V4) 60 else 56))
                val terminalSizeOffset = firstChunk + chunkSize * 2 +
                    if (version == Version.BB_V4) 1048 else 1044
                assertEquals(1, qst.getInt(terminalSizeOffset))
                assertEquals(0, qst.getUByte(firstChunk + chunkSize * 2 +
                    if (version == Version.BB_V4) 24 else 20).toInt())
                assertEquals(1024, data.size)
                val parsedResult = parseQst(qst.cursor())
                assertTrue(parsedResult is Success, "${version}/${online}: ${parsedResult.problems}")
                val parsed = parsedResult.value
                assertEquals(1025, parsed.files.first().data.size)
            }
        }
    }

    @Test
    fun raw_online_payloads_keep_exact_file_bytes_across_two_cycles() {
        for (size in listOf(1024, 1025)) {
            val bin = Buffer.fromByteArray(ByteArray(size) { (it * 37).toByte() })
            val dat = Buffer.withSize(size)
            // A valid DAT terminator followed by genuine trailer data; the last zero
            // in the 1025-byte case is part of the file, not a transfer sentinel.
            dat.setByte(size - 1, 0)
            val original = listOf(
                QstContainedFile(1, "quest.bin", "Quest", bin),
                QstContainedFile(1, "quest.dat", "Quest", dat),
            )
            var qst = writeQst(QstContent(Version.GC_V3, true, original))
            repeat(2) {
                val parsed = parseQst(qst.cursor()).unwrap()
                assertDeepEquals(bin, parsed.files.first { it.filename.endsWith(".bin") }.data)
                assertDeepEquals(dat, parsed.files.first { it.filename.endsWith(".dat") }.data)
                qst = writeQst(parsed)
            }
        }
    }

    @Test
    fun uncompressed_online_bin_and_dat_survive_two_quest_save_cycles() = testAsync {
        val source = parseQst(readFile("/quests/ep1/recovery/lost heat sword (gc).qst")).unwrap()
        val rawFiles = source.files.map { file ->
            val decoded = decodeQstFile(file, true).unwrap()
            val size = ((decoded.size + 1023) / 1024) * 1024
            val padded = Buffer.withSize(size)
            decoded.copyInto(padded)
            QstContainedFile(file.id, file.filename, file.questName, padded)
        }
        var qst = writeQst(QstContent(source.version, true, rawFiles))
        repeat(2) {
            val quest = parseQstToQuest(qst.cursor()).unwrap().quest
            qst = writeQuestToQst(quest, "raw.qst", source.version, online = true, compressed = false)
            val saved = parseQst(qst.cursor()).unwrap()
            for (file in rawFiles) {
                assertDeepEquals(file.data, saved.files.first { it.filename == file.filename }.data)
            }
        }
    }

    @Test
    fun terminal_transfer_byte_is_ignored_by_online_and_download_prs_decoders() {
        val random = ByteArray(1400)
        var state = 0x12345678
        for (i in random.indices) {
            state = state xor (state shl 13)
            state = state xor (state ushr 17)
            state = state xor (state shl 5)
            random[i] = state.toByte()
        }
        val bin = writeBin(BinFile(
            format = BinFormat.DC_GC, questId = 1, language = 1,
            questName = "Boundary", shortDescription = "", longDescription = "",
            bytecode = Buffer.fromByteArray(byteArrayOf(0x49)),
            labelOffsets = intArrayOf(0), shopItems = UIntArray(0),
        ))
        val dat = writeDat(DatFile(emptyList(), emptyList(), emptyList(), emptyList()))
        for (online in listOf(true, false)) {
            val files = listOf(bin to "quest.bin", dat to "quest.dat").map { (base, filename) ->
                val matching = (base.size..1400).firstNotNullOfOrNull { size ->
                    val bytes = random.copyOf(size)
                    base.cursor().byteArray(base.size).copyInto(bytes)
                    val original = Buffer.fromByteArray(bytes)
                    val encoded = if (online) prsCompress(original.cursor()).buffer() else encodeQstDownload(original, 123)
                    if (encoded.size == 1024) original to encoded else null
                }
                assertTrue(matching != null, "No genuine 1024-byte ${if (online) "PRS" else "DLQ"} $filename payload")
                filename to matching
            }
            val parsed = parseQst(writeQst(QstContent(Version.GC_V3, online,
                files.map { (filename, pair) -> QstContainedFile(1, filename, "Quest", pair.second) },
                terminalChunkForExactMultiple = true)).cursor()).unwrap()
            for ((filename, pair) in files) {
                val file = parsed.files.first { it.filename == filename }
                assertEquals(1025, file.data.size)
                assertDeepEquals(pair.first, decodeQstFile(file, online).unwrap())
            }
        }
    }

    @Test
    fun chunk_command_and_length_are_checked_with_lenient_warnings() {
        val data = Buffer.fromByteArray(byteArrayOf(1, 2, 3))
        for (version in listOf(Version.GC_V3, Version.PC_V2, Version.BB_V4)) {
            for (online in listOf(true, false)) {
                val files = listOf(QstContainedFile(1, "quest.bin", "Quest", data),
                    QstContainedFile(1, "quest.dat", "Quest", data))
                val offset = if (version == Version.BB_V4) 176 else 120
                val commandOffset = offset + if (version == Version.PC_V2 || version == Version.BB_V4) 2 else 0
                val lengthOffset = offset + if (version == Version.GC_V3) 2 else 0
                val badCommand = writeQst(QstContent(version, online, files))
                badCommand.setByte(commandOffset, if (online) 0xA7.toByte() else 0x13)
                assertFalse(parseQst(badCommand.cursor()) is Success)
                val lenientCommand = parseQst(badCommand.cursor(), lenient = true)
                assertTrue(lenientCommand is Success, "${version}/${online}: ${lenientCommand.problems}")
                badCommand.setByte(commandOffset, 0)
                assertFalse(parseQst(badCommand.cursor()) is Success)
                val badLength = writeQst(QstContent(version, online, files))
                badLength.setShort(lengthOffset, 0)
                assertFalse(parseQst(badLength.cursor()) is Success)
                assertTrue(parseQst(badLength.cursor(), lenient = true) is Success)
            }
        }
        val bb = writeQst(QstContent(Version.BB_V4, true, listOf(
            QstContainedFile(1, "quest.bin", "Quest", data), QstContainedFile(1, "quest.dat", "Quest", data))))
        bb.setShort(176, 0x0420)
        val accepted = parseQst(bb.cursor())
        assertTrue(accepted is Success)
        assertTrue(accepted.problems.isNotEmpty())
        bb.setShort(176, 0x0418)
        assertFalse(parseQst(bb.cursor()) is Success)
    }

    @Test
    fun high_level_lenient_mode_reaches_chunk_validation() = testAsync {
        val original = readFile("/quests/ep1/recovery/lost heat sword (gc).qst")
        val bytes = original.byteArray(original.size)
        bytes[120] = 0
        val corrupted = Buffer.fromByteArray(bytes)
        assertFalse(parseQstToQuest(corrupted.cursor()) is Success)
        assertTrue(parseQstToQuest(corrupted.cursor(), lenient = true) is Success)
    }

    @Test
    fun pc_download_and_xbox_headers_preserve_metadata() {
        val data = Buffer.fromByteArray(byteArrayOf(1, 2, 3))
        val fields = QstXboxFields("quest_e.bin", 123, 456)
        for (xbox in listOf(false, true)) {
            val version = if (xbox) Version.GC_V3 else Version.PC_V2
            val files = listOf(
                QstContainedFile(4, "quest.bin", "Quest", data, if (xbox) fields else null),
                QstContainedFile(4, "quest.dat", "Quest", data, if (xbox) fields else null),
            )
            val parsed = parseQst(writeQst(QstContent(version, false, files, xbox)).cursor()).unwrap()
            assertEquals(version, parsed.version)
            assertFalse(parsed.online)
            assertEquals(xbox, parsed.xbox)
            assertEquals(if (xbox) fields else null, parsed.files.first().xboxFields)
        }
    }

    @Test
    fun download_payload_checks_length_and_keeps_seed() {
        val original = Buffer.fromByteArray(ByteArray(128) { it.toByte() })
        val encoded = encodeQstDownload(original, 0x12345678)
        val file = QstContainedFile(1, "a.bin", "A", encoded)
        assertEquals(0x12345678, QstContent(Version.GC_V3, false, listOf(file)).metadata.binSeed)
        assertDeepEquals(original, decodeQstFile(file, false).unwrap())
        encoded.setInt(0, original.size + 1)
        assertFalse(decodeQstFile(file, false) is Success)
    }

    @Test
    fun parse_download_quest_to_quest() = testAsync {
        val online = parseQst(readFile("/quests/ep1/recovery/lost heat sword (gc).qst")).unwrap()
        val files = online.files.mapIndexed { index, file ->
            val decoded = decodeQstFile(file, true).unwrap()
            QstContainedFile(file.id, file.filename, file.questName, encodeQstDownload(decoded, index + 123))
        }
        val download = writeQst(QstContent(online.version, false, files))
        val quest = parseQstToQuest(download.cursor()).unwrap().quest
        assertFalse(quest.qstMetadata!!.online)
        assertEquals(123, quest.qstMetadata!!.binSeed)
        assertEquals(124, quest.qstMetadata!!.datSeed)

        val saved = parseQst(writeQuestToQst(quest, "renamed.qst", quest.version, online = true).cursor()).unwrap()
        assertFalse(saved.online)
        assertEquals(123, saved.metadata.binSeed)
        assertEquals(124, saved.metadata.datSeed)
        assertEquals(files.map { it.filename }.toSet(), saved.files.map { it.filename }.toSet())

        val xboxFiles = files.map { file ->
            QstContainedFile(file.id, file.filename, file.questName, file.data,
                QstXboxFields("x_${file.filename}", 0x1234, 0x5678))
        }
        val xboxQuest = parseQstToQuest(writeQst(QstContent(Version.GC_V3, false, xboxFiles, xbox = true)).cursor()).unwrap().quest
        val savedXbox = parseQst(writeQuestToQst(xboxQuest, "renamed.qst", xboxQuest.version, online = true).cursor()).unwrap()
        assertTrue(savedXbox.xbox)
        assertFalse(savedXbox.online)
        assertEquals(
            xboxFiles.associate { it.filename to it.xboxFields },
            savedXbox.files.associate { it.filename to it.xboxFields },
        )
    }

    @Test
    fun cross_version_write_discards_source_container_metadata() = testAsync {
        val original = parseQst(readFile("/quests/ep1/recovery/lost heat sword (gc).qst")).unwrap()
        val xboxFiles = original.files.map { file ->
            QstContainedFile(file.id, file.filename, file.questName, file.data,
                QstXboxFields("x_${file.filename}", 0x1234, 0x5678))
        }
        val xboxQuest = parseQstToQuest(writeQst(QstContent(Version.GC_V3, true, xboxFiles, xbox = true)).cursor()).unwrap().quest
        val bb = parseQst(writeQuestToQst(xboxQuest, "converted.qst", Version.BB_V4, online = true).cursor()).unwrap()
        assertEquals(Version.BB_V4, bb.version)
        assertTrue(bb.online)
        assertFalse(bb.xbox)
        assertEquals(setOf("converted.bin", "converted.dat"), bb.files.map { it.filename }.toSet())

        val downloadFiles = original.files.mapIndexed { index, file ->
            QstContainedFile(file.id, file.filename, file.questName,
                encodeQstDownload(decodeQstFile(file, true).unwrap(), index + 123))
        }
        val downloadQuest = parseQstToQuest(writeQst(QstContent(Version.GC_V3, false, downloadFiles)).cursor()).unwrap().quest
        val online = parseQst(writeQuestToQst(downloadQuest, "converted.qst", Version.PC_V2, online = true).cursor()).unwrap()
        assertEquals(Version.PC_V2, online.version)
        assertTrue(online.online)
        assertEquals(setOf("converted.bin", "converted.dat"), online.files.map { it.filename }.toSet())
    }

    @Test
    fun dc_download_keeps_metadata_when_script_autodetects_as_gc() = testAsync {
        val gc = parseQst(readFile("/quests/ep1/recovery/lost heat sword (gc).qst")).unwrap()
        val files = gc.files.mapIndexed { index, file ->
            QstContainedFile(file.id, "source.${file.filename.substringAfterLast('.')}",
                file.questName, encodeQstDownload(decodeQstFile(file, true).unwrap(), 123 + index))
        }
        val loaded = parseQstToQuest(writeQst(QstContent(Version.DC_V2, false, files)).cursor()).unwrap()
        assertEquals(Version.DC_V2, loaded.version)
        assertEquals(Version.GC_V3, loaded.quest.version)

        val same = parseQst(writeQuestToQst(loaded.quest, "changed.qst", loaded.version, true).cursor()).unwrap()
        assertFalse(same.online)
        assertEquals(files.map { it.filename }.toSet(), same.files.map { it.filename }.toSet())
        assertEquals(setOf(123, 124), setOf(same.metadata.binSeed, same.metadata.datSeed))

        val different = parseQst(writeQuestToQst(loaded.quest, "changed.qst", Version.GC_V3, true).cursor()).unwrap()
        assertTrue(different.online)
        assertEquals(setOf("changed.bin", "changed.dat"), different.files.map { it.filename }.toSet())
    }

    @Test
    fun high_level_write_preserves_each_raw_header_string_only_while_visible_value_matches() = testAsync {
        val original = parseQst(readFile("/quests/ep1/recovery/lost heat sword (gc).qst")).unwrap()
        val quest = parseQstToQuest(readFile("/quests/ep1/recovery/lost heat sword (gc).qst")).unwrap().quest
        val files = original.files.map { file ->
            QstContainedFile(file.id, file.filename, quest.name, file.data,
                QstXboxFields("x_${file.filename}", 123, 456))
        }
        val bytes = writeQst(QstContent(Version.GC_V3, true, files, xbox = true)).cursor().let { it.byteArray(it.size) }
        // Different hidden bytes in each header expose BIN/DAT string crossover.
        for (index in 0..1) {
            val start = index * 84
            bytes[start + 4 + quest.name.length + 1] = ('A'.code + index).toByte()
            bytes[start + 40 + files[index].filename.length + 1] = ('C'.code + index).toByte()
            bytes[start + 60 + files[index].xboxFields!!.filename.length + 1] = ('E'.code + index).toByte()
        }
        val loaded = parseQstToQuest(Buffer.fromByteArray(bytes).cursor()).unwrap().quest
        val saved = parseQst(writeQuestToQst(loaded, "ignored.qst", Version.GC_V3, true).cursor()).unwrap()
        for (index in 0..1) {
            val file = saved.files.first { it.filename == files[index].filename }
            assertEquals(('A'.code + index).toChar(), file.rawQuestName!![quest.name.length + 1])
            assertEquals(('C'.code + index).toChar(), file.rawHeaderFilename!![file.filename.length + 1])
            assertEquals(('E'.code + index).toChar(), file.xboxFields!!.rawFilename!![file.xboxFields.filename.length + 1])
        }

        loaded.name = "New name"
        val changed = parseQst(writeQuestToQst(loaded, "ignored.qst", Version.GC_V3, true).cursor()).unwrap()
        for (file in changed.files) {
            assertEquals("New name", file.questName)
            assertEquals(null, file.rawQuestName)
        }
    }

    @Test
    fun changed_visible_header_strings_write_canonical_bytes_on_both_paths() = testAsync {
        val data = Buffer.fromByteArray(byteArrayOf(1, 2, 3))
        val files = listOf("old.bin", "old.dat").map { name ->
            QstContainedFile(4, name, "Quest", data, QstXboxFields("old_$name", 123, 456))
        }
        val original = parseQst(writeQst(QstContent(Version.GC_V3, true, files, xbox = true)).cursor()).unwrap()
        val hidden = original.files.mapIndexed { index, file ->
            QstContainedFile(file.id, file.filename, file.questName, file.data,
                file.xboxFields!!.copy(rawFilename = "old_${file.filename}\u0000X$index"),
                rawHeaderFilename = "${file.filename}\u0000Y$index",
                rawQuestName = "Quest\u0000Z$index")
        }
        for ((newName, newBase, newExtended) in listOf(
            Triple("Q", "o", "o"),
            Triple("Quest longer", "oldlong", "old_longer"),
            Triple("Quesx", "olx", "old_olx"),
        )) {
            val changed = hidden.map { file ->
                val extension = file.filename.substringAfterLast('.')
                QstContainedFile(file.id, "$newBase.$extension", newName, file.data,
                    file.xboxFields!!.copy(filename = "$newExtended.$extension"),
                    file.rawHeaderFilename, file.rawQuestName)
            }
            val low = parseQst(writeQst(QstContent(Version.GC_V3, true, changed, xbox = true)).cursor()).unwrap()
            for (file in low.files) {
                assertEquals(newName, file.questName)
                assertEquals(null, file.rawQuestName)
                assertEquals(null, file.rawHeaderFilename)
                assertEquals(null, file.xboxFields!!.rawFilename)
            }
        }

        val source = parseQstToQuest(readFile("/quests/ep1/recovery/lost heat sword (gc).qst")).unwrap().quest
        val metadata = source.qstMetadata!!
        for ((name, base, extended) in listOf(
            Triple("Q", "q", "q"),
            Triple("Quest much longer", "longname", "longextended"),
            Triple("Quesx", "quesx", "quesx"),
        )) {
            source.name = name
            val edited = metadata.copy(
                binFilename = "$base.bin", datFilename = "$base.dat",
                binRawHeaderFilename = "${metadata.binFilename}\u0000B",
                datRawHeaderFilename = "${metadata.datFilename}\u0000D",
                binRawQuestName = "${metadata.binFilename}\u0000B",
                datRawQuestName = "${metadata.datFilename}\u0000D",
                xbox = true,
                binXbox = QstXboxFields("$extended.bin", 1, 2, "old.bin\u0000B"),
                datXbox = QstXboxFields("$extended.dat", 3, 4, "old.dat\u0000D"),
            )
            val high = parseQst(writeQuestToQst(source, "ignored.qst", Version.GC_V3, true, metadata = edited).cursor()).unwrap()
            for (file in high.files) {
                assertEquals(name, file.questName)
                assertEquals(null, file.rawQuestName)
                assertEquals(null, file.rawHeaderFilename)
                assertEquals(null, file.xboxFields!!.rawFilename)
            }
        }
    }

    @Test
    fun header_strings_preserve_bytes_after_nul() {
        val data = Buffer.fromByteArray(byteArrayOf(1, 2, 3))
        for (version in listOf(Version.DC_V2, Version.GC_V3, Version.PC_V2, Version.BB_V4)) {
            val xboxOptions = if (version == Version.GC_V3) listOf(false, true) else listOf(false)
            for (xbox in xboxOptions) {
                val files = listOf(
                    QstContainedFile(4, "quest.bin", "Quest", data, if (xbox) QstXboxFields("quest.bin", 123, 456) else null),
                    QstContainedFile(4, "quest.dat", "Quest", data, if (xbox) QstXboxFields("quest.dat", 123, 456) else null),
                )
                val bytes = writeQst(QstContent(version, true, files, xbox)).cursor().let { it.byteArray(it.size) }
                val nameOffset = if (version == Version.BB_V4) 64 else 4
                val filenameOffset = when (version) {
                    Version.DC_V2 -> 39
                    Version.BB_V4 -> 44
                    else -> 40
                }
                bytes[nameOffset + 6] = 'N'.code.toByte()
                bytes[filenameOffset + 10] = 'F'.code.toByte()
                if (xbox) bytes[60 + 10] = 'X'.code.toByte()
                val parsed = parseQst(Buffer.fromByteArray(bytes).cursor()).unwrap()
                val written = writeQst(parsed).cursor().let { it.byteArray(it.size) }
                assertTrue(bytes.contentEquals(written), "$version xbox=$xbox lost header bytes")
            }
        }
    }

    @Test
    fun xbox_extended_filename_survives_high_level_write() = testAsync {
        val original = parseQst(readFile("/quests/ep1/recovery/lost heat sword (gc).qst")).unwrap()
        val files = original.files.map { file ->
            QstContainedFile(file.id, file.filename, file.questName, file.data,
                QstXboxFields(file.filename, 123, 456))
        }
        val bytes = writeQst(QstContent(Version.GC_V3, true, files, xbox = true)).cursor().let { it.byteArray(it.size) }
        bytes[60 + 12] = 'X'.code.toByte()
        val quest = parseQstToQuest(Buffer.fromByteArray(bytes).cursor()).unwrap().quest
        val saved = writeQuestToQst(quest, "renamed.qst", Version.GC_V3, online = true)
        val savedBin = parseQst(saved.cursor()).unwrap().files.first { it.filename.endsWith(".bin") }
        assertEquals('X', savedBin.xboxFields!!.rawFilename!![12])
    }

    companion object {
        // TODO: Figure out why we can't round-trip these quests.
        private val EXCLUDED = listOf(
            "/ep2/shop/gallon.qst",
            "/solo/ep1/04 the value of money.qst", // Skip because it contains every chunk twice.
            "/lost havoc vulcan.qst",
            ".raw",
            // Side fixtures sourced from D:/PSO/Quests (replacing earlier broken
            // Tethealla snapshots). Both EN and JP variants — byte round-trip
            // doesn't survive shift-jis padding / chunk alignment in these
            // packagings (IR round-trip in QuestTests still covers them).
            "/solo/ep1/side/central dome fire swirl.qst",
            "/solo/ep1/side/gallon's plan.qst",
            "/solo/ep1/side/good luck!.qst",
            // The 3 surviving Tethealla princ quests after migration to gov/lab dirs.
            // The QST byte round-trip never worked for the princ corpus (was excluded as
            // "/princ/ep1/" + "/princ/ep4/" before the dir-flatten); the IR round-trip
            // in QuestTests does cover them.
            "/ep1/gov/4-3 hero & daughter.qst",
            "/ep2/lab/8-2 desire's end.qst",
            "/ep4/gov/9-3 reality & truth.qst",
        )

        // Populated lazily as the qedit sweep surfaces structural issues.
        private val QEDIT_EXCLUDED = listOf<String>()
    }
}
