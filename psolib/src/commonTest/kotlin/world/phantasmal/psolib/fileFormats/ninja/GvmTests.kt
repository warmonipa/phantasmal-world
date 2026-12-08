package world.phantasmal.psolib.fileFormats.ninja

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import world.phantasmal.psolib.Endianness
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.test.LibTestSuite

class GvmTests : LibTestSuite {
    private fun archive(format: Int, width: Int, height: Int, pixels: ByteArray): Buffer {
        val b = Buffer.withSize(60 + pixels.size)
        b.setStringAscii(0, "GVMH", 4).setInt(4, 36)
        b.endianness = Endianness.Big
        b.setShort(8, 8).setShort(10, 1).setShort(12, 7).setStringAscii(14, "test", 28)
        b.setStringAscii(44, "GVRT", 4)
        b.endianness = Endianness.Little
        b.setInt(48, 8 + pixels.size)
        b.endianness = Endianness.Big
        b.setByte(55, format.toByte()).setShort(56, width.toShort()).setShort(58, height.toShort())
        pixels.forEachIndexed { i, value -> b.setByte(60 + i, value) }
        return b
    }

    @Test fun rgb5a3_decodes_opaque_and_translucent_pixels() {
        val bytes = ByteArray(32)
        bytes[0] = 0xfc.toByte(); bytes[1] = 0x00
        bytes[2] = 0x71; bytes[3] = 0x23
        val texture = parseGvm(archive(5, 4, 4, bytes).cursor()).textures.single()
        assertEquals(7, texture.id)
        assertEquals("test", texture.name)
        assertContentEquals(byteArrayOf(-1, 0, 0, -1, 17, 34, 51, -1), texture.rgba.copyOfRange(0, 8))
    }

    @Test fun cmpr_decodes_big_endian_indices_and_transparency() {
        val bytes = ByteArray(32)
        bytes[2] = 0xf8.toByte() // c0 black, c1 red: index 3 is transparent
        bytes[4] = 0x1b // indices 0, 1, 2, 3
        val rgba = parseGvm(archive(14, 8, 8, bytes).cursor()).textures.single().rgba
        assertContentEquals(byteArrayOf(0, 0, 0, -1, -1, 0, 0, -1, 127, 0, 0, -1, 0, 0, 0, 0), rgba.copyOfRange(0, 16))
    }

    @Test fun intensity_formats_decode_padded_tiles() {
        val i8 = ByteArray(32) { it.toByte() }
        val ia8 = ByteArray(32).apply { this[0] = 0x40; this[1] = 0x20 }
        assertContentEquals(byteArrayOf(0, 0, 0, -1, 1, 1, 1, -1), parseGvm(archive(1, 2, 1, i8).cursor()).textures.single().rgba)
        assertContentEquals(byteArrayOf(32, 32, 32, 64), parseGvm(archive(3, 1, 1, ia8).cursor()).textures.single().rgba)
    }

    @Test fun rejects_truncated_pixel_data() {
        assertFails { parseGvm(archive(5, 4, 4, ByteArray(2)).cursor()) }
    }
}
