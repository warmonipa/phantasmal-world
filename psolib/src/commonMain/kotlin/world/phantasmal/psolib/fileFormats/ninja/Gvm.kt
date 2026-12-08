package world.phantasmal.psolib.fileFormats.ninja

import world.phantasmal.psolib.Endianness
import world.phantasmal.psolib.cursor.Cursor

class Gvm(val textures: List<GvrTexture>)

class GvrTexture(
    val id: Int,
    val name: String,
    val format: Int,
    val width: Int,
    val height: Int,
    val rgba: ByteArray,
)

/** Parses a GameCube texture archive and decodes the base level into row-major RGBA8. */
fun parseGvm(cursor: Cursor): Gvm {
    cursor.endianness = Endianness.Little
    require(cursor.stringAscii(4, false) == "GVMH") { "Missing GVMH header" }
    val headerSize = cursor.int()
    require(headerSize >= 4 && headerSize <= cursor.bytesLeft) { "Invalid GVMH size $headerSize" }
    val header = cursor.take(headerSize)
    header.endianness = Endianness.Big
    val flags = header.uShort().toInt()
    val count = header.uShort().toInt()
    val entries = List(count) { index ->
        val id = header.uShort().toInt()
        val name = if (flags and 8 != 0) header.stringAscii(28) else "tex$index"
        if (flags and 4 != 0) header.seek(2)
        if (flags and 2 != 0) header.seek(2)
        if (flags and 1 != 0) header.seek(4)
        id to name
    }
    val textures = entries.map { (id, name) ->
        cursor.endianness = Endianness.Little
        require(cursor.bytesLeft >= 8 && cursor.stringAscii(4, false) == "GVRT") { "Missing GVRT chunk" }
        val size = cursor.int()
        require(size >= 8 && size <= cursor.bytesLeft) { "Invalid GVRT size $size" }
        val chunk = cursor.take(size)
        chunk.endianness = Endianness.Big
        chunk.seek(3)
        val format = chunk.uByte().toInt()
        val width = chunk.uShort().toInt()
        val height = chunk.uShort().toInt()
        require(width > 0 && height > 0 && width.toLong() * height <= Int.MAX_VALUE / 4) { "Invalid GVR dimensions" }
        GvrTexture(id, name, format, width, height, decodeGvr(format, width, height, chunk))
    }
    return Gvm(textures)
}

private fun decodeGvr(format: Int, width: Int, height: Int, source: Cursor): ByteArray {
    val rgba = ByteArray(width * height * 4)
    fun put(x: Int, y: Int, r: Int, g: Int, b: Int, a: Int) {
        if (x >= width || y >= height) return
        val offset = (y * width + x) * 4
        rgba[offset] = r.toByte(); rgba[offset + 1] = g.toByte()
        rgba[offset + 2] = b.toByte(); rgba[offset + 3] = a.toByte()
    }
    fun rgb565(c: Int): IntArray = intArrayOf((c shr 11) * 255 / 31, (c shr 5 and 63) * 255 / 63, (c and 31) * 255 / 31, 255)
    when (format) {
        0xE -> for (ty in 0 until height step 8) for (tx in 0 until width step 8) {
            for (sy in 0..4 step 4) for (sx in 0..4 step 4) {
                val c0 = source.uShort().toInt(); val c1 = source.uShort().toInt()
                val bits = source.int()
                val a = rgb565(c0); val b = rgb565(c1)
                val palette = Array(4) { IntArray(4) }
                palette[0] = a; palette[1] = b
                for (i in 0..3) {
                    palette[2][i] = if (c0 > c1) (2 * a[i] + b[i]) / 3 else (a[i] + b[i]) / 2
                    palette[3][i] = if (c0 > c1) (a[i] + 2 * b[i]) / 3 else 0
                }
                for (p in 0 until 16) {
                    val color = palette[bits ushr (30 - 2 * p) and 3]
                    put(tx + sx + p % 4, ty + sy + p / 4, color[0], color[1], color[2], color[3])
                }
            }
        }
        1, 3, 5 -> {
            val tileWidth = if (format == 1) 8 else 4
            for (ty in 0 until height step 4) for (tx in 0 until width step tileWidth) {
                for (p in 0 until tileWidth * 4) {
                    val v = if (format == 1) source.uByte().toInt() else source.uShort().toInt()
                    val c = when (format) {
                        1 -> intArrayOf(v, v, v, 255)
                        3 -> intArrayOf(v and 255, v and 255, v and 255, v shr 8)
                        else -> if (v and 0x8000 != 0) intArrayOf((v shr 10 and 31) * 255 / 31, (v shr 5 and 31) * 255 / 31, (v and 31) * 255 / 31, 255)
                        else intArrayOf((v shr 8 and 15) * 17, (v shr 4 and 15) * 17, (v and 15) * 17, (v shr 12 and 7) * 255 / 7)
                    }
                    put(tx + p % tileWidth, ty + p / tileWidth, c[0], c[1], c[2], c[3])
                }
            }
        }
        else -> error("Unsupported GVR format $format")
    }
    return rgba
}
