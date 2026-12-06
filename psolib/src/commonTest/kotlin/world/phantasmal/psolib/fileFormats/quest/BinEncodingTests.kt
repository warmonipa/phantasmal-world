package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.core.Success
import world.phantasmal.psolib.asm.BytecodeIr
import world.phantasmal.psolib.asm.BytecodeStringEncoding
import world.phantasmal.psolib.asm.Instruction
import world.phantasmal.psolib.asm.IntArg
import world.phantasmal.psolib.asm.OP_NPC_ACTION_STRING
import world.phantasmal.psolib.asm.InstructionSegment
import world.phantasmal.psolib.asm.OP_RET
import world.phantasmal.psolib.asm.SegmentSrcLoc
import world.phantasmal.psolib.asm.StringSegment
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.test.LibTestSuite
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Text encodings and edits of parsed BINs (layout is only reused for unchanged values). */
class BinEncodingTests : LibTestSuite {
    private fun bytes(b: Buffer): ByteArray = b.cursor().byteArray(b.size)

    /** A GC V3 quest with language 0 whose texts are Latin-1 (accents), like translated quests. */
    private fun latin1Language0Quest(
        name: String = "Caf\u00e9",
        text: String = "Caf\u00e9 \u00e0 bient\u00f4t",
    ): Pair<ByteArray, ByteArray> {
        val ir = BytecodeIr(
            listOf(
                InstructionSegment(
                    mutableListOf(0),
                    mutableListOf(
                        Instruction(OP_NPC_ACTION_STRING, listOf(IntArg(0), IntArg(1), IntArg(1)), true, null),
                        Instruction(OP_RET, emptyList(), true, null),
                    ),
                    SegmentSrcLoc(),
                ),
                StringSegment(mutableListOf(1), text, null, SegmentSrcLoc()),
            )
        )
        val (bytecode, labels) = writeBytecode(ir, BytecodeStringEncoding.ASCII, Version.GC_V3)
        val bin = writeBin(
            BinFile(
                BinFormat.DC_GC, 5, 0, name, "Le café", "À bientôt", bytecode,
                labels, UIntArray(0), shiftJis = false,
            )
        )
        val dat = writeDat(DatFile(emptyList(), emptyList(), emptyList(), emptyList()))
        return Pair(bytes(bin), bytes(dat))
    }

    private fun parse(bin: ByteArray, dat: ByteArray): Quest {
        val result = parseBinDatToQuestAutoDetect(
            Buffer.fromByteArray(bin).cursor(),
            Buffer.fromByteArray(dat).cursor(),
            version = Version.GC_V3,
        )
        assertTrue(result is Success, result.problems.toString())
        return result.value.quest
    }

    @Test
    fun latin1_quest_with_language_0_is_not_read_as_shift_jis() {
        val (bin, dat) = latin1Language0Quest()
        val quest = parse(bin, dat)

        assertFalse(quest.shiftJis)
        assertEquals("Café", quest.name)
        val segment = quest.bytecodeIr.segments.filterIsInstance<StringSegment>().single()
        assertEquals("Café à bientôt", segment.value)
    }

    @Test
    fun editing_a_latin1_description_keeps_accents_and_untouched_strings() {
        val (bin, dat) = latin1Language0Quest()
        val quest = parse(bin, dat)
        quest.longDescription = "Déjà vu été"

        val written = bytes(writeQuestToBinDat(quest, Version.GC_V3).first)
        val again = parse(written, dat)

        assertEquals("Déjà vu été", again.longDescription)
        assertEquals("Café", again.name)
        assertEquals("Le café", again.shortDescription)
        assertEquals(
            "Café à bientôt",
            again.bytecodeIr.segments.filterIsInstance<StringSegment>().single().value,
        )
    }

    @Test
    fun editing_the_bytecode_of_a_latin1_quest_keeps_its_strings() {
        val (bin, dat) = latin1Language0Quest()
        val quest = parse(bin, dat)
        val ret = quest.bytecodeIr.segments.filterIsInstance<InstructionSegment>().single()
        ret.instructions.add(Instruction(OP_RET, emptyList(), true, null))

        val again = parse(bytes(writeQuestToBinDat(quest, Version.GC_V3).first), dat)
        assertEquals(
            "Café à bientôt",
            again.bytecodeIr.segments.filterIsInstance<StringSegment>().single().value,
        )
    }

