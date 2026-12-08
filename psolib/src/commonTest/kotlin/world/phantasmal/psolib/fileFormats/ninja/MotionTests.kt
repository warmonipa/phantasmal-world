package world.phantasmal.psolib.fileFormats.ninja

import kotlin.test.Test
import kotlin.test.assertEquals
import world.phantasmal.psolib.Endianness
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.test.LibTestSuite

class MotionTests : LibTestSuite {
    @Test
    fun nmdm_container_has_little_endian_header_and_big_endian_payload() {
        val buffer = Buffer.withSize(44)
        buffer.endianness = Endianness.Little
        buffer.setStringAscii(0, "NMDM", 4).setInt(4, 36)
        buffer.endianness = Endianness.Big
        buffer.setInt(8, 12).setInt(12, 1).setShort(16, 1).setShort(18, 1)
        buffer.setInt(20, 20).setInt(24, 1)
        buffer.setInt(28, 0).setFloat(32, 2f).setFloat(36, 3f).setFloat(40, 4f)

        val motion = parseNjm(buffer.cursor())
        val key = (motion.motionData.single().tracks.single() as NjKeyframeTrack.Position).keyframes.single()
        assertEquals(1, motion.frameCount)
        assertEquals(2f, key.value.x)
        assertEquals(3f, key.value.y)
        assertEquals(4f, key.value.z)
    }
}
