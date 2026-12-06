package com.carisoul.genetics

import com.carisoul.genetics.core.CoatPhenotype
import com.carisoul.genetics.paint.Geometry
import com.carisoul.genetics.paint.Look
import com.carisoul.genetics.paint.PaintedEyes
import com.carisoul.genetics.paint.Painter
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * Painted looks rendered on the 3D models. Species from build/previews/model_list.txt:
 *  - named species: build/previews/models/<species>.png, two views x (normal, albino, black, brown, blue eyes);
 *  - "all": contact sheets build/previews/models/sheet_NN.png, each species front and back as normal | albino | black.
 */
class ModelViewTest {
    private val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar")
    private val config = GeneticsConfig()

    private fun looks(s: String) = listOf(
        "normal" to Look(),
        "albino" to Look(CoatPhenotype.ALBINO, albinoBlueEyes = config.albinoBlueEyes(s), albinoKeepsYellow = s in GeneticsConfig.DEFAULT_KEEPS_YELLOW),
        "black" to Look(CoatPhenotype.BLACK, whiteIsCoat = config.whiteIsCoat(s)),
        "brown" to Look(CoatPhenotype.BROWN, whiteIsCoat = config.whiteIsCoat(s)),
        "red" to Look(CoatPhenotype.RED, whiteIsCoat = config.whiteIsCoat(s)),
        "yellow" to Look(CoatPhenotype.YELLOW, whiteIsCoat = config.whiteIsCoat(s)),
        "yellow liver" to Look(CoatPhenotype.YELLOW, whiteIsCoat = config.whiteIsCoat(s), liverNose = true),
        "red liver" to Look(CoatPhenotype.RED, whiteIsCoat = config.whiteIsCoat(s), liverNose = true),
        "piebald" to Look(piebald = 1, piebaldSeed = 7),
        "brown piebald" to Look(CoatPhenotype.BROWN, piebald = 1, piebaldSeed = 7, white = 2, shade = -1, blueEyes = true, whiteIsCoat = config.whiteIsCoat(s)),
        "white 8" to Look(white = 8),
        "brown, white 8" to Look(CoatPhenotype.BROWN, white = 8, whiteIsCoat = config.whiteIsCoat(s)),
        "black, white 5" to Look(CoatPhenotype.BLACK, white = 5, whiteIsCoat = config.whiteIsCoat(s)),
        "indigo drift" to Look(hueDrift = 1),
        "verdant drift" to Look(hueDrift = -1),
    )

    @Test
    fun render() {
        if (!jar.exists()) return
        val list = File("build/previews/model_list.txt").takeIf { it.exists() }?.readText()?.split(Regex("[,\\s]+"))?.filter { it.isNotBlank() } ?: return
        val dir = File("build/previews/models").apply { mkdirs() }
        ZipFile(jar).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            val texRe = Regex("assets/cobblemon/textures/pokemon/\\d+_([a-z0-9_]+)/\\1\\.png")
            val all = names.mapNotNull { n -> texRe.matchEntire(n)?.let { it.groupValues[1] to n } }.toMap().toSortedMap()
            val glows = HashMap<String, BooleanArray?>()
            fun load(s: String): Triple<ModelRender, Geometry, Triple<IntArray, Int, Int>>? {
                val tex = all[s] ?: return null
                val geoName = names.firstOrNull { Regex("assets/cobblemon/bedrock/pokemon/models/\\d+_$s/$s(_male|_female)?\\.geo\\.json").matches(it) } ?: return null
                val json = zip.getInputStream(zip.getEntry(geoName)).readBytes().decodeToString()
                val geo = Geometry.parse(json)?.let { PaintedEyes.apply(s, it) } ?: return null
                val model = runCatching { ModelRender(json) }.getOrNull() ?: return null
                val img = ImageIO.read(zip.getInputStream(zip.getEntry(tex))) ?: return null
                glows[s] = zip.getEntry(tex.removeSuffix(".png") + "_emissive.png")?.let { ImageIO.read(zip.getInputStream(it)) }
                    ?.takeIf { it.width == img.width && it.height == img.height }
                    ?.let { e -> BooleanArray(img.width * img.height) { i -> (e.getRGB(i % img.width, i / img.width) ushr 24) >= 128 } }
                return Triple(model, geo, Triple(img.getRGB(0, 0, img.width, img.height, null, 0, img.width), img.width, img.height))
            }
            val views = listOf(150.0 to 15.0, -30.0 to 15.0)   // front three-quarter, back three-quarter

            if (list.firstOrNull() != "all") {
                for (s in list) {
                    val (model, geo, t) = load(s) ?: continue
                    val (src, w, h) = t
                    val ls = looks(s); val cell = 220
                    val pic = BufferedImage(ls.size * cell, views.size * cell + 16, BufferedImage.TYPE_INT_RGB)
                    val g = pic.createGraphics(); g.color = Color(40, 90, 90); g.fillRect(0, 0, pic.width, pic.height)
                    for ((li, look) in ls.withIndex()) {
                        val painted = Painter.paint(src, w, h, geo, look.second, glow = glows[s])
                        g.color = Color.WHITE; g.drawString("$s: ${look.first}", li * cell + 4, 12)
                        for ((vi, v) in views.withIndex()) g.drawImage(model.render(painted, w, h, v.first, v.second, cell), li * cell, 16 + vi * cell, null)
                    }
                    g.dispose(); ImageIO.write(pic, "png", File(dir, "$s.png"))
                }
                return
            }

            // contact sheets for every species
            val cell = 100; val perRow = 3; val rows = 10
            val cols = listOf(0, 1, 2)   // normal, albino, black
            val unitW = cols.size * cell * 2 + 12
            val species = all.keys.toList()
            species.chunked(perRow * rows).forEachIndexed { n, chunk ->
                val pic = BufferedImage(perRow * unitW, rows * (cell + 14), BufferedImage.TYPE_INT_RGB)
                val g = pic.createGraphics(); g.color = Color(40, 90, 90); g.fillRect(0, 0, pic.width, pic.height)
                for ((k, s) in chunk.withIndex()) {
                    val ox = (k % perRow) * unitW; val oy = (k / perRow) * (cell + 14)
                    g.color = Color.WHITE; g.drawString(s, ox + 4, oy + 11)
                    val (model, geo, t) = load(s) ?: continue
                    val (src, w, h) = t
                    val ls = looks(s)
                    for ((ci, li) in cols.withIndex()) {
                        val painted = Painter.paint(src, w, h, geo, ls[li].second, glow = glows[s])
                        for ((vi, v) in views.withIndex())
                            g.drawImage(model.render(painted, w, h, v.first, v.second, cell), ox + (vi * cols.size + ci) * cell + vi * 6, oy + 14, null)
                    }
                }
                g.dispose(); ImageIO.write(pic, "png", File(dir, "sheet_%02d.png".format(n)))
            }
        }
    }
}
