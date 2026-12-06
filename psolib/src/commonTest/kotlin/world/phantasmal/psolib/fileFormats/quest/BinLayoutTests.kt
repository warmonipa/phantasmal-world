package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.test.LibTestSuite
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * An unedited BIN is written back byte for byte, including header bytes, string padding, lying
 * size fields, trailing data and non-canonical label tables that the model cannot carry.
 */
class BinLayoutTests : LibTestSuite {
    private val ret = byteArrayOf(0x01) // ret in every dialect.

    /** Builds a raw DC/GC bin around one tiny bytecode segment and a custom label table. */
    private fun rawGcBin(
        unknownA3: Int = 0,
        constField: Int = -1,
        sizeFieldDelta: Int = 0,
        labels: IntArray = intArrayOf(0),
        trailing: ByteArray = byteArrayOf(),
        nameBytes: ByteArray = "Name".encodeToByteArray(),
        nameGarbageAfterNul: Boolean = false,
        language: Int = 1,
    ): ByteArray {
        val off = 468
        val fileSize = off + ret.size + 4 * labels.size
        val buf = Buffer.withSize(fileSize + trailing.size)
        val c = buf.cursor()
        c.writeInt(off)
        c.writeInt(off + ret.size)
        c.writeInt(fileSize + sizeFieldDelta)
        c.writeInt(constField)
        c.writeByte(language.toByte())
        c.writeByte(unknownA3.toByte())
        c.writeShort(42)
        val name = ByteArray(32)
        nameBytes.copyInto(name)
        if (nameGarbageAfterNul) for (i in nameBytes.size + 2 until 32) name[i] = 'x'.code.toByte()
        for (b in name) c.writeByte(b)
        c.writeStringAscii("Short", 128)
        c.writeStringAscii("Long", 288)
        c.seekStart(off)
        for (b in ret) c.writeByte(b)
        c.writeIntArray(labels)
        for (b in trailing) c.writeByte(b)
        return buf.cursor().byteArray(buf.size)
    }

    /** Parses [raw] like the quest parser does: the IR writes back the parsed bytecode. */
    private fun parse(raw: ByteArray): BinFile {
        val bin = parseBin(Buffer.fromByteArray(raw).cursor())
        return BinFile(
            bin.format, bin.questId, bin.language, bin.questName, bin.shortDescription,
            bin.longDescription, bin.bytecode, bin.labelOffsets, bin.shopItems,
            bin.bytecodeOffset, bin.shiftJis,
            bin.layout!!.withCanonicalBody(bin.bytecode, bin.labelOffsets),
        )
    }

    private fun roundTrip(raw: ByteArray): ByteArray =
        writeBin(parse(raw)).let { it.cursor().byteArray(it.size) }

    @Test
    fun short_bb_header_reads_utf16_fields_and_round_trips() {
        val raw = Buffer.withSize(920 + 1 + 4).also { buffer ->
            val c = buffer.cursor()
            c.writeInt(920)
            c.writeInt(921)
            c.writeInt(buffer.size)
            c.writeInt(-1)
            c.writeShort(42)
            c.writeShort(7) // unknown_a6
            c.writeByte(1) // Episode II
            c.writeByte(4) // max players
            c.writeByte(1) // joinable
            c.writeByte(0)
            c.writeStringUtf16("Name", 64)
            c.writeStringUtf16("Short", 256)
            c.writeStringUtf16("Long", 576)
            c.seekStart(920).writeByte(1)
            c.writeInt(0)
        }.let { it.cursor().byteArray(it.size) }
        val bin = parseBin(Buffer.fromByteArray(raw).cursor(), formatHint = BinFormat.BB)
        assertEquals(BinFormat.BB, bin.format)
        assertEquals(42, bin.questId)
        assertEquals("Name", bin.questName)
        assertEquals("Short", bin.shortDescription)
        assertEquals("Long", bin.longDescription)
        assertContentEquals(raw, writeBin(bin).let { it.cursor().byteArray(it.size) })
        bin.questId = 43
        bin.questName = "Edited"
        bin.shortDescription = "Edited short"
        bin.longDescription = "Edited long"
        val edited = writeBin(bin)
        assertEquals(920, edited.getInt(0))
        assertEquals(7, edited.getShort(18).toInt()) // unknown_a6 survives edits.
        val reparsed = parseBin(edited.cursor(), formatHint = BinFormat.BB)
        assertEquals(43, reparsed.questId)
        assertEquals("Edited", reparsed.questName)
        assertEquals("Edited short", reparsed.shortDescription)
        assertEquals("Edited long", reparsed.longDescription)
    }

