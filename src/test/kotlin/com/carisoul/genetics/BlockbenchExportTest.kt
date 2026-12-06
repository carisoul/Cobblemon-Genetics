package com.carisoul.genetics

import com.carisoul.genetics.core.CoatPhenotype
import com.carisoul.genetics.paint.ColourShift
import com.carisoul.genetics.paint.Geometry
import com.carisoul.genetics.paint.Look
import com.carisoul.genetics.paint.NaturalColour
import com.carisoul.genetics.paint.Painter
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.UUID
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * Writes build/previews/blockbench/<species>.bbmodel: the real Cobblemon model repeated side by side, one copy per
 * gene look (left to right in [looks] order), each with its painted texture, to check every gene on the 3D model in
 * Blockbench. Skipped when the Cobblemon jar isn't next to the repo; nothing from the jar is saved in the repo.
 *
 * Species to export: -Dspecies=eevee,umbreon (default: [defaultSpecies]); -Dspecies=all exports every species.
 */
class BlockbenchExportTest {
    private val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar")

    private val defaultSpecies = listOf(
        "eevee", "umbreon", "sylveon", "pikachu", "charmander", "charizard", "ekans", "arbok", "goldeen", "pidgey", "caterpie", "seviper", "treecko", "squirtle", "bulbasaur", "magikarp", "gyarados",
        "rattata", "meowth", "vulpix", "growlithe", "arcanine", "furfrou", "zigzagoon", "zebstrika", "ponyta", "snorlax", "mareep", "ampharos", "lapras", "dragonite", "aerodactyl", "houndoom", "absol", "carvanha", "quagsire", "skrelp", "ledian", "pineco", "tangela", "naganadel",
    )

    private val config = GeneticsConfig()

    private fun looks(s: String, own: NaturalColour, rattata: NaturalColour): List<Pair<String, Look>> {
        val blue = config.albinoBlueEyes(s); val wc = config.whiteIsCoat(s)
        return listOf(
        "normal" to Look(),
        "albino" to Look(CoatPhenotype.ALBINO, albinoBlueEyes = blue),
        "albino keeps yellow" to Look(CoatPhenotype.ALBINO, albinoKeepsYellow = true, albinoBlueEyes = blue),
        "red" to Look(CoatPhenotype.RED, whiteIsCoat = wc),
        "yellow" to Look(CoatPhenotype.YELLOW, whiteIsCoat = wc),
        "black" to Look(CoatPhenotype.BLACK, whiteIsCoat = wc),
        "brown" to Look(CoatPhenotype.BROWN, whiteIsCoat = wc),
        "piebald 1" to Look(piebald = 1, piebaldSeed = 5),
        "piebald 2" to Look(piebald = 2, piebaldSeed = 5),
        "white 6" to Look(white = 6),
        "colour +120" to Look(shift = ColourShift.of(own, List(12) { own to 120 })),
        "half rattata" to Look(shift = ColourShift.of(own, List(6) { own to 0 } + List(6) { rattata to 0 })),
        "albino + piebald" to Look(CoatPhenotype.ALBINO, piebald = 1, piebaldSeed = 9, albinoBlueEyes = blue),
        "black + piebald 2" to Look(CoatPhenotype.BLACK, piebald = 2, piebaldSeed = 9, whiteIsCoat = wc),
        "black sunbleached" to Look(CoatPhenotype.BLACK, sun = 4, whiteIsCoat = wc),
        "brown sunbleached" to Look(CoatPhenotype.BROWN, sun = 4, whiteIsCoat = wc),
        "blue eyes" to Look(blueEyes = true),
        )
    }

