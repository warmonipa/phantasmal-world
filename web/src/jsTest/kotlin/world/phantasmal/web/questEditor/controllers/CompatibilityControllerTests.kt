package world.phantasmal.web.questEditor.controllers

import world.phantasmal.psolib.asm.InstructionSegment
import world.phantasmal.psolib.asm.assemble
import world.phantasmal.psolib.asm.mnemonicToOpcode
import world.phantasmal.psolib.fileFormats.quest.Version
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.createQuestModel
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CompatibilityControllerTests : WebTestSuite {
    @Test
    fun editor_text_is_assembled_with_the_quest_version() = testAsync {
        // get_dl_status exists on GC V3 only, so a BB assembly rejects the text.
        assertNull(mnemonicToOpcode("get_dl_status", Version.BB_V4))
        assertNotNull(mnemonicToOpcode("get_dl_status", Version.GC_V3))

        val quest = createQuestModel(
            version = Version.GC_V3,
            bytecodeIr = assemble(listOf("0:", "ret"), Version.GC_V3).unwrap(),
        )
        components.questEditorStore.setCurrentQuest(quest)
        val text = assertNotNull(components.asmStore.textModel.value)
        text.setValue("0:\n    get_dl_status r1\n    ret")
        val ctrl = disposer.add(CompatibilityController(components.questEditorStore, components.asmStore))

        val ir = assertNotNull(ctrl.assembleEditorText(quest))

        val mnemonics = ir.segments.filterIsInstance<InstructionSegment>()
            .flatMap { it.instructions }.map { it.opcode.mnemonic }
        assertTrue("get_dl_status" in mnemonics, "assembled: $mnemonics")
    }
}
