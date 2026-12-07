package world.phantasmal.psolib.fileFormats

import java.nio.file.Files
import java.nio.file.Path
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.fileFormats.ninja.parseNj
import world.phantasmal.psolib.fileFormats.ninja.parseXvm
import kotlin.test.Test
import kotlin.test.assertTrue

class ExtractedObjectAssetTests {
    @Test
    fun ep4_door_model_and_texture_bank_parse() {
        val root = Path.of("..", "web", "src", "jsMain", "resources", "assets", "objects")
        val model = Buffer.fromByteArray(Files.readAllBytes(root.resolve("910.nj")))
        val textures = Buffer.fromByteArray(Files.readAllBytes(root.resolve("910.xvm")))
        assertTrue(parseNj(model.cursor()).unwrap().isNotEmpty())
        assertTrue(parseXvm(textures.cursor()).unwrap().textures.isNotEmpty())
    }
}
