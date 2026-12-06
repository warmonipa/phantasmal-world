package world.phantasmal.web.questEditor.asm

import world.phantasmal.web.questEditor.asm.monaco.AsmMonarchLanguage
import kotlin.js.RegExp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AsmMonarchLanguageTests {
    private fun matches(regex: String, text: String): Boolean {
        val m = RegExp("^(?:$regex)$").exec(text)
        return m != null
    }

    @Test
    fun registers_include_the_indirect_form() {
        assertTrue(matches(AsmMonarchLanguage.REGISTER_REGEX, "r5"))
        assertTrue(matches(AsmMonarchLanguage.REGISTER_REGEX, "@r255"))
        assertFalse(matches(AsmMonarchLanguage.REGISTER_REGEX, "@5"))
    }

    @Test
    fun floats_accept_upper_case_and_signed_exponents() {
        for (f in listOf("0.25", "-0.0", "2.1E-44", "1.0E10", "1.5e+3", "3")) {
            assertTrue(matches(AsmMonarchLanguage.FLOAT_REGEX, f), f)
        }
    }

    @Test
    fun raw_float_bits_are_a_number_token() {
        assertTrue(matches(AsmMonarchLanguage.RAW_FLOAT_REGEX, "f32_0x7fc00001"))
        assertFalse(matches(AsmMonarchLanguage.RAW_FLOAT_REGEX, "f32_0xzz"))
    }

    @Test
    fun string_escapes_match_what_the_disassembler_writes() {
        for (e in listOf("\\n", "\\r", "\\t", "\\0", "\\\\", "\\\"")) {
            assertTrue(matches(AsmMonarchLanguage.STRING_ESCAPE_REGEX, e), e)
        }
        assertFalse(matches(AsmMonarchLanguage.STRING_ESCAPE_REGEX, "\\q"))
        assertEquals(2, "\\n".length)
    }
}
