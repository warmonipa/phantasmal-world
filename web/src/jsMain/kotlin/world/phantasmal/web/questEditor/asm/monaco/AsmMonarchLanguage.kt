package world.phantasmal.web.questEditor.asm.monaco

import world.phantasmal.web.externals.monacoEditor.IMonarchLanguage
import world.phantasmal.web.externals.monacoEditor.IMonarchLanguageTokenizer
import world.phantasmal.web.externals.monacoEditor.set
import world.phantasmal.webui.obj
import kotlin.js.RegExp

object AsmMonarchLanguage : IMonarchLanguage {
    /** `r5` and the indirect `@r5` (the register's value is the register number). */
    internal const val REGISTER_REGEX = """@?r\d+"""
    internal const val FLOAT_REGEX = """-?\d+(\.\d+)?([eE][-+]?\d+)?"""

    /** Raw float bits the disassembler writes for NaN and infinities. */
    internal const val RAW_FLOAT_REGEX = """f32_0x[0-9a-f]{1,8}"""
    internal const val STRING_ESCAPE_REGEX = """\\(?:[nrt0\\"])"""

    override var defaultToken: String? = "invalid"

    override var tokenizer: IMonarchLanguageTokenizer = obj {
        this["root"] = arrayOf(
            // Strings.
            obj {
                // Unterminated string.
                regex = RegExp('"' + """([^"\\]|\.)*$""")
                action = obj { token = "string.invalid" }
            },
            obj {
                regex = RegExp("\"")
                action = obj {
                    token = "string.quote"
                    bracket = "@open"
                    next = "@string"
                }
            },

            // Registers.
            obj {
                regex = RegExp(REGISTER_REGEX)
                action = obj { token = "predefined" }
            },

            // Raw float bits.
            obj {
                regex = RegExp(RAW_FLOAT_REGEX)
                action = obj { token = "number.hex" }
            },

            // Labels.
            obj {
                regex = RegExp("""[^\s]+:""")
                action = obj { token = "tag" }
            },

            // Numbers.
            obj {
                regex = RegExp("""-?0x[0-9a-fA-F]+""")
                action = obj { token = "number.hex" }
            },
            obj {
                regex = RegExp(FLOAT_REGEX)
                action = obj { token = "number.float" }
            },
            obj {
                regex = RegExp("""-?[0-9]+""")
                action = obj { token = "number" }
            },

            // Section markers.
            obj {
                regex = RegExp("""\.[^\s]+""")
                action = obj { token = "keyword" }
            },

            // Identifiers.
            obj {
                regex = RegExp("""[a-z][a-z0-9_=<>!]*""")
                action = obj { token = "identifier" }
            },

            // Whitespace.
            obj {
                regex = RegExp("""[ \t\r\n]+""")
                action = obj { token = "white" }
            },
//                        obj {
//                            regex = RegExp("""\/\*""")
//                            action = obj { token = "comment"; next = "@comment" }
//                        },
            obj {
                regex = RegExp("\\/\\/.*$")
                action = obj { token = "comment" }
            },

            // Delimiters.
            obj {
                regex = RegExp(",")
                action = obj { token = "delimiter" }
            },
        )

//                    this["comment"] = arrayOf(
//                        obj {
//                            regex = RegExp("""[^/*]+""")
//                            action = obj { token = "comment" }
//                        },
//                        obj {
//                            // Nested comment.
//                            regex = RegExp("""\/\*""")
//                            action = obj { token = "comment"; next = "@push" }
//                        },
//                        obj {
//                            // Nested comment end.
//                            regex = RegExp("""\*/""")
//                            action = obj { token = "comment"; next = "@pop" }
//                        },
//                        obj {
//                            regex = RegExp("""[/*]""")
//                            action = obj { token = "comment" }
//                        },
//                    )

        this["string"] = arrayOf(
            obj {
                regex = RegExp("""[^\\"]+""")
                action = obj { token = "string" }
            },
            obj {
                regex = RegExp(STRING_ESCAPE_REGEX)
                action = obj { token = "string.escape" }
            },
            obj {
                regex = RegExp("""\\.""")
                action = obj { token = "string.escape.invalid" }
            },
            obj {
                regex = RegExp("\"")
                action = obj {
                    token = "string.quote"
                    bracket = "@close"
                    next = "@pop"
                }
            },
        )
    }
}
