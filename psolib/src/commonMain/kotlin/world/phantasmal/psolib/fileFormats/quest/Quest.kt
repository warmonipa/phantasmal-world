package world.phantasmal.psolib.fileFormats.quest

import mu.KotlinLogging
import world.phantasmal.core.*
import world.phantasmal.psolib.Episode
import world.phantasmal.psolib.asm.BytecodeIr
import world.phantasmal.psolib.asm.InstructionSegment
import world.phantasmal.psolib.asm.StringArg
import world.phantasmal.psolib.asm.StringSegment
import world.phantasmal.psolib.asm.OP_SET_EPISODE_V3_V4
import world.phantasmal.psolib.asm.dataFlowAnalysis.ControlFlowGraph
import world.phantasmal.psolib.asm.dataFlowAnalysis.FloorMapping
import world.phantasmal.psolib.asm.dataFlowAnalysis.ParticleSpawn
import world.phantasmal.psolib.asm.dataFlowAnalysis.ParticleSpawnOrigin
import world.phantasmal.psolib.asm.dataFlowAnalysis.ParticleSpawnSource
import world.phantasmal.psolib.asm.dataFlowAnalysis.ScriptNpcSpawn
import world.phantasmal.psolib.asm.dataFlowAnalysis.getFloorMappings
import world.phantasmal.psolib.asm.dataFlowAnalysis.getParticleSpawns
import world.phantasmal.psolib.asm.dataFlowAnalysis.getScriptNpcSpawns
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.compression.prs.prsCompress
import world.phantasmal.psolib.compression.prs.prsDecompress
import world.phantasmal.psolib.cursor.Cursor
import world.phantasmal.psolib.cursor.cursor

private val logger = KotlinLogging.logger {}

/**
 * Groups challenge mode specific data from the DAT file.
 */
data class QuestChallengeData(
    val cmRandomSpawns: List<DatCmRandomSpawn> = emptyList(),
    val cmMonsterMappings: List<DatCmMonsterMapping> = emptyList(),
    val cmConfigPool: List<DatCmConfigPool> = emptyList(),
)

class Quest(
    var id: Int,
    var language: Int,
    var name: String,
    var shortDescription: String,
    var longDescription: String,
    var episode: Episode,
    val objects: MutableList<QuestObject>,
    val npcs: MutableList<QuestNpc>,
    val events: List<DatEvent>,
    /**
     * (Partial) raw DAT data that can't be parsed yet by Phantasmal.
     */
    val datUnknowns: List<DatUnknown>,
    val challengeData: QuestChallengeData = QuestChallengeData(),
    var bytecodeIr: BytecodeIr,
    val shopItems: UIntArray,
    var floorMappings: List<FloorMapping> = emptyList(),
    var bytecodeOffset: Int? = null,
    /** Whether DC/GC text fields use Shift-JIS encoding (Japanese). */
    var shiftJis: Boolean = false,
    /** BIN format detected during parsing. Used to restore the correct version on save. */
    var binFormat: BinFormat = BinFormat.BB,
    /** Quest version detected during parsing (e.g. BB_V4, GC_V3). */
    var version: Version = Version.BB_V4,
    /** Fixed quest particle emitters from DAT objects and statically resolved BIN opcodes. */
    val particleSpawns: List<ParticleSpawn> = emptyList(),
    /** Positioned NPCs created by statically resolved V2, V3, or V4 quest opcodes. */
    val scriptNpcSpawns: List<ScriptNpcSpawn> = emptyList(),
    /** Section order and trailing bytes of the parsed DAT, so an unedited DAT is saved as is. */
    val datLayout: DatLayout? = null,
    /** Parsed BIN layout used to preserve original bytes when its format and contents permit it. */
    var binLayout: BinLayout? = null,
    var qstMetadata: QstMetadata? = null,
)

/**
 * Core quest parsing from already-decompressed BIN/DAT cursors.
 *
 * Both cursors must be positioned at offset 0 and must not be shared across
 * concurrent calls.  The caller is responsible for creating fresh cursors for
 * each invocation (e.g. via [Buffer.cursor]).
 */
private fun parseBinDatFromDecompressed(
    binData: Cursor,
    datData: Cursor,
    lenient: Boolean,
    shiftJis: Boolean,
    version: Version,
): PwResult<Quest> {
    val binBuffer = binData.seekStart(0).buffer()
    val datBuffer = datData.seekStart(0).buffer()
    val first = parseBinDatRaw(
        binBuffer.cursor(), datBuffer.cursor(), lenient, shiftJis, version, inferShiftJis = true,
    )

    return finishQuestParse(first, binBuffer, datBuffer, lenient, shiftJis, version)
}

/**
 * Completes a parsed quest: records what its unedited bytecode writes (so the original body can
 * be reused on save) and settles the text encoding of GC/DC quests with header language 0. Only
 * done for the quest that is returned, not for every version candidate that is scored.
 *
 * Language 0 means Japanese (Shift-JIS), but translated quests (French, Spanish, German) are
 * Latin-1 with language 0. The Latin-1 reading replaces the Shift-JIS one only when all of these
 * hold: it writes the original bytecode back, it has at least one accented
 * letter next to an ASCII letter (Western words), that count is more than three times the number
 * of kana, CJK punctuation, full-width and half-width characters of the Shift-JIS reading, and more
 * than twice the number of C1 control characters (U+0080-U+009F) of the Latin-1 reading, which are
 * what Japanese lead bytes 0x81-0x9F decode to (translated quests keep only a few, from Shift-JIS
 * punctuation embedded in Western text). This is a heuristic: a Latin-1 quest whose accents never
 * touch an ASCII letter keeps the Shift-JIS reading, and so does a kanji whose lead byte 0xE0-0xEA
 * is followed by an ASCII symbol trail byte (such an accent is not counted, see
 * [westernLetterCount]). A kanji-only Japanese text whose trail bytes are all ASCII letters next
 * to ASCII letters is indistinguishable from Western text and reads as Latin-1.
 */
