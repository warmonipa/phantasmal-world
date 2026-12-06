package world.phantasmal.psolib.fileFormats.quest

import mu.KotlinLogging
import world.phantasmal.psolib.asm.BytecodeStringEncoding
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.cursor.Cursor
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.encoding.decodeShiftJis
import world.phantasmal.psolib.encoding.encodeShiftJis
import kotlin.math.min

private val logger = KotlinLogging.logger {}

private const val DC_GC_OBJECT_CODE_OFFSET = 468
// newserv PSOQuestHeaderPC is 0x394 bytes (u8 language, u8 unknown_a3, u16 quest_number, then
// UTF-16 name[0x20], short_description[0x80], long_description[0x120]).
private const val PC_OBJECT_CODE_OFFSET = 916

// A 920-byte BIN is ambiguous without its QST container: PC plus four padding bytes, or the
// PSOQuestHeaderBBBase used by some BB editors. The container version resolves the ambiguity.
private const val PC_LEGACY_OBJECT_CODE_OFFSET = 920
private const val BB_BASE_OBJECT_CODE_OFFSET = 920
private const val BB_OBJECT_CODE_OFFSET = 4652

class BinFile(
    var format: BinFormat,
    var questId: Int,
    var language: Int,
    var questName: String,
    var shortDescription: String,
    var longDescription: String,
    val bytecode: Buffer,
    val labelOffsets: IntArray,
    val shopItems: UIntArray,
    var bytecodeOffset: Int? = null,
    /** Whether DC/GC text fields use Shift-JIS encoding (Japanese). */
    var shiftJis: Boolean = false,
    /** Original bytes of the parsed file, so an unedited bin is written back unchanged. */
    val layout: BinLayout? = null,
)

/**
 * The original bytes of a parsed bin: header (unknown fields, text padding, shop padding), the
 * body (bytecode, label table and any trailing bytes, including a size field that does not match)
 * and the values the model decoded from them. [writeBin] copies original bytes for every part
 * whose model value is unchanged and writes the canonical form for edited parts.
 *
 * [canonicalBytecode] and [canonicalLabelOffsets] are what the model's bytecode IR writes when it
 * has not been edited; the original body is only reused while the IR still writes exactly that.
 */
class BinLayout(
    val format: BinFormat,
    /** Original bytes before the bytecode. */
    val header: ByteArray,
    /** Original bytes from the bytecode start to the end of the file. */
    val body: ByteArray,
    val questId: Int,
    val language: Int,
    val questName: String,
    val shortDescription: String,
    val longDescription: String,
    val shiftJis: Boolean,
    val shopItems: UIntArray,
    val canonicalBytecode: ByteArray? = null,
    val canonicalLabelOffsets: IntArray? = null,
) {
    /**
     * Whether the bytecode and label table the IR writes are exactly the original ones (the
     * original can contain bytes the IR can't represent, e.g. text in the wrong encoding).
     */
    fun canonicalMatchesOriginal(): Boolean {
        val bytecode = canonicalBytecode ?: return false
        val labels = canonicalLabelOffsets ?: return false
        if (header.size < 8 || body.size < bytecode.size) return false

        val bytecodeOffset = (header[0].toInt() and 0xFF) or
            ((header[1].toInt() and 0xFF) shl 8) or
            ((header[2].toInt() and 0xFF) shl 16) or
            ((header[3].toInt() and 0xFF) shl 24)
        val labelTableOffset = (header[4].toInt() and 0xFF) or
            ((header[5].toInt() and 0xFF) shl 8) or
            ((header[6].toInt() and 0xFF) shl 16) or
            ((header[7].toInt() and 0xFF) shl 24)

        if (labelTableOffset - bytecodeOffset != bytecode.size) return false
        if (!body.copyOf(bytecode.size).contentEquals(bytecode)) return false

        // The original table, as written by the canonical writer (sanitised offsets differ).
        for (i in labels.indices) {
            val at = bytecode.size + 4 * i
            if (at + 4 > body.size) return false
            val v = (body[at].toInt() and 0xFF) or ((body[at + 1].toInt() and 0xFF) shl 8) or
                ((body[at + 2].toInt() and 0xFF) shl 16) or ((body[at + 3].toInt() and 0xFF) shl 24)
            if (v != labels[i]) return false
        }

        return true
    }

    fun withCanonicalBody(bytecode: Buffer, labelOffsets: IntArray): BinLayout =
        BinLayout(
            format, header, body, questId, language, questName, shortDescription,
            longDescription, shiftJis, shopItems,
            bytecode.cursor().byteArray(bytecode.size), labelOffsets.copyOf(),
        )
}

