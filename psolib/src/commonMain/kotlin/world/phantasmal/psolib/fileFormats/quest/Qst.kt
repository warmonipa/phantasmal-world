package world.phantasmal.psolib.fileFormats.quest

import mu.KotlinLogging
import world.phantasmal.core.PwResult
import world.phantasmal.core.Severity
import world.phantasmal.core.Success
import world.phantasmal.core.filenameBase
import world.phantasmal.psolib.Endianness
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.compression.prs.prsDecompress
import world.phantasmal.psolib.cursor.Cursor
import world.phantasmal.psolib.cursor.WritableCursor
import world.phantasmal.psolib.cursor.cursor
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

private val logger = KotlinLogging.logger {}

// .qst format
private const val DC_GC_PC_HEADER_SIZE = 60
private const val BB_HEADER_SIZE = 88
private const val XBOX_HEADER_SIZE = 84
private const val ONLINE_QUEST = 0x44
private const val DOWNLOAD_QUEST = 0xa6

// Chunks
private const val CHUNK_BODY_SIZE = 1024
private const val DC_GC_PC_CHUNK_HEADER_SIZE = 20
private const val DC_GC_PC_CHUNK_TRAILER_SIZE = 4
private const val DC_GC_PC_CHUNK_SIZE =
    CHUNK_BODY_SIZE + DC_GC_PC_CHUNK_HEADER_SIZE + DC_GC_PC_CHUNK_TRAILER_SIZE
private const val BB_CHUNK_HEADER_SIZE = 24
private const val BB_CHUNK_TRAILER_SIZE = 8
private const val BB_CHUNK_SIZE = CHUNK_BODY_SIZE + BB_CHUNK_HEADER_SIZE + BB_CHUNK_TRAILER_SIZE

class QstContent(
    val version: Version,
    val online: Boolean,
    val files: List<QstContainedFile>,
    val xbox: Boolean = false,
    /** Compressed transfers need a short last chunk when their size is a multiple of 1024. */
    val terminalChunkForExactMultiple: Boolean = false,
) {
    val metadata: QstMetadata
        get() {
            val bin = files.lastOrNull { it.filename.trim().endsWith(".bin", ignoreCase = true) }
            val dat = files.lastOrNull { it.filename.trim().endsWith(".dat", ignoreCase = true) }
            return QstMetadata(
                version, online, xbox,
                bin?.data?.takeIf { !online && it.size >= 8 }?.getInt(4),
                dat?.data?.takeIf { !online && it.size >= 8 }?.getInt(4),
                bin?.xboxFields, dat?.xboxFields, bin?.filename, dat?.filename,
                bin?.rawHeaderFilename, dat?.rawHeaderFilename,
                bin?.rawQuestName, dat?.rawQuestName,
            )
        }
}

data class QstXboxFields(
    val filename: String,
    val contentMeta: Int,
    val unused: Int,
    val rawFilename: String? = null,
)

data class QstMetadata(
    val sourceVersion: Version,
    val online: Boolean,
    val xbox: Boolean = false,
    val binSeed: Int? = null,
    val datSeed: Int? = null,
    val binXbox: QstXboxFields? = null,
    val datXbox: QstXboxFields? = null,
    val binFilename: String? = null,
    val datFilename: String? = null,
    val binRawHeaderFilename: String? = null,
    val datRawHeaderFilename: String? = null,
    val binRawQuestName: String? = null,
    val datRawQuestName: String? = null,
)

class QstContainedFile(
    val id: Int?,
    val filename: String,
    val questName: String?,
    val data: Buffer,
    val xboxFields: QstXboxFields? = null,
    val rawHeaderFilename: String? = null,
    val rawQuestName: String? = null,
)

/**
 * Low level parsing function for .qst files.
 */