private fun finishQuestParse(
    first: PwResult<Quest>,
    binBuffer: Buffer,
    datBuffer: Buffer,
    lenient: Boolean,
    shiftJis: Boolean,
    version: Version,
): PwResult<Quest> {
    val quest = (first as? Success)?.value ?: return first
    attachCanonicalBody(quest, version)

    if (shiftJis || quest.binFormat != BinFormat.DC_GC || !quest.shiftJis) return first

    val sjisTexts = questTexts(quest)
    val sjisWritesBack = quest.binLayout?.canonicalMatchesOriginal() == true

    // Plain ASCII quests have nothing to decide.
    if (sjisWritesBack && sjisTexts.none { text -> text.any { it.code >= 0x80 } }) return first
    val kana = kanaCount(sjisTexts)

    val latin1 = parseBinDatRaw(
        binBuffer.cursor(), datBuffer.cursor(), lenient, shiftJis, version, inferShiftJis = false,
    )
    val latin1Quest = (latin1 as? Success)?.value ?: return first
    attachCanonicalBody(latin1Quest, version)

    val latin1Texts = questTexts(latin1Quest)
    val western = westernLetterCount(latin1Texts)

    if (latin1Quest.binLayout?.canonicalMatchesOriginal() == true &&
        western > 0 && western > 3 * kana && western > 2 * c1Count(latin1Texts)
    ) {
        return latin1
    }

    return first
}

private fun attachCanonicalBody(quest: Quest, version: Version) {
    val layout = quest.binLayout ?: return

    // What the unedited IR writes, so an unedited bytecode keeps its original bytes.
    quest.binLayout = try {
        val (bytecode, labelOffsets) = writeBytecode(
            quest.bytecodeIr,
            binStringEncoding(quest.binFormat, quest.shiftJis),
            version,
        )
        layout.withCanonicalBody(bytecode, labelOffsets)
    } catch (e: Exception) {
        logger.warn(e) { "Couldn't compute the canonical bytecode; the BIN body is not preserved." }
        layout
    }
}

/** Header texts and every string of the bytecode. */
internal fun questTexts(quest: Quest): List<String> {
    val texts = mutableListOf(quest.name, quest.shortDescription, quest.longDescription)

    for (segment in quest.bytecodeIr.segments) {
        when (segment) {
            is StringSegment -> texts.add(segment.value)
            is InstructionSegment -> for (instruction in segment.instructions) {
                for (arg in instruction.args) {
                    if (arg is StringArg) texts.add(arg.value)
                }
            }
            else -> Unit
        }
    }

    return texts
}

/**
 * Number of kana, CJK punctuation and full-width characters (U+3000-U+30FF, U+FF00-U+FF60), plus
 * half-width katakana (U+FF61-U+FF9F) that sit next to another one. Latin-1 mojibake essentially
 * can't produce the first group (their Shift-JIS lead bytes 0x81-0x83 are C1 controls in
 * Latin-1). Half-width katakana are single bytes 0xA1-0xDF that Latin-1 reads as accented
 * letters, but an isolated one is just an inverted question mark or exclamation mark of Spanish
 * text, so only runs count. Kanji don't count: Western accents next to letters read as
 * Shift-JIS are valid kanji too.
 */
internal fun kanaCount(texts: List<String>): Int =
    texts.sumOf { text ->
        fun isHalfWidth(i: Int) = i in text.indices && text[i].code in 0xFF61..0xFF9F

        text.indices.count { i ->
            val code = text[i].code
            code in 0x3000..0x30FF || code in 0xFF00..0xFF60 ||
                (isHalfWidth(i) && (isHalfWidth(i - 1) || isHalfWidth(i + 1)))
        }
    }

/**
 * Latin-1 letters U+00C0..U+00FF except × (U+00D7) and ÷ (U+00F7), next to an ASCII letter:
 * Western words. A counted character directly followed
 * by one of the ASCII symbols @ [ \ ] ^ _ ` { | } ~ is not counted: those are Shift-JIS trail
 * bytes, so the pair is a kanji, not a Western word.
 */
internal fun westernLetterCount(texts: List<String>): Int {
    fun isAsciiLetter(c: Char) = c in 'a'..'z' || c in 'A'..'Z'
    val sjisTrailSymbols = "@[\\]^_`{|}~"

    var count = 0

    for (text in texts) {
        for (i in text.indices) {
            val code = text[i].code

            if ((code in 0xC0..0xFF && code != 0xD7 && code != 0xF7) &&
                !(i + 1 < text.length && text[i + 1] in sjisTrailSymbols) &&
                ((i > 0 && isAsciiLetter(text[i - 1])) ||
                    (i + 1 < text.length && isAsciiLetter(text[i + 1])))
            ) {
                count++
            }
        }
    }

    return count
}

/** C1 control characters, what Shift-JIS lead bytes (kana, kanji) decode to in Latin-1. */
internal fun c1Count(texts: List<String>): Int =
    texts.sumOf { text -> text.count { it.code in 0x80..0x9F } }


