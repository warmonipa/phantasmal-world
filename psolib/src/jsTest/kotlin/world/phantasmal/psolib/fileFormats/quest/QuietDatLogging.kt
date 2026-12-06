package world.phantasmal.psolib.fileFormats.quest

import mu.KotlinLoggingConfiguration
import mu.KotlinLoggingLevel

internal actual fun withQuietDatLogging(block: () -> Unit) {
    val oldLogLevel = KotlinLoggingConfiguration.LOG_LEVEL
    KotlinLoggingConfiguration.LOG_LEVEL = KotlinLoggingLevel.ERROR
    try {
        block()
    } finally {
        KotlinLoggingConfiguration.LOG_LEVEL = oldLogLevel
    }
}
