package world.phantasmal.web.questEditor.rendering

import world.phantasmal.psolib.fileFormats.quest.walkthrough.playerSetClientId
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.externals.three.*
import world.phantasmal.web.questEditor.models.QuestObjectModel
import world.phantasmal.webui.obj
import org.khronos.webgl.Float32Array

/** Player Set marker legend; the arrow palette stays distinct from the figure palette. */
internal object PlayerSetMarkerColors {
    const val P1 = 0xFF4040
    const val P2 = 0x40FF40
    const val P3 = 0xFFFF40
    const val P4 = 0x4080FF
    const val INVALID_SLOT = 0x999999
    const val FORWARD = 0x00E5FF
    const val RETURN = 0xFF8C00
    const val WARP = 0xFFFFFF
    const val INVALID_ARRIVAL = 0x555555
}

internal fun playerSetColor(slot: Float): Int = when (playerSetClientId(slot)) {
    0 -> PlayerSetMarkerColors.P1
    1 -> PlayerSetMarkerColors.P2
    2 -> PlayerSetMarkerColors.P3
    3 -> PlayerSetMarkerColors.P4
    else -> PlayerSetMarkerColors.INVALID_SLOT
}

internal fun playerSetArrowColor(type: Int): Int = when {
    type == 0 -> PlayerSetMarkerColors.FORWARD
    type == 1 -> PlayerSetMarkerColors.RETURN
    type in 2..0xFFFF -> PlayerSetMarkerColors.WARP
    else -> PlayerSetMarkerColors.INVALID_ARRIVAL
}

/** A flat, short arrow on the ground. Its tip points along local +Z. */
internal fun createPlayerSetArrowGeometry(): BufferGeometry {
    val points = floatArrayOf(
        -0.8f, 0.35f, 2f,  0.8f, 0.35f, 2f,  -0.8f, 0.35f, 5f,
         0.8f, 0.35f, 2f,  0.8f, 0.35f, 5f,  -0.8f, 0.35f, 5f,
        -2.5f, 0.35f, 5f,  2.5f, 0.35f, 5f,   0f,   0.35f, 8f,
    )
    return BufferGeometry().apply {
        setAttribute("position", Float32BufferAttribute(Float32Array(points.toTypedArray()), 3))
        computeBoundingBox()
        computeBoundingSphere()
    }
}

/** The separate arrow uses the helper layer and cannot intercept entity picking. */
internal class PlayerSetMarkers(private val context: QuestRenderContext) {
    private val arrows = PlayerSetArrowContainer()

    init { context.helpers.add(arrows.mesh) }

    fun add(entity: QuestObjectModel) {
        if (entity.type != ObjectType.PlayerSet || arrows.getInstance(entity) != null) return
        arrows.addInstance(entity)
    }

    fun remove(entity: QuestObjectModel) = arrows.removeInstance(entity)

    fun clear() = arrows.clearInstances()
    fun dispose() { context.helpers.remove(arrows.mesh); arrows.dispose() }
}

private class PlayerSetArrowContainer : InstanceContainer<QuestObjectModel, PlayerSetArrowInstance>(
    InstancedMesh(createPlayerSetArrowGeometry(), MeshBasicMaterial(obj {
        color = Color(0xFFFFFF)
        side = DoubleSide
    }), 300).apply { count = 0; frustumCulled = false; renderOrder = 9998 }
) {
    override fun createInstance(entity: QuestObjectModel, index: Int) = PlayerSetArrowInstance(entity, mesh, index)
}

private class PlayerSetArrowInstance(entity: QuestObjectModel, mesh: InstancedMesh, index: Int) :
    Instance<QuestObjectModel>(entity, mesh, index) {
    init {
        val arrivalType = entity.properties.value.first { it.offset == 52 }
        fun updateColor() {
            mesh.asDynamic().setColorAt(instanceIndex, Color(playerSetArrowColor(arrivalType.value.value as Int)))
            mesh.asDynamic().instanceColor.needsUpdate = true
        }
        updateColor()
        addDisposables(
            arrivalType.value.observeChange { updateColor() },
            entity.worldPosition.observeChange { updateMatrix() },
            entity.worldRotation.observeChange { updateMatrix() },
        )
    }

    override fun updateObjectMatrix(obj: Object3D) {
        obj.position.copy(entity.worldPosition.value)
        obj.rotation.set(0.0, entity.worldRotation.value.y, 0.0)
        obj.updateMatrix()
    }
}
