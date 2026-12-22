package world.phantasmal.web.questEditor.loading

import world.phantasmal.psolib.asm.BytecodeIr
import world.phantasmal.psolib.asm.DataSegment
import world.phantasmal.psolib.asm.Instruction
import world.phantasmal.psolib.asm.InstructionSegment
import world.phantasmal.psolib.asm.IntArg
import world.phantasmal.psolib.asm.codeToOpcode
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.compression.prs.prsCompress
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.fileFormats.quest.imageBoardImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ImageBoardImageTests {
    private fun picture(): Buffer = Buffer.withSize(72).zero().apply {
        setInt(0, 0x54525658) // XVRT
        setInt(4, 64)
        setInt(12, 6) // DXT1
        setShort(20, 4)
        setShort(22, 4)
        setInt(24, 8)
    }

    private fun segment(label: Int, data: Buffer = picture()): DataSegment =
        DataSegment(mutableListOf(label), prsCompress(data.cursor()).buffer())

    private fun call(label: Int, size: Int = 72): InstructionSegment =
        InstructionSegment(mutableListOf(0), mutableListOf(
            Instruction(codeToOpcode(0xF8EE), listOf(IntArg(size), IntArg(label)), true, null),
        ))

    @Test
    fun call_selects_its_label_before_other_valid_pictures() {
        val image = imageBoardImage(BytecodeIr(listOf(
            call(38), call(99, Int.MAX_VALUE), segment(12), segment(38),
        )))
        assertEquals(4, assertNotNull(image).width)
    }

    @Test
    fun only_one_valid_unreferenced_picture_is_used() {
        assertNotNull(imageBoardImage(BytecodeIr(listOf(segment(229)))))
        assertNull(imageBoardImage(BytecodeIr(emptyList())))
        assertNull(imageBoardImage(BytecodeIr(listOf(segment(180), segment(229)))))
    }

    @Test
    fun malformed_or_oversized_called_picture_uses_placeholder() {
        assertNull(imageBoardImage(BytecodeIr(listOf(call(38, Int.MAX_VALUE), segment(38)))))
        assertNull(imageBoardImage(BytecodeIr(listOf(
            call(38), DataSegment(mutableListOf(38), Buffer.fromByteArray(byteArrayOf(1, 2, 3))),
        ))))
    }
}