internal fun parseBinDatRaw(
    binData: Cursor,
    datData: Cursor,
    lenient: Boolean,
    shiftJis: Boolean,
    version: Version,
    inferShiftJis: Boolean,
): PwResult<Quest> {
    val result = PwResult.build<Quest>(logger)

    val bin = parseBin(
        binData, shiftJis, inferShiftJisFromLanguage = inferShiftJis,
        formatHint = if (version == Version.BB_V4) BinFormat.BB else null,
    )

    val dat = parseDat(datData)
    val objects = dat.objs.mapTo(mutableListOf()) { QuestObject(it.floorId, it.data) }
    // Initialize NPCs with random episode and correct it later.
    val npcs = dat.npcs.mapTo(mutableListOf()) {
        QuestNpc(Episode.I, it.floorId, it.data).also { npc -> npc.version = version }
    }

    // Extract episode and map designations from byte code.
    var episode = Episode.I
    var floorMappings = emptyList<FloorMapping>()
    val (hardEntryLabels, npcEntryLabels) = extractScriptEntryPoints(objects, npcs)
    val parseBytecodeResult = parseBytecode(
        bin.bytecode,
        bin.labelOffsets,
        hardEntryLabels,
        bin.stringEncoding,
        lenient,
        version,
        npcEntryLabels = npcEntryLabels,
    )

    result.addResult(parseBytecodeResult)

    if (parseBytecodeResult !is Success) {
        return result.failure()
    }

    val bytecodeIr = parseBytecodeResult.value

    if (bytecodeIr.segments.isEmpty()) {
        result.addProblem(Severity.Warning, "File contains no instruction labels.")
    } else {
        val instructionSegments = bytecodeIr.instructionSegments()

        var label0Segment: InstructionSegment? = null

        for (segment in instructionSegments) {
            if (0 in segment.labels) {
                label0Segment = segment
                break
            }
        }

        if (label0Segment != null) {
            episode = getEpisode(result, label0Segment)

            for (npc in npcs) {
                npc.episode = episode
            }

            // Build the CFG once and reuse it across all bytecode analyses.
            var cachedControlFlowGraph: ControlFlowGraph? = null
            val createControlFlowGraph = {
                cachedControlFlowGraph
                    ?: ControlFlowGraph.create(bytecodeIr)
                        .also { cachedControlFlowGraph = it }
            }

            // Resolve the effective client mapping for every floor referenced by DAT data or
            // quest bytecode. Floors without an explicit designation use the client's
            // episode-default floor table.
            val usedFloorIds = buildSet {
                objects.forEach { add(it.floorId) }
                npcs.forEach { add(it.floorId) }
                dat.events.forEach { add(it.floorId) }
            }
            floorMappings = getFloorMappings(
                instructionSegments = instructionSegments,
                usedFloorIds = usedFloorIds,
                version = version,
                createControlFlowGraph = createControlFlowGraph,
            )

            // Resolve the actual map area used to interpret each NPC. The DAT floor remains intact.
            if (floorMappings.isNotEmpty()) {
                for (npc in npcs) {
                    val mapping = floorMappings.find { it.floorId == npc.floorId }
                    if (mapping != null) {
                        npc.mapAreaId = mapping.mapAreaId
                        // NPC type IDs are interpreted using the effective map's episode. An EP4
                        // quest may designate an EP2 map (for example Lost SON HOPKINS uses Lab).
                        npc.episode = mapping.mapEpisode ?: episode
                    }
                }
            }

            // Re-evaluate floor mappings with the exact post-NPC-mapping DAT script entry floors
            // so floor-sensitive callbacks (e.g. get_floor_number + switch_call) match editor analysis.
            val datEntryFloorIds = extractScriptEntryPointFloorIds(objects, npcs)
            if (datEntryFloorIds.isNotEmpty()) {
                floorMappings = getFloorMappings(
                    instructionSegments = instructionSegments,
                    usedFloorIds = usedFloorIds,
                    version = version,
                    datEntryFloorIds = datEntryFloorIds,
                    createControlFlowGraph = createControlFlowGraph,
                )
            }

        } else {
            result.addProblem(Severity.Warning, "No instruction segment for label 0 found.")
        }
    }

    return result.success(Quest(
        id = bin.questId,
        language = bin.language,
        name = bin.questName,
        shortDescription = bin.shortDescription,
        longDescription = bin.longDescription,
        episode,
        objects,
        npcs,
        events = dat.events,
        datUnknowns = dat.unknowns,
        challengeData = QuestChallengeData(
            cmRandomSpawns = dat.cmRandomSpawns,
            cmMonsterMappings = dat.cmMonsterMappings,
            cmConfigPool = dat.cmConfigPool,
        ),
        bytecodeIr,
        shopItems = bin.shopItems,
        floorMappings,
        bytecodeOffset = bin.bytecodeOffset,
        shiftJis = bin.shiftJis,
        binFormat = bin.format,
        version = version,
        particleSpawns = getQuestParticleSpawns(bytecodeIr, objects, npcs),
        scriptNpcSpawns = if (version.supportsScriptNpcPreview) {
            getQuestScriptNpcSpawns(version, episode, bytecodeIr, objects, npcs)
        } else {
            emptyList()
        },
        datLayout = dat.layout,
        binLayout = bin.layout,
    ))
}

/**
 * High level quest parsing function that delegates to [parseBin] and [parseDat].
 */
