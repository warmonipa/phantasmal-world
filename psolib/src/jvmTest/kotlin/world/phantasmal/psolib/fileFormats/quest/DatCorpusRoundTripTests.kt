package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.core.Success
import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.compression.prs.prsDecompress
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.test.LibTestSuite
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Full-corpus DAT round trip: every .qst under the quest library is decoded to its DAT, then
 * parseDat -> writeDat must reproduce the DAT byte-for-byte.
 *
 * The library location comes from the PSO_QUEST_LIBRARY environment variable. The test is
 * skipped when the variable is unset; if it is set but is not a directory the test fails. If
 * DAT_ROUNDTRIP_REPORT is set, a TSV report (path, status, sha256 of the written DAT, first
 * differing offset, reason) is written there so two runs can be diffed.
 */
class DatCorpusRoundTripTests : LibTestSuite {
    companion object {
        // Paths relative to the quest library root. These files store floor 11's random-location
        // room table as [71, 70]; the BB client looks rooms up with a binary search (original-psobb-
        // client-source Psobb.exe-05112026.c, ep1cm_shuffle_spawn_list_for_section, around line
        // 827110), so room 70 misses and its waves reuse room 71's points. PW sorts the table on save
        // on purpose, which matches the author's separate room-70 points.
        private val KNOWN_SORTED_ROOM_TABLE_FILES = setOf(
            "EP2/V4/Tower/Kayak's Trashcan.qst",
            "EP2/V4/Server Downloads/SCHTServ/Event & Shop/Kayak's Trashcan.qst",
        )
    }

    @Test
    fun every_library_dat_round_trips_byte_for_byte() = testAsync(slow = true) {
        // CI has no corpus, so an unset variable is skipped silently. An explicitly requested
        // library that is missing is a configuration error, not a skip.
        val explicitLibrary = System.getenv("PSO_QUEST_LIBRARY") ?: return@testAsync
        val root = File(explicitLibrary)
        check(root.isDirectory) {
            "PSO_QUEST_LIBRARY is set but is not a directory: $explicitLibrary"
        }

        val rows = mutableListOf<String>()
        var total = 0
        var identical = 0
        var skipped = 0
        val reasons = sortedMapOf<String, Int>()
        // Files that differ from their input and are not explained by the known sorted room table
        // below. Any entry here fails the test.
        val unexpected = mutableListOf<String>()
        // Whitelisted files that were found and really differ (and only by the room table order).
        val confirmedKnown = mutableSetOf<String>()
        // Files whose DAT changed after the simulated load-time rotation write (must stay empty).
        val rotationRewrites = mutableListOf<String>()

        for (file in root.walkTopDown().filter { it.isFile && it.extension.equals("qst", true) }
            .sortedBy { it.path }) {
            val rel = file.relativeTo(root).invariantSeparatorsPath
            val dat = extractDat(file)
            if (dat == null) {
                skipped++
                rows += "$rel\tSKIP\t-\t-\t$lastSkipReason"
                continue
            }
            total++
            val written: ByteArray
            try {
                written = writeDat(parseDat(Buffer.fromByteArray(dat).cursor())).let { it.cursor().byteArray(it.size) }
            } catch (e: Throwable) {
                reasons.merge("exception: ${e::class.simpleName}", 1, Int::plus)
                rows += "$rel\tEXC\t-\t-\t${e::class.simpleName}: ${e.message?.take(80)}"
                unexpected += "$rel: exception ${e::class.simpleName}"
                continue
            }
            // Simulates the editor load: every entity's rotation is written back as the loader
            // computes it (wrapped to one turn). With no user edit the DAT must stay identical to
            // the plain round trip.
            try {
                val parsed = parseDat(Buffer.fromByteArray(dat).cursor())
                for (o in parsed.objs) {
                    val e = QuestObject(o.floorId, o.data)
                    val r = e.rotation
                    e.setRotation(wrapRadians(r.x), wrapRadians(r.y), wrapRadians(r.z))
                    e.rotation = e.rotation
                }
                for (n in parsed.npcs) {
                    val e = QuestNpc(Episode.I, n.floorId, n.data)
                    val r = e.rotation
                    e.setRotation(wrapRadians(r.x), wrapRadians(r.y), wrapRadians(r.z))
                    e.rotation = e.rotation
                }
                val afterRotation = writeDat(parsed).let { it.cursor().byteArray(it.size) }
                if (!afterRotation.contentEquals(written)) {
                    rotationRewrites += "$rel: ${firstDiff(written, afterRotation)}"
                }
            } catch (e: Throwable) {
                rotationRewrites += "$rel: exception ${e::class.simpleName}"
            }
            val sha = sha256(written)
            if (written.contentEquals(dat)) {
                identical++
                rows += "$rel\tOK\t$sha\t-\t-"
            } else {
                val diff = firstDiff(dat, written)
                val reason = classify(dat, written)
                reasons.merge(reason, 1, Int::plus)
                rows += "$rel\tDIFF\t$sha\t$diff\t$reason"
                if (rel in KNOWN_SORTED_ROOM_TABLE_FILES && onlyRoomTableSorted(dat, written)) {
                    confirmedKnown += rel
                } else {
                    unexpected += "$rel: $reason"
                }
                System.getenv("DAT_ROUNDTRIP_DUMP")?.let { dir ->
                    val base = File(dir, rel.replace('/', '_').replace(' ', '_'))
                    File("$base.orig.dat").writeBytes(dat)
                    File("$base.new.dat").writeBytes(written)
                }
            }
        }

        System.getenv("DAT_ROUNDTRIP_REPORT")?.let { path ->
            File(path).writeText(
                rows.joinToString("\n", postfix = "\n") +
                    "# total=$total identical=$identical skipped=$skipped reasons=$reasons\n"
            )
        }
        println("DAT corpus: total=$total identical=$identical skipped=$skipped reasons=$reasons")

        assertEquals(
            emptyList(),
            unexpected,
            "DAT round trip mismatches (total=$total identical=$identical): $reasons",
        )

        assertEquals(
            emptyList(),
            rotationRewrites,
            "Unedited load-time rotation write changed the DAT",
        )

        // A stale whitelist must not silently pass: every entry has to exist and really differ.
        assertEquals(
            KNOWN_SORTED_ROOM_TABLE_FILES,
            confirmedKnown,
            "Whitelisted room-table files missing from the corpus or no longer differing; " +
                "update KNOWN_SORTED_ROOM_TABLE_FILES.",
        )

        // Files that cannot be decoded are skipped and would hide regressions. The corpus has
        // about 12% of them (GC/online quests without a usable DAT); 20% leaves headroom without
        // letting a broken extractor skip most of the library.
        assertTrue(
            skipped * 5 <= (total + skipped),
            "Too many corpus files skipped: $skipped of ${total + skipped} (limit 20%).",
        )
    }

