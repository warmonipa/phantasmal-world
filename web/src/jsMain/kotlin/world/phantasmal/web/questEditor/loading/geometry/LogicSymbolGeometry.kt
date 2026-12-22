@file:JsModule("logic-symbol-geometry")
@file:JsNonModule

package world.phantasmal.web.questEditor.loading.geometry

external fun createSymbolGeometry(symbol: String): dynamic

external val logicSymbolDoorLift: Double

external fun createThumbnailClusterGeometry(geometry: dynamic, distance: Int = definedExternally): dynamic
