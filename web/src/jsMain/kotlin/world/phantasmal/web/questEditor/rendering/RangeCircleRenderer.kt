package world.phantasmal.web.questEditor.rendering

import world.phantasmal.web.externals.three.*
import world.phantasmal.webui.obj

/**
 * Renders range circles for objects that have radius properties, such as EventCollision.
 */
class RangeCircleRenderer {
    companion object {
        private const val SEGMENTS = 64
        private const val BRIGHT_RED_COLOR = 0xFF0000
    }

    fun createRangeCircle(
        centerX: Float,
        centerY: Float,
        centerZ: Float,
        radius: Float,
        color: Int = BRIGHT_RED_COLOR,
        makeBolder: Boolean = false,
        opacity: Double = 0.8,
        elevation: Float = 15f,
        alwaysOnTop: Boolean = true,
    ): Object3D {
        val ringThickness = if (makeBolder) 4.0f else 2.0f
        val geometry = createRingGeometry(
            innerRadius = maxOf(0f, radius - ringThickness),
            outerRadius = radius + ringThickness,
            segments = SEGMENTS,
        )

        val material = MeshBasicMaterial(obj {
            this.color = Color(color)
            transparent = true
            forceSinglePass = true
            this.opacity = opacity
            side = DoubleSide
        })
        material.asDynamic().depthTest = !alwaysOnTop
        material.asDynamic().depthWrite = false

        val elevatedY = centerY + elevation
        return Mesh(geometry, material).apply {
            position.set(centerX.toDouble(), elevatedY.toDouble(), centerZ.toDouble())
            name = if (makeBolder) "RangeRingBold" else "RangeRing"
            renderOrder = if (alwaysOnTop) 1000 else 0
            frustumCulled = false
        }
    }

}