enum class BinFormat {
    /**
     * Dreamcast/GameCube
     */
    DC_GC,

    /**
     * Desktop
     */
    PC,

    /**
     * BlueBurst
     */
    BB,
}

val BinFormat.stringEncoding: BytecodeStringEncoding
    get() = when (this) {
        BinFormat.DC_GC -> BytecodeStringEncoding.ASCII
        BinFormat.PC, BinFormat.BB -> BytecodeStringEncoding.UTF16
    }

/**
 * Encoding for bytecode strings, taking the Japanese flag into account.
 * Only DC/GC distinguishes ASCII vs Shift-JIS; PC/BB always use UTF-16.
 */
fun binStringEncoding(format: BinFormat, shiftJis: Boolean): BytecodeStringEncoding =
    when (format) {
        BinFormat.DC_GC -> if (shiftJis) BytecodeStringEncoding.SHIFT_JIS else BytecodeStringEncoding.ASCII
        BinFormat.PC, BinFormat.BB -> BytecodeStringEncoding.UTF16
    }

val BinFile.stringEncoding: BytecodeStringEncoding
    get() = binStringEncoding(format, shiftJis)

/**
 * @param shiftJis hint that the file may use Shift-JIS encoding (e.g., from filename `_j` suffix).
 *                 For DC/GC format, Shift-JIS is used when this hint is true OR the language field
 *                 in the header is 0 (Japanese). Has no effect on PC/BB formats which use UTF-16.
 *
 * Note: language field 0 = Japanese (Shift-JIS), non-zero = other language (ASCII). Some quests
 * (French, Spanish, German) carry language 0 but Latin-1 text; [inferShiftJisFromLanguage] = false
 * decodes those as Latin-1 (see parseBinDatFromDecompressed).
 */