fun parseQst(cursor: Cursor, lenient: Boolean = false): PwResult<QstContent> {
    val result = PwResult.build<QstContent>(logger)

    // A .qst file contains two headers that describe the embedded .dat and .bin files.
    // Read headers and contained files.
    val headers = parseHeaders(cursor)

    if (headers.size < 2) {
        return result
            .addProblem(
                Severity.Error,
                "This .qst file is corrupt.",
                "Corrupt .qst file, expected at least 2 headers but only found ${headers.size}.",
            )
            .failure()
    }

    var version: Version? = null
    var online: Boolean? = null

    for (header in headers) {
        if (version != null && header.version != version) {
            return result
                .addProblem(
                    Severity.Error,
                    "This .qst file is corrupt.",
                    "Corrupt .qst file, header version ${header.version} for file ${
                        header.filename
                    } doesn't match the previous header's version ${version}.",
                )
                .failure()
        }

        if (online != null && header.online != online) {
            return result
                .addProblem(
                    Severity.Error,
                    "This .qst file is corrupt.",
                    "Corrupt .qst file, header type ${
                        if (header.online) "\"online\"" else "\"download\""
                    } for file ${header.filename} doesn't match the previous header's type ${
                        if (online) "\"online\"" else "\"download\""
                    }.",
                )
                .failure()
        }

        version = header.version
        online = header.online
    }

    checkNotNull(version)
    checkNotNull(online)

    val parseFilesResult: PwResult<List<QstContainedFile>> = parseFiles(
        cursor,
        version,
        online,
        headers.associateBy { it.filename },
        lenient,
    )
    result.addResult(parseFilesResult)

    if (parseFilesResult !is Success) {
        return result.failure()
    }

    return result.success(
        QstContent(
            version,
            online,
            parseFilesResult.value,
            headers.first().xbox,
        )
    )
}

private class QstHeader(
    val version: Version,
    val online: Boolean,
    val questId: Int,
    val name: String,
    val filename: String,
    val size: Int,
    val xbox: Boolean,
    val xboxFields: QstXboxFields?,
    val rawFilename: String?,
    val rawName: String?,
)

