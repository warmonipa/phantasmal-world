package world.phantasmal.psolib.fileFormats

import java.nio.file.Files
import java.nio.file.Path
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.cursor.cursor
import world.phantasmal.psolib.fileFormats.ninja.parseNj
import world.phantasmal.psolib.fileFormats.ninja.parseGcNj
import world.phantasmal.psolib.fileFormats.ninja.parseGj
import world.phantasmal.psolib.fileFormats.ninja.parseXvm
import world.phantasmal.psolib.fileFormats.ninja.XjObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.math.abs

class ExtractedObjectAssetTests {
    private data class Expected(val vertices: Int, val triangles: Int, val min: FloatArray, val max: FloatArray, val textures: Set<Int>)

    /** Generated from the independent bb-psov4 tools/psomodel/gj.py reader over shipped GJCM chunks. */
    private val reference = mapOf(
        "203" to Expected(47, 33, floatArrayOf(-10.924f, -0.042f, 0.000f), floatArrayOf(10.915f, 10.360f, 0.000f), setOf(0)),
        "263-2" to Expected(119, 57, floatArrayOf(-0.962f, -6.959f, -1.538f), floatArrayOf(1.825f, 2.534f, 1.543f), setOf(0, 1)),
        "263" to Expected(54, 18, floatArrayOf(-4.855f, -3.696f, -4.677f), floatArrayOf(3.373f, 2.994f, 4.734f), setOf(0)),
        "340" to Expected(166, 118, floatArrayOf(-3.510f, -11.492f, -3.510f), floatArrayOf(3.510f, 16.000f, 3.510f), setOf(0, 1, 2, 3)),
        "355" to Expected(87, 33, floatArrayOf(-12.746f, 0.000f, -12.746f), floatArrayOf(12.746f, 13.500f, 12.746f), setOf(0, 1, 2)),
        "356" to Expected(87, 33, floatArrayOf(-12.746f, 0.000f, -12.746f), floatArrayOf(12.746f, 13.500f, 12.746f), setOf(0, 1, 2)),
        "357" to Expected(87, 33, floatArrayOf(-12.746f, 0.000f, -12.746f), floatArrayOf(12.746f, 13.500f, 12.746f), setOf(0, 1, 2)),
        "400" to Expected(1072, 496, floatArrayOf(-10.000f, -5.000f, -88.000f), floatArrayOf(10.000f, 78.000f, 7.000f), setOf(0)),
        "522-2" to Expected(570, 208, floatArrayOf(-14.000f, -0.500f, -14.000f), floatArrayOf(14.000f, 39.700f, 13.582f), setOf(0, 1, 6, 7, 8)),
        "522" to Expected(758, 352, floatArrayOf(-11.037f, 27.200f, -11.037f), floatArrayOf(11.037f, 40.000f, 11.037f), setOf(2, 3, 4, 5, 10, 11, 12, 13)),
        "529" to Expected(30, 12, floatArrayOf(-3.878f, -2.250f, -4.400f), floatArrayOf(3.878f, 0.000f, 2.400f), setOf(0)),
        "640-2" to Expected(102, 84, floatArrayOf(-12.000f, -1.500f, -13.000f), floatArrayOf(12.000f, 2.000f, 8.000f), setOf(2)),
        "640" to Expected(300, 144, floatArrayOf(-15.155f, -2.112f, -16.250f), floatArrayOf(15.155f, 38.000f, 12.000f), setOf(0, 1, 5, 6, 7, 8)),
        "695-2" to Expected(6, 2, floatArrayOf(-3.000f, 18.800f, -9.800f), floatArrayOf(3.000f, 23.800f, -9.800f), setOf(4)),
        "695-3" to Expected(6, 2, floatArrayOf(-3.500f, 0.000f, -5.000f), floatArrayOf(3.500f, 0.000f, 3.800f), setOf(3)),
        "695-4" to Expected(6, 2, floatArrayOf(-3.000f, 18.800f, -9.700f), floatArrayOf(3.000f, 23.800f, -9.700f), setOf(5)),
        "695" to Expected(768, 322, floatArrayOf(-9.404f, 0.000f, -16.000f), floatArrayOf(9.503f, 26.133f, 7.980f), setOf(0, 1, 2, 6, 7)),
        "700-2" to Expected(570, 208, floatArrayOf(-14.000f, -0.500f, -14.000f), floatArrayOf(14.000f, 39.700f, 13.582f), setOf(0, 1, 6, 7, 8)),
        "700" to Expected(758, 352, floatArrayOf(-11.037f, 27.200f, -11.037f), floatArrayOf(11.037f, 40.000f, 11.037f), setOf(2, 3, 4, 5, 10, 11, 12, 13)),
        "85-2" to Expected(156, 144, floatArrayOf(-22.659f, 0.000f, -22.659f), floatArrayOf(22.659f, 2.000f, 22.659f), setOf(0)),
        "85" to Expected(134, 60, floatArrayOf(-33.033f, 0.000f, -33.033f), floatArrayOf(33.033f, 2.000f, 33.033f), setOf(3, 5)),
    )

