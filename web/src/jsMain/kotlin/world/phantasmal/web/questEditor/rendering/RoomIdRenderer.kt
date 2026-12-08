package world.phantasmal.web.questEditor.rendering

import kotlinx.browser.document
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import world.phantasmal.web.externals.three.*
import world.phantasmal.webui.obj

/**
 * Renders room ID labels as transparent circles with text for quest rooms.
 */
class RoomIdRenderer {
    companion object {
        private const val CIRCLE_SEGMENTS = 32  // Segments for circle outline
        private const val CIRCLE_RADIUS = 60.0f  // Circle radius in world units (increased for better visibility)
        private const val CIRCLE_COLOR = 0x4CAF50  // Green color for visibility
        private const val CIRCLE_OPACITY = 0.4  // Slightly more opaque
        private const val SELECTED_CIRCLE_COLOR = 0x00FFFF  // Bright cyan color for selected room
        private const val SELECTED_CIRCLE_OPACITY = 0.8  // High opacity for selected
        private const val SELECTED_CIRCLE_RADIUS = 80.0f  // Slightly larger radius for selected
        private const val TEXT_COLOR = 0xFFFFFF  // White text
        private const val SELECTED_TEXT_COLOR = 0xFFFFFF  // White text for selected (bold and clear)
        private const val TEXT_SIZE = 32.0  // Text size (significantly increased for better visibility)
        private const val SELECTED_TEXT_SIZE = 38.0  // Slightly larger text for selected
        private const val PLAYBACK_LABEL_TEXT_SIZE = 28.0  // Playback action label text size
        private const val PLAYBACK_LABEL_HEIGHT_OFFSET = 60.0f  // Height above entity for playback labels
        private const val DOOR_LABEL_HEIGHT_OFFSET = 30.0f  // Height above door for persistent Door ID label
        const val DOOR_ID_COLOR = 0x00E5FF  // Bright cyan
        const val UNLOCK_COLOR = 0x00E5FF  // Bright cyan (unified style)
        const val LOCK_COLOR = 0x00E5FF  // Bright cyan (unified style)
        const val SPAWN_COLOR = 0x00E5FF  // Bright cyan (unified style)
    }

    /**
     * Creates a room ID display with transparent circle and text label showing custom text.
     */
    fun createRoomIdLabelWithText(
        centerX: Float,
        centerY: Float,
        centerZ: Float,
        roomIdText: String
    ): Group {
        val group = Group()

        // Create transparent circle outline (elevated above ground)
        val circle = createTransparentCircle(CIRCLE_RADIUS, CIRCLE_COLOR, CIRCLE_OPACITY)
        group.add(circle)

        // Create text label using a plane with canvas texture
        val textPlane = createTextPlane(roomIdText, TEXT_COLOR, TEXT_SIZE)
        // Position text slightly above the circle for better visibility
        textPlane.position.y = 5.0
        group.add(textPlane)

        // Position the entire group at the room center, moderately elevated
        group.position.set(centerX.toDouble(), (centerY + 40.0f).toDouble(), centerZ.toDouble())  // Reasonable height
        group.name = "RoomIdLabel_${roomIdText.hashCode()}"

        // Make sure it renders after other geometry and is always visible
        group.renderOrder = 9999  // Higher render order

        // Force frustum culling off to always render
        circle.frustumCulled = false
        textPlane.frustumCulled = false
        group.frustumCulled = false

        return group
    }

    /**
     * Creates a room ID display with transparent circle and text label showing the room number.
     */
    fun createRoomIdLabel(
        centerX: Float,
        centerY: Float,
        centerZ: Float,
        roomId: Int
    ): Group {
        return createRoomIdLabelWithText(centerX, centerY, centerZ, roomId.toString())
    }

    /**
     * Creates a selected room ID display with distinctive visual effects.
     */
    fun createSelectedRoomIdLabel(
        centerX: Float,
        centerY: Float,
        centerZ: Float,
        roomId: Int
    ): Group {
        val group = Group()

        // Create larger, more prominent circle for selected room
        val circle = createTransparentCircle(SELECTED_CIRCLE_RADIUS, SELECTED_CIRCLE_COLOR, SELECTED_CIRCLE_OPACITY)
        group.add(circle)

        // Create highlighted text label
        val textPlane = createTextPlane(roomId.toString(), SELECTED_TEXT_COLOR, SELECTED_TEXT_SIZE)
        // Position text slightly above the circle for better visibility
        textPlane.position.y = 5.0
        group.add(textPlane)

        // Position the entire group at the room center, moderately elevated
        group.position.set(centerX.toDouble(), (centerY + 40.0f).toDouble(), centerZ.toDouble())  // Reasonable height
        group.name = "SelectedRoomIdLabel_${roomId.hashCode()}"

        // Make sure it renders after other geometry and is always visible
        group.renderOrder = 9999  // Higher render order

        // Force frustum culling off to always render
        circle.frustumCulled = false
        textPlane.frustumCulled = false
        group.frustumCulled = false

        return group
    }