private fun parseHeaders(cursor: Cursor): List<QstHeader> {
    val headers = mutableListOf<QstHeader>()

    var prevQuestId: Int? = null
    var prevFilename: String? = null

    // .qst files should have two headers. Some malformed files have more, so we tried to detect at
    // most 4 headers.
    repeat(4) {
        // Detect version and whether it's an online or download quest.
        val version: Version
        val online: Boolean

        val versionA = cursor.uByte().toInt()
        cursor.seek(1)
        val versionB = cursor.uByte().toInt()
        cursor.seek(-3)

        val xbox = versionB == XBOX_HEADER_SIZE && (versionA == ONLINE_QUEST || versionA == DOWNLOAD_QUEST)
        if (xbox) {
            version = Version.GC_V3
            online = versionA == ONLINE_QUEST
        } else if (versionA == BB_HEADER_SIZE && (versionB == ONLINE_QUEST || versionB == DOWNLOAD_QUEST)) {
            version = Version.BB_V4
            online = versionB == ONLINE_QUEST
        } else if (versionA == DC_GC_PC_HEADER_SIZE && (versionB == ONLINE_QUEST || versionB == DOWNLOAD_QUEST)) {
            version = Version.PC_V2
            online = versionB == ONLINE_QUEST
        } else if (versionB == DC_GC_PC_HEADER_SIZE) {
            val pos = cursor.position
            // Distinguish DC_V2 vs GC_V3 layout by the byte at offset 39 of the header.
            // The two layouts agree on name(32) at bytes 4..35 but differ in what
            // follows: GC writes a 4-byte zero pad then filename(16) at offset 40, while
            // DC writes a 3-byte zero pad then filename(16) at offset 39. So byte 39 is
            // structurally either the last byte of GC's zero pad (always 0) or the first
            // char of DC's filename (always >= 0x21 for any real ".bin"/".dat" name).
            //
            // qedit uses the same disambiguator (main.pas:4394-4408). The earlier check
            // of byte 35 was content-dependent — it relied on the header name being
            // shorter than 32 chars — and mis-detected GC quests like "PSO/Maximum
            // Attack 4th Stage -1B-" (name fills byte 35) as DC_V2.
            cursor.seek(39)
            version = if ((cursor.byte().toInt() and 0xff) < 3) {
                Version.GC_V3
            } else {
                Version.DC_V2
            }

            cursor.seekStart(pos)

            online = when (versionA) {
                ONLINE_QUEST -> true
                DOWNLOAD_QUEST -> false
                else -> return@repeat
            }
        } else {
            return@repeat
        }

        // Read header.
        val headerSize: Int
        val questId: Int
        val name: String
        val filename: String
        val size: Int
        var rawName: String? = null
        var rawFilename: String? = null

        fun readHeaderString(length: Int): Pair<String, String?> {
            val raw = cursor.stringAscii(length, nullTerminated = false, dropRemaining = true)
            val decoded = raw.substringBefore('\u0000')
            return decoded to raw.takeIf { it.drop(decoded.length + 1).any { char -> char != '\u0000' } }
        }

        when (version) {
            Version.DC_NTE, Version.DC_V1, Version.DC_V2 -> {
                cursor.seek(1) // Skip online/download.
                questId = cursor.uByte().toInt()
                headerSize = cursor.uShort().toInt()
                name = readHeaderString(32).also { rawName = it.second }.first
                cursor.seek(3)
                filename = readHeaderString(16).also { rawFilename = it.second }.first
                cursor.seek(1)
                size = cursor.int()
            }

            Version.GC_NTE, Version.GC_V3 -> {
                cursor.seek(1) // Skip online/download.
                questId = cursor.uByte().toInt()
                headerSize = cursor.uShort().toInt()
                name = readHeaderString(32).also { rawName = it.second }.first
                cursor.seek(4)
                filename = readHeaderString(16).also { rawFilename = it.second }.first
                size = cursor.int()
            }

            Version.PC_NTE, Version.PC_V2 -> {
                headerSize = cursor.uShort().toInt()
                cursor.seek(1) // Skip online/download.
                questId = cursor.uByte().toInt()
                name = readHeaderString(32).also { rawName = it.second }.first
                cursor.seek(4)
                filename = readHeaderString(16).also { rawFilename = it.second }.first
                size = cursor.int()
            }

            Version.BB_V4 -> {
                headerSize = cursor.uShort().toInt()
                cursor.seek(2) // Skip online/download.
                questId = cursor.uShort().toInt()
                cursor.seek(38)
                filename = readHeaderString(16).also { rawFilename = it.second }.first
                size = cursor.int()
                name = readHeaderString(24).also { rawName = it.second }.first
            }
        }

        val xboxFields = if (xbox) {
            val (xboxFilename, rawXboxFilename) = readHeaderString(16)
            QstXboxFields(xboxFilename, cursor.int(), cursor.int(), rawXboxFilename)
        } else null

        // Use some simple heuristics to figure out whether the file contains more than two headers.
        // Some malformed .qst files have extra headers.
        if (
            prevQuestId != null &&
            prevFilename != null &&
            (questId != prevQuestId || filenameBase(filename) != filenameBase(prevFilename!!))
        ) {
            cursor.seek(-headerSize)
            return@repeat
        }

        prevQuestId = questId
        prevFilename = filename

        headers.add(
            QstHeader(
                version,
                online,
                questId,
                name,
                filename,
                size,
                xbox,
                xboxFields,
                rawFilename,
                rawName,
            )
        )
    }

    return headers
}

private class QstFileData(
    val name: String,
    val expectedSize: Int?,
    val cursor: WritableCursor,
    var chunkNos: MutableSet<Int>,
)

