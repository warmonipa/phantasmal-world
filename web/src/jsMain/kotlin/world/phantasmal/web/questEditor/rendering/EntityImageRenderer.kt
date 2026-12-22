package world.phantasmal.web.questEditor.rendering

import kotlinx.browser.document
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.url.URL
import world.phantasmal.core.math.degToRad
import world.phantasmal.psolib.fileFormats.quest.EntityType
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.core.instancesChanged
import world.phantasmal.web.core.rendering.DisposableThreeRenderer
import world.phantasmal.web.core.rendering.LEGACY_LIGHT_SCALE
import world.phantasmal.web.core.rendering.disposeObject3DResources
import world.phantasmal.web.core.timesAssign
import world.phantasmal.web.externals.three.*
import world.phantasmal.web.questEditor.loading.EntityAssetLoader
import world.phantasmal.web.questEditor.loading.ObjectMarkerSpec
import world.phantasmal.web.questEditor.loading.objectMarkerSpec
import world.phantasmal.web.questEditor.loading.geometry.createThumbnailClusterGeometry
import world.phantasmal.web.core.loading.LoadingCache
import world.phantasmal.webui.DisposableContainer
import world.phantasmal.webui.obj
import kotlin.math.tan
import kotlin.js.unsafeCast

class EntityImageRenderer(
    private val entityAssetLoader: EntityAssetLoader,
    createThreeRenderer: (HTMLCanvasElement) -> DisposableThreeRenderer,
) : DisposableContainer() {
    private val threeRenderer = addDisposable(
        createThreeRenderer(document.createElement("CANVAS") as HTMLCanvasElement)
    ).renderer.apply {
        setClearColor(Color(THUMBNAIL_BACKGROUND), alpha = 1.0)
        autoClearColor = false
        setSize(100.0, 100.0)
    }

    private val cache: LoadingCache<Pair<EntityType, Boolean>, String> = addDisposable(
        LoadingCache(::renderToDataUrl) { URL.revokeObjectURL(it) }
    )

    private val scene = Scene()

    private val light = HemisphereLight(0xffffff, 0x505050, 1.2 * LEGACY_LIGHT_SCALE)
    private val camera = PerspectiveCamera(fov = 30.0, aspect = 1.0, near = 10.0, far = 2000.0)
    private val cameraPos = Vector3(1.0, 1.0, 2.0).normalize()
    private val cameraDistFactor = 1.3 / tan(degToRad(camera.fov) / 2)

    suspend fun renderToImage(type: EntityType, bossWarp: Boolean = false): String = cache.get(type to bossWarp)

    private suspend fun renderToDataUrl(key: Pair<EntityType, Boolean>): String {
        val (type, bossWarp) = key
        val mesh = if (type == ObjectType.PlayerSet) entityAssetLoader.loadPlayerSetMesh()
                   else entityAssetLoader.loadInstancedMesh(type, model = null, renderVariant = if (bossWarp) -13 else null)
        val clusteredThumbnail = type == ObjectType.Camera || type == ObjectType.UnknownItem898
        if (clusteredThumbnail) {
            val original = mesh.geometry
            val clusterDistance = if (type == ObjectType.UnknownItem898) 8 else 28
            mesh.geometry = createThumbnailClusterGeometry(original, clusterDistance)
                .unsafeCast<BufferGeometry>()
            original.dispose()
        }
        val wireSymbol = mesh.name.startsWith("LogicSymbol")
        val telepipeFigure = if (type == ObjectType.TelepipeLocation)
            entityAssetLoader.loadPlayerSetMesh() else null
        val arrow = if (type == ObjectType.PlayerSet) Mesh(
            createPlayerSetArrowGeometry(),
            MeshBasicMaterial(obj { color = Color(PlayerSetMarkerColors.FORWARD); side = DoubleSide }),
        ) else null
        try {
            mesh.count = 1
            val symbolPose = Object3D().apply {
                if (wireSymbol) rotation.y = -0.45
                updateMatrix()
            }
            mesh.setMatrixAt(0, symbolPose.matrix)
            if (type == ObjectType.PlayerSet) {
                mesh.asDynamic().setColorAt(0, Color(PlayerSetMarkerColors.P1))
            }
            mesh.instancesChanged()
            telepipeFigure?.let { figure ->
                figure.count = 1
                figure.setMatrixAt(0, Matrix4())
                figure.asDynamic().setColorAt(0, Color(PlayerSetMarkerColors.P1))
                figure.instancesChanged()
            }
            scene.clear()
            scene.add(light, mesh)
            arrow?.let { scene.add(it) }
            telepipeFigure?.let { scene.add(it) }

            // Compute camera position.
            val bSphere = mesh.geometry.boundingSphere!!
            val figureSphere = telepipeFigure?.geometry?.boundingSphere
            val target = figureSphere?.center ?: bSphere.center
            camera.position.copy(target)
            // These two objects have ranges far larger than their identifying markers. Frame the
            // marker so it remains recognizable in the small palette cell.
            val framingRadius = if (type is ObjectType && objectMarkerSpec(type) == ObjectMarkerSpec.Logic) {
                bSphere.radius
            } else {
                maxOf(bSphere.radius, figureSphere?.radius ?: 0.0)
            }
            if (wireSymbol) {
                // Equivalent to the approved 120-unit reference viewed from (0, 90, 260).
                // The scene geometry is uniformly scaled to 20 units for placed objects.
                camera.position.add(Vector3(0.0, 15.0, 260.0 / 6.0))
            } else {
                val distance = framingRadius * cameraDistFactor *
                    if (clusteredThumbnail) 1.5 / 1.3 else 1.0
                camera.position.add(cameraPos.clone().multiplyScalar(distance))
            }
            camera.lookAt(target)

            threeRenderer.clearColor()
            threeRenderer.render(scene, camera)

            return threeRenderer.domElement.toDataURL()
        } finally {
            disposeObject3DResources(mesh)
            arrow?.let(::disposeObject3DResources)
            telepipeFigure?.let(::disposeObject3DResources)
        }
    }

    companion object {
        internal const val THUMBNAIL_BACKGROUND = 0x262626
    }
}
