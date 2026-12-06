package world.phantasmal.psolib.asm

import mu.KotlinLogging
import world.phantasmal.psolib.fileFormats.quest.Version
import kotlin.math.min

private val logger = KotlinLogging.logger {}

private const val INDENT_WIDTH = 4
private val INDENT = " ".repeat(INDENT_WIDTH)

enum class IntFormat {
    HEX,
    DECIMAL,
}

/**
 * @param bytecodeIr The IR to disassemble.
 * @param version The game version the IR was parsed from. Currently used to future-proof the
 * signature; the textual output is identical across dialects since the IR already has resolved
 * opcodes.
 * @param intFormat How to format integer arguments: [IntFormat.HEX] for 0x prefixed hexadecimal,
 * [IntFormat.DECIMAL] for decimal. Labels and registers are not affected.
 * @param hideNops If true, NOP instructions will be omitted from the output.
 */
fun disassemble(
    bytecodeIr: BytecodeIr,
    version: Version,
    intFormat: IntFormat = IntFormat.DECIMAL,
    hideNops: Boolean = false,
): List<String> {
    logger.trace {
        "Disassembling ${bytecodeIr.segments.size} segments."
    }

    val lines = mutableListOf<String>()
    var sectionType: SegmentType? = null

    for (segment in bytecodeIr.segments) {
        // Section marker (.code, .data or .string).
        if (sectionType != segment.type) {
            sectionType = segment.type

            if (lines.isNotEmpty()) {
                lines.add("")
            }

            val sectionMarker = when (segment) {
                is InstructionSegment -> ".code"
                is DataSegment -> ".data"
                is StringSegment -> ".string"
            }

            lines.add(sectionMarker)
            lines.add("")
        }

        // Labels.
        for (label in segment.labels) {
            lines.add("$label:")
        }

        // Code or data lines.
        when (segment) {
            is InstructionSegment -> {
                for (instruction in segment.instructions) {
                    val opcode = instruction.opcode

                    if (hideNops && opcode.code == OP_NOP.code) {
                        continue
                    }

                    val sb = StringBuilder(INDENT)
                    sb.append(opcode.mnemonic)

                    val useHex = intFormat == IntFormat.HEX

                    // All instructions (including Pop) now have inlined args in normalized IR.
                    sb.appendArgs(
                        opcode.params,
                        addTypeToArgs(opcode.params, instruction.args),
                        useHex = useHex,
                    )

                    lines.add(sb.toString())
                }
            }

            is DataSegment -> {
                if (segment.data.size == 0) {
                    // Zero-byte segment: emit an empty line so the label is not orphaned
                    // and the segment round-trips correctly through the assembler.
                    lines.add(INDENT)
                } else {
                    val sb = StringBuilder(INDENT)

                    for (i in 0 until segment.data.size) {
                        sb.append("0x")
                        sb.append(segment.data.getUByte(i).toString(16).uppercase().padStart(2, '0'))

                        when {
                            // Last line.
                            i == segment.data.size - 1 -> {
                                lines.add(sb.toString())
                            }
                            // Start a new line after every 16 bytes.
                            i % 16 == 15 -> {
                                lines.add(sb.toString())
                                sb.setLength(0)
                                sb.append(INDENT)
                            }
                            // Add a space between each byte.
                            else -> {
                                sb.append(" ")
                            }
                        }
                    }
                }
            }

            is StringSegment -> {
                lines.add(StringBuilder(INDENT).appendStringSegment(segment.value, segment.paddingNuls).toString())
            }
        }
    }

    // Ensure newline at the end.
    lines.add("")

    logger.trace { "Disassembly finished, line count: ${lines.size}." }

    return lines
}

private data class ArgWithType(val arg: Arg, val type: AnyType)

private fun addTypeToArgs(params: List<Param>, args: List<Arg>): List<ArgWithType> {
    val argsWithType = mutableListOf<ArgWithType>()

    for (i in 0 until min(params.size, args.size)) {
        argsWithType.add(ArgWithType(args[i], params[i].type))
    }

    // Deal with varargs.
    val lastParam = params.lastOrNull()

    if (lastParam?.varargs == true) {
        for (i in argsWithType.size until args.size) {
            argsWithType.add(ArgWithType(args[i], lastParam.type))
        }
    }

    return argsWithType
}

