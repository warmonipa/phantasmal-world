package world.phantasmal.psolib.fileFormats.ninja

import java.io.File
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import world.phantasmal.psolib.buffer.Buffer
import world.phantasmal.psolib.cursor.cursor

class GvmAssetTests {
    @Test fun shipped_archives_match_independent_decoder() {
        // SHA-256 of each archive's decoded RGBA textures concatenated in archive order,
        // generated with gc-psov3/tools/localization/gvm.py.
        val expected = mapOf(
            "85" to "ca0a8ff55df54752ba6e09322b26419864c099c8e0c7bb0ef17808db833cb270",
            "203" to "5ad8ba37d92e1f6f0c7022524fe18f6b3679167fc0e76b390aba3ab18cc9177e",
            "263" to "84c1d143badaad70992a34035aed5e3fabc27d4bdd9d46584dac04404dbdcafd",
            "263-2" to "890595b88ab369f88b0b6f178215406f8c427034d57973f5984232e6ca354e04",
            "340" to "b439860947cfce9bcbc079cd1e9d12e4166d4f8356de0642a539b57faa2c207d",
            "355" to "ba72e1af1c6b1a81ee3a71794fac16596da409787bbb08c5ec07d65e99b48506",
            "356" to "f0a750837173196f6eb55a42eeed1668cdac67b73b7f103db276f753dc7ca94f",
            "357" to "f0a750837173196f6eb55a42eeed1668cdac67b73b7f103db276f753dc7ca94f",
            "400" to "b9b176c16d161b10825ec1bf9d27220e7cf53d35e71296f3873a1f8b9c644f18",
            "522" to "a06e56314e2de728ca7d7d6a1781a7fe1284516782d886854e3516af42508304",
            "524" to "424c465b0b5fbab0f043a590f59f292efe3b364155a232aa17245a6992261099",
            "525" to "82c76bccaba2c308da34b02b84a2293f6f2b10d57b51e306441931ea86818aa8",
            "529" to "5661ceef4bd6fceae9cdf30d2d45fe60d27e7c172d9a4522ea14286cdb38d052",
            "530" to "2d458d11bd6d4e4b08589d445f00dbeca957565de6dc791566d1edbf923ac4a2",
            "640" to "494270c01793f91e7624b93f7a960e79fbed1afd6ae1bf8b1b65fd750b4fbe03",
            "695" to "1cbdedd004cacefe49694d85dec524b19d8e0cfb87fb31fe43f0589ebdf397dd",
            "700" to "a06e56314e2de728ca7d7d6a1781a7fe1284516782d886854e3516af42508304",
        )
        for ((name, hash) in expected) {
            val file = File("../web/src/jsMain/resources/assets/objects/$name.gvm")
            val digest = MessageDigest.getInstance("SHA-256")
            parseGvm(Buffer.fromByteArray(file.readBytes()).cursor()).textures.forEach { digest.update(it.rgba) }
            assertEquals(hash, digest.digest().joinToString("") { "%02x".format(it) }, name)
        }
    }
}
