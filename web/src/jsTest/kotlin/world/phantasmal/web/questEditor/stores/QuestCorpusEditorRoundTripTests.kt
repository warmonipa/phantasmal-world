package world.phantasmal.web.questEditor.stores

import kotlinx.browser.window
import kotlinx.coroutines.await
import mu.KotlinLoggingConfiguration
import mu.KotlinLoggingLevel
import org.khronos.webgl.Int8Array
import world.phantasmal.core.Success
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.fileFormats.quest.DatEntity
import world.phantasmal.psolib.fileFormats.quest.DatFile
import world.phantasmal.psolib.fileFormats.quest.Quest
import world.phantasmal.psolib.fileFormats.quest.parseDat
import world.phantasmal.psolib.fileFormats.quest.parseQst
import world.phantasmal.psolib.fileFormats.quest.decodeQstFile
import world.phantasmal.psolib.fileFormats.quest.parseQstToQuest
import world.phantasmal.psolib.fileFormats.quest.writeDat
import world.phantasmal.psolib.fileFormats.quest.writeQuestToBinDat
import world.phantasmal.web.core.euler
import world.phantasmal.web.externals.three.Vector3
import world.phantasmal.web.questEditor.models.QuestEntityModel
import world.phantasmal.web.questEditor.models.RoomModel
import world.phantasmal.web.test.WebTestSuite
import kotlin.test.Test
import kotlin.test.assertTrue

private external fun encodeURIComponent(s: String): String

/**
 * Editor-layer counterpart of psolib's DatCorpusRoundTripTests: every .qst of a local quest
 * library goes through the editor model path (parseQstToQuest, convertQuestToModel, setRoom with
 * keepRelativeTransform as the loader does, several times, then a same-room setRoom as a drag
 * does, convertQuestFromModel, writeDat) and the resulting DAT must be byte-identical to the plain
 * psolib round trip (parseDat, writeDat) of the quest's own DAT. The BIN written for the same
 * format (writeQuestToBinDat) must equal psolib's plain round trip of the parsed quest.
 *
 * The library comes from the PSO_QUEST_LIBRARY environment variable of the Gradle process; Karma
 * serves it through web/karma.config.d/pso-quest-corpus.js. When the variable is unset the
 * index request fails and the test returns immediately, so the normal `check` needs no corpus.
 * Rooms are synthetic (non-zero position and rotation), which exercises the room transform code
 * on every entity without needing the area assets of every variant.
 *
 * Run (all of it takes a few minutes):
 *
 *     PSO_QUEST_LIBRARY=/path/to/Quests ./gradlew :web:jsBrowserTest \
 *         --tests '*QuestCorpusEditorRoundTripTests*' --rerun
 *
 * Only a subset is processed (see [isSelected]). The optional PSO_QUEST_LIBRARY_FILTER is a
 * JavaScript regular expression restricting the quests by relative path, e.g. '^EP4/'. When
 * PSO_QUEST_LIBRARY_PROGRESS names a file, the run appends one line per quest and its summary and
 * mismatches there; Gradle's own output of a big run is unreliable and a stall shows up as the
 * last line.
 */