fun parseBinDatToQuest(
    binCursor: Cursor,
    datCursor: Cursor,
    lenient: Boolean = false,
    compressed: Boolean = true,
    shiftJis: Boolean = false,
    version: Version = Version.BB_V4,
): PwResult<Quest> {
    val result = PwResult.build<Quest>(logger)

    // Decompress and parse files.
    val binData: Cursor

    if (compressed) {
        val binDecompressed = prsDecompress(binCursor)
        result.addResult(binDecompressed)

        if (binDecompressed !is Success) {
            return result.failure()
        }

        binData = binDecompressed.value
    } else {
        binData = binCursor
    }

    val datData: Cursor

    if (compressed) {
        val datDecompressed = prsDecompress(datCursor)
        result.addResult(datDecompressed)

        if (datDecompressed !is Success) {
            return result.failure()
        }

        datData = datDecompressed.value
    } else {
        datData = datCursor
    }

    val innerResult = parseBinDatFromDecompressed(binData, datData, lenient, shiftJis, version)
    result.addResult(innerResult)

    return if (innerResult is Success) result.success(innerResult.value) else result.failure()
}

class BinDatQuestData(
    val quest: Quest,
    val compressed: Boolean,
)

/**
 * Detects whether the BIN data is PRS-compressed or raw by checking the first 4 bytes.
 * An uncompressed BIN starts with its bytecode offset:
 *   468  = DC/GC (V0_V2 and V3)
 *   916  = PC (NTE and V2; newserv PSOQuestHeaderPC is 0x394 bytes)
 *   920  = BBBase, or a PC header with four padding bytes (resolved by QST version)
 *   4652 = Blue Burst
 */
private fun looksLikeUncompressedBin(binCursor: Cursor): Boolean {
    if (binCursor.bytesLeft < 4) return false
    val firstInt = binCursor.int()
    binCursor.seekStart(0)
    return firstInt == 468 || firstInt == 916 || firstInt == 920 || firstInt == 4652
}

/**
 * Ordered list of [Version] candidates for a given [BinFormat].
 *
 * The first entry is the most-likely version and acts as the tie-breaking
 * rank: when two candidates produce identical parse quality scores the one
 * that appears earlier in this list wins.
 */
private fun versionsFor(format: BinFormat): List<Version> = when (format) {
    BinFormat.DC_GC -> listOf(Version.GC_V3, Version.DC_V2, Version.GC_NTE, Version.DC_V1, Version.DC_NTE)
    BinFormat.PC -> listOf(Version.PC_V2, Version.PC_NTE)
    BinFormat.BB -> listOf(Version.BB_V4)
}

private data class CandidateScore(
    val version: Version,
    val rankIndex: Int,
    val threw: Boolean,
    val invalidCount: Int,
    val unknownCount: Int,
    val totalNops: Int,
    val parseResult: PwResult<Quest>?,
)

/**
 * Attempts to parse already-decompressed BIN/DAT data for [version], converting any thrown
 * exception to a failed score.
 */
private fun scoreCandidate(
    binBuffer: Buffer,
    datBuffer: Buffer,
    lenient: Boolean,
    shiftJis: Boolean,
    version: Version,
    rankIndex: Int,
): CandidateScore {
    return try {
        val r = parseBinDatRaw(
            binBuffer.cursor(),
            datBuffer.cursor(),
            lenient,
            shiftJis,
            version,
            inferShiftJis = true,
        )
        if (r is Success) {
            val segs = r.value.bytecodeIr.instructionSegments()
            val invalidCount = segs.sumOf { seg -> seg.instructions.count { !it.valid } }
            val unknownCount = segs.sumOf { seg -> seg.instructions.count { it.opcode.mnemonic.startsWith("unknown_") } }
            val totalNops = segs.sumOf { seg -> seg.instructions.count { it.opcode.mnemonic == "nop" } }
            CandidateScore(version, rankIndex, threw = false, invalidCount, unknownCount, totalNops, r)
        } else {
            CandidateScore(version, rankIndex, threw = false, Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE, r)
        }
    } catch (e: Exception) {
        CandidateScore(version, rankIndex, threw = true, Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE, null)
    }
}

/**
 * Comparator that picks the candidate with the best (lowest) quality score.
 *
 * Priority: did not throw > fewest invalid instructions > fewest unknown opcodes >
 * matching container version hint > lowest rank index (i.e. position in [versionsFor]).
 *
 * totalNops was intentionally removed as a tiebreaker: misaligned V0_V2 parses can
 * produce zero nops by accident, causing DC_V1 to beat GC_V3 even for GC quests.
 * When quality ties, the container version is preferred if it is a candidate; otherwise
 * rankIndex keeps the deterministic order from versionsFor().
 */
private fun candidateComparator(versionHint: Version?): Comparator<CandidateScore> =
    compareBy({ if (it.threw) 1 else 0 }, { it.invalidCount }, { it.unknownCount },
        { if (it.version == versionHint) 0 else 1 }, { it.rankIndex })

/**
 * Attempts to parse BIN/DAT data, catching any exceptions and converting them to a [Failure].
 */
private fun tryParseBinDat(
    binCursor: Cursor,
    datCursor: Cursor,
    lenient: Boolean,
    compressed: Boolean,
    shiftJis: Boolean,
): PwResult<BinDatQuestData> =
    try {
        val result = parseBinDatToQuest(binCursor, datCursor, lenient, compressed, shiftJis)

        if (result is Success) {
            Success(BinDatQuestData(result.value, compressed), result.problems)
        } else {
            result as Failure
        }
    } catch (e: Exception) {
        PwResult.build<BinDatQuestData>(logger)
            .addProblem(Severity.Error, "Couldn't parse file.", cause = e)
            .failure()
    }

