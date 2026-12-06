package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.core.Success
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.test.LibTestSuite
import java.io.File
import kotlin.test.Test

/**
 * Library-wide parse CPU time and text encoding of every quest. Skipped without PSO_QUEST_LIBRARY.
 * QUEST_PARSE_REPORT=<tsv> writes path, parse ms, version, shiftJis, language per quest and the
 * total (a warm-up pass over the first quests is not counted separately; compare runs on one
 * machine).
 */
class QuestParseTimingTests : LibTestSuite {
    private fun cpuNanos(): Long =
        java.lang.management.ManagementFactory.getThreadMXBean().currentThreadCpuTime

    @Test
    fun library_parse_time() = testAsync(slow = true) {
        val root = File(System.getenv("PSO_QUEST_LIBRARY") ?: return@testAsync)
        check(root.isDirectory)

        val rows = mutableListOf<String>()
        var totalNs = 0L
        var count = 0

        for (file in root.walkTopDown().filter { it.isFile && it.extension.equals("qst", true) }
            .sortedBy { it.path }) {
            val bytes = try { file.readBytes() } catch (e: java.io.IOException) { continue }
            val start = cpuNanos()
            val result = try {
                parseQstToQuest(Buffer.fromByteArray(bytes).cursor())
            } catch (e: Throwable) {
                null
            }
            val elapsed = cpuNanos() - start

            if (result is Success) {
                totalNs += elapsed
                count++
                val q = result.value.quest
                rows += "${file.relativeTo(root).invariantSeparatorsPath}\t${elapsed / 1_000_000}\t" +
                    "${q.version}\t${q.shiftJis}\t${q.language}"
            }
        }

        val summary = "# parsed=$count totalMs=${totalNs / 1_000_000}"
        println("Quest parse timing: $summary")
        System.getenv("QUEST_PARSE_REPORT")?.let {
            File(it).writeText(rows.joinToString("\n", postfix = "\n") + summary + "\n")
        }
    }
}
