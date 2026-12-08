package world.phantasmal.web.core.rendering.conversion

import org.khronos.webgl.Uint8Array
import org.khronos.webgl.set
import world.phantasmal.psolib.fileFormats.ninja.GvrTexture
import world.phantasmal.web.externals.three.DataTexture
import world.phantasmal.web.externals.three.LinearFilter
import world.phantasmal.web.externals.three.LinearMipmapLinearFilter
import world.phantasmal.web.externals.three.MirroredRepeatWrapping
import world.phantasmal.web.externals.three.RGBAFormat
import world.phantasmal.web.externals.three.Texture
import world.phantasmal.web.externals.three.UnsignedByteType

fun gvrTextureToThree(gvr: GvrTexture, anisotropy: Int = 1): Texture {
    val data = Uint8Array(gvr.rgba.size)
    for (i in gvr.rgba.indices) data[i] = gvr.rgba[i]
    return DataTexture(
        data, gvr.width, gvr.height, RGBAFormat, UnsignedByteType,
        wrapS = MirroredRepeatWrapping,
        wrapT = MirroredRepeatWrapping,
        magFilter = LinearFilter,
        minFilter = LinearMipmapLinearFilter,
        anisotropy = anisotropy,
    ).apply {
        generateMipmaps = true
        needsUpdate = true
    }
}
