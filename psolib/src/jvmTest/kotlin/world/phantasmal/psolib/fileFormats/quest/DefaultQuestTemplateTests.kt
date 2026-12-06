package world.phantasmal.psolib.fileFormats.quest

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import world.phantasmal.core.Success
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.fileFormats.quest.walkthrough.playerSetSlot

class DefaultQuestTemplateTests {
    @Test
    fun default_templates_have_one_player_set_per_slot_and_arrival_type() {
        val projectRoot = File(System.getProperty("user.dir")).let {
            if (it.name == "psolib") it.parentFile else it
        }

        for (episode in listOf(1, 2, 4)) {
            val file = File(projectRoot, "web/src/jsMain/resources/assets/quests/defaults/default_ep_$episode.qst")
            val result = parseQstToQuest(Buffer.fromByteArray(file.readBytes()).cursor())
            assertTrue(result is Success, "Failed to parse $file: ${result.problems}")

            val playerSets = result.value.quest.objects.filter { it.type == ObjectType.PlayerSet }
            val expected = (0..1).flatMap { arrival -> (0..3).map { slot -> arrival to slot } }
            val actual = playerSets.map { it.data.getInt(52) to it.playerSetSlot() }
            assertEquals(expected.toSet(), actual.toSet(), "Episode $episode player sets")
            assertEquals(expected.size, actual.size, "Episode $episode player set count")
        }
    }
}
