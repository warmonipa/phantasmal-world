package world.phantasmal.web.questEditor.rendering

import org.khronos.webgl.Float32Array
import world.phantasmal.psolib.fileFormats.ninja.angleToRad
import world.phantasmal.web.externals.three.*
import world.phantasmal.webui.obj
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Selected Obj Room ID's formal range and the two sides of its room divider. */
internal class RoomIdDividerRenderer(private val roomIdRenderer: RoomIdRenderer) {
    private val rangeCircleRenderer = RangeCircleRenderer()

    fun create(x: Float, y: Float, z: Float, radius: Float, frontRoom: Int, backRoom: Int, angle: Int): Group {
        val radians = angleToRad(angle).toDouble()
        // GC pso-decomp/src/pso/object/TObjRoomId.cpp:134-153 rotates its -Z vector by yaw;
        // :164-175 assigns room_pos only for a positive dot. The GC rotation is in
        // pso-decomp/src/pso/unk/text_803D8F74.cpp:66-75; the editor converts the
        // same 0x10000-turn angle in psolib/.../ninja/Angle.kt:9-10. Apply the
        // same Y rotation as entity rendering: at 0x4000 the normal points -X.
        val rotation = Euler(0.0, radians, 0.0)
        val normal = Vector3(0.0, 0.0, -1.0).applyEuler(rotation)
        val tangent = Vector3(1.0, 0.0, 0.0).applyEuler(rotation)
        val normalX = normal.x
        val normalZ = normal.z
        val tangentX = tangent.x
        val tangentZ = tangent.z

        return Group().apply {
            name = "RoomIdDivider"
            position.set(x.toDouble(), y.toDouble(), z.toDouble())
            add(rangeCircleRenderer.createRangeCircle(0f, 0f, 0f, radius, color = 0x00E5FF))
            add(halfDisc(radius, tangentX, tangentZ, normalX, normalZ, 0.0, 0x00B8D9, "RoomIdFrontFill"))
            add(halfDisc(radius, tangentX, tangentZ, normalX, normalZ, PI, 0x9B70E8, "RoomIdBackFill"))
            add(divider(radius, tangentX, tangentZ))
            add(roomIdRenderer.createRoomNumberText(frontRoom).apply {
                name = "RoomText"
                position.set(normalX * radius * 0.45, 20.0, normalZ * radius * 0.45)
            })
            add(roomIdRenderer.createRoomNumberText(backRoom).apply {
                name = "RoomText"
                position.set(-normalX * radius * 0.45, 20.0, -normalZ * radius * 0.45)
            })
        }
    }

    private fun halfDisc(
        radius: Float, tx: Double, tz: Double, nx: Double, nz: Double,
        start: Double, color: Int, label: String,
    ): Mesh {
        val points = FloatArray(32 * 9)
        for (i in 0 until 32) {
            val a = start + i * PI / 32
            val b = start + (i + 1) * PI / 32
            val base = i * 9
            points[base + 1] = 15.1f
            points[base + 3] = (radius * (tx * cos(a) + nx * sin(a))).toFloat()
            points[base + 4] = 15.1f
            points[base + 5] = (radius * (tz * cos(a) + nz * sin(a))).toFloat()
            points[base + 6] = (radius * (tx * cos(b) + nx * sin(b))).toFloat()
            points[base + 7] = 15.1f
            points[base + 8] = (radius * (tz * cos(b) + nz * sin(b))).toFloat()
        }
        val vertices = Float32Array(points.size).apply { set(points.toTypedArray()) }
        val geometry = BufferGeometry().setAttribute("position", Float32BufferAttribute(vertices, 3))
        val material = MeshBasicMaterial(obj {
            this.color = Color(color)
            transparent = true
            forceSinglePass = true
            opacity = 0.2
            side = DoubleSide
        }).apply {
            asDynamic().depthTest = false
            asDynamic().depthWrite = false
        }
        return Mesh(geometry, material).apply {
            name = label
            renderOrder = 1001
            frustumCulled = false
        }
    }

    private fun divider(radius: Float, tx: Double, tz: Double): LineSegments {
        val points = floatArrayOf(
            (-radius * tx).toFloat(), 15.3f, (-radius * tz).toFloat(),
            (radius * tx).toFloat(), 15.3f, (radius * tz).toFloat(),
        )
        val vertices = Float32Array(points.size).apply { set(points.toTypedArray()) }
        val geometry = BufferGeometry().setAttribute("position", Float32BufferAttribute(vertices, 3))
        val material = LineBasicMaterial(obj {
            color = Color(0x00E5FF)
            transparent = true
            opacity = 0.9
        }).apply {
            asDynamic().depthTest = false
            asDynamic().depthWrite = false
        }
        return LineSegments(geometry, material).apply {
            name = "RoomIdDividerLine"
            renderOrder = 1002
            frustumCulled = false
        }
    }
}
