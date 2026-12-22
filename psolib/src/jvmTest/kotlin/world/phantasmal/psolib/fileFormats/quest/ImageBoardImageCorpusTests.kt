package world.phantasmal.psolib.fileFormats.quest

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import world.phantasmal.core.Success
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.compression.prs.prsCompress
import world.phantasmal.psolib.asm.BytecodeIr
import world.phantasmal.psolib.asm.DataSegment

class ImageBoardImageCorpusTests {
    @Test
    fun synthetic_xvrt_fixture_places_texels_after_the_64_byte_header() {
        val xvr = Buffer.withSize(72).zero().apply {
            setInt(0, 0x54525658)
            setInt(4, 64)
            setInt(12, 6)
            setShort(20, 4)
            setShort(22, 4)
            setInt(24, 8)
        }
        val ir = BytecodeIr(listOf(DataSegment(
            mutableListOf(38), prsCompress(xvr.cursor()).buffer())))
        assertEquals(4, assertNotNull(imageBoardImage(ir)).width)
    }

    private val root = File(System.getProperty("user.dir")).let {
        if (it.name == "psolib") it.parentFile else it
    }

    private fun image(path: String) = run {
        val file = File(root, "web/assets-generation/src/main/resources/ephinea/ship-config/quest/$path")
        val result = parseQstToQuest(Buffer.fromByteArray(file.readBytes()).cursor(), lenient = true)
        val quest = (result as Success).value.quest
        imageBoardImage(quest.bytecodeIr)
    }

    @Test
    fun called_picture_in_quest143() {
        val picture = assertNotNull(image("episode_1/guild/solo_only/quest143_e.qst"))
        assertEquals(128, picture.width)
        assertEquals(128, picture.height)
        assertEquals(6, picture.format.second)
    }

    @Test
    fun unique_fallback_picture_in_maximum_attack_three() {
        val picture = assertNotNull(image(
            "episode_4/guild/maximum_attack/Maximum Attack 3 Ver2.qst"))
        assertEquals(128, picture.width)
        assertEquals(128, picture.height)
        assertEquals(7, picture.format.second)
    }

    @Test
    fun no_picture_in_maximum_attack_two() {
        assertNull(image("episode_2/guild/maximum_attack/Maximum Attack 2 Ver2.qst"))
    }
}