    /**
     * True when [written] differs from [original] only because the random-spawn room tables were
     * written sorted by room id: every other section and the tail are byte-identical, and per
     * floor the same rooms (with identical entries) are present, ascending, where the original
     * was not ascending.
     */
    private fun onlyRoomTableSorted(original: ByteArray, written: ByteArray): Boolean {
        val sa = sections(original)
        val sb = sections(written)
        if (sa.size != sb.size) return false
        for (i in sa.indices) {
            if (sa[i].type != sb[i].type || sa[i].floor != sb[i].floor) return false
            if (sa[i].type != 4 && !sa[i].bytes.contentEquals(sb[i].bytes)) return false
        }
        val tailStart = sa.sumOf { it.bytes.size }
        if (!original.copyOfRange(tailStart, original.size)
                .contentEquals(written.copyOfRange(sb.sumOf { it.bytes.size }, written.size))
        ) return false

        fun rooms(dat: ByteArray) = parseDat(Buffer.fromByteArray(dat).cursor()).cmRandomSpawns
            .groupBy { it.floorId }
            .mapValues { (_, rs) ->
                rs.map { r ->
                    r.roomId to r.entries.map { e ->
                        listOf(
                            e.x.toRawBits(), e.y.toRawBits(), e.z.toRawBits(), e.angleX, e.angleY,
                            e.angleZ, e.unknownA9.toInt(), e.unknownA10.toInt(),
                        )
                    }
                }
            }

        val before = rooms(original)
        val after = rooms(written)
        if (before.keys != after.keys) return false
        var unsortedSeen = false
        for ((floor, rs) in before) {
            val ids = rs.map { it.first }
            if (ids != ids.sorted()) unsortedSeen = true
            val out = after.getValue(floor)
            if (out.map { it.first } != ids.sorted()) return false
            if (rs.sortedBy { it.first } != out) return false
        }
        return unsortedSeen
    }

    private var lastSkipReason = ""

