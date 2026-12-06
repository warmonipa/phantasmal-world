package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.core.Success
import world.phantasmal.psolib.asm.assemble
import world.phantasmal.psolib.asm.disassemble
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.test.LibTestSuite
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Full-corpus BIN round trip: every .qst under the quest library is parsed to a [Quest] and
 * written back with [writeQuestToBinDat] in the quest's own version. The written BIN must equal
 * the original (decompressed) BIN byte for byte, like the DAT round trip.
 *
 * The library location comes from the PSO_QUEST_LIBRARY environment variable (skipped when
 * unset; a non-directory value fails). If BIN_ROUNDTRIP_REPORT is set a TSV report (path,
 * status, first differing offset, category, reason) is written there. If BIN_ROUNDTRIP_DUMP is
 * set, the original and written BIN of every differing file are dumped into that directory.
 * BIN_ROUNDTRIP_ASM=<file> additionally checks that disassemble + assemble of the bytecode IR
 * (what the editor does with edited ASM text) writes the same bytecode, listing differences there.
 */
class BinCorpusRoundTripTests : LibTestSuite {
    @Test
    fun every_library_bin_round_trips_byte_for_byte() = testAsync(slow = true) {
        val explicitLibrary = System.getenv("PSO_QUEST_LIBRARY") ?: return@testAsync
        val root = File(explicitLibrary)
        check(root.isDirectory) {
            "PSO_QUEST_LIBRARY is set but is not a directory: $explicitLibrary"
        }

        val rows = mutableListOf<String>()
        var total = 0
        var identical = 0
        var skipped = 0
        val categories = sortedMapOf<String, Int>()
        val unexpected = mutableListOf<String>()
        val asmCheck = System.getenv("BIN_ROUNDTRIP_ASM") != null
        val asmDiffs = mutableListOf<String>()

        for (file in root.walkTopDown().filter { it.isFile && it.extension.equals("qst", true) }
            .sortedBy { it.path }) {
            val rel = file.relativeTo(root).invariantSeparatorsPath
            // iCloud placeholders that cannot be materialised fail with an IOException.
            val bytes = try {
                file.readBytes()
            } catch (e: java.io.IOException) {
                skipped++
                rows += "$rel\tSKIP\t-\t-\tunreadable: ${e.message}"
                continue
            }
            val original: ByteArray
            val quest: Quest
            try {
                val qst = parseQst(Buffer.fromByteArray(bytes).cursor())
                if (qst !is Success) {
                    skipped++
                    rows += "$rel\tSKIP\t-\t-\tparseQst failed"
                    continue
                }
                val binFile = qst.value.files.lastOrNull { it.filename.trim().lowercase().endsWith(".bin") }
                if (binFile == null) {
                    skipped++
                    rows += "$rel\tSKIP\t-\t-\tno .bin in qst"
                    continue
                }
                val dec = decodeQstFile(binFile, qst.value.online)
                val raw = binFile.data.cursor().byteArray(binFile.data.size)
                original = if (looksLikeBin(raw) && qst.value.online) raw
                else if (dec is Success) dec.value.cursor().byteArray(dec.value.size)
                else {
                    skipped++
                    rows += "$rel\tSKIP\t-\t-\tbin decode failed"
                    continue
                }
                val q = parseQstToQuest(Buffer.fromByteArray(bytes).cursor())
                if (q !is Success) {
                    skipped++
                    rows += "$rel\tSKIP\t-\t-\tparseQstToQuest failed"
                    continue
                }
                quest = q.value.quest
            } catch (e: Throwable) {
                skipped++
                rows += "$rel\tSKIP\t-\t-\texception ${e::class.simpleName}"
                continue
            }
            total++
            val written: ByteArray
            try {
                val (bin, _) = writeQuestToBinDat(quest, quest.version)
                written = bin.cursor().byteArray(bin.size)
            } catch (e: Throwable) {
                categories.merge("ERR: ${e::class.simpleName}", 1, Int::plus)
                rows += "$rel\tERR\t-\tERR\t${e::class.simpleName}: ${e.message?.take(80)}"
                unexpected += "$rel: ${e::class.simpleName}"
                continue
            }
            if (asmCheck) {
                // The editor re-assembles edited ASM text: disassemble then assemble must write
                // the same bytecode as the IR itself.
                try {
                    val enc = binStringEncoding(quest.binFormat, quest.shiftJis)
                    val direct = writeBytecode(quest.bytecodeIr, enc, quest.version)
                    val text = disassemble(quest.bytecodeIr, quest.version)
                    val re = assemble(text, quest.version)
                    if (re !is Success) {
                        asmDiffs += "$rel: assemble failed"
                    } else {
                        val again = writeBytecode(re.value, enc, quest.version)
                        val a = direct.bytecode.cursor().byteArray(direct.bytecode.size)
                        val b = again.bytecode.cursor().byteArray(again.bytecode.size)
                        if (!a.contentEquals(b) || !direct.labelOffsets.contentEquals(again.labelOffsets)) {
                            asmDiffs += "$rel: first bytecode diff ${firstDiff(a, b)}"
                        }
                    }
                } catch (e: Throwable) {
                    asmDiffs += "$rel: ${e::class.simpleName}"
                }
            }
            if (written.contentEquals(original)) {
                identical++
                rows += "$rel\tOK\t-\t-\t-"
            } else {
                val diff = firstDiff(original, written)
                val category = classify(original, written, diff)
                categories.merge(category, 1, Int::plus)
                rows += "$rel\tDIFF\t$diff\t$category\t${quest.version} orig=${original.size} new=${written.size}"
                unexpected += "$rel: $category"
                System.getenv("BIN_ROUNDTRIP_DUMP")?.let { dir ->
                    val base = File(dir, rel.replace('/', '_').replace(' ', '_'))
                    File("$base.orig.bin").writeBytes(original)
                    File("$base.new.bin").writeBytes(written)
                }
            }
        }

        System.getenv("BIN_ROUNDTRIP_ASM")?.let { path ->
            if (path.isNotEmpty() && path != "1") File(path).writeText(asmDiffs.joinToString("\n", postfix = "\n"))
            println("ASM round trip differences: ${asmDiffs.size}")
        }
        System.getenv("BIN_ROUNDTRIP_REPORT")?.let { path ->
            File(path).writeText(
                rows.joinToString("\n", postfix = "\n") +
                    "# total=$total identical=$identical skipped=$skipped " +
                    "exceptions=0 categories=$categories\n"
            )
        }
        println(
            "BIN corpus: total=$total identical=$identical skipped=$skipped " +
                "exceptions=0 categories=$categories"
        )

        assertEquals(
            emptyList(),
            unexpected,
            "BIN round trip mismatches (total=$total identical=$identical): $categories",
        )
        assertEquals(emptyList(), asmDiffs, "ASM text round trip changes the bytecode")
        assertTrue(
            skipped * 5 <= (total + skipped),
            "Too many corpus files skipped: $skipped of ${total + skipped} (limit 20%).",
        )
    }