private fun parseFiles(
    cursor: Cursor,
    version: Version,
    online: Boolean,
    headers: Map<String, QstHeader>,
    lenient: Boolean,
): PwResult<List<QstContainedFile>> {
    val result = PwResult.build<List<QstContainedFile>>(logger)

    // Files are interleaved in 1048 or 1056 byte chunks, depending on the version.
    // Each chunk has a 20 or 24 byte header, 1024 byte data segment and a 4 or 8 byte trailer.
    val files = mutableMapOf<String, QstFileData>()

    val chunkSize: Int // Size including padding, header and trailer.
    val trailerSize: Int

    when (version) {
        Version.DC_NTE, Version.DC_V1, Version.DC_V2,
        Version.GC_NTE, Version.GC_V3,
        Version.PC_NTE, Version.PC_V2,
        -> {
            chunkSize = DC_GC_PC_CHUNK_SIZE
            trailerSize = DC_GC_PC_CHUNK_TRAILER_SIZE
        }

        Version.BB_V4 -> {
            chunkSize = BB_CHUNK_SIZE
            trailerSize = BB_CHUNK_TRAILER_SIZE
        }
    }

    while (cursor.bytesLeft >= chunkSize) {
        val startPosition = cursor.position

        // Read chunk header.
        val chunkNo: Int
        val command: Int
        val declaredSize: Int

        when (version) {
            Version.DC_NTE, Version.DC_V1, Version.DC_V2,
            Version.GC_NTE, Version.GC_V3,
            -> {
                command = cursor.uByte().toInt()
                chunkNo = cursor.uByte().toInt()
                declaredSize = cursor.uShort().toInt()
            }

            Version.PC_NTE, Version.PC_V2 -> {
                declaredSize = cursor.uShort().toInt()
                command = cursor.uByte().toInt()
                chunkNo = cursor.uByte().toInt()
            }

            Version.BB_V4 -> {
                declaredSize = cursor.uShort().toInt()
                command = cursor.uShort().toInt()
                chunkNo = cursor.int()
            }
        }

        val expectedCommand = if (online) 0x13 else 0xA7
        if (command != expectedCommand) {
            result.addProblem(
                if (lenient) Severity.Warning else Severity.Error,
                "QST chunk $chunkNo has command 0x${command.toString(16)} instead of 0x${expectedCommand.toString(16)}.",
            )
            if (!lenient) return result.failure()
        }
        val expectedSize = if (version == Version.BB_V4) 0x041C else 0x0418
        if (declaredSize != expectedSize) {
            val knownBbPaddingVariant = version == Version.BB_V4 && declaredSize == 0x0420
            result.addProblem(
                if (lenient || knownBbPaddingVariant) Severity.Warning else Severity.Error,
                "QST chunk $chunkNo declares size 0x${declaredSize.toString(16)} instead of 0x${expectedSize.toString(16)}.",
            )
            if (!lenient && !knownBbPaddingVariant) return result.failure()
        }

        val fileName = cursor.stringAscii(16, nullTerminated = true, dropRemaining = true)

        val file = files.getOrPut(fileName) {
            val header = headers[fileName]
            QstFileData(
                fileName,
                header?.size,
                Buffer.withCapacity(
                    header?.size ?: (10 * CHUNK_BODY_SIZE),
                    Endianness.Little
                ).cursor(),
                mutableSetOf()
            )
        }

        if (chunkNo in file.chunkNos) {
            result.addProblem(
                Severity.Warning,
                "File chunk Int $chunkNo of file $fileName was already encountered, overwriting previous chunk.",
            )
        } else {
            file.chunkNos.add(chunkNo)
        }

        // Read file data.
        var size = cursor.seek(CHUNK_BODY_SIZE).int()
        cursor.seek(-CHUNK_BODY_SIZE - 4)

        if (size > CHUNK_BODY_SIZE) {
            result.addProblem(
                Severity.Warning,
                "Data segment size of $size is larger than expected maximum size, reading just $CHUNK_BODY_SIZE bytes.",
            )
            size = CHUNK_BODY_SIZE
        }

        val data = cursor.take(size)
        val chunkPosition = chunkNo * CHUNK_BODY_SIZE
        file.cursor.size = max(chunkPosition + size, file.cursor.size)
        file.cursor.seekStart(chunkPosition).writeCursor(data)

        // Skip the padding and the trailer.
        cursor.seek(CHUNK_BODY_SIZE - data.size + trailerSize)

        check(cursor.position == startPosition + chunkSize) {
            "Read ${
                cursor.position - startPosition
            } file chunk message bytes instead of expected ${chunkSize}."
        }
    }

    if (cursor.hasBytesLeft()) {
        result.addProblem(Severity.Warning, "${cursor.bytesLeft} Bytes left in file.")
    }

    for (file in files.values) {
        // Clean up file properties.
        file.cursor.seekStart(0)
        file.chunkNos = file.chunkNos.sorted().toMutableSet()

        // Check whether the expected size was correct.
        if (file.expectedSize != null && file.cursor.size != file.expectedSize) {
            result.addProblem(
                Severity.Warning,
                "File ${file.name} has an actual size of ${
                    file.cursor.size
                } instead of the expected size ${file.expectedSize}.",
            )
        }

        // Detect missing file chunks.
        val actualSize = max(file.cursor.size, file.expectedSize ?: 0)
        val expectedChunkCount = ceil(actualSize.toDouble() / CHUNK_BODY_SIZE).toInt()

        for (chunkNo in 0 until expectedChunkCount) {
            if (chunkNo !in file.chunkNos) {
                result.addProblem(
                    Severity.Warning,
                    "File ${file.name} is missing chunk ${chunkNo}.",
                )
            }
        }
    }

    return result.success(
        files.values.map { file ->
            val header = headers[file.name]
            QstContainedFile(
                header?.questId,
                file.name,
                header?.name,
                file.cursor.seekStart(0).buffer(),
                header?.xboxFields,
                header?.rawFilename,
                header?.rawName,
            )
        }
    )
}

