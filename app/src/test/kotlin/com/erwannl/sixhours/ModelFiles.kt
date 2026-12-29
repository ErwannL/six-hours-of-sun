package com.erwannl.sixhours

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import sixhours.CatBody
import sixhours.Kind
import sixhours.Thing

/** One mesh of a model as the headset draws it: one draw call, and one more where it throws a shadow. */
class Part(val name: String, val triangles: Int, val points: Int)

/** What the headset gets to do for one file in models/, read from the file itself. */
class ModelFile(name: String) {
    private val raw = ByteBuffer.wrap(File("src/main/assets/models/$name.glb").readBytes()).order(ByteOrder.LITTLE_ENDIAN)
    private val headLength = raw.getInt(12)
    private val head = Json(String(raw.array(), 20, headLength)).read() as Map<*, *>

    private fun list(of: Map<*, *>, key: String) = (of[key] as? List<*>).orEmpty().map { it as Map<*, *> }

    private fun Map<*, *>.int(key: String) = (this[key] as? Double)?.toInt() ?: 0

    val parts =
        list(head, "nodes").filter { "mesh" in it }.flatMap { node ->
            list(list(head, "meshes")[node.int("mesh")], "primitives").map {
                val counts = list(head, "accessors").map { a -> a.int("count") }
                Part(node["name"] as String, counts[it.int("indices")] / 3, counts[(it["attributes"] as Map<*, *>).int("POSITION")])
            }
        }
    val triangles = parts.sumOf { it.triangles }

    /** Without the pieces of the meadow that only show while the garden grows: [MeadowLand]. */
    val atRest = parts.filter { !it.name.startsWith("spread_") }.sumOf { it.triangles }
    val materials = list(head, "materials").size

    /** The bytes of every picture in the file. */
    val pictures = list(head, "images").map { piece(it.int("bufferView")) }

    /** What the pictures take once they are unpacked, with their smaller copies for far away. */
    val pictureBytes: Long = pictures.sumOf { pixels(it) * 4L * 4 / 3 }

    /** Places, normals, picture coordinates and triangles of one part, byte for byte. */
    fun shape(name: String): List<ByteArray> {
        val node = list(head, "nodes").first { it["name"] == name || name == ANY && "mesh" in it }
        val mesh = list(list(head, "meshes")[node.int("mesh")], "primitives").single()
        val used = (mesh["attributes"] as Map<*, *>).entries.sortedBy { it.key as String }.map { it.value } + mesh["indices"]
        return used.map { piece(list(head, "accessors")[(it as Double).toInt()].int("bufferView")) }
    }

    /** Every corner of the part called [name], as x, height and z. */
    fun corners(name: String): List<Triple<Float, Float, Float>> =
        list(list(head, "meshes")[list(head, "nodes").first { it["name"] == name }.int("mesh")], "primitives").flatMap { part ->
            val places = list(head, "accessors")[(part["attributes"] as Map<*, *>).int("POSITION")]
            val bytes = ByteBuffer.wrap(piece(places.int("bufferView"))).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            List(places.int("count")) { Triple(bytes[3 * it], bytes[3 * it + 1], bytes[3 * it + 2]) }
        }

    /** The corners of every triangle of the part called [name], three after three. */
    fun triangles(name: String): List<Triple<Float, Float, Float>> =
        list(list(head, "meshes")[list(head, "nodes").first { it["name"] == name }.int("mesh")], "primitives").flatMap { part ->
            val places = ByteBuffer.wrap(piece(list(head, "accessors")[(part["attributes"] as Map<*, *>).int("POSITION")].int("bufferView"))).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            val uses = list(head, "accessors")[part.int("indices")]
            val order = ByteBuffer.wrap(piece(uses.int("bufferView"))).order(ByteOrder.LITTLE_ENDIAN)
            List(uses.int("count")) {
                val at = if (uses.int("componentType") == 5125) order.getInt(4 * it) else order.getShort(2 * it).toInt() and 0xFFFF
                Triple(places[3 * at], places[3 * at + 1], places[3 * at + 2])
            }
        }

    private fun piece(view: Int): ByteArray {
        val v = list(head, "bufferViews")[view]
        val start = 28 + headLength + v.int("byteOffset")
        return raw.array().copyOfRange(start, start + v.int("byteLength"))
    }

    companion object {
        const val ANY = ""
    }
}

/** What there is to draw of the cat at one time: he has one body of four, and only when he stands does he need legs. The heaviest way he can be. */
fun ModelFile.shownOfCat(): List<Part> {
    val (bodies, rest) = parts.partition { it.name in CatBody.entries.map { body -> body.name.lowercase() } }
    val always = rest.filter { !it.name.startsWith("leg_") && it.name != "asleep" }
    return bodies.map { body -> always + body + rest.filter { it.name.startsWith("leg_") && body.name == "stand" } }.maxBy { all -> all.sumOf { it.triangles } }
}

/** Width times height, from the frame header of a JPEG. */
internal fun pixels(jpeg: ByteArray): Int {
    fun two(at: Int) = (jpeg[at].toInt() and 0xFF) * 256 + (jpeg[at + 1].toInt() and 0xFF)
    var at = 2
    while (two(at) !in 0xFFC0..0xFFC2) at += 2 + two(at + 2)
    return two(at + 5) * two(at + 7)
}

/** Just enough JSON for the head of a model: Android's own is not there when tests run on a PC. */
private class Json(private val text: String) {
    private var at = 0

    fun read(): Any? {
        skip()
        return when (text[at]) {
            '{' -> all('}') { (read() as String).also { skip(); at++ } to read() }.toMap()
            '[' -> all(']') { read() }
            '"' -> {
                val start = ++at
                while (text[at] != '"') at += if (text[at] == '\\') 2 else 1
                text.substring(start, at++)
            }
            else -> {
                val start = at
                while (text[at] !in ",]} \n\r\t") at++
                text.substring(start, at).let { it.toDoubleOrNull() ?: it.toBooleanStrictOrNull() }
            }
        }
    }

    private fun <T> all(end: Char, one: () -> T): List<T> {
        at++
        val found = mutableListOf<T>()
        while (true) {
            skip()
            if (text[at] == ',') at++
            else if (text[at] == end) return found.also { at++ }
            else found += one()
        }
    }

    private fun skip() {
        while (text[at].isWhitespace()) at++
    }
}

/** What is drawn of [thing] where a hint wants it. Its crown is a ball of the SDK, reckoned with plenty. */
fun palePartsOf(thing: Thing, plants: Boolean, file: (String) -> ModelFile) =
    paleModels(thing, plants).flatMap { (name, leftOut) -> file(name).parts.filter { it.name !in leftOut } } + if (thing.kind == Kind.TREE) listOf(Part("crown", 3000, 0)) else emptyList()