/**
 * Auto-detects whether BIN/DAT files are PRS-compressed or raw, then parses.
 *
 * When [version] is null the function tries all candidate versions for the detected
 * [BinFormat] (or [binFormatHint] if provided) and picks the one that produces the
 * fewest parse errors (strict mode). If every candidate fails strict parsing the
 * default candidate for the format is retried with [lenient] = true and a warning
 * is added.
 *
 * When [version] is non-null only that version is attempted (no ranking). [versionHint]
 * breaks equal-quality scores only when it is among the candidates.
 *
 * [binFormatHint] overrides the BIN-header-based format detection when the caller
 * already knows the platform from an outer container (e.g. the QST header).  This
 * prevents a mis-match when a BIN file has an unexpected bytecode offset
 * (e.g. a PC-format BIN shipped inside a BB QST).
 */
fun parseBinDatToQuestAutoDetect(
    binCursor: Cursor,
    datCursor: Cursor,
    lenient: Boolean = false,
    shiftJis: Boolean = false,
    version: Version? = null,
    binFormatHint: BinFormat? = null,
    versionHint: Version? = null,
): PwResult<BinDatQuestData> {
    val compressed = !looksLikeUncompressedBin(binCursor)

    // --- Decompress once ---
    val binBuffer: Buffer
    val datBuffer: Buffer
    val decompressProblems = mutableListOf<Problem>()

    if (compressed) {
        val binDecompressed = prsDecompress(binCursor)
        decompressProblems.addAll(binDecompressed.problems)
        if (binDecompressed !is Success) {
            // Compression detection may be wrong — try the other mode with the original cursors.
            binCursor.seekStart(0)
            datCursor.seekStart(0)
            val retryResult = tryParseBinDat(binCursor, datCursor, lenient, compressed = false, shiftJis)
            if (retryResult is Success) return retryResult

            return PwResult.build<BinDatQuestData>(logger)
                .addProblem(Severity.Error, "Parsing as compressed (auto-detected) failed: decompression error.")
                .addResult(retryResult)
                .failure()
        }
        binBuffer = binDecompressed.value.buffer()

        val datDecompressed = prsDecompress(datCursor)
        decompressProblems.addAll(datDecompressed.problems)
        if (datDecompressed !is Success) {
            return PwResult.build<BinDatQuestData>(logger)
                .addProblem(Severity.Error, "DAT decompression failed.")
                .failure()
        }
        datBuffer = datDecompressed.value.buffer()
    } else {
        binBuffer = binCursor.buffer()
        datBuffer = datCursor.buffer()
    }

    // --- Determine BinFormat: prefer the caller-supplied hint, else detect from bytes ---
    val binFormat = binFormatHint ?: run {
        val c = binBuffer.cursor()
        if (c.bytesLeft < 4) BinFormat.BB else when (c.int()) {
            468 -> BinFormat.DC_GC
            916, 920 -> BinFormat.PC
            else -> BinFormat.BB
        }
    }

    // --- Version candidates ---
    val candidates = if (version != null) listOf(version) else versionsFor(binFormat)

    val scores = candidates.mapIndexed { idx, v ->
        scoreCandidate(binBuffer, datBuffer, lenient, shiftJis, v, idx)
    }

    val winner = scores.minWithOrNull(candidateComparator(versionHint))!!

    val winnerResult = winner.parseResult

    if (!winner.threw && winnerResult is Success) {
        // Only the winning candidate gets the layout fingerprint and the text encoding check.
        val finished = finishQuestParse(
            winnerResult, binBuffer, datBuffer, lenient, shiftJis, winner.version,
        )
        val result = PwResult.build<BinDatQuestData>(logger)
        for (p in decompressProblems) result.addProblem(p)
        result.addResult(finished)
        return if (finished is Success) {
            result.success(BinDatQuestData(finished.value, compressed))
        } else {
            result.failure()
        }
    }

    // All candidates failed.
    if (lenient) {
        // Caller already requested lenient; scoring already used it. If all candidates still
        // threw, this is a genuine parse failure — do not retry.
        val result = PwResult.build<BinDatQuestData>(logger)
        for (p in decompressProblems) result.addProblem(p)
        if (winnerResult != null) result.addResult(winnerResult)
        return result.failure()
    }

    // All candidates failed strict — fall back to lenient with the format default.
    val fallbackVersion = candidates.first()
    val fallbackResult = try {
        parseBinDatFromDecompressed(
            binBuffer.cursor(),
            datBuffer.cursor(),
            lenient = true,
            shiftJis,
            fallbackVersion,
        )
    } catch (e: Exception) {
        PwResult.build<Quest>(logger)
            .addProblem(Severity.Error, "Couldn't parse file.", cause = e)
            .failure()
    }

    val result = PwResult.build<BinDatQuestData>(logger)
    for (p in decompressProblems) result.addProblem(p)
    result.addProblem(
        Severity.Warning,
        "No version candidate strict-parsed; falling back to lenient $fallbackVersion.",
    )

    if (fallbackResult !is Success) {
        result.addResult(fallbackResult)
        return result.failure()
    }

    result.addResult(fallbackResult)
    return result.success(BinDatQuestData(fallbackResult.value, compressed))
}

class QuestData(
    val quest: Quest,
    val version: Version,
    val online: Boolean,
)

/**
 * High level .qst parsing function that delegates to [parseQst], [parseBin] and [parseDat].
 */
