package world.phantasmal.web.viewer.rendering

import kotlinx.coroutines.delay
import world.phantasmal.web.core.rendering.DisposableThreeRenderer
import world.phantasmal.web.externals.three.WebGLRenderer
import world.phantasmal.web.test.NopRenderer
import world.phantasmal.web.test.WebTestSuite
import world.phantasmal.web.viewer.models.CharacterClass
import world.phantasmal.web.viewer.models.ViewerModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.js.unsafeCast
import kotlin.math.PI

class MeshRendererTests : WebTestSuite {
    @Test
    fun item_models_use_their_presentation_rotation() = test {
        assertEquals(413 + 143, ViewerModel.ITEMS.size)

        for (model in ViewerModel.ITEMS) {
            assertIs<ViewerModel.Item>(model)
            assertNotNull(MeshRenderer.presentationProfile(model), model.slug)
            assertNotNull(MeshRenderer.presentationRotation(model), model.slug)
        }

        assertProfile(MeshRenderer.ItemPresentationProfile.Catalog, 0, 21, 233)
        assertProfile(MeshRenderer.ItemPresentationProfile.SwordPartisan, 1, 215, 270)
        assertProfile(MeshRenderer.ItemPresentationProfile.Dagger, 2, 161, 253, 266)
        assertProfile(MeshRenderer.ItemPresentationProfile.Gun, 5, 126, 267)
        assertProfile(MeshRenderer.ItemPresentationProfile.Claw, 12, 184, 258)
        assertProfile(MeshRenderer.ItemPresentationProfile.Wok, 54)
        assertProfile(MeshRenderer.ItemPresentationProfile.Default, 14)
        for (slug in listOf("ItemModel_271_Texture_295", "ItemModel_407_Texture_431", "ItemModel_407_Texture_435")) {
            val item = assertIs<ViewerModel.Item>(ViewerModel.findBySlug(slug))
            assertEquals(MeshRenderer.ItemPresentationProfile.Default, MeshRenderer.presentationProfile(item), slug)
        }
    }

    @Test
    fun frying_pan_is_viewed_from_its_opening() = test {
        // Akiko's Frying Pan opens towards +Y in model space (rim above the bottom); the default
        // camera direction only shows its outside.
        val pan = weapon(0x001600)
        val axis = assertNotNull(MeshRenderer.modelViewAxis(pan))
        assertTrue(axis.y > .9, "view axis $axis")

        assertNull(MeshRenderer.modelViewAxis(weapon(0x002A00)))
    }

    @Test
    fun explicitly_verified_named_weapons_use_their_overrides() = test {
        val yasminkovs = listOf(0x006A00, 0x006500, 0x006B00, 0x006C00)
        for ((index, itemTypeId) in yasminkovs.withIndex()) {
            val model = weapon(itemTypeId)
            assertEquals(MeshRenderer.ItemPresentationProfile.Default,
                MeshRenderer.presentationProfile(model), model.uiName)
            assertEquals(90.0 * PI / 180.0,
                assertNotNull(MeshRenderer.presentationRotation(model)).z,
                absoluteTolerance = 1e-12,
                message = model.uiName)
            if (index < 3) {
                assertEquals(PI, MeshRenderer.presentationScreenRotation(model), model.uiName)
            } else {
                assertNull(MeshRenderer.presentationScreenRotation(model), model.uiName)
                assertTrue(MeshRenderer.isPairedModel(model.index), model.uiName)
            }
        }

        val sectionIdCard = weapon(0x009300)
        assertEquals(MeshRenderer.ItemPresentationProfile.Card,
            MeshRenderer.presentationProfile(sectionIdCard))
        assertTrue(MeshRenderer.isCardFanModel(sectionIdCard.index))

        val yunchang = weapon(0x00BA00)
        assertEquals(MeshRenderer.ItemPresentationProfile.SwordPartisan,
            MeshRenderer.presentationProfile(yunchang))
        assertEquals(PI, MeshRenderer.presentationScreenRotation(yunchang))

        val zeroDivide = weapon(0x000308)
        assertEquals(MeshRenderer.ItemPresentationProfile.Dagger,
            MeshRenderer.presentationProfile(zeroDivide))
        assertTrue(MeshRenderer.isPairedModel(zeroDivide.index))
        assertNull(MeshRenderer.presentationScreenRotation(zeroDivide))

        val yamato = weapon(0x008901)
        assertEquals(MeshRenderer.ItemPresentationProfile.Catalog,
            MeshRenderer.presentationProfile(yamato))
        assertTrue(MeshRenderer.isPairedModel(yamato.index))
        assertEquals(120.0 * PI / 180.0,
            assertNotNull(MeshRenderer.presentationScreenRotation(yamato)),
            absoluteTolerance = 1e-12)
        assertNull(MeshRenderer.pairScreenRotation(yamato.index, first = true))
        assertNull(MeshRenderer.pairScreenRotation(yamato.index, first = false))

        val unverifiedNamedWeapon = weapon(0x001001)
        assertEquals(MeshRenderer.ItemPresentationProfile.Default,
            MeshRenderer.presentationProfile(unverifiedNamedWeapon))
    }