fun parseBin(
    cursor: Cursor,
    shiftJis: Boolean = false,
    inferShiftJisFromLanguage: Boolean = true,
    formatHint: BinFormat? = null,
): BinFile {
    val bytecodeOffset = cursor.int()
    val labelOffsetTableOffset = cursor.int() // Relative offsets
    val size = cursor.int()
    cursor.seek(4) // Always seems to be 0xFFFFFFFF.

    val format = if (bytecodeOffset == BB_BASE_OBJECT_CODE_OFFSET && formatHint == BinFormat.BB) {
        BinFormat.BB
    } else when (bytecodeOffset) {
        DC_GC_OBJECT_CODE_OFFSET -> BinFormat.DC_GC
        PC_OBJECT_CODE_OFFSET, PC_LEGACY_OBJECT_CODE_OFFSET -> BinFormat.PC
        BB_OBJECT_CODE_OFFSET -> BinFormat.BB
        else -> {
            logger.warn {
                "Byte code at unexpected offset $bytecodeOffset, assuming file is a PC file."
            }
            BinFormat.PC
        }
    }

    val questId: Int
    val language: Int
    val questName: String
    val shortDescription: String
    val longDescription: String

    if (format == BinFormat.DC_GC) {
        // newserv: language is a u8 (0xFF = unknown) and quest_number a u16 (0xFFFF for challenge
        // quests), so both are unsigned.
        language = cursor.uByte().toInt()
        cursor.seek(1) // Skip unknown_a3.
        questId = cursor.uShort().toInt()

        // language == 0 indicates Japanese — also use Shift-JIS in that case.
        val useShiftJisStrings = shiftJis || (inferShiftJisFromLanguage && language == 0)
        if (useShiftJisStrings) {
            questName = readShiftJisString(cursor, 32)
            shortDescription = readShiftJisString(cursor, 128)
            longDescription = readShiftJisString(cursor, 288)
        } else {
            questName = cursor.stringAscii(32, nullTerminated = true, dropRemaining = true)
            shortDescription = cursor.stringAscii(128, nullTerminated = true, dropRemaining = true)
            longDescription = cursor.stringAscii(288, nullTerminated = true, dropRemaining = true)
        }
    } else {
        if (format == BinFormat.PC) {
            language = cursor.uShort().toInt()
            questId = cursor.uShort().toInt()
        } else if (bytecodeOffset == BB_BASE_OBJECT_CODE_OFFSET) {
            questId = cursor.uShort().toInt()
            cursor.seek(2) // unknown_a6
            language = 1 // BBBase has no language field; its text is UTF-16.
            cursor.seek(4) // episode, max_players, joinable, unknown_a4
        } else {
            questId = cursor.int()
            language = cursor.int()
        }

        questName = cursor.stringUtf16(64, nullTerminated = true, dropRemaining = true)
        shortDescription = cursor.stringUtf16(256, nullTerminated = true, dropRemaining = true)
        longDescription = cursor.stringUtf16(576, nullTerminated = true, dropRemaining = true)
    }

    // Use the header's size field when it's plausible — the actual decompressed data
    // can be larger due to PRS streams lacking a terminator or having trailing bytes.
    val effectiveSize = if (size in 1..cursor.size) size else cursor.size

    if (size != cursor.size) {
        logger.warn { "Value $size in bin size field does not match actual size ${cursor.size}." }
    }

    val shopItems = if (format == BinFormat.BB && bytecodeOffset >= BB_OBJECT_CODE_OFFSET) {
        cursor.seek(4) // Skip padding.
        cursor.uIntArray(932)
    } else {
        UIntArray(0)
    }

    val labelOffsetCount = (effectiveSize - labelOffsetTableOffset) / 4
    val bytecodeSize = labelOffsetTableOffset - bytecodeOffset
    val labelOffsets = cursor
        .seekStart(labelOffsetTableOffset)
        .intArray(labelOffsetCount)

    // Sanitize label offsets: replace out-of-range values with -1 (unused).
    for (i in labelOffsets.indices) {
        val off = labelOffsets[i]
        if (off != -1 && (off < 0 || off >= bytecodeSize)) {
            labelOffsets[i] = -1
        }
    }

    // Store non-standard offset for preservation during round-trip. A PC header with bytecode past 916 is
    // preserved only if all its pad bytes are zero, since writeBin pads with zeros.
    val preservedOffset = when {
        format == BinFormat.PC && bytecodeOffset > PC_OBJECT_CODE_OFFSET -> {
            // Every padding byte between the 916-byte header and the bytecode must be zero.
            cursor.seekStart(PC_OBJECT_CODE_OFFSET)
            var padZero = true
            repeat(bytecodeOffset - PC_OBJECT_CODE_OFFSET) {
                if (cursor.byte().toInt() != 0) padZero = false
            }
            if (padZero) bytecodeOffset else null
        }
        bytecodeOffset != DC_GC_OBJECT_CODE_OFFSET &&
            bytecodeOffset != PC_OBJECT_CODE_OFFSET &&
            bytecodeOffset != BB_OBJECT_CODE_OFFSET -> bytecodeOffset
        else -> null
    }

    val bytecode = cursor
        .seekStart(bytecodeOffset)
        .buffer(bytecodeSize)

    val useShiftJis = format == BinFormat.DC_GC &&
        (shiftJis || (inferShiftJisFromLanguage && language == 0))

    val layout = if (bytecodeOffset in 0..cursor.size) {
        BinLayout(
            format,
            cursor.seekStart(0).byteArray(bytecodeOffset),
            cursor.seekStart(bytecodeOffset).byteArray(cursor.size - bytecodeOffset),
            questId,
            language,
            questName,
            shortDescription,
            longDescription,
            useShiftJis,
            shopItems.copyOf(),
        )
    } else {
        null
    }

    return BinFile(
        format,
        questId,
        language,
        questName,
        shortDescription,
        longDescription,
        bytecode,
        labelOffsets,
        shopItems,
        preservedOffset,
        shiftJis = useShiftJis,
        layout = layout,
    )
}