    @Test
    fun unknown_a3_header_byte_is_preserved() {
        val raw = rawGcBin(unknownA3 = 2)
        assertContentEquals(raw, roundTrip(raw))
    }

    @Test
    fun header_const_field_is_preserved() {
        val raw = rawGcBin(constField = 0)
        assertContentEquals(raw, roundTrip(raw))
    }

    @Test
    fun garbage_after_name_terminator_is_preserved() {
        val raw = rawGcBin(nameGarbageAfterNul = true)
        assertContentEquals(raw, roundTrip(raw))
    }

    @Test
    fun lying_size_field_and_trailing_bytes_are_preserved() {
        val raw = rawGcBin(sizeFieldDelta = -3, trailing = byteArrayOf(1, 2, 3, 4, 5))
        assertContentEquals(raw, roundTrip(raw))
    }

    @Test
    fun out_of_range_label_offset_is_preserved() {
        val raw = rawGcBin(labels = intArrayOf(0, 5000))
        assertContentEquals(raw, roundTrip(raw))
    }

    @Test
    fun editing_the_name_keeps_unknown_fields_and_other_padding() {
        val raw = rawGcBin(unknownA3 = 2, constField = 0)
        val bin = parse(raw)
        bin.questName = "Other"
        val out = writeBin(bin).let { it.cursor().byteArray(it.size) }
        val reparsed = parseBin(Buffer.fromByteArray(out).cursor())
        assertEquals("Other", reparsed.questName)
        assertEquals(2, out[17].toInt())
        assertEquals(0, Buffer.fromByteArray(out).getInt(12))
        assertEquals(raw.size, out.size)
    }

    @Test
    fun editing_the_bytecode_writes_a_canonical_body() {
        val raw = rawGcBin(sizeFieldDelta = -3, trailing = byteArrayOf(1, 2, 3, 4, 5))
        val bin = parse(raw)
        val edited = BinFile(
            bin.format, bin.questId, bin.language, bin.questName, bin.shortDescription,
            bin.longDescription, Buffer.fromByteArray(byteArrayOf(0x01, 0x01)), intArrayOf(0),
            bin.shopItems, bin.bytecodeOffset, bin.shiftJis, bin.layout,
        )
        val out = writeBin(edited).let { it.cursor().byteArray(it.size) }
        // Canonical: size field matches the file, no trailing garbage.
        assertEquals(468 + 2 + 4, out.size)
        assertEquals(out.size, Buffer.fromByteArray(out).getInt(8))
    }

    @Test
    fun full_width_bb_description_without_terminator_round_trips() {
        val raw = writeBin(
            BinFile(
                BinFormat.BB, 5, 0, "N", "S", "L", Buffer.fromByteArray(ret), intArrayOf(0),
                UIntArray(0),
            )
        ).let { it.cursor().byteArray(it.size) }.also {
            // Fill the whole 128 char short description (no NUL).
            for (i in 0 until 256 step 2) {
                it[88 + i] = 'a'.code.toByte()
                it[88 + i + 1] = 0
            }
        }
        val bin = parse(raw)
        assertEquals(128, bin.shortDescription.length)
        assertContentEquals(raw, writeBin(bin).let { it.cursor().byteArray(it.size) })

        // A changed over-long value is still rejected.
        bin.shortDescription = "b".repeat(128)
        assertFailsWith<IllegalArgumentException> { writeBin(bin) }
    }

    @Test
    fun non_standard_bytecode_offsets_are_padded_for_every_format() {
        for ((format, standard) in listOf(
            BinFormat.DC_GC to 468, BinFormat.PC to 916, BinFormat.BB to 4652,
        )) {
            val bin = BinFile(
                format, 5, 1, "N", "S", "L", Buffer.fromByteArray(ret), intArrayOf(0), UIntArray(0),
                bytecodeOffset = standard + 8,
            )
            val out = writeBin(bin)
            assertEquals(standard + 8, out.getInt(0))
            assertEquals(standard + 8 + 1 + 4, out.size)
            assertEquals(0, out.getInt(standard))
            assertEquals(0x01, out.getByte(standard + 8).toInt())
        }
    }
}