fun writeQst(qst: QstContent): Buffer {
    // A full final chunk never signals completion to PSO clients. This extra
    // transfer byte is safe only for PRS/DLQ, whose decoders stop before it.
    val files = qst.files.map { file ->
        if (!qst.terminalChunkForExactMultiple || file.data.size % CHUNK_BODY_SIZE != 0) file else {
            val data = Buffer.withSize(file.data.size + 1)
            file.data.copyInto(data)
            QstContainedFile(file.id, file.filename, file.questName, data, file.xboxFields,
                file.rawHeaderFilename, file.rawQuestName)
        }
    }
    val fileHeaderSize: Int
    val chunkSize: Int

    when (qst.version) {
        Version.DC_NTE, Version.DC_V1, Version.DC_V2,
        Version.GC_NTE, Version.GC_V3,
        Version.PC_NTE, Version.PC_V2 -> {
            fileHeaderSize = if (qst.xbox) XBOX_HEADER_SIZE else DC_GC_PC_HEADER_SIZE
            chunkSize = DC_GC_PC_CHUNK_SIZE
        }
        Version.BB_V4 -> {
            fileHeaderSize = BB_HEADER_SIZE
            chunkSize = BB_CHUNK_SIZE
        }
    }

    val totalSize = files.sumOf {
        fileHeaderSize + ceil(it.data.size.toDouble() / CHUNK_BODY_SIZE).toInt() * chunkSize
    }

    val buffer = Buffer.withCapacity(totalSize)
    val cursor = buffer.cursor()

    require(!qst.xbox || qst.version == Version.GC_V3)
    writeFileHeaders(cursor, files, qst.version, qst.online, fileHeaderSize)
    writeFileChunks(cursor, files, qst.version, qst.online)

    check(cursor.position == totalSize) {
        "Expected a final file size of $totalSize, but got ${cursor.position}."
    }

    return buffer
}