    @Test
    fun verified_items_apply_their_presentation_rotation_to_the_mesh() = testAsync {
        val renderer = disposer.add(
            MeshRenderer(components.viewerStore, components.createThreeRenderer)
        )

        val verifiedIndices =
            (0..13) + (16..21) + listOf(27, 28, 29, 30) + (31..110) + (126..270)
        for (index in verifiedIndices) {
            val slug = "ItemModel_$index"
            val item = assertIs<ViewerModel.Item>(ViewerModel.findBySlug(slug))
            val expected = assertNotNull(MeshRenderer.presentationRotation(item))
            components.viewerStore.setCurrentModel(item)
            delay(50)

            val obj3d = assertNotNull(renderer.renderedObject)
            val presentationObj =
                if (index in (
                        setOf(
                            52, 55, 56, 89, 93, 94, 95, 98, 99, 101, 102, 103, 104,
                            100, 105, 106, 108, 110, 128, 132, 133, 134, 138, 139,
                            140, 141, 161, 162, 163, 170, 171, 172, 174, 176, 181,
                            187, 188, 191, 192, 193, 198, 210, 215, 236, 245,
                        ) + (78..88)
                    )
                ) {
                    obj3d.children.single()
                } else {
                    obj3d
                }

            if (index == 54) {
                assertEquals(2, presentationObj.children.size)
                val wokHolder = presentationObj.children[0]
                val ladleHolder = presentationObj.children[1]
                val wok = wokHolder.children.single()
                val ladle = ladleHolder.children.single()
                assertEquals(PI, wok.rotation.y, absoluteTolerance = 1e-12)
                assertEquals(PI, ladle.rotation.z, absoluteTolerance = 1e-12)
                assertTrue(wok.scale.x > .0 && wok.scale.y > .0 && wok.scale.z > .0)
                assertEquals(.56, ladleHolder.scale.x, absoluteTolerance = 1e-12)
                assertEquals(.56, ladleHolder.scale.y, absoluteTolerance = 1e-12)
                assertEquals(.56, ladleHolder.scale.z, absoluteTolerance = 1e-12)
                assertTrue(
                    ladleHolder.rotation.x != .0 ||
                        ladleHolder.rotation.y != .0 ||
                        ladleHolder.rotation.z != .0
                )
                assertTrue(
                    ladleHolder.position.x != .0 ||
                        ladleHolder.position.y != .0 ||
                        ladleHolder.position.z != .0
                )
                continue
            }

            if (index in setOf(151, 175, 177, 178)) {
                assertEquals(if (index == 151) 5 else 4, presentationObj.children.size)
                for (holder in presentationObj.children) {
                    val item = holder.children.single()
                    assertEquals(expected.x, item.rotation.x, absoluteTolerance = 1e-12)
                    assertEquals(expected.y, item.rotation.y, absoluteTolerance = 1e-12)
                    assertEquals(expected.z, item.rotation.z, absoluteTolerance = 1e-12)
                }
                continue
            }

            if (index in setOf(
                    2, 53, 55, 56, 70, 71, 72, 74, 75, 96, 97, 107, 132, 133, 134,
                    161, 162, 163, 170, 171, 172, 173, 187, 198, 213, 253, 256,
                    261, 266,
                )
            ) {
                assertEquals(2, presentationObj.children.size)
                for (holder in presentationObj.children) {
                    val item = holder.children.single()
                    assertEquals(expected.x, item.rotation.x, absoluteTolerance = 1e-12)
                    assertEquals(expected.y, item.rotation.y, absoluteTolerance = 1e-12)
                    assertEquals(expected.z, item.rotation.z, absoluteTolerance = 1e-12)
                }
                continue
            }

            assertEquals(expected.x, presentationObj.rotation.x, absoluteTolerance = 1e-12)
            assertEquals(expected.y, presentationObj.rotation.y, absoluteTolerance = 1e-12)
            assertEquals(expected.z, presentationObj.rotation.z, absoluteTolerance = 1e-12)
        }
    }

