package world.phantasmal.web.questEditor.rendering

import org.khronos.webgl.Float32Array
import world.phantasmal.psolib.fileFormats.ninja.XvrTexture
import world.phantasmal.web.core.rendering.conversion.xvrTextureToThree
import world.phantasmal.web.externals.three.*
import world.phantasmal.webui.obj

/** TObjSinBoard's quad uses 8-bit UVs with the image intentionally turned on the board. */
internal fun createImageBoardMesh(image: XvrTexture): InstancedMesh {
    val geometry = BufferGeometry()
    geometry.setAttribute("position", Float32BufferAttribute(Float32Array(arrayOf(
        -10f, -10f, 0f, 10f, -10f, 0f, 10f, 10f, 0f,
        -10f, -10f, 0f, 10f, 10f, 0f, -10f, 10f, 0f,
    )), 3))
    geometry.setAttribute("uv", Float32BufferAttribute(Float32Array(arrayOf(
        0f, 0f, 0f, 1f, 1f, 1f,
        0f, 0f, 1f, 1f, 1f, 0f,
    )), 2))
    geometry.computeBoundingBox()
    geometry.computeBoundingSphere()
    val texture = xvrTextureToThree(image)
    val blendedAlpha = image.format.second == 7
    val material = MeshBasicMaterial(obj {
        map = texture
        side = DoubleSide
        transparent = blendedAlpha
    })
    material.asDynamic().depthWrite = !blendedAlpha
    if (image.format.second == 3 || image.format.second == 6)
        material.asDynamic().alphaTest = 0.01
    return InstancedMesh(geometry, material, 1000).apply {
        count = 0
        name = "ImageBoardPicture"
        frustumCulled = false
    }
}