private fun writeFileHeaders(
    cursor: WritableCursor,
    files: List<QstContainedFile>,
    version: Version,
    online: Boolean,
    headerSize: Int,
) {
    val maxId: Int
    val maxQuestNameLength: Int

    if (version == Version.BB_V4) {
        maxId = 0xffff
        maxQuestNameLength = 23
    } else {
        maxId = 0xff
        maxQuestNameLength = 31
    }

    for (file in files) {
        val fileId = if (file.id != null && file.id !in 0..maxId) {
            val truncatedId = file.id and maxId
            logger.warn {
                "Quest ID ${file.id} is outside the valid range 0-$maxId for ${version} quests. " +
                        "Truncating to $truncatedId."
            }
            truncatedId
        } else {
            file.id
        }
        require(file.questName == null || file.questName.length <= maxQuestNameLength) {
            "File ${file.filename} has a quest name longer than $maxQuestNameLength characters (${file.questName})."
        }
        require(file.filename.length <= 15) {
            "File ${file.filename} has a filename longer than 15 characters."
        }

        when (version) {
            Version.DC_NTE, Version.DC_V1, Version.DC_V2 -> {
                cursor.writeUByte((if (online) ONLINE_QUEST else DOWNLOAD_QUEST).toUByte())
                cursor.writeUByte(fileId?.toUByte() ?: 0u)
                cursor.writeUShort(headerSize.toUShort())
                cursor.writeStringAscii(preservedHeaderString(file.rawQuestName, file.questName ?: file.filename), 32)
                cursor.writeByte(0)
                cursor.writeByte(0)
                cursor.writeByte(0)
                cursor.writeStringAscii(preservedHeaderString(file.rawHeaderFilename, file.filename), 16)
                cursor.writeByte(0)
                cursor.writeInt(file.data.size)
            }

            Version.GC_NTE, Version.GC_V3 -> {
                cursor.writeUByte((if (online) ONLINE_QUEST else DOWNLOAD_QUEST).toUByte())
                cursor.writeUByte(fileId?.toUByte() ?: 0u)
                cursor.writeUShort(headerSize.toUShort())
                cursor.writeStringAscii(preservedHeaderString(file.rawQuestName, file.questName ?: file.filename), 32)
                cursor.writeInt(0)
                cursor.writeStringAscii(preservedHeaderString(file.rawHeaderFilename, file.filename), 16)
                cursor.writeInt(file.data.size)
            }

            Version.PC_NTE, Version.PC_V2 -> {
                cursor.writeUShort(headerSize.toUShort())
                cursor.writeUByte((if (online) ONLINE_QUEST else DOWNLOAD_QUEST).toUByte())
                cursor.writeUByte(fileId?.toUByte() ?: 0u)
                cursor.writeStringAscii(preservedHeaderString(file.rawQuestName, file.questName ?: file.filename), 32)
                cursor.writeInt(0)
                cursor.writeStringAscii(preservedHeaderString(file.rawHeaderFilename, file.filename), 16)
                cursor.writeInt(file.data.size)
            }

            Version.BB_V4 -> {
                cursor.writeUShort(headerSize.toUShort())
                cursor.writeUShort((if (online) ONLINE_QUEST else DOWNLOAD_QUEST).toUShort())
                cursor.writeUShort(fileId?.toUShort() ?: 0u)
                repeat(38) { cursor.writeByte(0) }
                cursor.writeStringAscii(preservedHeaderString(file.rawHeaderFilename, file.filename), 16)
                cursor.writeInt(file.data.size)
                cursor.writeStringAscii(preservedHeaderString(file.rawQuestName, file.questName ?: file.filename), 24)
            }
        }
        if (headerSize == XBOX_HEADER_SIZE) {
            val fields = file.xboxFields ?: QstXboxFields("", 0, 0)
            cursor.writeStringAscii(preservedHeaderString(fields.rawFilename, fields.filename), 16)
            cursor.writeInt(fields.contentMeta)
            cursor.writeInt(fields.unused)
        }
    }
}

private fun preservedHeaderString(raw: String?, value: String): String =
    raw?.takeIf { it.substringBefore('\u0000') == value } ?: value

private class FileToChunk(
    var no: Int,
    val data: Cursor,
    val name: String,
)