private fun StringBuilder.appendArgs(
    params: List<Param>,
    args: List<ArgWithType>,
    useHex: Boolean = false,
) {
    var i = 0

    while (i < params.size) {
        val paramType = params[i].type

        if (i == 0) {
            append(" ")
        } else {
            append(", ")
        }

        if (i < args.size) {
            val (arg, argType) = args[i]

            if (argType is RegType || (arg is IntArg && arg.isRegRef)) {
                // arg_pushr into a register parameter: the register's value is the register.
                if (argType is RegType && arg is IntArg && arg.isRegRef) append("@")
                append("r")
                append(arg.value)
            } else {
                when (paramType) {
                    FloatType -> {
                        appendFloat(arg.coerceFloat())
                    }

                    ILabelVarType -> {
                        i = appendVarArgs(args, i, prefix = "")
                    }

                    RegVarType -> {
                        i = appendVarArgs(args, i, prefix = "r")
                    }

                    is RegType -> {
                        append("r")
                        append(arg.value)
                    }

                    StringType -> {
                        appendStringArg((arg as StringArg).value)
                    }

                    else -> {
                        appendValueArg(arg, paramType, useHex)
                    }
                }
            }
        }

        i++
    }
}

/**
 * Appends all remaining varargs starting at [startIndex], separated by commas. Each arg value is
 * prefixed with [prefix] (e.g. "r" for register references, "" for labels). Returns the index of
 * the last consumed arg (the caller will increment it once more).
 */
private fun StringBuilder.appendVarArgs(
    args: List<ArgWithType>,
    startIndex: Int,
    prefix: String,
): Int {
    var i = startIndex

    while (i < args.size) {
        append(prefix)
        append(args[i].arg.value)
        if (i < args.lastIndex) append(", ")
        i++
    }

    // Return the last index consumed; the caller will increment once more.
    return i - 1
}

/**
 * Appends a value-type argument, using hex formatting when [useHex] is true and the parameter type
 * is a non-label value type.
 */
private fun StringBuilder.appendValueArg(arg: Arg, paramType: AnyType, useHex: Boolean) {
    if (useHex && paramType is ValueType && paramType !is LabelType) {
        val bitSize = when (paramType) {
            ByteType -> 8
            ShortType -> 16
            else -> 32
        }
        appendHexInt(arg.value, bitSize)
    } else {
        append(arg.value)
    }
}

private fun StringBuilder.appendHexInt(value: Any?, bitSize: Int = 32) {
    val intVal = (value as? Number)?.toInt() ?: 0
    val unsigned = intVal.toUInt()
    val mask = if (bitSize >= 32) UInt.MAX_VALUE else ((1u shl bitSize) - 1u)
    val masked = unsigned and mask
    val raw = masked.toString(16).uppercase()
    val width = when {
        raw.length <= 2 -> 2
        raw.length <= 4 -> 4
        else -> 8
    }
    append("0x")
    append(raw.padStart(width, '0'))
}

/**
 * Floats that don't survive a decimal round trip (NaN with a payload, infinities) are written as
 * their raw bits, `f32_0x7fc00001`.
 */
private fun StringBuilder.appendFloat(value: Float): StringBuilder {
    val decimal = value.toString()

    // Only a decimal form that the assembler reads back to the same bits is used (this also
    // excludes NaN, infinities and, depending on the platform, -0.0).
    if (value.isFinite() && '.' in decimal && decimal.toFloatOrNull()?.toRawBits() == value.toRawBits()) {
        append(decimal)
    } else {
        append("f32_0x")
        append(value.toRawBits().toUInt().toString(16).padStart(8, '0'))
    }

    return this
}

private fun StringBuilder.appendEscaped(char: Char) {
    when (char) {
        '\r' -> append("\\r")
        '\n' -> append("\\n")
        '\t' -> append("\\t")
        '\u0000' -> append("\\0")
        '"' -> append("\\\"")
        '\\' -> append("\\\\")
        else -> append(char)
    }
}

private fun StringBuilder.appendStringArg(value: String): StringBuilder {
    append("\"")
    for (char in value) appendEscaped(char)
    append("\"")
    return this
}

private fun StringBuilder.appendStringSegment(value: String, paddingNuls: Int): StringBuilder {
    append("\"")
    for (char in value) appendEscaped(char)
    repeat(paddingNuls) { append("\\0") }
    append("\"")
    return this
}