    private fun createTransparentCircle(radius: Float, color: Int, opacity: Double): Object3D {
        val ringThickness = 2.0f
        val geometry = createRingGeometry(
            innerRadius = radius - ringThickness,
            outerRadius = radius + ringThickness,
            segments = CIRCLE_SEGMENTS,
        )

        val material = MeshBasicMaterial(obj {
            this.color = Color(color)
            transparent = true
            forceSinglePass = true
            this.opacity = opacity
            side = DoubleSide
        })
        material.asDynamic().depthTest = false
        material.asDynamic().depthWrite = false

        return Mesh(geometry, material).apply {
            name = "RoomCircle"
            renderOrder = 10000
            frustumCulled = false
        }
    }

    /**
     * Creates a text plane using canvas texture for displaying room ID numbers.
     * The text will maintain constant screen size regardless of camera distance.
     */
    private fun createTextPlane(text: String, color: Int, size: Double): Mesh {
        // Create canvas for text rendering (larger to avoid text clipping)
        val canvas = document.createElement("CANVAS") as HTMLCanvasElement
        canvas.width = 256  // Increased width
        canvas.height = 128  // Increased height
        val context = canvas.getContext("2d") as CanvasRenderingContext2D

        // Configure text rendering with larger font and extra bold for selected rooms
        context.fillStyle = "#${color.toString(16).padStart(6, '0')}"
        val fontWeight = if (color == SELECTED_TEXT_COLOR) "900" else "bold"  // Extra bold for selected
        context.font = "$fontWeight ${size * 2.5}px Arial"  // Reduced multiplier to fit better in canvas
        context.asDynamic().textAlign = "center"
        context.asDynamic().textBaseline = "middle"

        // Add thicker stroke for selected rooms
        context.strokeStyle = "#000000"
        context.lineWidth = if (color == SELECTED_TEXT_COLOR) 4.0 else 3.0

        // Clear canvas and draw text (adjusted for larger canvas)
        context.clearRect(0.0, 0.0, 256.0, 128.0)

        // Draw text with stroke (outline) first, then fill
        context.strokeText(text, 128.0, 64.0)  // Black outline
        context.fillText(text, 128.0, 64.0)    // White fill

        // Create texture from canvas
        val texture = Texture()
        texture.asDynamic().image = canvas
        texture.needsUpdate = true

        // Create plane geometry with a base size that will be scaled later
        val geometry = PlaneGeometry(size * 2.0, size * 1.2)  // Base size for scaling

        // Create material with aggressive visibility settings
        val material = MeshBasicMaterial(obj {
            map = texture
            transparent = true
            alphaTest = 0.05  // Lower alpha test threshold
        })

        // Force material settings for absolute visibility
        material.asDynamic().depthTest = false
        material.asDynamic().depthWrite = false

        return Mesh(geometry, material).apply {
            name = "RoomText"

            // Set high render order for this mesh specifically
            renderOrder = 10000

            // Additional settings to ensure visibility
            frustumCulled = false

            // Custom property to track base scale for constant screen size
            userData = js("{}")
            userData.asDynamic().baseScale = 1.0
            userData.asDynamic().targetScreenSize = size // Target screen size in pixels
        }
    }

    /** The same text mesh used by ordinary room ID labels. */
    fun createRoomNumberText(roomId: Int): Mesh =
        createTextPlane(roomId.toString(), TEXT_COLOR, TEXT_SIZE).apply {
            userData.asDynamic().roomId = roomId
        }