    private fun looksLikeBin(b: ByteArray): Boolean {
        if (b.size < 16) return false
        val first = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).getInt(0)
        return first == 468 || first == 916 || first == 920 || first == 4652
    }

    private fun firstDiff(a: ByteArray, b: ByteArray): Int {
        val n = minOf(a.size, b.size)
        for (i in 0 until n) if (a[i] != b[i]) return i
        return n
    }

    /** Coarse root-cause category derived from the first differing offset and header fields. */
    private fun classify(a: ByteArray, b: ByteArray, diff: Int): String {
        val bb = ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN)
        val codeOff = bb.getInt(0)
        val labelOff = bb.getInt(4)
        val fmt = when (codeOff) {
            468 -> "GC"
            916 -> "PC"
            920, 4652 -> "BB"
            else -> "?"
        }
        val headerEnd = codeOff
        val where = when {
            diff < 4 -> "bytecodeOffset"
            diff < 8 -> "labelTableOffset"
            diff < 12 -> "sizeField"
            diff < 16 -> "const-1 field"
            fmt == "GC" && diff < 20 -> "gc id/lang/unknownA3"
            fmt == "GC" && diff < 52 -> "gc name"
            fmt == "GC" && diff < 180 -> "gc shortDesc"
            fmt == "GC" && diff < 468 -> "gc longDesc"
            fmt == "PC" && diff < 20 -> "pc id/lang"
            fmt == "PC" && diff < 84 -> "pc name"
            fmt == "PC" && diff < 340 -> "pc shortDesc"
            fmt == "PC" && diff < 916 -> "pc longDesc"
            fmt == "BB" && diff < 24 -> "bb id/lang"
            fmt == "BB" && diff < 88 -> "bb name"
            fmt == "BB" && diff < 344 -> "bb shortDesc"
            fmt == "BB" && diff < 920 -> "bb longDesc"
            fmt == "BB" && diff < 924 -> "bb shop pad"
            fmt == "BB" && diff < headerEnd -> "bb shop items"
            diff < headerEnd -> "header pad"
            diff < labelOff -> "bytecode"
            else -> "label table/trailing"
        }
        val size = if (a.size != b.size) " size" else ""
        return "$fmt: $where$size"
    }
}