fun parseQstToQuest(cursor: Cursor, lenient: Boolean = false): PwResult<QuestData> {
    val result = PwResult.build<QuestData>(logger)

    // Extract contained .dat and .bin files.
    val qstResult = parseQst(cursor, lenient)
    result.addResult(qstResult)

    if (qstResult !is Success) {
        return result.failure()
    }

    val version = qstResult.value.version
    val online = qstResult.value.online
    val files = qstResult.value.files
    var datFile: QstContainedFile? = null
    var binFile: QstContainedFile? = null
    var datCount = 0
    var binCount = 0

    for (file in files) {
        val fileName = file.filename.trim().lowercase()

        if (fileName.endsWith(".dat")) {
            if (++datCount > 1) result.addProblem(Severity.Warning, "QST contains multiple DAT files; using last: ${file.filename.trim()}.")
            datFile = file
        } else if (fileName.endsWith(".bin")) {
            if (++binCount > 1) result.addProblem(Severity.Warning, "QST contains multiple BIN files; using last: ${file.filename.trim()}.")
            binFile = file
        }
    }

    if (datFile == null) {
        return result.addProblem(Severity.Error, "File contains no DAT file.").failure()
    }

    if (binFile == null) {
        return result.addProblem(Severity.Error, "File contains no BIN file.").failure()
    }

    val binBase = binFile.filename.trim().substringBeforeLast('.')
    val shiftJis = binBase.endsWith("_j")

    // Derive the BIN format from the QST version. The 920-byte header is ambiguous
    // without its container: BBBase has the same code offset as padded PC.
    val binFormatFromVersion = when (version) {
        Version.BB_V4 -> BinFormat.BB
        Version.PC_NTE, Version.PC_V2 -> BinFormat.PC
        else -> BinFormat.DC_GC
    }

    val binData: Buffer
    val datData: Buffer
    if (online) {
        binData = binFile.data
        datData = datFile.data
    } else {
        val decodedBin = decodeQstFile(binFile, false)
        val decodedDat = decodeQstFile(datFile, false)
        result.addResult(decodedBin)
        result.addResult(decodedDat)
        if (decodedBin !is Success || decodedDat !is Success) return result.failure()
        binData = decodedBin.value
        datData = decodedDat.value
    }
    val questResult = parseBinDatToQuestAutoDetect(
        binData.cursor(),
        datData.cursor(),
        lenient,
        shiftJis = shiftJis,
        binFormatHint = binFormatFromVersion,
        versionHint = version,
    )
    result.addResult(questResult)

    if (questResult !is Success) {
        return result.failure()
    }

    questResult.value.quest.qstMetadata = QstMetadata(
        sourceVersion = version,
        online = online,
        xbox = qstResult.value.xbox,
        binSeed = if (!online) binFile.data.getInt(4) else null,
        datSeed = if (!online) datFile.data.getInt(4) else null,
        binXbox = binFile.xboxFields,
        datXbox = datFile.xboxFields,
        binFilename = binFile.filename,
        datFilename = datFile.filename,
        binRawHeaderFilename = binFile.rawHeaderFilename,
        datRawHeaderFilename = datFile.rawHeaderFilename,
        binRawQuestName = binFile.rawQuestName,
        datRawQuestName = datFile.rawQuestName,
    )
    return result.success(QuestData(
        questResult.value.quest,
        version,
        online,
    ))
}

/**
 * Defaults to episode I.
 */
private fun getEpisode(rb: PwResultBuilder<*>, func0Segment: InstructionSegment): Episode {
    val setEpisode = func0Segment.instructions.find {
        it.opcode == OP_SET_EPISODE_V3_V4
    }

    if (setEpisode == null) {
        logger.debug { "Function 0 has no set_episode instruction." }
        return Episode.I
    }

    if (setEpisode.args.isEmpty()) {
        rb.addProblem(Severity.Warning, "set_episode instruction in function 0 has no arguments.")
        return Episode.I
    }

    return when (val episode = setEpisode.args[0].value) {
        0 -> Episode.I
        1 -> Episode.II
        2 -> Episode.IV
        else -> {
            rb.addProblem(
                Severity.Warning,
                "Unknown episode $episode in function 0 set_episode instruction."
            )
            Episode.I
        }
    }
}

/**
 * Returns a pair of (hardEntryLabels, npcEntryLabels).
 *
 * Hard entry labels are unconditional instruction entry points: label 0 and any script labels
 * embedded in objects.
 *
 * NPC entry labels come from friendly NPC scriptLabel fields. They are treated as instruction
 * entry points only when they do not coincide with a data or string segment already discovered
 * via the hard entry labels (see [parseBytecode]).
 */
private fun extractScriptEntryPoints(
    objects: List<QuestObject>,
    npcs: List<QuestNpc>,
): Pair<Set<Int>, Set<Int>> {
    val hardEntryPoints = mutableSetOf(0)
    val npcEntryPoints = mutableSetOf<Int>()

    objects.forEach { obj ->
        hardEntryPoints.addAll(scriptLabelsForObject(obj))
    }

    // Parsing is intentionally conservative: before map designation is analyzed we cannot tell
    // whether the area-dependent D0-D7/110-112 records are scripted city NPCs or enemies. Extra
    // candidate labels are harmless here; exact floor attribution below uses isScriptedNpc after
    // mapAreaId has been resolved.
    npcs.filter { it.scriptLabel > 0 }.forEach { npc -> npcEntryPoints.add(npc.scriptLabel) }

    return hardEntryPoints to npcEntryPoints
}

/**
 * Extracts persistent map-object particles. TObjParticle uses param1 as the effect ID; its
 * 0x0240 alias has the same constructor. Episode IV's 0x0300 constructor also reads param1
 * as its effect ID. TObjItemLight always spawns effect 0x1CA.
 */