    @Test
    fun exportBbmodels() {
        if (!jar.exists()) return
        val wanted = System.getProperty("species")?.takeIf { it.isNotBlank() }
        val outDir = File("build/previews/blockbench").apply { mkdirs() }
        val texDir = File("build/previews/textures").apply { mkdirs() }
        ZipFile(jar).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            val texRe = Regex("assets/cobblemon/textures/pokemon/\\d+_([a-z0-9_]+)/\\1\\.png")
            val textures = names.mapNotNull { n -> texRe.matchEntire(n)?.let { it.groupValues[1] to n } }.toMap()
            fun geoPath(s: String): String? = names.firstOrNull { Regex("assets/cobblemon/bedrock/pokemon/models/\\d+_$s/${s}(_male)?\\.geo\\.json").matches(it) }
                ?: names.firstOrNull { Regex("assets/cobblemon/bedrock/pokemon/models/\\d+_$s/${s}_female\\.geo\\.json").matches(it) }
            fun image(path: String) = ImageIO.read(zip.getInputStream(zip.getEntry(path)))
            fun pixels(img: BufferedImage) = img.getRGB(0, 0, img.width, img.height, null, 0, img.width)

            val rattata = Painter.naturalColour(pixels(image(textures.getValue("rattata"))))
            val species = when (wanted) { null -> defaultSpecies; "all" -> textures.keys.sorted(); else -> wanted.split(',').map { it.trim() } }
            var written = 0
            for (s in species) {
                val texPath = textures[s] ?: continue
                val geoPath = geoPath(s) ?: continue
                val geoJson = zip.getInputStream(zip.getEntry(geoPath)).readBytes().decodeToString()
                val img = image(texPath)
                val src = pixels(img)
                val geometry = Geometry.parse(geoJson)?.let { com.carisoul.genetics.paint.PaintedEyes.apply(s, it) }
                val own = Painter.naturalColour(src)
                val variants = looks(s, own, rattata).map { (name, look) ->
                    val out = Painter.paint(src, img.width, img.height, geometry, look)
                    val o = BufferedImage(img.width, img.height, BufferedImage.TYPE_INT_ARGB)
                    o.setRGB(0, 0, img.width, img.height, out, 0, img.width)
                    ImageIO.write(o, "png", File(texDir, "${s}_${name.replace(Regex("[^a-z0-9]+"), "_")}.png"))
                    name to o
                }
                val model = runCatching { bbmodel(s, geoJson, variants) }.getOrNull() ?: continue
                File(outDir, "$s.bbmodel").writeText(model)
                written++
            }
            println("blockbench: $written models in ${outDir.absolutePath}")
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Bedrock geometry to a Blockbench "free" model (the same conversion Blockbench does when it imports Bedrock)
    // ---------------------------------------------------------------------------------------------------------------

    private fun bbmodel(name: String, geoJson: String, variants: List<Pair<String, BufferedImage>>): String {
        val geo = JsonParser.parseString(geoJson).asJsonObject.getAsJsonArray("minecraft:geometry")[0].asJsonObject
        val desc = geo.getAsJsonObject("description")
        val tw = desc.get("texture_width")?.asInt ?: 64
        val th = desc.get("texture_height")?.asInt ?: 64
        val bones = (geo.getAsJsonArray("bones") ?: JsonArray()).map { it.asJsonObject }

        // Width of the model, to space the copies.
        var minX = Double.MAX_VALUE; var maxX = -Double.MAX_VALUE
        for (b in bones) for (c in b.getAsJsonArray("cubes") ?: JsonArray()) {
            val o = arr(c.asJsonObject, "origin") ?: continue; val sz = arr(c.asJsonObject, "size") ?: continue
            minX = minOf(minX, o[0]); maxX = maxOf(maxX, o[0] + sz[0])
        }
        val spacing = (if (maxX > minX) maxX - minX else 16.0) + 8.0

        val elements = JsonArray(); val outliner = JsonArray(); val textures = JsonArray()
        variants.forEachIndexed { i, (lookName, image) ->
            val off = i * spacing
            textures.add(texture(lookName, image, tw, th))
            val root = group(lookName, doubleArrayOf(off, 0.0, 0.0), doubleArrayOf(0.0, 0.0, 0.0))
            val groups = HashMap<String, JsonObject>()
            for (b in bones) {
                val bName = b.get("name")?.asString ?: "bone"
                val pivot = arr(b, "pivot") ?: doubleArrayOf(0.0, 0.0, 0.0)
                val rot = arr(b, "rotation") ?: doubleArrayOf(0.0, 0.0, 0.0)
                val g = group(bName, doubleArrayOf(-pivot[0] + off, pivot[1], pivot[2]), doubleArrayOf(-rot[0], -rot[1], rot[2]))
                groups[bName] = g
                val boneMirror = b.get("mirror")?.asBoolean ?: false
                for (c in b.getAsJsonArray("cubes") ?: JsonArray()) {
                    val el = cube(c.asJsonObject, bName, pivot, boneMirror, off, i) ?: continue
                    elements.add(el)
                    g.getAsJsonArray("children").add(el.get("uuid").asString)
                }
            }
            for (b in bones) {
                val g = groups.getValue(b.get("name")?.asString ?: "bone")
                val parent = b.get("parent")?.asString?.let { groups[it] } ?: root
                parent.getAsJsonArray("children").add(g)
            }
            outliner.add(root)
        }

        val model = JsonObject().apply {
            add("meta", JsonObject().apply { addProperty("format_version", "4.10"); addProperty("model_format", "free"); addProperty("box_uv", false) })
            addProperty("name", "$name genes")
            add("resolution", JsonObject().apply { addProperty("width", tw); addProperty("height", th) })
            add("elements", elements); add("outliner", outliner); add("textures", textures)
        }
        return GsonBuilder().create().toJson(model)
    }

    private fun cube(c: JsonObject, bone: String, bonePivot: DoubleArray, boneMirror: Boolean, off: Double, tex: Int): JsonObject? {
        val o = arr(c, "origin") ?: return null
        val s = arr(c, "size") ?: return null
        val pivot = arr(c, "pivot") ?: bonePivot
        val rot = arr(c, "rotation") ?: doubleArrayOf(0.0, 0.0, 0.0)
        val mirror = c.get("mirror")?.asBoolean ?: boneMirror
        val faces = JsonObject()
        val uv = c.get("uv")
        var boxUv = false
        if (uv != null && uv.isJsonArray) {
            boxUv = true
            val u = uv.asJsonArray[0].asDouble; val v = uv.asJsonArray[1].asDouble
            val w = kotlin.math.floor(s[0]); val h = kotlin.math.floor(s[1]); val d = kotlin.math.floor(s[2])
            val rects = linkedMapOf(
                "east" to doubleArrayOf(u, v + d, u + d, v + d + h),
                "west" to doubleArrayOf(u + d + w, v + d, u + 2 * d + w, v + d + h),
                "up" to doubleArrayOf(u + d + w, v + d, u + d, v),
                "down" to doubleArrayOf(u + d + 2 * w, v, u + d + w, v + d),
                "south" to doubleArrayOf(u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h),
                "north" to doubleArrayOf(u + d, v + d, u + d + w, v + d + h),
            )
            if (mirror) {
                val e = rects.getValue("east"); rects["east"] = rects.getValue("west"); rects["west"] = e
                for (r in rects.values) { val t = r[0]; r[0] = r[2]; r[2] = t }
            }
            for ((f, r) in rects) faces.add(f, face(r, tex))
        } else if (uv != null && uv.isJsonObject) {
            for ((f, fo) in uv.asJsonObject.entrySet()) {
                val fu = arr(fo.asJsonObject, "uv") ?: continue
                val fs = arr(fo.asJsonObject, "uv_size") ?: continue
                faces.add(f, face(doubleArrayOf(fu[0], fu[1], fu[0] + fs[0], fu[1] + fs[1]), tex))
            }
        }
        return JsonObject().apply {
            addProperty("name", bone); addProperty("type", "cube"); addProperty("uuid", UUID.randomUUID().toString())
            addProperty("box_uv", boxUv); addProperty("rescale", false); addProperty("mirror_uv", mirror)
            add("from", jarr(-(o[0] + s[0]) + off, o[1], o[2]))
            add("to", jarr(-o[0] + off, o[1] + s[1], o[2] + s[2]))
            add("origin", jarr(-pivot[0] + off, pivot[1], pivot[2]))
            add("rotation", jarr(-rot[0], -rot[1], rot[2]))
            addProperty("inflate", c.get("inflate")?.asDouble ?: 0.0)
            if (boxUv) add("uv_offset", jarr(uv!!.asJsonArray[0].asDouble, uv.asJsonArray[1].asDouble))
            add("faces", faces)
        }
    }

    private fun face(r: DoubleArray, tex: Int) = JsonObject().apply { add("uv", jarr(*r)); addProperty("texture", tex) }

    private fun group(name: String, origin: DoubleArray, rotation: DoubleArray) = JsonObject().apply {
        addProperty("name", name); addProperty("uuid", UUID.randomUUID().toString())
        add("origin", jarr(*origin)); add("rotation", jarr(*rotation))
        addProperty("export", true); addProperty("isOpen", false); addProperty("visibility", true)
        add("children", JsonArray())
    }

    private fun texture(name: String, image: BufferedImage, tw: Int, th: Int) = JsonObject().apply {
        val bytes = ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
        addProperty("name", "$name.png"); addProperty("id", name); addProperty("uuid", UUID.randomUUID().toString())
        addProperty("width", image.width); addProperty("height", image.height)
        addProperty("uv_width", tw); addProperty("uv_height", th)
        addProperty("source", "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes))
    }

    private fun arr(o: JsonObject, key: String): DoubleArray? =
        o.get(key)?.takeIf { it.isJsonArray }?.asJsonArray?.let { a -> DoubleArray(a.size()) { a[it].asDouble } }

    private fun jarr(vararg v: Double) = JsonArray().apply { v.forEach { add(it) } }
}
