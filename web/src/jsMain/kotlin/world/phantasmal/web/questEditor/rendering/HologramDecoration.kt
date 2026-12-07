package world.phantasmal.web.questEditor.rendering

import kotlinx.browser.document
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import world.phantasmal.web.externals.three.*
import world.phantasmal.webui.obj
import kotlin.js.unsafeCast

/** Small non-pickable origin cue shared by scene markers and palette thumbnails. */
internal fun createHologramDecoration(
    color: Int,
    question: Boolean = false,
    symbol: Int? = null,
    nativeTexture: Texture? = null,
): Object3D =
    Object3D().apply {
        add(Mesh(
            RingGeometry(7.5, 8.1, 48).apply { rotateX(-kotlin.math.PI / 2) },
            MeshBasicMaterial(obj {
                this.color = Color(color)
                transparent = true
                opacity = 0.75
                depthWrite = false
                side = DoubleSide
            }),
        ).apply { position.y = 0.25 })
        if (symbol != null) {
            // Ten small, textured cells encode the type ID. Shared proxy models remain distinct
            // even when they belong to the same colour family.
            val plateTexture = nativeTexture?.asDynamic()?.clone()?.unsafeCast<Texture>()
            plateTexture?.needsUpdate = true
            val plateMaterial = MeshBasicMaterial(obj {
                map = plateTexture
                this.color = Color(color)
                transparent = true
                opacity = 0.85
                depthWrite = false
                side = DoubleSide
            })
            for (bit in 0 until 10) {
                if ((symbol and (1 shl bit)) == 0) continue
                add(Mesh(PlaneGeometry(1.8, 1.8), plateMaterial).apply {
                    position.set(-4.0 + (bit % 5) * 2.0,
                        (if (question) 27.0 else 21.0) - (bit / 5) * 2.0, 0.0)
                })
            }
        }
        if (question) {
            val canvas = document.createElement("CANVAS") as HTMLCanvasElement
            canvas.width = 128
            canvas.height = 128
            val ctx = canvas.getContext("2d") as CanvasRenderingContext2D
            ctx.fillStyle = "#${color.toString(16).padStart(6, '0')}"
            ctx.font = "bold 100px sans-serif"
            ctx.asDynamic().textAlign = "center"
            ctx.asDynamic().textBaseline = "middle"
            ctx.fillText("?", 64.0, 67.0)
            val texture = Texture()
            texture.asDynamic().image = canvas
            texture.needsUpdate = true
            add(Mesh(
                PlaneGeometry(8.0, 8.0),
                MeshBasicMaterial(obj {
                    map = texture
                    transparent = true
                    depthWrite = false
                    side = DoubleSide
                }),
            ).apply { position.y = 20.0 })
        }
    }

internal fun markerNativeTexture(mesh: InstancedMesh): Texture? {
    val materials = if (mesh.material is Array<*>) {
        mesh.material.unsafeCast<Array<Material>>().toList()
    } else listOf(mesh.material.unsafeCast<Material>())
    return materials.firstNotNullOfOrNull { it.asDynamic().map?.unsafeCast<Texture>() }
}