    /**
     * Creates a playback action label (for door unlock/lock/spawn events) at the given position.
     * Uses a wider canvas than room-ID labels because the text is longer (e.g. "Unlock #5").
     */
    fun createPlaybackActionLabel(
        centerX: Float,
        centerY: Float,
        centerZ: Float,
        text: String,
        color: Int,
    ): Group {
        val group = Group()

        val textPlane = createWideTextPlane(text, color)
        textPlane.position.y = 5.0
        group.add(textPlane)

        // Position above the entity
        group.position.set(
            centerX.toDouble(),
            (centerY + PLAYBACK_LABEL_HEIGHT_OFFSET).toDouble(),
            centerZ.toDouble(),
        )
        group.name = "PlaybackActionLabel_${text.hashCode()}"

        group.renderOrder = 10001
        textPlane.frustumCulled = false
        group.frustumCulled = false

        return group
    }

    /**
     * Creates a label above a door object.  Callers supply the display text
     * ("Door 5", "Unlock 5", "Lock 5") and colour so the same helper serves
     * both the persistent annotation and the playback highlight.
     */
    fun createDoorLabel(
        centerX: Float,
        centerY: Float,
        centerZ: Float,
        text: String,
        color: Int,
    ): Group {
        val group = Group()

        val textPlane = createWideTextPlane(text, color)
        textPlane.position.y = 5.0
        group.add(textPlane)

        group.position.set(
            centerX.toDouble(),
            (centerY + DOOR_LABEL_HEIGHT_OFFSET).toDouble(),
            centerZ.toDouble(),
        )
        group.name = "DoorLabel_${text.hashCode()}"

        group.renderOrder = 9998
        textPlane.frustumCulled = false
        group.frustumCulled = false

        return group
    }

    /**
     * Creates a text plane with a wider canvas suitable for multi-character labels
     * like "Unlock #5" or "Door 12".
     */
    private fun createWideTextPlane(text: String, color: Int): Mesh {
        val canvasWidth = 512
        val canvasHeight = 128
        val fontSize = 52.0

        val canvas = document.createElement("CANVAS") as HTMLCanvasElement
        canvas.width = canvasWidth
        canvas.height = canvasHeight
        val context = canvas.getContext("2d") as CanvasRenderingContext2D

        context.clearRect(0.0, 0.0, canvasWidth.toDouble(), canvasHeight.toDouble())

        // Dark rounded-rect background for contrast
        context.font = "bold ${fontSize}px Arial"
        val textWidth = context.measureText(text).width
        val padX = 18.0
        val padY = 10.0
        val bgW = textWidth + padX * 2
        val bgH = fontSize + padY * 2
        val bgX = (canvasWidth - bgW) / 2.0
        val bgY = (canvasHeight - bgH) / 2.0
        val r = 14.0
        context.beginPath()
        context.asDynamic().roundRect(bgX, bgY, bgW, bgH, r)
        context.fillStyle = "rgba(0,0,0,0.75)"
        context.fill()

        // Text
        context.asDynamic().textAlign = "center"
        context.asDynamic().textBaseline = "middle"
        context.strokeStyle = "#000000"
        context.lineWidth = 5.0
        context.fillStyle = "#${color.toString(16).padStart(6, '0')}"
        context.strokeText(text, canvasWidth / 2.0, canvasHeight / 2.0)
        context.fillText(text, canvasWidth / 2.0, canvasHeight / 2.0)

        val texture = Texture()
        texture.asDynamic().image = canvas
        texture.needsUpdate = true

        val planeWidth = PLAYBACK_LABEL_TEXT_SIZE * 4.0
        val planeHeight = PLAYBACK_LABEL_TEXT_SIZE * 1.2
        val geometry = PlaneGeometry(planeWidth, planeHeight)

        val material = MeshBasicMaterial(obj {
            map = texture
            transparent = true
            alphaTest = 0.05
        })
        material.asDynamic().depthTest = false
        material.asDynamic().depthWrite = false

        return Mesh(geometry, material).apply {
            name = "RoomText"
            renderOrder = 10001
            frustumCulled = false
            userData = js("{}")
            userData.asDynamic().baseScale = 1.0
            userData.asDynamic().targetScreenSize = PLAYBACK_LABEL_TEXT_SIZE
        }
    }

    /**
     * Updates the scale of room ID labels to maintain constant screen size.
     * Should be called when camera position or zoom changes.
     */
    fun updateTextScales(camera: Camera, roomIdLabels: Collection<Group>) {
        roomIdLabels.forEach { group ->
            group.children.forEach { child ->
                if (child is Mesh && child.name == "RoomText") {
                    updateTextMeshScale(camera, child)
                }
            }
        }
    }

    private fun updateTextMeshScale(camera: Camera, textMesh: Mesh) {
        updateBillboardScale(camera, textMesh)
    }
}