fun writeBin(bin: BinFile): Buffer {
    val bytecodeOffset = bin.bytecodeOffset ?: when (bin.format) {
        BinFormat.DC_GC -> DC_GC_OBJECT_CODE_OFFSET
        BinFormat.PC -> PC_OBJECT_CODE_OFFSET
        BinFormat.BB -> BB_OBJECT_CODE_OFFSET
    }

    // The original bytes are only reused for the same format and header size.
    val minHeader = when (bin.format) {
        BinFormat.DC_GC -> DC_GC_OBJECT_CODE_OFFSET
        BinFormat.PC -> PC_OBJECT_CODE_OFFSET
        BinFormat.BB -> if (bytecodeOffset == BB_BASE_OBJECT_CODE_OFFSET) BB_BASE_OBJECT_CODE_OFFSET else BB_OBJECT_CODE_OFFSET
    }
    val layout = bin.layout?.takeIf {
        it.format == bin.format && it.header.size == bytecodeOffset && it.header.size >= minHeader
    }

    // A value that is unchanged from the parsed file is valid by definition (e.g. a BB text field
    // that fills the whole field without a terminator), so limits only apply to edited values.
    fun checkLength(name: String, value: String, original: String?, max: Int) {
        if (original != null && value == original) return
        require(value.length <= max) { "$name can't be longer than $max characters, was ${value.length}" }
    }
    checkLength("questName", bin.questName, layout?.questName, 32)
    checkLength("shortDescription", bin.shortDescription, layout?.shortDescription, 127)
    checkLength("longDescription", bin.longDescription, layout?.longDescription, 287)
    if (bin.format == BinFormat.DC_GC) {
        require(bin.language in 0..0xFF) { "language must be in 0..255, was ${bin.language}" }
    } else if (bin.format == BinFormat.PC) {
        require(bin.language in 0..0xFFFF) { "language must be in 0..65535, was ${bin.language}" }
    }
    if (bin.format != BinFormat.BB) {
        require(bin.questId in 0..0xFFFF) { "questId must be in 0..65535, was ${bin.questId}" }
    }
    if (bin.format == BinFormat.BB && bytecodeOffset == BB_BASE_OBJECT_CODE_OFFSET) {
        require(bin.questId in 0..0xFFFF) { "BBBase questId must be in 0..65535" }
        require(bin.shopItems.isEmpty()) { "BBBase has no shop item table" }
    }
    require(bin.shopItems.isEmpty() || bin.format == BinFormat.BB) {
        "shopItems is only supported in BlueBurst quests."
    }
    require(bin.shopItems.size <= 932) {
        "shopItems can't be larger than 932, was ${bin.shopItems.size}."
    }

    // The original body (bytecode, label table, trailing bytes, size field) is reused when the
    // bytecode IR still writes exactly what it wrote when the file was parsed.
    val rawBody = layout != null &&
        layout.canonicalBytecode != null &&
        layout.canonicalLabelOffsets != null &&
        bin.bytecode.cursor().byteArray(bin.bytecode.size).contentEquals(layout.canonicalBytecode) &&
        bin.labelOffsets.contentEquals(layout.canonicalLabelOffsets) &&
        layout.body.size >= bin.bytecode.size

    val fileSize = bytecodeOffset +
        if (rawBody) layout!!.body.size else bin.bytecode.size + 4 * bin.labelOffsets.size
    val buffer = Buffer.withCapacity(fileSize)
    val cursor = buffer.cursor()

    cursor.writeInt(bytecodeOffset)
    cursor.writeInt(bytecodeOffset + bin.bytecode.size) // Label table offset.
    cursor.writeInt(fileSize)
    cursor.writeInt(-1)

    if (bin.format == BinFormat.DC_GC) {
        cursor.writeByte(bin.language.toByte())
        cursor.writeByte(0) // unknown_a3
        cursor.writeShort(bin.questId.toShort())

        if (bin.shiftJis) {
            // Japanese: Shift-JIS encoding.
            writeShiftJisString(cursor, bin.questName, 32)
            writeShiftJisString(cursor, bin.shortDescription, 128)
            writeShiftJisString(cursor, bin.longDescription, 288)
        } else {
            cursor.writeStringAscii(bin.questName, 32)
            cursor.writeStringAscii(bin.shortDescription, 128)
            cursor.writeStringAscii(bin.longDescription, 288)
        }
    } else {
        if (bin.format == BinFormat.PC) {
            cursor.writeShort(bin.language.toShort())
            cursor.writeShort(bin.questId.toShort())
        } else if (bin.format == BinFormat.BB && bytecodeOffset == BB_BASE_OBJECT_CODE_OFFSET) {
            cursor.writeShort(bin.questId.toShort())
            cursor.writeShort(0) // unknown_a6
            cursor.writeInt(0) // episode, max_players, joinable, unknown_a4
        } else {
            cursor.writeInt(bin.questId)
            cursor.writeInt(bin.language)
        }

        cursor.writeStringUtf16(bin.questName, 64)
        cursor.writeStringUtf16(bin.shortDescription, 256)
        cursor.writeStringUtf16(bin.longDescription, 576)
    }

    if (bin.format == BinFormat.BB && bytecodeOffset >= BB_OBJECT_CODE_OFFSET) {
        cursor.writeInt(0)
        cursor.writeUIntArray(bin.shopItems)

        repeat(932 - bin.shopItems.size) {
            cursor.writeUInt(0u)
        }
    }

    // Pad (with zeros) up to a non-standard bytecode offset such as the legacy PC offset 920.
    while (cursor.position < bytecodeOffset) cursor.writeByte(0)

    check(cursor.position == bytecodeOffset) {
        "Expected to write $bytecodeOffset bytes before bytecode, but wrote ${cursor.position}."
    }

    if (layout != null) overlayOriginalHeader(buffer, bin, layout, rawBody)

    if (rawBody) {
        cursor.writeCursor(Buffer.fromByteArray(layout!!.body).cursor())
    } else {
        cursor.writeCursor(bin.bytecode.cursor())

        cursor.writeIntArray(bin.labelOffsets)
    }

    check(cursor.position == fileSize) {
        "Expected to write $fileSize bytes, but wrote ${cursor.position}."
    }

    return buffer
}