    @Test
    fun rebuilding_the_mesh_keeps_a_paused_animation_paused() = testAsync {
        val store = components.viewerStore
        val renderer = disposer.add(MeshRenderer(store, components.createThreeRenderer))
        store.setCurrentModel(ViewerModel.Character(CharacterClass.HUmar))
        store.setCurrentAnimation(store.animations.value.first())
        delay(100)
        assertFalse(assertNotNull(renderer.animationAction).paused)

        store.setAnimationPlaying(false)
        store.setApplyTextures(!store.applyTextures.value)
        delay(100)

        // A new action is created for the rebuilt mesh.
        assertTrue(assertNotNull(renderer.animationAction).paused)

        store.setAnimationPlaying(true)
        assertFalse(assertNotNull(renderer.animationAction).paused)
    }

    @Test
    fun time_without_playback_or_rendering_does_not_advance_the_animation() = testAsync {
        val store = components.viewerStore
        val nopRenderer = NopRenderer()
        val renderer = disposer.add(
            MeshRenderer(store) {
                object : DisposableThreeRenderer {
                    override val renderer = nopRenderer.unsafeCast<WebGLRenderer>()
                    override fun dispose() {}
                }
            }
        )
        renderer.startRendering()
        fun renderFrame() = assertNotNull(nopRenderer.animationLoop)(0.0)
        store.setCurrentModel(ViewerModel.Character(CharacterClass.HUmar))
        store.setCurrentAnimation(store.animations.value[0])
        delay(100)
        renderFrame()

        val gap = 600L
        // The mixer's time accumulates every update; unlike the action's time it doesn't wrap
        // around at the end of the clip.
        fun mixerTime() = assertNotNull(renderer.animationMixer).time

        // Paused, then resumed.
        store.setAnimationPlaying(false)
        renderFrame()
        var time = mixerTime()
        delay(gap)
        store.setAnimationPlaying(true)
        renderFrame()
        assertTrue(mixerTime() - time < .25, "resume: ${mixerTime() - time}")

        // Not rendered (e.g. textures tab shown), then rendered again.
        renderer.stopRendering()
        delay(gap)
        renderer.startRendering()
        time = mixerTime()
        renderFrame()
        assertTrue(mixerTime() - time < .25, "rendering restart: ${mixerTime() - time}")

        // Another animation selected after a while without rendering a frame. Its new mixer
        // starts at 0.
        delay(gap)
        store.setCurrentAnimation(store.animations.value[1])
        delay(50)
        renderFrame()
        assertTrue(mixerTime() < .25, "animation change: ${mixerTime()}")
    }

    private fun assertProfile(
        expected: MeshRenderer.ItemPresentationProfile,
        vararg modelIndices: Int,
    ) {
        for (index in modelIndices) {
            val model = assertIs<ViewerModel.Item>(
                ViewerModel.findBySlug("ItemModel_$index")
            )
            assertEquals(expected, MeshRenderer.presentationProfile(model), model.slug)
        }
    }

    private fun weapon(itemTypeId: Int): ViewerModel.Item =
        assertIs(ViewerModel.findBySlug(
            "Weapon_${itemTypeId.toString(16).padStart(6, '0').uppercase()}"
        ))
}