private fun extractDatObjectParticleSpawns(objects: List<QuestObject>): List<ParticleSpawn> =
    objects.mapNotNull { obj ->
        val typeId = obj.typeId.toInt() and 0xFFFF
        if (typeId != 0x0001 && typeId != 0x0240 && typeId != 0x0300 && typeId != 0x0016) return@mapNotNull null
        val particleId = if (typeId == 0x0016) 0x1CA else obj.data.getFloat(40).toInt()
        if (particleId !in 0 until 0x240) return@mapNotNull null

        ParticleSpawn(
            origin = ParticleSpawnOrigin.EntityPosition(
                entityId = (obj.id.toInt() + 0x4000) and 0xFFFF,
                yOffset = 0,
            ),
            particleId = particleId,
            lifetimeFrames = null,
            source = ParticleSpawnSource.DatObject(typeId, obj.id.toInt()),
            // param4 == 1 raises the client's distance-related emitter flag and draw range.
            hasExtendedDrawRange = typeId != 0x0016 && obj.data.getInt(52) == 1,
            executionFloorIds = setOf(obj.floorId),
        )
    }

/**
 * Derives every fixed quest particle emitter from the current DAT entities and BIN bytecode.
 * This is intentionally side-effect free so editor models can recompute the result after edits.
 */
fun getQuestParticleSpawns(
    bytecodeIr: BytecodeIr,
    objects: List<QuestObject>,
    npcs: List<QuestNpc>,
): List<ParticleSpawn> {
    val spawns = extractDatObjectParticleSpawns(objects).toMutableList()
    val instructionSegments = bytecodeIr.instructionSegments()
    if (instructionSegments.none { 0 in it.labels }) return spawns

    var cfg: ControlFlowGraph? = null
    val createCfg = {
        cfg ?: ControlFlowGraph.create(bytecodeIr).also { cfg = it }
    }
    spawns += getParticleSpawns(
        instructionSegments,
        extractScriptEntryPointFloorIds(objects, npcs),
        createCfg,
    )
    return spawns
}

/** Derives fixed spatial callback registrations from reachable quest script paths. */
fun getQuestScriptSpatialInteractions(
    bytecodeIr: BytecodeIr,
    objects: List<QuestObject>,
    npcs: List<QuestNpc>,
): List<world.phantasmal.psolib.asm.dataFlowAnalysis.ScriptSpatialInteraction> {
    val instructionSegments = bytecodeIr.instructionSegments()
    if (instructionSegments.none { 0 in it.labels }) return emptyList()
    val cfg = ControlFlowGraph.create(bytecodeIr)
    val executionFloors = world.phantasmal.psolib.asm.dataFlowAnalysis.computeExecutionFloors(
        cfg,
        instructionSegments,
        extractScriptEntryPointFloorIds(objects, npcs),
    )
    return world.phantasmal.psolib.asm.dataFlowAnalysis.getScriptSpatialInteractions(
        cfg,
        instructionSegments,
        executionFloors,
    )
}

/** Active DAT NPC callback label, excluding enemy records that reuse param5 for other data. */
fun QuestNpc.activeScriptLabelOrNull(): Int? = scriptLabel.takeIf { isScriptedNpc(this) }

/** Derives positioned, client-reachable NPC creations from V2, V3, or V4 quest bytecode. */
fun getQuestScriptNpcSpawns(
    version: Version,
    episode: Episode,
    bytecodeIr: BytecodeIr,
    objects: List<QuestObject>,
    npcs: List<QuestNpc>,
): List<ScriptNpcSpawn> {
    val instructionSegments = bytecodeIr.instructionSegments()
    if (instructionSegments.none { 0 in it.labels }) return emptyList()

    var cfg: ControlFlowGraph? = null
    return getScriptNpcSpawns(
        version,
        episode,
        instructionSegments,
        extractScriptEntryPointFloorIds(objects, npcs),
    ) {
        cfg ?: ControlFlowGraph.create(bytecodeIr).also { cfg = it }
    }
}

val Version.supportsScriptNpcPreview: Boolean
    get() = this == Version.DC_V2 ||
        this == Version.PC_V2 ||
        this == Version.GC_V3 ||
        this == Version.BB_V4

/**
 * Returns the map of active DAT script entry labels to the logical floor IDs where each label
 * is invoked, filtered by object mode and scripted NPC class rules.
 */
fun getActiveDatScriptEntryFloorIds(
    objects: List<QuestObject>,
    npcs: List<QuestNpc>,
): Map<Int, Set<Int>> = extractScriptEntryPointFloorIds(objects, npcs)

/**
 * DAT objects and NPCs invoke their script labels on the logical floor stored in their DAT
 * section. These are client-side script entry points that do not have an incoming BIN opcode,
 * so bytecode-only control-flow analysis cannot infer their execution floor.
 */
private fun extractScriptEntryPointFloorIds(
    objects: List<QuestObject>,
    npcs: List<QuestNpc>,
): Map<Int, Set<Int>> {
    val floorsByLabel = mutableMapOf<Int, MutableSet<Int>>()

    fun add(label: Int, floorId: Int) {
        floorsByLabel.getOrPut(label) { mutableSetOf() }.add(floorId)
    }

    objects.forEach { obj ->
        scriptLabelsForObject(obj).forEach { label -> add(label, obj.floorId) }
    }
    npcs.filter(::isScriptedNpc).forEach { npc -> add(npc.scriptLabel, npc.floorId) }

    return floorsByLabel
}

/** Script labels referenced by a DAT object, following the client's type-specific field rules. */
private fun scriptLabelsForObject(obj: QuestObject): List<Int> {
    return listOfNotNull(obj.activeScriptLabel)
}

/**
 * Whether the DAT enemy record is one of the NPC classes for which param5 is a script label.
 * Other enemy classes reuse the same field for unrelated configuration values.
 */