private fun writeFileChunks(
    cursor: WritableCursor,
    files: List<QstContainedFile>,
    version: Version,
    online: Boolean,
) {
    // Files are interleaved in chunks. Each chunk has a header, fixed-size data segment and a
    // trailer.
    val filesToChunk = files.map { file ->
        FileToChunk(
            no = 0,
            data = file.data.cursor(),
            name = file.filename,
        )
    }
    var done = 0

    while (done < filesToChunk.size) {
        for (fileToChunk in filesToChunk) {
            if (fileToChunk.data.hasBytesLeft()) {
                if (
                    !writeFileChunk(
                        cursor,
                        fileToChunk.data,
                        fileToChunk.no++,
                        fileToChunk.name,
                        version,
                        online,
                    )
                ) {
                    done++
                }
            }
        }
    }

    for (fileToChunk in filesToChunk) {
        val expectedChunks = ceil(fileToChunk.data.size.toDouble() / CHUNK_BODY_SIZE).toInt()

        check(fileToChunk.no == expectedChunks) {
            """Expected to write $expectedChunks chunks for file "${
                fileToChunk.name
            }" but ${fileToChunk.no} where written."""
        }
    }
}

/**
 * Returns true if there are bytes left to write in [data], false otherwise.
 */
private fun writeFileChunk(
    cursor: WritableCursor,
    data: Cursor,
    chunkNo: Int,
    name: String,
    version: Version,
    online: Boolean,
): Boolean {
    val command = if (online) 0x13 else 0xA7
    when (version) {
        Version.DC_NTE, Version.DC_V1, Version.DC_V2,
        Version.GC_NTE, Version.GC_V3,
        -> {
            cursor.writeByte(command.toByte())
            cursor.writeUByte(chunkNo.toUByte())
            cursor.writeShort(DC_GC_PC_CHUNK_SIZE.toShort())
        }

        Version.PC_NTE, Version.PC_V2 -> {
            cursor.writeShort(DC_GC_PC_CHUNK_SIZE.toShort())
            cursor.writeByte(command.toByte())
            cursor.writeUByte(chunkNo.toUByte())
        }

        Version.BB_V4 -> {
            cursor.writeByte(28)
            cursor.writeByte(4)
            cursor.writeByte(command.toByte())
            cursor.writeByte(0)
            cursor.writeInt(chunkNo)
        }
    }

    cursor.writeStringAscii(name, 16)

    val size = min(CHUNK_BODY_SIZE, data.bytesLeft)
    cursor.writeCursor(data.take(size))

    // Padding.
    repeat(CHUNK_BODY_SIZE - size) {
        cursor.writeByte(0)
    }

    cursor.writeInt(size)

    if (version == Version.BB_V4) {
        cursor.writeInt(0)
    }

    return data.hasBytesLeft()
}

// Download quests use the V2 stream cipher on the PRS payload, including on GC and Xbox.
internal fun cryptDlq(data: Buffer, seed: Int) {
    val cipher = PsoV2Random(seed.toUInt())
    for (offset in 0 until data.size step 4) {
        val key = cipher.next().toInt()
        for (i in 0 until min(4, data.size - offset)) {
            data.setByte(offset + i, (data.getByte(offset + i).toInt() xor (key ushr (8 * i))).toByte())
        }
    }
}

fun decodeQstFile(file: QstContainedFile, online: Boolean): PwResult<Buffer> {
    val result = PwResult.build<Buffer>(logger)
    val data = file.data
    if (!online && data.size < 8) {
        return result.addProblem(Severity.Error, "Download quest payload is missing its header.").failure()
    }
    val prs = if (online) data else data.slice(8, data.size - 8).also { cryptDlq(it, data.getInt(4)) }
    val decoded = prsDecompress(prs.cursor())
    result.addResult(decoded)
    if (decoded !is Success) return result.failure()
    val buffer = decoded.value.buffer()
    if (!online && (data.getInt(0) < 0 || buffer.size != data.getInt(0))) {
        return result.addProblem(Severity.Error, "Download quest decompressed size does not match its header.").failure()
    }
    return result.success(buffer)
}

private fun encodeDlq(data: Buffer, seed: Int): Buffer {
    val compressed = world.phantasmal.psolib.compression.prs.prsCompress(data.cursor()).buffer()
    cryptDlq(compressed, seed)
    val out = Buffer.withSize(8 + compressed.size)
    out.setInt(0, data.size).setInt(4, seed)
    compressed.copyInto(out, 8)
    return out
}

internal fun encodeQstDownload(data: Buffer, seed: Int): Buffer = encodeDlq(data, seed)
