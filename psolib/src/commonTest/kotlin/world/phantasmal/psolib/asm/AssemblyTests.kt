package world.phantasmal.psolib.asm

import world.phantasmal.core.Success
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.fileFormats.quest.parseBytecode
import world.phantasmal.psolib.fileFormats.quest.writeBytecode
import world.phantasmal.psolib.fileFormats.quest.Version
import world.phantasmal.psolib.test.LibTestSuite
import world.phantasmal.psolib.test.assertDeepEquals
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AssemblyTests : LibTestSuite {
    @Test
    fun basic_script() {
        val result = assemble(
            """
            0:
                set_episode 0
                bb_map_designate 1, 2, 0, 3, 4
                set_floor_handler 0, 150
                ret
            150:
                set_mainwarp 1
                ret
            """.trimIndent().split('\n'),
            Version.BB_V4,
        )

        assertTrue(result is Success)
        assertTrue(result.problems.isEmpty())

        assertDeepEquals(
            BytecodeIr(
                listOf(
                    InstructionSegment(
                        labels = mutableListOf(0),
                        instructions = mutableListOf(
                            Instruction(
                                opcode = OP_SET_EPISODE_V3_V4,
                                args = listOf(IntArg(0)),
                                srcLoc = InstructionSrcLoc(
                                    mnemonic = SrcLoc(2, 5, 11),
                                    args = listOf(ArgSrcLoc(SrcLoc(2, 17, 1), SrcLoc(2, 16, 3))),
                                    trailingArgSeparator = false,
                                ),
                                valid = true,
                            ),
                            Instruction(
                                opcode = OP_BB_MAP_DESIGNATE,
                                args = listOf(IntArg(1), IntArg(2), IntArg(0), IntArg(3), IntArg(4)),
                                srcLoc = InstructionSrcLoc(
                                    mnemonic = SrcLoc(3, 5, 16),
                                    args = listOf(
                                        ArgSrcLoc(SrcLoc(3, 22, 1), SrcLoc(3, 21, 3)),
                                        ArgSrcLoc(SrcLoc(3, 25, 1), SrcLoc(3, 24, 3)),
                                        ArgSrcLoc(SrcLoc(3, 28, 1), SrcLoc(3, 27, 3)),
                                        ArgSrcLoc(SrcLoc(3, 31, 1), SrcLoc(3, 30, 3)),
                                        ArgSrcLoc(SrcLoc(3, 34, 1), SrcLoc(3, 33, 3)),
                                    ),
                                    trailingArgSeparator = false,
                                ),
                                valid = true,
                            ),
                            Instruction(
                                opcode = OP_SET_FLOOR_HANDLER_V3_V4,
                                args = listOf(IntArg(0), IntArg(150)),
                                srcLoc = InstructionSrcLoc(
                                    mnemonic = SrcLoc(4, 5, 17),
                                    args = listOf(
                                        ArgSrcLoc(SrcLoc(4, 23, 1), SrcLoc(4, 22, 3)),
                                        ArgSrcLoc(SrcLoc(4, 26, 3), SrcLoc(4, 25, 5)),
                                    ),
                                    trailingArgSeparator = false,
                                ),
                                valid = true,
                            ),
                            Instruction(
                                opcode = OP_RET,
                                args = emptyList(),
                                srcLoc = InstructionSrcLoc(
                                    mnemonic = SrcLoc(5, 5, 3),
                                    args = emptyList(),
                                    trailingArgSeparator = false,
                                ),
                                valid = true,
                            ),
                        ),
                        srcLoc = SegmentSrcLoc(labels = mutableListOf(SrcLoc(1, 1, 2))),
                    ),
                    InstructionSegment(
                        labels = mutableListOf(150),
                        instructions = mutableListOf(
                            Instruction(
                                opcode = OP_SET_MAINWARP,
                                args = listOf(IntArg(1)),
                                srcLoc = InstructionSrcLoc(
                                    mnemonic = SrcLoc(7, 5, 12),
                                    args = listOf(
                                        ArgSrcLoc(SrcLoc(7, 18, 1), SrcLoc(7, 17, 3)),
                                    ),
                                    trailingArgSeparator = false,
                                ),
                                valid = true,
                            ),
                            Instruction(
                                opcode = OP_RET,
                                args = emptyList(),
                                srcLoc = InstructionSrcLoc(
                                    mnemonic = SrcLoc(8, 5, 3),
                                    args = emptyList(),
                                    trailingArgSeparator = false,
                                ),
                                valid = true,
                            ),
                        ),
                        srcLoc = SegmentSrcLoc(labels = mutableListOf(SrcLoc(6, 1, 4))),
                    )
                )
            ),
            result.value
        )
    }

    @Test
    fun legacy_four_argument_bb_map_designate_splits_packed_map_and_type() {
        val result = assemble(
            """
            0:
                bb_map_designate 16, 547, 1, 2
                ret
            """.trimIndent().split('\n'),
            Version.BB_V4,
        )

        assertTrue(result is Success)
        val inst = (result.value.segments.single() as InstructionSegment).instructions.first()
        assertEquals(
            listOf(IntArg(16), IntArg(35), IntArg(2), IntArg(1), IntArg(2)),
            inst.args,
        )
        assertTrue(result.problems.any { it.severity == world.phantasmal.core.Severity.Warning })
        assertTrue(result.problems.none { it.severity == world.phantasmal.core.Severity.Error })
    }

    @Test
    fun five_argument_bb_map_designate_rejects_map_larger_than_byte() {
        val result = assemble(
            """
            0:
                bb_map_designate 16, 547, 2, 1, 2
                ret
            """.trimIndent().split('\n'),
            Version.BB_V4,
        )

        assertTrue(result.problems.any {
            it.severity == world.phantasmal.core.Severity.Error &&
                it.message?.contains("8-Bit integer") == true
        })
    }

    @Test
    fun pass_register_value_via_stack_with_inline_args() {
        val result = assemble(
            """
            0:
                leti r255, 7
                exit r255
                ret
            """.trimIndent().split('\n'),
            Version.BB_V4,
        )

        assertTrue(result is Success)
        assertTrue(result.problems.isEmpty())

        assertDeepEquals(
            BytecodeIr(
                listOf(
                    InstructionSegment(
                        labels = mutableListOf(0),
                        instructions = mutableListOf(
                            Instruction(
                                opcode = OP_LETI,
                                args = listOf(IntArg(255), IntArg(7)),
                                srcLoc = InstructionSrcLoc(
                                    mnemonic = SrcLoc(2, 5, 4),
                                    args = listOf(
                                        ArgSrcLoc(SrcLoc(2, 10, 4), SrcLoc(2, 9, 6)),
                                        ArgSrcLoc(SrcLoc(2, 16, 1), SrcLoc(2, 15, 3)),
                                    ),
                                    trailingArgSeparator = false,
                                ),
                                valid = true,
                            ),
                            Instruction(
                                opcode = OP_EXIT,
                                args = listOf(IntArg(255, isRegRef = true)),
                                srcLoc = InstructionSrcLoc(
                                    mnemonic = SrcLoc(3, 5, 4),
                                    args = listOf(
                                        ArgSrcLoc(SrcLoc(3, 10, 4), SrcLoc(3, 9, 6)),
                                    ),
                                    trailingArgSeparator = false,
                                ),
                                valid = true,
                            ),
                            Instruction(
                                opcode = OP_RET,
                                args = emptyList(),
                                srcLoc = InstructionSrcLoc(
                                    mnemonic = SrcLoc(4, 5, 3),
                                    args = emptyList(),
                                    trailingArgSeparator = false,
                                ),
                                valid = true,
                            ),
                        ),
                        srcLoc = SegmentSrcLoc(
                            labels = mutableListOf(SrcLoc(1, 1, 2))
                        ),
                    )
                )
            ),
            result.value
        )
    }

    @Test
    fun pass_register_reference_via_stack_with_inline_args() {
        val result = assemble(
            """
            0:
                p_dead_v3 r200, 3
                ret
            """.trimIndent().split('\n'),
            Version.BB_V4,
        )

        assertTrue(result is Success)
        assertTrue(result.problems.isEmpty())

        assertDeepEquals(
            BytecodeIr(
                listOf(
                    InstructionSegment(
                        labels = mutableListOf(0),
                        instructions = mutableListOf(
                            Instruction(
                                opcode = OP_P_DEAD_V3,
                                args = listOf(IntArg(200), IntArg(3)),
                                srcLoc = InstructionSrcLoc(
                                    mnemonic = SrcLoc(2, 5, 9),
                                    args = listOf(
                                        ArgSrcLoc(SrcLoc(2, 15, 4), SrcLoc(2, 14, 6)),
                                        ArgSrcLoc(SrcLoc(2, 21, 1), SrcLoc(2, 20, 3)),
                                    ),
                                    trailingArgSeparator = false,
                                ),
                                valid = true,
                            ),
                            Instruction(
                                opcode = OP_RET,
                                args = emptyList(),
                                srcLoc = InstructionSrcLoc(
                                    mnemonic = SrcLoc(3, 5, 3),
                                    args = emptyList(),
                                    trailingArgSeparator = false,
                                ),
                                valid = true,
                            ),
                        ),
                        srcLoc = SegmentSrcLoc(
                            labels = mutableListOf(SrcLoc(1, 1, 2))
                        ),
                    )
                )
            ),
            result.value
        )
    }

    @Test
    fun too_many_arguments() {
        val result = assemble(
            """
            0:
                ret 100
            """.trimIndent().split('\n'),
            Version.BB_V4,
        )

        assertTrue(result is Success)
        // Bytecode contains one invalid instruction.
        assertDeepEquals(
            BytecodeIr(
                listOf(
                    InstructionSegment(
                        labels = mutableListOf(0),
                        instructions = mutableListOf(
                            Instruction(
                                opcode = OP_RET,
                                args = listOf(IntArg(100)),
                                srcLoc = InstructionSrcLoc(
                                    mnemonic = SrcLoc(2, 5, 3),
                                    args = listOf(ArgSrcLoc(SrcLoc(2, 9, 3), SrcLoc(2, 8, 5))),
                                    trailingArgSeparator = false,
                                ),
                                valid = false,
                            ),
                        ),
                        srcLoc = SegmentSrcLoc(
                            labels = mutableListOf(SrcLoc(1, 1, 2)),
                        ),
                    ),
                ),
            ),
            result.value,
        )

        assertEquals(1, result.problems.size)
        val problem = result.problems.first()
        assertTrue(problem is AssemblyProblem)
        assertEquals(2, problem.lineNo)
        assertEquals(5, problem.col)
        assertEquals(7, problem.len)
        assertEquals("Expected 0 arguments, got 1. At 2:5.", problem.message)
    }

    @Test
    fun too_few_arguments() {
        val result = assemble(
            """
            5000:
                leti r100
            """.trimIndent().split('\n'),
            Version.BB_V4,
        )

        assertTrue(result is Success)
        // Bytecode contains one invalid instruction.
        assertDeepEquals(
            BytecodeIr(
                listOf(
                    InstructionSegment(
                        labels = mutableListOf(5000),
                        instructions = mutableListOf(
                            Instruction(
                                opcode = OP_LETI,
                                args = listOf(IntArg(100)),
                                srcLoc = InstructionSrcLoc(
                                    mnemonic = SrcLoc(2, 5, 4),
                                    args = listOf(ArgSrcLoc(SrcLoc(2, 10, 4), SrcLoc(2, 9, 6))),
                                    trailingArgSeparator = false,
                                ),
                                valid = false,
                            ),
                        ),
                        srcLoc = SegmentSrcLoc(
                            labels = mutableListOf(SrcLoc(1, 1, 5)),
                        ),
                    ),
                ),
            ),
            result.value,
        )

        assertEquals(1, result.problems.size)
        val problem = result.problems.first()
        assertTrue(problem is AssemblyProblem)
        assertEquals(2, problem.lineNo)
        assertEquals(5, problem.col)
        assertEquals(9, problem.len)
        assertEquals("Expected 2 arguments, got 1. At 2:5.", problem.message)
    }

    @Test
    fun too_few_arguments_varargs() {
        val result = assemble(
            """
            5000:
                switch_jmp r100
            """.trimIndent().split('\n'),
            Version.BB_V4,
        )

        assertTrue(result is Success)

        // Bytecode contains one invalid instruction.
        assertDeepEquals(
            BytecodeIr(
                listOf(
                    InstructionSegment(
                        labels = mutableListOf(5000),
                        instructions = mutableListOf(
                            Instruction(
                                opcode = OP_SWITCH_JMP,
                                args = listOf(IntArg(100)),
                                srcLoc = InstructionSrcLoc(
                                    mnemonic = SrcLoc(2, 5, 10),
                                    args = listOf(ArgSrcLoc(SrcLoc(2, 16, 4), SrcLoc(2, 15, 6))),
                                    trailingArgSeparator = false,
                                ),
                                valid = false,
                            ),
                        ),
                        srcLoc = SegmentSrcLoc(
                            labels = mutableListOf(SrcLoc(1, 1, 5)),
                        ),
                    ),
                ),
            ),
            result.value,
        )

        assertEquals(1, result.problems.size)
        val problem = result.problems.first()
        assertTrue(problem is AssemblyProblem)
        assertEquals(2, problem.lineNo)
        assertEquals(5, problem.col)
        assertEquals(15, problem.len)
        assertEquals("Expected at least 2 arguments, got 1. At 2:5.", problem.message)
    }

    @Test
    fun unlabeled_data_after_code_is_kept_as_its_own_segment() {
        val result = assemble(
            """
            .code
            0:
                ret
            .data
                0x01 0x02 0x03
            1:
                0x04
            """.trimIndent().split('\n'),
            Version.BB_V4,
        )

        assertTrue(result is Success)
        val segments = result.value.segments
        assertEquals(3, segments.size)
        assertTrue(segments[0] is InstructionSegment)
        val unlabeled = segments[1]
        assertTrue(unlabeled is DataSegment)
        assertTrue(unlabeled.labels.isEmpty())
        assertEquals(3, unlabeled.data.size)
        assertEquals(listOf(1), segments[2].labels)
        assertEquals(1, (segments[2] as DataSegment).data.size)
    }

    @Test
    fun string_segments_keep_newlines_and_literal_cr_tags_through_disassembly() {
        val ir = BytecodeIr(
            listOf(
                StringSegment(mutableListOf(0), "line one\nline <cr> two", null, SegmentSrcLoc()),
            )
        )
        val text = disassemble(ir, Version.BB_V4)
        val result = assemble(text, Version.BB_V4)

        assertTrue(result is Success)
        assertEquals("line one\nline <cr> two", (result.value.segments.single() as StringSegment).value)
    }

    @Test
    fun leta_keeps_its_opcode_per_version_through_disassembly() {
        // leta is 0x0a on V0_V2 and 0x0c on V3_V4; the two forms have disjoint versions.
        for ((version, code) in listOf(
            Version.DC_V1 to 0x0a, Version.DC_V2 to 0x0a, Version.PC_V2 to 0x0a,
            Version.GC_V3 to 0x0c, Version.BB_V4 to 0x0c,
        )) {
            val result = assemble(listOf("0:", "    leta r0, r100", "    ret"), version)
            assertTrue(result is Success)
            assertTrue(result.problems.isEmpty(), "leta in $version")
            val instruction = (result.value.segments.single() as InstructionSegment).instructions[0]
            assertEquals(code, instruction.opcode.code, "leta in $version")

            val text = disassemble(result.value, version)
            assertTrue(text.any { it.trim() == "leta r0, r100" }, text.toString())
        }
    }

    @Test
    fun string_segment_padding_after_the_terminator_survives_disassembly() {
        for (encoding in listOf(BytecodeStringEncoding.ASCII, BytecodeStringEncoding.UTF16)) {
            val segment = StringSegment(mutableListOf(0), "Oh no", 24, SegmentSrcLoc())
            segment.preservePaddingFor(24, encoding)
            assertEquals(24, segment.size(encoding, Version.BB_V4))

            val ir = BytecodeIr(listOf(segment))
            val again = assemble(disassemble(ir, Version.BB_V4), Version.BB_V4)
            assertTrue(again is Success)
            val reassembled = again.value.segments.single() as StringSegment
            assertEquals("Oh no", reassembled.value)
            assertEquals(24, reassembled.size(encoding, Version.BB_V4), "size with $encoding")
        }
    }

    @Test
    fun strings_with_backslashes_tabs_and_carriage_returns_round_trip() {
        val text = "a\\b\tc\rd\\n\"e\u0000f"
        val ir = BytecodeIr(
            listOf(
                StringSegment(mutableListOf(0), text, null, SegmentSrcLoc()),
                InstructionSegment(
                    mutableListOf(1),
                    mutableListOf(Instruction(OP_RET, emptyList(), true, null)),
                    SegmentSrcLoc(),
                ),
            )
        )
        val result = assemble(disassemble(ir, Version.BB_V4), Version.BB_V4)
        assertTrue(result is Success)
        assertEquals(text, (result.value.segments[0] as StringSegment).value)
    }

    @Test
    fun indirect_register_argument_survives_disassembly_and_bytecode() {
        // arg_pushr 5, arg_pushb 7, arg_pushl 3 + p_hpstat_v3: reg param is indirect, 7 a plain reg.
        val ir = BytecodeIr(
            listOf(
                InstructionSegment(
                    mutableListOf(0),
                    mutableListOf(
                        Instruction(OP_P_HPSTAT_V3, listOf(IntArg(5, isRegRef = true), IntArg(3)), true, null),
                        Instruction(OP_P_HPSTAT_V3, listOf(IntArg(7), IntArg(3)), true, null),
                        Instruction(OP_RET, emptyList(), true, null),
                    ),
                    SegmentSrcLoc(),
                )
            )
        )
        val text = disassemble(ir, Version.BB_V4)
        assertTrue(text.any { it.trim() == "p_hpstat_v3 @r5, 3" }, text.toString())
        assertTrue(text.any { it.trim() == "p_hpstat_v3 r7, 3" }, text.toString())

        val again = assemble(text, Version.BB_V4)
        assertTrue(again is Success)
        assertTrue(again.problems.isEmpty(), again.problems.toString())

        val enc = BytecodeStringEncoding.UTF16
        val a = writeBytecode(ir, enc, Version.BB_V4).bytecode
        val b = writeBytecode(again.value, enc, Version.BB_V4).bytecode
        assertEquals(a.cursor().byteArray(a.size).toList(), b.cursor().byteArray(b.size).toList())
        // arg_pushr (0x48) for the indirect one and arg_pushb (0x4a) for the plain one.
        val bytes = a.cursor().byteArray(a.size)
        assertEquals(0x48, bytes[0].toInt())
        assertTrue(0x4a in bytes.map { it.toInt() })
    }

    @Test
    fun parsed_arg_pushr_into_register_parameter_is_written_as_arg_pushr() {
        // arg_pushr 5; arg_pushl 3; p_hpstat_v3 (0x69, no inline args); ret
        val code = byteArrayOf(0x48, 5, 0x49, 3, 0, 0, 0, 0x69, 0x01)
        val result = parseBytecode(
            Buffer.fromByteArray(code), intArrayOf(0), setOf(0), BytecodeStringEncoding.UTF16,
            lenient = false, Version.BB_V4,
        )
        assertTrue(result is Success)
        val written = writeBytecode(result.value, BytecodeStringEncoding.UTF16, Version.BB_V4).bytecode
        assertEquals(code.toList(), written.cursor().byteArray(written.size).toList())
    }

    @Test
    fun float_arguments_keep_their_bits_through_disassembly() {
        val floats = listOf(
            Float.fromBits(0x0000000f), // denormal, printed with an upper case E
            Float.fromBits(0x7FC00001), // NaN with a payload
            Float.fromBits(0xFF800000.toInt()), // -Infinity
            -0.0f,
            0.25f,
        )
        val ir = BytecodeIr(
            listOf(
                InstructionSegment(
                    mutableListOf(0),
                    floats.mapIndexedTo(mutableListOf()) { i, f ->
                        Instruction(OP_FLETI, listOf(IntArg(10 + i), FloatArg(f)), true, null)
                    },
                    SegmentSrcLoc(),
                )
            )
        )
        val result = assemble(disassemble(ir, Version.BB_V4), Version.BB_V4)
        assertTrue(result is Success)
        assertTrue(result.problems.isEmpty(), result.problems.joinToString { it.uiMessage })
        val back = (result.value.segments.single() as InstructionSegment).instructions
            .map { (it.args[1] as FloatArg).value }
        // Kotlin/JS can't carry a NaN payload, so NaNs are only compared as NaNs.
        for ((expected, actual) in floats.zip(back)) {
            if (expected.isNaN()) assertTrue(actual.isNaN()) else assertEquals(expected.toRawBits(), actual.toRawBits())
        }
    }

    @Test
    fun single_digit_unknown_opcode_mnemonics_assemble() {
        val opcode = codeToOpcode(0x0e, Version.BB_V4)
        assertEquals("unknown_e", opcode.mnemonic)
        val result = assemble(listOf("0:", "    unknown_e", "    ret"), Version.BB_V4)
        assertTrue(result is Success)
        assertEquals(
            listOf(0x0e, OP_RET.code),
            (result.value.segments.single() as InstructionSegment).instructions.map { it.opcode.code },
        )
    }

    @Test
    fun unaligned_and_aligned_string_segment_sizes_round_trip() {
        for (encoding in listOf(BytecodeStringEncoding.ASCII, BytecodeStringEncoding.UTF16)) {
            for (size in listOf(10, 14, 18, 22, 24)) {
                val segment = StringSegment(mutableListOf(0), "abcd", size, SegmentSrcLoc())
                segment.preservePaddingFor(size, encoding)
                val original = segment.size(encoding, Version.BB_V4)

                val again = assemble(disassemble(BytecodeIr(listOf(segment)), Version.BB_V4), Version.BB_V4)
                assertTrue(again is Success)
                val reassembled = again.value.segments.single() as StringSegment
                assertEquals("abcd", reassembled.value)
                assertEquals(original, reassembled.size(encoding, Version.BB_V4), "$encoding size $size")
            }
        }

        // A segment of the usual aligned size gets no explicit padding.
        val usual = StringSegment(mutableListOf(0), "abc", 4, SegmentSrcLoc())
        usual.preservePaddingFor(4, BytecodeStringEncoding.ASCII)
        assertEquals(0, usual.paddingNuls)
        assertTrue(disassemble(BytecodeIr(listOf(usual)), Version.BB_V4).none { "\\0" in it })
    }
}