    @Test
    fun shipped_ginja_geometry_matches_independent_reader() {
        val root = Path.of("..", "web", "src", "jsMain", "resources", "assets", "objects")
        reference.forEach { (stem, expected) ->
            val model = Buffer.fromByteArray(Files.readAllBytes(root.resolve("$stem.gj")))
            val objects = parseGj(model.cursor()).unwrap()
            var vertices = 0
            var triangles = 0
            val textures = mutableSetOf<Int>()
            val min = FloatArray(3) { Float.POSITIVE_INFINITY }
            val max = FloatArray(3) { Float.NEGATIVE_INFINITY }
            fun visit(node: XjObject) {
                node.model?.let { geometry ->
                    vertices += geometry.vertices.size
                    triangles += geometry.meshes.sumOf { (it.indices.size - 2).coerceAtLeast(0) }
                    geometry.meshes.mapNotNullTo(textures) { it.material.textureId }
                    geometry.vertices.forEach { vertex ->
                        val p = vertex.position
                        val values = floatArrayOf(p.x, p.y, p.z)
                        for (axis in 0..2) {
                            min[axis] = minOf(min[axis], values[axis])
                            max[axis] = maxOf(max[axis], values[axis])
                        }
                    }
                }
                node.children.forEach(::visit)
            }
            objects.forEach(::visit)
            assertEquals(expected.vertices, vertices, stem)
            assertEquals(expected.triangles, triangles, stem)
            assertEquals(expected.textures, textures, stem)
            for (axis in 0..2) {
                assertTrue(abs(expected.min[axis] - min[axis]) < 0.002f, "$stem min $axis")
                assertTrue(abs(expected.max[axis] - max[axis]) < 0.002f, "$stem max $axis")
            }
        }
    }

    @Test
    fun gamecube_models_parse() {
        val root = Path.of("..", "web", "src", "jsMain", "resources", "assets", "objects")
        for (id in listOf(524, 525, 530)) {
            val model = Buffer.fromByteArray(Files.readAllBytes(root.resolve("$id.nj")))
            assertTrue(parseGcNj(model.cursor()).unwrap().isNotEmpty(), "$id.nj")
        }
        for (name in listOf("85", "85-2", "203", "263", "263-2", "340", "355", "356", "357", "400", "522", "522-2", "529", "640", "640-2", "695", "695-2", "695-3", "695-4", "700", "700-2")) {
            val model = Buffer.fromByteArray(Files.readAllBytes(root.resolve("$name.gj")))
            val objects = parseGj(model.cursor()).unwrap()
            assertTrue(objects.isNotEmpty(), "$name.gj")
        }
    }
    @Test
    fun ep4_door_model_and_texture_bank_parse() {
        val root = Path.of("..", "web", "src", "jsMain", "resources", "assets", "objects")
        val model = Buffer.fromByteArray(Files.readAllBytes(root.resolve("910.nj")))
        val textures = Buffer.fromByteArray(Files.readAllBytes(root.resolve("910.xvm")))
        assertTrue(parseNj(model.cursor()).unwrap().isNotEmpty())
        assertTrue(parseXvm(textures.cursor()).unwrap().textures.isNotEmpty())
    }
}