class QuestCorpusEditorRoundTripTests : WebTestSuite {
    @Test
    fun every_corpus_quest_survives_the_editor_model_path_byte_for_byte() = testAsync {
        val indexResponse = window.fetch("/__pso_corpus__/index.json").await()
        if (!indexResponse.ok) return@testAsync // No corpus configured.

        val paths = indexResponse.json().await().unsafeCast<Array<String>>()
        val variant = components.areaStore.getVariant(Episode.I, 0, 0)!!

        var total = 0
        var skipped = 0
        var selected = 0
        val mismatches = mutableListOf<String>()
        val skipCounts = mutableMapOf<String, Int>()
        val skipExamples = mutableMapOf<String, MutableList<String>>()
        fun recordSkip(reason: String, rel: String) {
            skipped++
            skipCounts[reason] = (skipCounts[reason] ?: 0) + 1
            val examples = skipExamples.getOrPut(reason) { mutableListOf() }
            if (examples.size < 5) examples += rel
        }

        // Parser diagnostics from a large corpus can overwhelm Karma's output protocol and hide
        // the test result from Gradle. INFO diagnostics use console.info, so also suppress them
        // at the logger while processing the corpus. Restore logging before reporting or asserting.
        val oldLogLevel = KotlinLoggingConfiguration.LOG_LEVEL
        KotlinLoggingConfiguration.LOG_LEVEL = KotlinLoggingLevel.WARN
        val consoleObject = console.asDynamic()
        val oldLog = consoleObject.log
        val oldWarn = consoleObject.warn
        val oldError = consoleObject.error
        val quiet: (dynamic) -> Unit = { _ -> }
        consoleObject.log = quiet
        consoleObject.warn = quiet
        consoleObject.error = quiet
        try {
            for ((i, rel) in paths.withIndex()) {
                progress("$i\t$rel")
                // Unreadable files (e.g. cloud placeholders that are not downloaded) count as skipped.
                val bytes = fetchBytes(rel)

                var baselineFailure = "unreadable file"
                val baseline = bytes?.let { baselineDat(it) { reason -> baselineFailure = reason } }
                if (baseline != null && !isSelected(rel, baseline)) continue
                selected++
                var parseFailure = "quest parse failed"
                val parsed = try {
                    bytes?.let { parseQstToQuest(Buffer.fromByteArray(it).cursor(), lenient = true) }
                } catch (e: Throwable) {
                    parseFailure = "quest parse exception: ${e::class.simpleName}"
                    null
                }
                if (baseline == null || parsed !is Success) {
                    recordSkip(if (baseline == null) baselineFailure else parseFailure, rel)
                    continue
                }
                total++

                try {
                    val quest = parsed.value.quest
                    val model = convertQuestToModel(
                        quest,
                        components.areaStore::getVariant,
                        components.npcPlacementPolicy,
                    )
                    val rooms = HashMap<Int, RoomModel>()
                    fun place(entity: QuestEntityModel<*, *>) {
                        val id = entity.roomId.value
                        val room = rooms.getOrPut(id) {
                            RoomModel(
                                id,
                                Vector3(10.0 + id, -4.0, 3.0 * id),
                                euler(0.3, 0.37 * id + 0.1, -0.2),
                                variant,
                            )
                        }
                        entity.setRoom(room, keepRelativeTransform = true) // loader
                        entity.setRoom(room, keepRelativeTransform = true) // re-bind, e.g. floor remap
                        entity.setRoom(room) // end of a drag inside the room
                    }
                    model.npcs.value.forEach(::place)
                    model.objects.value.forEach(::place)

                    val savedQuest = convertQuestFromModel(model)
                    val edited = datBytes(savedQuest)
                    if (!edited.contentEquals(baseline)) {
                        mismatches += "$rel: first difference at ${firstDiff(baseline, edited)}"
                    }

                    // The BIN of an unedited save must equal psolib's plain round trip of the
                    // quest (which BinCorpusRoundTripTests pins to the original BIN).
                    val baselineBin = binBytes(parsed.value.quest)
                    val editedBin = binBytes(savedQuest)
                    if (!editedBin.contentEquals(baselineBin)) {
                        mismatches += "$rel: BIN first difference at ${firstDiff(baselineBin, editedBin)}"
                    }
                } catch (e: Throwable) {
                    mismatches += "$rel: exception ${e::class.simpleName}: ${e.message?.take(100)}"
                }
            }
        } finally {
            consoleObject.log = oldLog
            consoleObject.warn = oldWarn
            consoleObject.error = oldError
            KotlinLoggingConfiguration.LOG_LEVEL = oldLogLevel
        }

        val summary = "Editor corpus: total=$total skipped=$skipped mismatches=${mismatches.size}"
        console.log(summary)
        progress(summary)
        for ((reason, count) in skipCounts) {
            progress("SKIP\t$reason\t$count\t${skipExamples[reason]?.joinToString("; ")}")
        }
        mismatches.forEach { progress("MISMATCH\t$it") }
        assertTrue(
            mismatches.isEmpty(),
            "Editor-layer round trip has ${mismatches.size} mismatches; first examples: " +
                mismatches.take(20).joinToString("; "),
        )
        assertTrue(
            skipped * 5 <= selected,
            "Too many quests skipped: $skipped of $selected",
        )
    }