/**
 * Copies the original bytes of every header part that the model does not carry (unknown fields,
 * text padding after the terminator, shop padding) or carries unchanged, over the canonical header
 * in [buffer].
 */
private fun overlayOriginalHeader(buffer: Buffer, bin: BinFile, layout: BinLayout, rawBody: Boolean) {
    fun copy(start: Int, end: Int) {
        for (i in start until end) buffer.setByte(i, layout.header[i])
    }

    // Unknown header field at +12; never modelled.
    copy(12, 16)
    // The label table offset and size fields of the original are only valid together with the
    // original body (whose bytecode can differ in length from the canonical bytecode).
    if (rawBody) copy(4, 12)

    val idUnchanged = bin.questId == layout.questId
    val languageUnchanged = bin.language == layout.language
    // Text is only comparable when it is encoded the same way.
    val textSame = bin.shiftJis == layout.shiftJis
    val nameSame = textSame && bin.questName == layout.questName
    val shortSame = textSame && bin.shortDescription == layout.shortDescription
    val longSame = textSame && bin.longDescription == layout.longDescription

    when (bin.format) {
        BinFormat.DC_GC -> {
            if (languageUnchanged) copy(16, 17)
            copy(17, 18) // unknown_a3
            if (idUnchanged) copy(18, 20)
            if (nameSame) copy(20, 52)
            if (shortSame) copy(52, 180)
            if (longSame) copy(180, 468)
        }

        BinFormat.PC -> {
            if (languageUnchanged) copy(16, 18)
            if (idUnchanged) copy(18, 20)
            if (nameSame) copy(20, 84)
            if (shortSame) copy(84, 340)
            if (longSame) copy(340, 916)
            copy(PC_OBJECT_CODE_OFFSET, layout.header.size)
        }

        BinFormat.BB -> {
            if (layout.header.size == BB_BASE_OBJECT_CODE_OFFSET) {
                if (idUnchanged) copy(16, 18)
                copy(18, 24) // BBBase fields that the model does not carry.
            } else {
                if (idUnchanged) copy(16, 20)
                if (languageUnchanged) copy(20, 24)
            }
            if (nameSame) copy(24, 88)
            if (shortSame) copy(88, 344)
            if (longSame) copy(344, 920)
            if (layout.header.size > BB_BASE_OBJECT_CODE_OFFSET && bin.shopItems.contentEquals(layout.shopItems)) {
                copy(920, layout.header.size)
            }
        }
    }
}

/**
 * Reads [byteLength] bytes from [cursor], decodes as Shift-JIS, and strips null terminator.
 */
private fun readShiftJisString(cursor: Cursor, byteLength: Int): String {
    val bytes = cursor.byteArray(byteLength)
    // Find null terminator.
    val end = bytes.indexOf(0)
    val trimmed = if (end >= 0) bytes.copyOf(end) else bytes
    return decodeShiftJis(trimmed)
}

/**
 * Encodes [str] as Shift-JIS and writes exactly [byteLength] bytes to [cursor], padding with nulls.
 */
private fun writeShiftJisString(cursor: world.phantasmal.psolib.cursor.WritableCursor, str: String, byteLength: Int) {
    if (byteLength <= 0) return

    val encoded = encodeShiftJis(str)
    // Reserve at least 1 byte for null terminator.
    var len = min(byteLength - 1, encoded.size)

    // Avoid writing an orphaned Shift-JIS lead byte at the boundary.
    // Lead bytes for 2-byte sequences are in the ranges 0x81–0x9F and 0xE0–0xFC.
    if (len > 0 && len < encoded.size) {
        val lastByte = encoded[len - 1].toInt() and 0xFF
        if (lastByte in 0x81..0x9F || lastByte in 0xE0..0xFC) {
            len-- // Drop the orphaned lead byte; it will be null-padded.
        }
    }

    for (i in 0 until len) {
        cursor.writeByte(encoded[i])
    }
    for (i in len until byteLength) {
        cursor.writeByte(0)
    }
}
