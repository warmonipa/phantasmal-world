package world.phantasmal.web.questEditor.rendering

import org.khronos.webgl.Float32Array
import world.phantasmal.psolib.fileFormats.quest.TriggerShape
import world.phantasmal.web.externals.three.*
import world.phantasmal.webui.obj
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The same geometry is used in the scene and in the Objects palette. */
internal object TriggerShapeRenderer {
    fun createShape(shape: TriggerShape, color: Int, filled: Boolean, fogSphere: Boolean = false): Object3D {
        val group = Group().apply { name = "ObjectTriggerShape" }
        val opacity = if (shape is TriggerShape.XzCircle && shape.secondary ||
            shape is TriggerShape.Sphere && shape.secondary) 0.35 else 0.6
        when (shape) {
            is TriggerShape.XzCircle -> {
                group.add(lines(circle(shape.radius.toDouble(), 0.4), color, opacity))
                if (filled) group.add(Mesh(RingGeometry(0.0, shape.radius.toDouble(), 64), fillMaterial(color)).apply {
                    rotation.x = -PI / 2
                    position.y = 0.35
                })
            }
            is TriggerShape.Sphere -> {
                group.add(lines(circle(shape.radius.toDouble(), 0.0), color, opacity))
                if (filled && fogSphere) group.add(Mesh(SphereGeometry(shape.radius.toDouble(), 32, 16), fillMaterial(color)))
            }
            is TriggerShape.Box -> {
                group.add(lines(boxEdges(shape.halfX.toDouble(), shape.minY.toDouble(), shape.maxY.toDouble(), shape.halfZ.toDouble()), color, opacity))
                if (filled) group.add(Mesh(BoxGeometry(shape.halfX * 2.0, (shape.maxY - shape.minY).toDouble(), shape.halfZ * 2.0), fillMaterial(color)).apply {
                    position.y = (shape.minY + shape.maxY) / 2.0
                })
            }
            is TriggerShape.Walls -> {
                group.add(lines(boxEdges(shape.halfX.toDouble(), shape.minY.toDouble(), shape.maxY.toDouble(), shape.halfZ.toDouble()), color, opacity))
                if (filled) {
                    val height = (shape.maxY - shape.minY).toDouble()
                    val center = (shape.minY + shape.maxY) / 2.0
                    for (side in -1..1 step 2) {
                        group.add(Mesh(PlaneGeometry(shape.halfZ * 2.0, height), fillMaterial(color)).apply {
                            position.set(side * shape.halfX.toDouble(), center, 0.0)
                            rotation.y = PI / 2
                        })
                        group.add(Mesh(PlaneGeometry(shape.halfX * 2.0, height), fillMaterial(color)).apply {
                            position.set(0.0, center, side * shape.halfZ.toDouble())
                        })
                    }
                }
            }
            is TriggerShape.Quad -> {
                val x = shape.halfWidth.toDouble()
                val y = shape.halfHeight.toDouble()
                group.add(lines(quadEdges(x + 1.0, y + 1.0), 0x1A1D20, 1.0, true))
                group.add(lines(quadEdges(x, y), 0xF2F4F0, 1.0, true))
            }
        }
        return group
    }

    private fun fillMaterial(color: Int) = MeshBasicMaterial(obj {
        this.color = Color(color)
        transparent = true
        opacity = 0.18
        side = DoubleSide
    }).apply { asDynamic().depthWrite = false }

    private fun lines(coords: DoubleArray, color: Int, opacity: Double, overlay: Boolean = false): Object3D {
        val vertices = Float32Array(coords.map { it.toFloat() }.toTypedArray())
        val material = LineBasicMaterial(obj {
            this.color = Color(color)
            transparent = true
            this.opacity = opacity
        }).apply {
            asDynamic().depthWrite = false
            asDynamic().depthTest = !overlay
        }
        return LineSegments(BufferGeometry().setAttribute("position", Float32BufferAttribute(vertices, 3)), material).apply {
            frustumCulled = false
            renderOrder = if (overlay) 1001 else 999
        }
    }

    private fun quadEdges(x: Double, y: Double): DoubleArray = doubleArrayOf(
        -x, -y, 0.0, x, -y, 0.0,
        x, -y, 0.0, x, y, 0.0,
        x, y, 0.0, -x, y, 0.0,
        -x, y, 0.0, -x, -y, 0.0,
    )

    private fun circle(radius: Double, y: Double): DoubleArray {
        val coords = DoubleArray(64 * 6)
        for (i in 0 until 64) {
            val a = i * 2 * PI / 64
            val b = (i + 1) * 2 * PI / 64
            val start = doubleArrayOf(radius * cos(a), y, radius * sin(a))
            val end = doubleArrayOf(radius * cos(b), y, radius * sin(b))
            for (j in 0..2) { coords[i * 6 + j] = start[j]; coords[i * 6 + 3 + j] = end[j] }
        }
        return coords
    }

    private fun boxEdges(x: Double, minY: Double, maxY: Double, z: Double): DoubleArray {
        val corners = arrayOf(
            doubleArrayOf(-x,minY,-z), doubleArrayOf(x,minY,-z), doubleArrayOf(x,minY,z), doubleArrayOf(-x,minY,z),
            doubleArrayOf(-x,maxY,-z), doubleArrayOf(x,maxY,-z), doubleArrayOf(x,maxY,z), doubleArrayOf(-x,maxY,z),
        )
        val edges = arrayOf(0 to 1, 1 to 2, 2 to 3, 3 to 0, 4 to 5, 5 to 6, 6 to 7, 7 to 4, 0 to 4, 1 to 5, 2 to 6, 3 to 7)
        return DoubleArray(edges.size * 6).also { coords ->
            edges.forEachIndexed { i, (a,b) -> for (j in 0..2) {
                coords[i * 6 + j] = corners[a][j]
                coords[i * 6 + 3 + j] = corners[b][j]
            } }
        }
    }
}
