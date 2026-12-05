package world.phantasmal.psolib.fileFormats.quest

import world.phantasmal.psolib.test.LibTestSuite
import java.io.File
import kotlin.test.Test
import kotlin.test.fail

/**
 * Golden snapshot of every entity parameter definition: for each [ObjectType] and [NpcType], the
 * offset, value type, name and description of each [EntityProp]. A rename, a changed offset or a
 * reworded description therefore shows up as a diff that has to be reviewed and accepted.
 *
 * The snapshot is `psolib/src/jvmTest/resources/entity-prop-snapshot.tsv` (columns: kind, enum
 * constant, offset, value type, name, description; `\t`, `\n` and `\\` are backslash-escaped).
 *
 * To accept an intentional change regenerate the file and review the git diff:
 *
 *     UPDATE_PROP_SNAPSHOT=1 ./gradlew :psolib:jvmTest --tests '*EntityPropSnapshotTests*' --rerun
 *
 * (The task runs with the working directory `psolib/`, which is where the file is rewritten.)
 */
class EntityPropSnapshotTests : LibTestSuite {
    @Test
    fun entity_props_match_the_checked_in_snapshot() {
        val actual = render()

        if (System.getenv("UPDATE_PROP_SNAPSHOT") == "1") {
            File("src/jvmTest/resources/$RESOURCE").writeText(actual)
            return
        }

        val expected = EntityPropSnapshotTests::class.java.getResourceAsStream("/$RESOURCE")
            ?.readBytes()?.toString(Charsets.UTF_8)
            ?.replace("\r\n", "\n") // A checkout may convert line endings.
            ?: fail("Missing $RESOURCE. Run with UPDATE_PROP_SNAPSHOT=1 to create it.")

        if (expected == actual) return

        val exp = expected.lines().filter { it.isNotEmpty() }
        val act = actual.lines().filter { it.isNotEmpty() }
        val expSet = exp.toSet()
        val actSet = act.toSet()
        val removed = exp.filter { it !in actSet }
        val added = act.filter { it !in expSet }
        val limit = 60
        val diff = buildString {
            for (line in removed.take(limit)) appendLine("- ${line.replace('\t', '|')}")
            if (removed.size > limit) appendLine("- ... ${removed.size - limit} more")
            for (line in added.take(limit)) appendLine("+ ${line.replace('\t', '|')}")
            if (added.size > limit) appendLine("+ ... ${added.size - limit} more")
            if (removed.isEmpty() && added.isEmpty()) appendLine("(only the row order differs)")
        }
        fail(
            "Entity parameter definitions differ from $RESOURCE " +
                "(${removed.size} removed, ${added.size} added). If intended, regenerate with:\n" +
                "  UPDATE_PROP_SNAPSHOT=1 ./gradlew :psolib:jvmTest " +
                "--tests '*EntityPropSnapshotTests*' --rerun\n$diff"
        )
    }

    private fun render(): String = buildString {
        for (type in ObjectType.entries) row("Object", type.name, type.properties)
        for (type in NpcType.entries) row("Npc", type.name, type.properties)
    }

    private fun StringBuilder.row(kind: String, name: String, props: List<EntityProp>) {
        for (p in props) {
            append(kind).append('\t').append(name).append('\t').append(p.offset).append('\t')
                .append(p.type.name).append('\t').append(esc(p.name)).append('\t')
                .append(esc(p.description ?: "")).append('\n')
        }
    }

    private fun esc(s: String) =
        s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r")

    private companion object {
        const val RESOURCE = "entity-prop-snapshot.tsv"
    }
}