private fun isScriptedNpc(npc: QuestNpc): Boolean {
    val typeId = npc.typeId.toInt() and 0xFFFF
    val npcType = typeId in 0x0001..0x000E ||
        typeId in 0x0010..0x0022 ||
        typeId in 0x0024..0x0029 ||
        typeId in 0x002B..0x002D ||
        typeId in 0x0030..0x0033 ||
        typeId in 0x0045..0x0047 ||
        (typeId in 0x00D0..0x00D7 && npc.mapAreaId == 0) ||
        typeId in 0x00F0..0x0100 ||
        (typeId in 0x0110..0x0112 && npc.mapAreaId == 0) ||
        typeId == 0x00A9 ||
        typeId == 0x0118
    return npcType && npc.scriptLabel > 0
}

/**
 * Returns a .bin and .dat file in that order.
 */
fun writeQuestToBinDat(quest: Quest, version: Version): Pair<Buffer, Buffer> {
    val dat = writeDat(DatFile(
        objs = quest.objects.mapTo(mutableListOf()) { DatEntity(it.floorId, it.data) },
        npcs = quest.npcs.mapTo(mutableListOf()) { DatEntity(it.floorId, it.data) },
        events = quest.events,
        unknowns = quest.datUnknowns,
        cmRandomSpawns = quest.challengeData.cmRandomSpawns,
        cmMonsterMappings = quest.challengeData.cmMonsterMappings,
        cmConfigPool = quest.challengeData.cmConfigPool,
        layout = quest.datLayout,
    ))

    val binFormat = when (version) {
        Version.DC_NTE, Version.DC_V1, Version.DC_V2,
        Version.GC_NTE, Version.GC_V3 -> BinFormat.DC_GC
        Version.PC_NTE, Version.PC_V2 -> BinFormat.PC
        Version.BB_V4 -> BinFormat.BB
    }

    val (bytecode, labelOffsets) = writeBytecode(
        quest.bytecodeIr,
        binStringEncoding(binFormat, quest.shiftJis),
        version,
    )

    // BB's int32 "language" is not a language: it packs episode | max_players << 8 |
    // joinable << 16 | a4 << 24, and BB's id is quest_number | a6 << 16. DC/GC/PC only have a u8
    // (u16 on PC) language and a u16 quest number, so when converting a BB quest (or any quest
    // with out-of-range values) to those formats (a BB quest's packed value is never a language, even
    // when it happens to be in range), fall back to a real language (Japanese = 0 for
    // Shift-JIS quests, English = 1 otherwise, matching newserv's Language enum) and keep only
    // the quest_number half of the id. writeBin itself still rejects out-of-range values so that
    // nothing is silently truncated.
    val maxLanguage = if (binFormat == BinFormat.DC_GC) 0xFF else 0xFFFF
    val fromBb = quest.version == Version.BB_V4
    val language = when {
        binFormat == BinFormat.BB -> quest.language
        !fromBb && quest.language in 0..maxLanguage -> quest.language
        quest.shiftJis -> 0
        else -> 1
    }
    val questId =
        if (binFormat == BinFormat.BB || quest.id in 0..0xFFFF) quest.id else quest.id and 0xFFFF

    val bin = writeBin(BinFile(
        binFormat,
        questId,
        language,
        quest.name,
        quest.shortDescription,
        quest.longDescription,
        bytecode,
        labelOffsets,
        quest.shopItems,
        // A preserved offset belongs to the parsed bin layout; drop it when converting formats.
        if (binFormat == quest.binFormat) quest.bytecodeOffset else null,
        shiftJis = quest.shiftJis,
        layout = if (binFormat == quest.binFormat) quest.binLayout else null,
    ))

    return Pair(bin, dat)
}

/**
 * Creates a .qst file from [quest].
 */
fun writeQuestToQst(
    quest: Quest,
    filename: String,
    version: Version,
    online: Boolean,
    compressed: Boolean = true,
    metadata: QstMetadata? = quest.qstMetadata,
): Buffer {
    val (bin, dat) = writeQuestToBinDat(quest, version)
    val sourceMetadata = metadata?.takeIf { version == it.sourceVersion }

    val baseFilename = (filenameBase(filename) ?: filename).take(11)
    val questName = quest.name.take(if (version == Version.BB_V4) 23 else 31)

    val effectiveOnline = sourceMetadata?.online ?: online
    fun encode(buf: Buffer, seed: Int?): Buffer = when {
        !effectiveOnline -> encodeQstDownload(buf, seed ?: 0)
        compressed -> prsCompress(buf.cursor()).buffer()
        else -> buf
    }

    return writeQst(QstContent(
        version,
        effectiveOnline,
        terminalChunkForExactMultiple = !effectiveOnline || compressed,
        files = listOf(
            QstContainedFile(
                id = quest.id,
                filename = sourceMetadata?.datFilename ?: "$baseFilename.dat",
                questName = questName,
                data = encode(dat, sourceMetadata?.datSeed),
                xboxFields = sourceMetadata?.datXbox,
                rawHeaderFilename = sourceMetadata?.datRawHeaderFilename,
                rawQuestName = sourceMetadata?.datRawQuestName,
            ),
            QstContainedFile(
                id = quest.id,
                filename = sourceMetadata?.binFilename ?: "$baseFilename.bin",
                questName = questName,
                data = encode(bin, sourceMetadata?.binSeed),
                xboxFields = sourceMetadata?.binXbox,
                rawHeaderFilename = sourceMetadata?.binRawHeaderFilename,
                rawQuestName = sourceMetadata?.binRawQuestName,
            ),
        ),
        xbox = sourceMetadata?.xbox ?: false,
    ))
}