    @Test
    fun a_japanese_language_0_quest_still_reads_shift_jis() {
        val ir = BytecodeIr(
            listOf(
                InstructionSegment(
                    mutableListOf(0),
                    mutableListOf(
                        Instruction(OP_NPC_ACTION_STRING, listOf(IntArg(0), IntArg(1), IntArg(1)), true, null),
                        Instruction(OP_RET, emptyList(), true, null),
                    ),
                    SegmentSrcLoc(),
                ),
                StringSegment(mutableListOf(1), "こんにちは", null, SegmentSrcLoc()),
            )
        )
        val (bytecode, labels) = writeBytecode(ir, BytecodeStringEncoding.SHIFT_JIS, Version.GC_V3)
        val bin = bytes(
            writeBin(
                BinFile(
                    BinFormat.DC_GC, 5, 0, "名前", "説明", "詳細", bytecode,
                    labels, UIntArray(0), shiftJis = true,
                )
            )
        )
        val dat = bytes(writeDat(DatFile(emptyList(), emptyList(), emptyList(), emptyList())))
        val quest = parse(bin, dat)

        assertTrue(quest.shiftJis)
        assertEquals("名前", quest.name)
        assertEquals(
            "こんにちは",
            quest.bytecodeIr.segments.filterIsInstance<StringSegment>().single().value,
        )
    }

    /** A GC V3 quest with language 0 whose texts are Shift-JIS. */
    private fun shiftJisLanguage0Quest(
        name: String,
        text: String,
        description: String = "",
    ): Pair<ByteArray, ByteArray> {
        val ir = BytecodeIr(
            listOf(
                InstructionSegment(
                    mutableListOf(0),
                    mutableListOf(
                        Instruction(OP_NPC_ACTION_STRING, listOf(IntArg(0), IntArg(1), IntArg(1)), true, null),
                        Instruction(OP_RET, emptyList(), true, null),
                    ),
                    SegmentSrcLoc(),
                ),
                StringSegment(mutableListOf(1), text, null, SegmentSrcLoc()),
            )
        )
        val (bytecode, labels) = writeBytecode(ir, BytecodeStringEncoding.SHIFT_JIS, Version.GC_V3)
        val bin = bytes(
            writeBin(
                BinFile(
                    BinFormat.DC_GC, 5, 0, name, description, description, bytecode,
                    labels, UIntArray(0), shiftJis = true,
                )
            )
        )
        val dat = bytes(writeDat(DatFile(emptyList(), emptyList(), emptyList(), emptyList())))
        return Pair(bin, dat)
    }

    @Test
    fun kanji_next_to_ascii_letters_stays_shift_jis() {
        // Lead bytes 0xE0 read as "a with grave" next to the ASCII "P" in Latin-1.
        val (bin, dat) = shiftJisLanguage0Quest("EP\u6F3E\u71FF", "EP1")
        val quest = parse(bin, dat)

        assertTrue(quest.shiftJis)
        assertEquals("EP\u6F3E\u71FF", quest.name)
    }

    @Test
    fun half_width_katakana_next_to_ascii_letters_stays_shift_jis() {
        // Bytes 0xC0-0xDF read as accented letters in Latin-1.
        val text = "AB\uFF80\uFF85\uFF88"
        val (bin, dat) = shiftJisLanguage0Quest(text, "AB", text)
        val quest = parse(bin, dat)

        assertTrue(quest.shiftJis)
        assertEquals(text, quest.name)
    }

    @Test
    fun latin1_reading_with_more_c1_than_half_the_western_letters_stays_shift_jis() {
        // English text with embedded Shift-JIS symbols: few accents, many C1 controls.
        val text = "Caf\u00e9 \u00e9t\u00e9 \u00e0 \u00e9 \u3042\u3044\u3046\u3048\u304a\u304b\u304d\u304f"
        val (bin, dat) = shiftJisLanguage0Quest("Quest", text)
        val quest = parse(bin, dat)

        assertTrue(quest.shiftJis)
    }

    @Test
    fun c1_and_half_width_katakana_are_counted() {
        assertEquals(2, c1Count(listOf("\u0081a\u009F")))
        // A run of half-width katakana and a kana count; an isolated one (Spanish "¿") and kanji do not.
        assertEquals(3, kanaCount(listOf("\uFF80\uFF85 \u6F3E \u3042 \uFF7F")))
    }

    @Test
    fun an_unchanged_bytecode_ir_copy_keeps_the_original_body() {
        val (bin, dat) = latin1Language0Quest()
        // Trailing bytes after the label table (declared size smaller than the file).
        val withTail = bin + byteArrayOf(9, 9, 9, 9, 9)
        val quest = parse(withTail, dat)
        quest.bytecodeIr = BytecodeIr(quest.bytecodeIr.segments.map { it.copy() })

        assertContentEquals(withTail, bytes(writeQuestToBinDat(quest, Version.GC_V3).first))
    }

