package world.phantasmal.psolib.fileFormats.quest

// The JVM test logger uses Log4j's default ERROR threshold.
internal actual fun withQuietDatLogging(block: () -> Unit) = block()
