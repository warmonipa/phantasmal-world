package world.phantasmal.psolib.fileFormats.ninja

import world.phantasmal.core.Failure
import world.phantasmal.core.Problem
import world.phantasmal.core.PwResult
import world.phantasmal.core.Severity
import world.phantasmal.core.Success
import world.phantasmal.psolib.Endianness
import world.phantasmal.psolib.cursor.Cursor
import world.phantasmal.psolib.fileFormats.Vec2
import world.phantasmal.psolib.fileFormats.Vec3
import world.phantasmal.psolib.fileFormats.parseIff
import world.phantasmal.psolib.fileFormats.vec3Float

private const val GJCM = 0x4d434a47

/** Reads the big-endian Ginja model chunks into the existing rigid XJ representation. */
fun parseGj(cursor: Cursor): PwResult<List<XjObject>> {
    val chunks = parseIff(cursor)
    if (chunks is Failure) return chunks
    chunks as Success
    return try {
        val models = chunks.value.filter { it.type == GJCM }.map { chunk ->
            chunk.data.endianness = Endianness.Big
            GjReader(chunk.data).root()
        }
        require(models.isNotEmpty()) { "No GJCM model chunk found" }
        Success(models, chunks.problems)
    } catch (e: Exception) {
        Failure(listOf(Problem(Severity.Error, "Invalid or unsupported Ginja model: ${e.message}")))
    }
}