    /**
     * The library is too big for one browser run, so the test covers every quest that stores an
     * angle outside 0 until 0x10000 (float bit patterns, negative or multi-turn angles; the cases
     * that cannot survive a Float round trip) plus a deterministic ~10% sample of the rest.
     */
    private fun isSelected(rel: String, dat: ByteArray): Boolean {
        var hash = 17
        for (c in rel) hash = hash * 31 + c.code
        if (kotlin.math.abs(hash % 10) == 0) return true
        val parsed = parseDat(Buffer.fromByteArray(dat).cursor())
        fun outOfRange(d: Buffer, offsets: IntArray) =
            offsets.any { it + 4 <= d.size && d.getInt(it) !in 0 until 0x10000 }
        return parsed.objs.any { outOfRange(it.data, intArrayOf(28, 32, 36)) } ||
            parsed.npcs.any { outOfRange(it.data, intArrayOf(32, 36, 40)) }
    }

    /**
     * Appends a line to the optional PSO_QUEST_LIBRARY_PROGRESS file of the Karma middleware.
     * The last line names the quest a stalled run is stuck on.
     */
    private suspend fun progress(line: String) {
        window.fetch("/__pso_corpus__/progress?line=" + encodeURIComponent(line)).await()
    }

    private suspend fun fetchBytes(rel: String): ByteArray? {
        val response = window.fetch(
            "/__pso_corpus__/file?path=" + encodeURIComponent(rel)
        ).await()
        if (!response.ok) return null
        return Int8Array(response.arrayBuffer().await()).unsafeCast<ByteArray>()
    }

    /** psolib's own round trip of the quest's DAT, or null when no DAT can be extracted. */
    private fun baselineDat(qstBytes: ByteArray, failed: (String) -> Unit): ByteArray? {
        val qst = try {
            parseQst(Buffer.fromByteArray(qstBytes).cursor())
        } catch (e: Throwable) {
            failed("QST parse exception: ${e::class.simpleName}")
            return null
        }
        if (qst !is Success) {
            failed("QST parse failed")
            return null
        }
        val file = qst.value.files.lastOrNull { it.filename.trim().lowercase().endsWith(".dat") }
            ?: run {
                failed("missing DAT")
                return null
            }
        return try {
            val dec = decodeQstFile(file, qst.value.online)
            if (dec !is Success && !qst.value.online) {
                failed("DAT decode failed")
                return null
            }
            val dat = if (dec is Success) dec.value.cursor() else file.data.cursor()
            writeDat(parseDat(dat)).let { it.cursor().byteArray(it.size) }
        } catch (e: Throwable) {
            failed("DAT decompress/parse/write exception: ${e::class.simpleName}")
            null
        }
    }

    private fun binBytes(quest: Quest): ByteArray =
        writeQuestToBinDat(quest, quest.version).first.let { it.cursor().byteArray(it.size) }

    private fun datBytes(quest: Quest): ByteArray =
        writeDat(
            DatFile(
                objs = quest.objects.map { DatEntity(it.floorId, it.data) },
                npcs = quest.npcs.map { DatEntity(it.floorId, it.data) },
                events = quest.events,
                unknowns = quest.datUnknowns,
                cmRandomSpawns = quest.challengeData.cmRandomSpawns,
                cmMonsterMappings = quest.challengeData.cmMonsterMappings,
                cmConfigPool = quest.challengeData.cmConfigPool,
                layout = quest.datLayout,
            )
        ).let { it.cursor().byteArray(it.size) }

    private fun firstDiff(a: ByteArray, b: ByteArray): Int {
        val n = minOf(a.size, b.size)
        for (i in 0 until n) if (a[i] != b[i]) return i
        return n
    }
}