    @Test
    fun editing_only_the_id_or_only_the_language_keeps_the_other_header_bytes() {
        val (bin, dat) = latin1Language0Quest()
        // Garbage after the name terminator.
        val raw = bin.copyOf()
        for (i in 20 + 8 until 52) raw[i] = 'x'.code.toByte()

        val idEdit = parse(raw, dat).also { it.id = 77 }
        val idOut = bytes(writeQuestToBinDat(idEdit, Version.GC_V3).first)
        assertEquals(77, (idOut[18].toInt() and 0xFF) or ((idOut[19].toInt() and 0xFF) shl 8))
        assertEquals(raw[16], idOut[16])
        assertContentEquals(raw.copyOfRange(20, 52), idOut.copyOfRange(20, 52))

        val languageEdit = parse(raw, dat).also { it.language = 1 }
        val languageOut = bytes(writeQuestToBinDat(languageEdit, Version.GC_V3).first)
        assertEquals(1, languageOut[16].toInt())
        assertContentEquals(raw.copyOfRange(18, 52), languageOut.copyOfRange(18, 52))
    }

    @Test
    fun saving_as_another_format_ignores_the_layout_and_enforces_the_limits() {
        // A BB bin with a 128 character short description fills its field without a terminator.
        val bb = BinFile(
            BinFormat.BB, 5, 0, "N", "S", "L", Buffer.fromByteArray(byteArrayOf(0x01)), intArrayOf(0),
            UIntArray(0),
        )
        val raw = bytes(writeBin(bb)).also {
            for (i in 0 until 256 step 2) {
                it[88 + i] = 'a'.code.toByte()
                it[88 + i + 1] = 0
            }
        }
        val parsed = parseBin(Buffer.fromByteArray(raw).cursor())
        assertEquals(128, parsed.shortDescription.length)

        val asGc = BinFile(
            BinFormat.DC_GC, 5, 1, parsed.questName, parsed.shortDescription, parsed.longDescription,
            parsed.bytecode, parsed.labelOffsets, UIntArray(0), layout = parsed.layout,
        )
        assertFailsWith<IllegalArgumentException> { writeBin(asGc) }
    }

    @Test
    fun changing_the_shift_jis_flag_rewrites_the_text_fields() {
        val sjis = bytes(
            writeBin(
                BinFile(
                    BinFormat.DC_GC, 5, 0, "名前", "S", "L", Buffer.fromByteArray(byteArrayOf(0x01)),
                    intArrayOf(0), UIntArray(0), shiftJis = true,
                )
            )
        )
        val parsed = parseBin(Buffer.fromByteArray(sjis).cursor())
        assertTrue(parsed.shiftJis)
        parsed.shiftJis = false

        val out = bytes(writeBin(parsed))
        // ASCII encoding of kanji: low bytes, not the original Shift-JIS bytes.
        assertFalse(out.copyOfRange(20, 24).contentEquals(sjis.copyOfRange(20, 24)))
    }

    @Test
    fun latin1_text_whose_accents_form_valid_shift_jis_pairs_is_still_latin1() {
        // 0xE9 followed by 'r', 's' or 'e' is a valid Shift-JIS pair, so this round trips as
        // Shift-JIS too; the Western text decides.
        val name = "Op\u00e9ration r\u00e9sistance"
        val text = "arm\u00e9e fran\u00e7aise"
        val (bin, dat) = latin1Language0Quest(name, text)
        val quest = parse(bin, dat)

        assertFalse(quest.shiftJis)
        assertEquals(name, quest.name)
        assertEquals(text, quest.bytecodeIr.segments.filterIsInstance<StringSegment>().single().value)

        quest.shortDescription = "R\u00e9sum\u00e9"
        val again = parse(bytes(writeQuestToBinDat(quest, Version.GC_V3).first), dat)
        assertEquals("R\u00e9sum\u00e9", again.shortDescription)
    }

    @Test
    fun japanese_text_with_kana_runs_is_never_read_as_latin1() {
        val ir = BytecodeIr(
            listOf(
                InstructionSegment(
                    mutableListOf(0),
                    mutableListOf(
                        Instruction(OP_NPC_ACTION_STRING, listOf(IntArg(0), IntArg(1), IntArg(1)), true, null),
                        Instruction(OP_RET, emptyList(), true, null),
                    ),
                    SegmentSrcLoc(),
                ),
                // Kana next to ASCII letters: the bytes are also valid Latin-1 with accents.
                StringSegment(mutableListOf(1), "ABC\u3053\u3093\u306b\u3061\u306fxyz", null, SegmentSrcLoc()),
            )
        )
        val (bytecode, labels) = writeBytecode(ir, BytecodeStringEncoding.SHIFT_JIS, Version.GC_V3)
        val bin = bytes(
            writeBin(
                BinFile(
                    BinFormat.DC_GC, 5, 0, "Name", "S", "L", bytecode, labels, UIntArray(0),
                    shiftJis = true,
                )
            )
        )
        val dat = bytes(writeDat(DatFile(emptyList(), emptyList(), emptyList(), emptyList())))
        val quest = parse(bin, dat)

        assertTrue(quest.shiftJis)
        assertEquals(
            "ABC\u3053\u3093\u306b\u3061\u306fxyz",
            quest.bytecodeIr.segments.filterIsInstance<StringSegment>().single().value,
        )
    }
}
