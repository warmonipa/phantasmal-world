package world.phantasmal.psolib.asm

import world.phantasmal.psolib.fileFormats.quest.Version
import world.phantasmal.psolib.test.LibTestSuite
import kotlin.test.Test
import kotlin.test.assertEquals

class DisassemblyTests : LibTestSuite {
    @Test
    fun vararg_instructions() {
        val ir = BytecodeIr(
            listOf(
                InstructionSegment(
                    labels = mutableListOf(0),
                    instructions = mutableListOf(
                        Instruction(
                            opcode = OP_SWITCH_JMP,
                            args = listOf(
                                IntArg(90),
                                IntArg(100),
                                IntArg(101),
                                IntArg(102),
                            ),
                            srcLoc = null,
                            valid = true,
                        ),
                        Instruction(
                            opcode = OP_RET,
                            args = emptyList(),
                            srcLoc = null,
                            valid = true,
                        ),
                    ),
                )
            )
        )

        val asm = """
            |.code
            |
            |0:
            |    switch_jmp r90, 100, 101, 102
            |    ret
            |
        """.trimMargin()

        testDisassembly(ir, asm)
    }

    // arg_push* instructions should always be output when in a va list whether inline stack
    // arguments is on or off.
    @Test
    fun va_list_instructions() {
        val ir = BytecodeIr(
            listOf(
                InstructionSegment(
                    labels = mutableListOf(0),
                    instructions = mutableListOf(
                        Instruction(
                            opcode = OP_VA_START_V3_V4,
                            args = emptyList(),
                            srcLoc = null,
                            valid = true,
                        ),
                        Instruction(
                            opcode = OP_ARG_PUSHW_V3_V4,
                            args = listOf(IntArg(1337)),
                            srcLoc = null,
                            valid = true,
                        ),
                        Instruction(
                            opcode = OP_VA_CALL_V3_V4,
                            args = listOf(IntArg(100)),
                            srcLoc = null,
                            valid = true,
                        ),
                        Instruction(
                            opcode = OP_VA_END_V3_V4,
                            args = emptyList(),
                            srcLoc = null,
                            valid = true,
                        ),
                        Instruction(
                            opcode = OP_RET,
                            args = emptyList(),
                            srcLoc = null,
                            valid = true,
                        ),
                    ),
                )
            )
        )

        val asm = """
            |.code
            |
            |0:
            |    va_start
            |    arg_pushw 1337
            |    va_call 100
            |    va_end
            |    ret
            |
        """.trimMargin()

        testDisassembly(ir, asm)
    }

    @Test
    fun hex_int_format_pads_to_byte_word_dword_widths_and_preserves_unsigned_bit_width() {
        val ir = BytecodeIr(
            listOf(
                InstructionSegment(
                    labels = mutableListOf(0),
                    instructions = mutableListOf(
                        Instruction(
                            opcode = OP_SET_EPISODE_V3_V4,
                            args = listOf(IntArg(0)),
                            srcLoc = null,
                            valid = true,
                        ),
                        Instruction(
                            opcode = OP_SET_FLOOR_HANDLER_V3_V4,
                            args = listOf(IntArg(11), IntArg(161)),
                            srcLoc = null,
                            valid = true,
                        ),
                        Instruction(
                            opcode = OP_LETI,
                            args = listOf(IntArg(60), IntArg(-1)),
                            srcLoc = null,
                            valid = true,
                        ),
                        Instruction(
                            opcode = OP_LETI,
                            args = listOf(IntArg(61), IntArg(0x10000)),
                            srcLoc = null,
                            valid = true,
                        ),
                        Instruction(
                            opcode = OP_ARG_PUSHB_V3_V4,
                            args = listOf(IntArg(-1)),
                            srcLoc = null,
                            valid = true,
                        ),
                        Instruction(
                            opcode = OP_ARG_PUSHW_V3_V4,
                            args = listOf(IntArg(-1)),
                            srcLoc = null,
                            valid = true,
                        ),
                        Instruction(
                            opcode = OP_ARG_PUSHW_V3_V4,
                            args = listOf(IntArg(0x1A0)),
                            srcLoc = null,
                            valid = true,
                        ),
                        Instruction(
                            opcode = OP_RET,
                            args = emptyList(),
                            srcLoc = null,
                            valid = true,
                        ),
                    ),
                )
            )
        )

        val asm = """
            |.code
            |
            |0:
            |    set_episode 0x00
            |    set_floor_handler 0x0B, 161
            |    leti r60, 0xFFFFFFFF
            |    leti r61, 0x00010000
            |    arg_pushb 0xFF
            |    arg_pushw 0xFFFF
            |    arg_pushw 0x01A0
            |    ret
            |
        """.trimMargin()

        testDisassembly(ir, asm, IntFormat.HEX)
    }

    private fun testDisassembly(
        ir: BytecodeIr,
        expectedAsm: String,
        intFormat: IntFormat = IntFormat.DECIMAL,
    ) {
        val result = disassemble(ir, Version.BB_V4, intFormat = intFormat)

        assertEquals(
            expectedAsm.split('\n'),
            result,
        )
    }
}
