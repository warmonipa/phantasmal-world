package world.phantasmal.web.core.rendering.conversion

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import world.phantasmal.psolib.fileFormats.Vec2
import world.phantasmal.psolib.fileFormats.Vec3
import world.phantasmal.psolib.fileFormats.ninja.XjMaterial
import world.phantasmal.psolib.fileFormats.ninja.NinjaEvaluationFlags
import world.phantasmal.psolib.fileFormats.ninja.NjInterpolation
import world.phantasmal.psolib.fileFormats.ninja.NjKeyframe
import world.phantasmal.psolib.fileFormats.ninja.NjKeyframeTrack
import world.phantasmal.psolib.fileFormats.ninja.NjMotion
import world.phantasmal.psolib.fileFormats.ninja.NjMotionData
import world.phantasmal.psolib.fileFormats.ninja.XjMesh
import world.phantasmal.psolib.fileFormats.ninja.XjModel
import world.phantasmal.psolib.fileFormats.ninja.XjObject
import world.phantasmal.psolib.fileFormats.ninja.XjVertex

class NinjaGeometryConversionTests {
    @Test
    fun static_motion_replaces_position_and_interpolates_before_flattening() {
        val vertices = listOf(
            XjVertex(Vec3(0f, 0f, 0f), null, null, null),
            XjVertex(Vec3(1f, 0f, 0f), null, null, null),
            XjVertex(Vec3(0f, 1f, 0f), null, null, null),
        )
        val model = XjModel(vertices, listOf(mesh(0, 1, 2)), Vec3(0f, 0f, 0f), 1f)
        val obj = XjObject(0, NinjaEvaluationFlags(0), model, Vec3(100f, 0f, 0f),
            Vec3(0f, 0f, 0f), Vec3(1f, 1f, 1f), mutableListOf())
        val motion = NjMotion(listOf(NjMotionData(listOf(NjKeyframeTrack.Position(listOf(
            NjKeyframe.Vector(0, Vec3(2f, 0f, 0f)),
            NjKeyframe.Vector(10, Vec3(4f, 0f, 0f)),
        ))))), 11, 1, NjInterpolation.Linear, 1)
        val posed = ninjaObjectToInstancedMesh(obj, emptyList(), 1, boundingVolumes = true,
            motion = motion, motionFrame = 5.0)

        assertEquals(3.0, posed.geometry.boundingBox!!.min.x, 0.0001)
        assertEquals(4.0, posed.geometry.boundingBox!!.max.x, 0.0001)
    }

    @Test
    fun static_motion_replaces_bind_rotation() {
        val vertices = listOf(
            XjVertex(Vec3(0f, 0f, 0f), null, null, null),
            XjVertex(Vec3(2f, 0f, 0f), null, null, null),
            XjVertex(Vec3(0f, 1f, 0f), null, null, null),
        )
        val model = XjModel(vertices, listOf(mesh(0, 1, 2)), Vec3(0f, 0f, 0f), 1f)
        val obj = XjObject(0, NinjaEvaluationFlags(0), model, Vec3(0f, 0f, 0f),
            Vec3(0f, 0f, 1.5707964f), Vec3(1f, 1f, 1f), mutableListOf())
        val motion = NjMotion(listOf(NjMotionData(listOf(NjKeyframeTrack.EulerAngles(listOf(
            NjKeyframe.Vector(0, Vec3(0f, 0f, 0f)),
        ))))), 1, 2, NjInterpolation.Linear, 1)
        val posed = ninjaObjectToInstancedMesh(obj, emptyList(), 1, boundingVolumes = true, motion = motion)

        assertEquals(2.0, posed.geometry.boundingBox!!.max.x, 0.0001)
        assertEquals(1.0, posed.geometry.boundingBox!!.max.y, 0.0001)
    }

    @Test
    fun static_motion_can_target_a_child_part() {
        val vertices = listOf(
            XjVertex(Vec3(0f, 0f, 0f), null, null, null),
            XjVertex(Vec3(1f, 0f, 0f), null, null, null),
            XjVertex(Vec3(0f, 1f, 0f), null, null, null),
        )
        val model = XjModel(vertices, listOf(mesh(0, 1, 2)), Vec3(0f, 0f, 0f), 1f)
        val child = XjObject(1, NinjaEvaluationFlags(0), model, Vec3(0f, 0f, 0f),
            Vec3(0f, 0f, 0f), Vec3(1f, 1f, 1f), mutableListOf())
        val root = XjObject(0, NinjaEvaluationFlags(0), model, Vec3(0f, 0f, 0f),
            Vec3(0f, 0f, 0f), Vec3(1f, 1f, 1f), mutableListOf(child))
        val motion = NjMotion(listOf(NjMotionData(listOf(NjKeyframeTrack.Position(listOf(
            NjKeyframe.Vector(0, Vec3(5f, 0f, 0f)),
        ))))), 1, 1, NjInterpolation.Linear, 1)
        val posed = ninjaObjectToInstancedMesh(root, emptyList(), 1, boundingVolumes = true,
            motion = motion, motionRoot = child)

        assertEquals(0.0, posed.geometry.boundingBox!!.min.x, 0.0001)
        assertEquals(6.0, posed.geometry.boundingBox!!.max.x, 0.0001)
    }

    @Test
    fun gj_strips_without_normals_keep_native_winding() {
        val vertices = listOf(
            XjVertex(Vec3(0f, 0f, 0f), null, 0xFF808080.toInt(), null),
            XjVertex(Vec3(0f, 0f, 1f), null, 0xFF808080.toInt(), null),
            XjVertex(Vec3(1f, 0f, 0f), null, 0xFF808080.toInt(), null),
        )
        val model = XjModel(vertices, listOf(mesh(0, 1, 2)), Vec3(0f, 0f, 0f), 1f)
        val obj = XjObject(0, NinjaEvaluationFlags(0), model, Vec3(0f, 0f, 0f),
            Vec3(0f, 0f, 0f), Vec3(1f, 1f, 1f), mutableListOf())
        val indices = ninjaObjectToMesh(obj, emptyList()).geometry.asDynamic().index.array

        assertEquals(listOf(0, 1, 2), (0..2).map { (indices[it] as Number).toInt() })
    }

    @Test
    fun detectsEnvironmentMappedXjMeshes() {
        val vertices = listOf(
            vertex(uv = null),
            vertex(uv = null),
            vertex(uv = Vec2(0f, 0f)),
        )
        val model = XjModel(vertices, emptyList(), Vec3(0f, 0f, 0f), 1f)

        assertFalse(usesEnvironmentMapping(
            model, mesh(0, 1), textureIndex = 0, enabled = false
        ))
        assertTrue(usesEnvironmentMapping(
            model, mesh(0, 1), textureIndex = 0, enabled = true
        ))
        assertFalse(usesEnvironmentMapping(
            model, mesh(0, 2), textureIndex = 0, enabled = true
        ))
        assertFalse(usesEnvironmentMapping(
            model, mesh(0, 1), textureIndex = null, enabled = true
        ))
        assertFalse(usesEnvironmentMapping(
            model, mesh(), textureIndex = 0, enabled = true
        ))
    }

    private fun vertex(uv: Vec2?) =
        XjVertex(Vec3(0f, 0f, 0f), Vec3(0f, 1f, 0f), color = null, uv = uv)

    private fun mesh(vararg indices: Int) =
        XjMesh(
            XjMaterial(
                srcAlpha = null,
                dstAlpha = null,
                textureId = null,
                diffuseR = null,
                diffuseG = null,
                diffuseB = null,
                diffuseA = null,
            ),
            indices.toList(),
        )
}