private class GjReader(private val c: Cursor) {
    private val visited = mutableSetOf<Int>()
    private fun at(offset: Int) { require(offset in 0 until c.size) { "Invalid offset $offset" }; c.seekStart(offset) }
    private fun intAt(offset: Int): Int { at(offset); return c.int() }
    private fun vecAt(offset: Int): Vec3 { at(offset); return c.vec3Float() }
    fun root(): XjObject {
        require(c.size >= 52) { "GJ node is too short" }
        require(intAt(48) == 0) { "GJ root has a sibling" }
        return node(0)
    }
    private fun node(offset: Int): XjObject {
        require(visited.add(offset)) { "Cycle or duplicate node at $offset" }
        at(offset)
        val flags = c.int()
        val modelOffset = c.int()
        val position = c.vec3Float()
        val rotation = Vec3(angleToRad(c.int()), angleToRad(c.int()), angleToRad(c.int()))
        val scale = c.vec3Float()
        val child = c.int()
        val sibling = c.int()
        val model = if (modelOffset == 0) null else model(modelOffset)
        val children = mutableListOf<XjObject>()
        var next = child
        while (next != 0) {
            val current = next
            next = intAt(current + 48)
            children.add(node(current))
        }
        require(sibling == 0 || offset != 0) { "GJ root has a sibling" }
        return XjObject(offset, NinjaEvaluationFlags(flags), model, position, rotation, scale, children)
    }
    private class SetData(val count: Int, val values: List<Any>)
    private fun model(offset: Int): XjModel {
        at(offset)
        var setOffset = c.int()
        val weighted = c.int()
        require(weighted == 0) { "Weighted Ginja models are unsupported" }
        val opaque = c.int(); val alpha = c.int()
        val opaqueCount = c.uShort().toInt(); val alphaCount = c.uShort().toInt()
        val center = c.vec3Float(); val radius = c.float()
        val sets = mutableMapOf<Int, SetData>()
        while (true) {
            at(setOffset)
            val attr = c.uByte().toInt()
            if (attr == 255) break
            require(sets.size < 32 && attr !in sets) { "Invalid vertex set $attr" }
            val size = c.uByte().toInt(); val count = c.uShort().toInt()
            val structure = c.int(); val data = c.int(); val dataSize = c.int()
            require(size > 0 && dataSize == size * count && data >= 0 && dataSize <= c.size - data) { "Invalid vertex set data" }
            val type = (structure shr 4) and 15
            val values = (0 until count).map { i ->
                at(data + i * size)
                when (attr) {
                    1, 2 -> { require(type == 4 && size == 12) { "Unsupported position/normal format" }; c.vec3Float() }
                    3, 4 -> { require(type == 10 && size == 4) { "Unsupported color format" }; val r = c.uByte().toInt(); val g = c.uByte().toInt(); val b = c.uByte().toInt(); val a = c.uByte().toInt(); (a shl 24) or (r shl 16) or (g shl 8) or b }
                    in 5..12 -> when { type == 3 && size == 4 -> Vec2(c.short().toFloat() / 256f, c.short().toFloat() / 256f); type == 4 && size == 8 -> Vec2(c.float(), c.float()); else -> error("Unsupported UV format") }
                    else -> 0
                }
            }
            sets[attr] = SetData(count, values)
            setOffset += 16
        }
        val vertices = mutableListOf<XjVertex>()
        val meshes = mutableListOf<XjMesh>()
        for ((base, count, transparent) in listOf(Triple(opaque, opaqueCount, false), Triple(alpha, alphaCount, true))) {
            var attrs = listOf<Int>()
            var indexFormat: Int? = null
            val materialState = mutableMapOf<Int, Int>()
            for (i in 0 until count) {
                at(base + i * 16)
                val param = c.int(); val paramCount = c.int(); val primitive = c.int(); val primitiveSize = c.int()
                require(paramCount in 0..4096 && param >= 0 && paramCount * 8 <= c.size - param) { "Invalid parameter array" }
                val declared = mutableListOf<Int>()
                var hasDeclaration = false
                for (j in 0 until paramCount) {
                    at(param + j * 8); val kind = c.uByte().toInt(); c.seek(3); val value = c.int()
                    when (kind) {
                        0 -> { hasDeclaration = true; val attr = (value shr 16) and 255; if (attr in sets && attr !in declared) declared.add(attr) }
                        1 -> indexFormat = value
                        else -> materialState[kind] = value
                    }
                }
                if (hasDeclaration && 1 in sets && 1 !in declared) declared.add(0, 1)
                val indexed = indexFormat?.let { f -> (0..12).filter { f and (1 shl (it * 2 + 1)) != 0 && it in sets } }.orEmpty()
                attrs = indexed.ifEmpty { declared.ifEmpty { attrs } }
                require(1 in attrs) { "GJ mesh has no position indices" }
                val blend = materialState[4]; val diffuse = materialState[6] ?: materialState[5]
                val material = XjMaterial(blend?.shr(8)?.and(255), blend?.and(255), materialState[8]?.and(65535), diffuse?.ushr(24)?.and(255), diffuse?.ushr(16)?.and(255), diffuse?.ushr(8)?.and(255), diffuse?.and(255))
                require(primitive >= 0 && primitiveSize >= 0 && primitiveSize <= c.size - primitive) { "Invalid primitive stream" }
                val end = primitive + primitiveSize
                at(primitive)
                while (c.position < end) {
                    val kind = c.uByte().toInt()
                    if (kind == 0) break
                    require(kind == 0x90 || kind == 0x98 || kind == 0xa0) { "Unsupported GJ primitive $kind" }
                    val n = c.uShort().toInt()
                    val start = vertices.size
                    repeat(n) {
                        val indices = mutableMapOf<Int, Int>()
                        for (attr in attrs) {
                            val wide = indexFormat?.let { it and (1 shl (attr * 2)) != 0 } ?: (sets.getValue(attr).count > 256)
                            val index = if (wide) c.uShort().toInt() else c.uByte().toInt()
                            require(c.position <= end && index < sets.getValue(attr).count) { "GJ vertex index out of range" }
                            indices[attr] = index
                        }
                        fun value(attr: Int): Any? = indices[attr]?.let { sets.getValue(attr).values[it] }
                        vertices.add(XjVertex(value(1) as Vec3, value(2) as Vec3?, value(3) as Int?, value(5) as Vec2?))
                    }
                    val ids = (start until start + n).toList()
                    when (kind) {
                        0x98 -> meshes.add(XjMesh(material, ids, transparent))
                        0x90 -> { require(n % 3 == 0) { "Invalid triangle count" }; ids.chunked(3).forEach { meshes.add(XjMesh(material, it, transparent)) } }
                        0xa0 -> for (j in 2 until n) meshes.add(XjMesh(material, listOf(ids[0], ids[j - 1], ids[j]), transparent))
                    }
                }
            }
        }
        return XjModel(vertices, meshes, center, radius)
    }
}