    private fun extractDat(file: File): ByteArray? = try {
        val qst = parseQst(Buffer.fromByteArray(file.readBytes()).cursor())
        if (qst !is Success) {
            lastSkipReason = "parseQst failed: ${qst.problems.firstOrNull()?.uiMessage}"
            null
        } else {
            val dat = qst.value.files.lastOrNull { it.filename.trim().lowercase().endsWith(".dat") }
            if (dat == null) {
                lastSkipReason = "no .dat in qst (${qst.value.version})"
                null
            } else {
                val dec = prsDecompress(dat.data.cursor())
                if (dec is Success) dec.value.byteArray(dec.value.size)
                else if (rawLooksLikeDat(dat.data.cursor().byteArray(dat.data.size))) {
                    // Uncompressed quests (the loader auto-detects this from the BIN).
                    dat.data.cursor().byteArray(dat.data.size)
                } else {
                    val full = try { parseQstToQuest(Buffer.fromByteArray(file.readBytes()).cursor(), lenient = true) is Success } catch (e: Throwable) { false }
                    lastSkipReason = "prs failed (${qst.value.version}, online=${qst.value.online}, parseQstToQuest ok=$full)"
                    null
                }
            }
        }
    } catch (e: Throwable) {
        lastSkipReason = "exception ${e::class.simpleName}"
        null
    }

    private fun rawLooksLikeDat(b: ByteArray): Boolean = sections(b).let { secs ->
        secs.isNotEmpty() && b.size >= secs.sumOf { it.bytes.size } + 16
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun firstDiff(a: ByteArray, b: ByteArray): Int {
        val n = minOf(a.size, b.size)
        for (i in 0 until n) if (a[i] != b[i]) return i
        return n
    }

    private class Section(val type: Int, val floor: Int, val bytes: ByteArray)

    private fun sections(d: ByteArray): List<Section> {
        val bb = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN)
        val out = mutableListOf<Section>()
        var p = 0
        while (p + 16 <= d.size) {
            val type = bb.getInt(p)
            val total = bb.getInt(p + 4)
            val floor = bb.getInt(p + 8)
            if (type == 0 || total < 16 || p + total > d.size) break
            out += Section(type, floor, d.copyOfRange(p, p + total))
            p += total
        }
        return out
    }

    /** Coarse reason a DAT does not round trip. */
    private fun classify(a: ByteArray, b: ByteArray): String {
        val sa = sections(a)
        val sb = sections(b)
        val ka = sa.map { it.type to it.floor }
        val kb = sb.map { it.type to it.floor }
        val tags = sortedSetOf<String>()
        if (ka.map { it.toString() }.sorted() != kb.map { it.toString() }.sorted()) tags += "section set differs"
        else if (ka != kb) tags += "section order"
        // Compare content per (type, floor) when the keys match up.
        val mb = sb.groupBy { it.type to it.floor }
        for ((key, secs) in sa.groupBy { it.type to it.floor }) {
            val other = mb[key] ?: continue
            if (secs.size != other.size) {
                tags += "type${key.first}: duplicate floor sections merged"
                continue
            }
            for (i in secs.indices) {
                if (!secs[i].bytes.contentEquals(other[i].bytes)) {
                    tags += when (key.first) {
                        3 -> classifyEvent(secs[i].bytes, other[i].bytes)
                        else -> "type${key.first}: content differs"
                    }
                }
            }
        }
        // A well-formed DAT ends with a 16 byte all-zero terminator section.
        if (a.size != sa.sumOf { s -> s.bytes.size } + 16) tags += "non-standard DAT tail"
        return if (tags.isEmpty()) "unclassified" else tags.joinToString("; ")
    }

    private fun classifyEvent(a: ByteArray, b: ByteArray): String {
        val ba = ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN)
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        val tags = sortedSetOf<String>()
        val fmtA = ba.getInt(16 + 12)
        val fmtB = bb.getInt(16 + 12)
        if (fmtA != fmtB) tags += "event: header format differs"
        val actA = ba.getInt(16)
        val actB = bb.getInt(16)
        val countA = ba.getInt(16 + 8)
        val size = if (fmtA == 0) 20 else 24
        // Event entries (excluding action offset) and flags.
        for (i in 0 until countA) {
            val oa = 16 + 16 + i * size
            val ob = 16 + 16 + i * size
            if (oa + size > a.size || ob + size > b.size) break
            if (ba.getInt(oa + 4) != bb.getInt(ob + 4)) tags += "event: +0x04 flags/type"
            val fa = a.copyOfRange(oa + 8, oa + size - 4)
            val fb = b.copyOfRange(ob + 8, ob + size - 4)
            if (!fa.contentEquals(fb)) tags += "event: entry fields"
        }
        val streamA = a.copyOfRange(16 + actA, a.size)
        val streamB = b.copyOfRange(16 + actB, b.size)
        if (actA != actB) tags += "event: entry table size"
        else if (!streamA.contentEquals(streamB)) {
            // Distinguish padding vs content.
            tags += "event: action stream"
        }
        if (tags.isEmpty()) tags += "event: other"
        return tags.joinToString("; ")
    }
}
