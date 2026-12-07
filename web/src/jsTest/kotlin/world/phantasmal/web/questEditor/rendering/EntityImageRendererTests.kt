package world.phantasmal.web.questEditor.rendering

import org.w3c.dom.HTMLCanvasElement
import world.phantasmal.psolib.fileFormats.quest.ObjectType
import world.phantasmal.web.core.loading.AssetLoader
import world.phantasmal.web.core.rendering.DisposableThreeRenderer
import world.phantasmal.web.externals.three.WebGLRenderer
import world.phantasmal.web.questEditor.loading.EntityAssetLoader
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.test.NopRenderer
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.js.unsafeCast

class EntityImageRendererTests : WebTestSuite {
    @Test
    fun native_hologram_and_real_effect_assemble_in_palette() = testAsync {
        val assets = EntityAssetLoader(AssetLoader(basePath = "/assets"))
        val images = EntityImageRenderer(assets, { canvas: HTMLCanvasElement ->
            object : DisposableThreeRenderer {
                override val renderer = NopRenderer().apply {
                    asDynamic().domElement = canvas
                }.unsafeCast<WebGLRenderer>()
                override fun dispose() {}
            }
        })
        try {
            for (type in listOf(ObjectType.Unknown, ObjectType.EnvSound, ObjectType.ItemLight)) {
                assertTrue(images.renderToImage(type).startsWith("data:image/png"), type.uniqueName)
            }
        } finally {
            images.dispose()
            assets.dispose()
        }
    }
}
