package com.carisoul.genetics

import com.carisoul.genetics.core.CoatPhenotype
import com.carisoul.genetics.paint.ColourShift
import com.carisoul.genetics.paint.Geometry
import com.carisoul.genetics.paint.Look
import com.carisoul.genetics.paint.Painter
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * Renders a contact sheet (build/previews/sheet.png) of real Cobblemon textures through every look, to check the
 * painter by eye. Skipped when the Cobblemon jar isn't next to the repo. Nothing from the jar is saved in the repo.
 */
class PreviewSheetTest {
    private val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar")

    private val species = listOf(
        "0133_eevee/eevee", "0025_pikachu/pikachu", "0004_charmander/charmander", "0129_magikarp/magikarp",
        "0019_rattata/rattata", "0001_bulbasaur/bulbasaur", "0052_meowth/meowth", "0037_vulpix/vulpix",
    )

    @Test
    fun renderSheet() {
        if (!jar.exists()) return
        ZipFile(jar).use { zip ->
            fun tex(path: String) = zip.getEntry("assets/cobblemon/textures/pokemon/$path.png")?.let { ImageIO.read(zip.getInputStream(it)) }
            fun geo(path: String): Geometry? {
                val base = "assets/cobblemon/bedrock/pokemon/models/$path"
                val entry = listOf("$base.geo.json", "${base}_male.geo.json", "${base}_female.geo.json").firstNotNullOfOrNull { zip.getEntry(it) }
                return entry?.let { Geometry.parse(zip.getInputStream(it).readBytes().decodeToString()) }
            }

            val natural = species.associateWith { s -> tex(s)?.let { Painter.naturalColour(pixels(it)) } }
            val rattata = natural["0019_rattata/rattata"]!!

            val columns = listOf<Pair<String, (String) -> Look>>(
                "normal" to { _ -> Look() },
                "albino" to { _ -> Look(CoatPhenotype.ALBINO) },
                "red" to { _ -> Look(CoatPhenotype.RED) },
                "yellow" to { _ -> Look(CoatPhenotype.YELLOW) },
                "black" to { _ -> Look(CoatPhenotype.BLACK) },
                "brown" to { _ -> Look(CoatPhenotype.BROWN) },
                "piebald 1" to { _ -> Look(piebald = 1, piebaldSeed = 5) },
                "piebald 2" to { _ -> Look(piebald = 2, piebaldSeed = 5) },
                "white 6" to { _ -> Look(white = 6) },
                "colour +120" to { s -> Look(shift = ColourShift.of(natural[s]!!, List(12) { natural[s]!! to 120 })) },
                "½ rattata" to { s -> Look(shift = ColourShift.of(natural[s]!!, List(6) { natural[s]!! to 0 } + List(6) { rattata to 0 })) },
                "albino+pie" to { _ -> Look(CoatPhenotype.ALBINO, piebald = 1, piebaldSeed = 9) },
            )
            val cell = 128
            val sheet = BufferedImage(cell * columns.size, (cell + 14) * species.size + 14, BufferedImage.TYPE_INT_ARGB)
            val g = sheet.createGraphics()
            g.color = Color(40, 40, 46); g.fillRect(0, 0, sheet.width, sheet.height)
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
            g.color = Color.WHITE
            columns.forEachIndexed { c, (name, _) -> g.drawString(name, c * cell + 4, 11) }
            species.forEachIndexed { r, s ->
                val img = tex(s) ?: return@forEachIndexed
                val geometry = geo(s)
                val src = pixels(img)
                columns.forEachIndexed { c, (_, look) ->
                    val out = Painter.paint(src, img.width, img.height, geometry, look(s))
                    val o = BufferedImage(img.width, img.height, BufferedImage.TYPE_INT_ARGB)
                    o.setRGB(0, 0, img.width, img.height, out, 0, img.width)
                    val scale = minOf(cell.toDouble() / img.width, cell.toDouble() / img.height)
                    g.drawImage(o, c * cell, 14 + r * (cell + 14), (img.width * scale).toInt(), (img.height * scale).toInt(), null)
                }
                g.color = Color.WHITE
                g.drawString("${s.substringAfter('/')}${if (geometry == null) " (no model)" else " eyes:${geometry.faces.count { it.isEye }}"}", 4, 14 + r * (cell + 14) + cell + 11)
            }
            g.dispose()
            val outFile = File("build/previews/sheet.png").apply { parentFile.mkdirs() }
            ImageIO.write(sheet, "png", outFile)
            println("preview: ${outFile.absolutePath}")
        }
    }

    private fun pixels(img: BufferedImage) = img.getRGB(0, 0, img.width, img.height, null, 0, img.width)
}
