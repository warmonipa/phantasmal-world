package world.phantasmal.psolib.fileFormats.quest

import mu.KotlinLogging
import world.phantasmal.core.Success
import world.phantasmal.psolib.asm.BytecodeIr
import world.phantasmal.psolib.asm.DataSegment
import world.phantasmal.psolib.asm.InstructionSegment
import world.phantasmal.psolib.asm.codeToOpcode
import world.phantasmal.psolib.compression.prs.prsDecompress
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.fileFormats.ninja.XvrTexture
import world.phantasmal.psolib.fileFormats.ninja.parseXvm

private val logger = KotlinLogging.logger {}
private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
private const val MAX_DIMENSION = 2048

/** The client holds one board image for the whole quest. */
fun imageBoardImage(ir: BytecodeIr): XvrTexture? {
    val call = ir.segments.filterIsInstance<InstructionSegment>()
        .flatMap { it.instructions }
        .firstOrNull { it.opcode === codeToOpcode(0xF8EE) }
    if (call != null) {
        val size = call.args.getOrNull(0)?.coerceInt()
        val label = call.args.getOrNull(1)?.coerceInt()
        val segment = ir.segments.filterIsInstance<DataSegment>()
            .firstOrNull { label in it.labels }
        if (size == null || size !in 1..MAX_IMAGE_BYTES || segment == null) {
            logger.warn { "Image Board has an invalid call_image_data reference." }
            return null
        }
        return decodeBoardImage(segment, size).also {
            if (it == null) logger.warn { "Image Board's call_image_data picture is malformed." }
        }
    }
    val candidates = ir.segments.filterIsInstance<DataSegment>()
        .mapNotNull { decodeBoardImage(it, null) }
    return candidates.singleOrNull()
}

private fun decodeBoardImage(segment: DataSegment, expectedSize: Int?): XvrTexture? {
    if (segment.data.size !in 1..MAX_IMAGE_BYTES) return null
    return try {
        val decoded = prsDecompress(segment.data.cursor(), MAX_IMAGE_BYTES)
        if (decoded !is Success || expectedSize != null && decoded.value.size != expectedSize)
            return null
        val xvm = parseXvm(decoded.value)
        if (xvm !is Success) return null
        val texture = xvm.value.textures.singleOrNull() ?: return null
        if (texture.width !in 1..MAX_DIMENSION ||
            texture.height !in 1..MAX_DIMENSION ||
            texture.format.second !in setOf(2, 3, 6, 7) ||
            texture.size < requiredBytes(texture)) return null
        texture
    } catch (e: Exception) {
        logger.warn(e) { "Could not decode Image Board picture." }
        null
    }
}

private fun requiredBytes(texture: XvrTexture): Int = when (texture.format.second) {
    2, 3 -> texture.width * texture.height * 2
    6 -> ((texture.width + 3) / 4) * ((texture.height + 3) / 4) * 8
    7 -> ((texture.width + 3) / 4) * ((texture.height + 3) / 4) * 16
    else -> Int.MAX_VALUE
}
