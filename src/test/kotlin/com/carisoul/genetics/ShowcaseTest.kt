package com.carisoul.genetics

import com.carisoul.genetics.core.CoatPhenotype
import com.carisoul.genetics.paint.ColourShift
import com.carisoul.genetics.paint.Geometry
import com.carisoul.genetics.paint.Look
import com.carisoul.genetics.paint.PaintedEyes
import com.carisoul.genetics.paint.Painter
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * Showcase pictures for the mod pages (CurseForge / Modrinth gallery): PNGs in build/previews/showcase, 1920 x 1080.
 * Runs only when build/previews/showcase.txt exists (it's slow) and the Cobblemon jar is in ../fabric-libs.
 */
class ShowcaseTest {
    private val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar")
    private val config = GeneticsConfig()

    private class Model(val render: ModelRender, val geo: Geometry, val src: IntArray, val w: Int, val h: Int)
    private class Cell(val species: String, val label: String, val look: Look, val yaw: Double = 150.0)

    private fun coat(s: String, c: CoatPhenotype, sun: Int = 0) = when (c) {
        CoatPhenotype.ALBINO -> Look(c, albinoBlueEyes = config.albinoBlueEyes(s), albinoKeepsYellow = s in GeneticsConfig.DEFAULT_KEEPS_YELLOW)
        else -> Look(c, whiteIsCoat = config.whiteIsCoat(s), sun = sun)
    }

    @Test
    fun render() {
        if (!jar.exists() || !File("build/previews/showcase.txt").exists()) return
        val dir = File("build/previews/showcase").apply { mkdirs() }
        ZipFile(jar).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            val cache = HashMap<String, Model?>()
            fun load(s: String): Model? = cache.getOrPut(s) {
                val tex = names.firstOrNull { Regex("assets/cobblemon/textures/pokemon/\\d+_$s/$s\\.png").matches(it) } ?: return@getOrPut null
                val geoName = names.firstOrNull { Regex("assets/cobblemon/bedrock/pokemon/models/\\d+_$s/$s(_male|_female)?\\.geo\\.json").matches(it) } ?: return@getOrPut null
                val json = zip.getInputStream(zip.getEntry(geoName)).readBytes().decodeToString()
                val geo = Geometry.parse(json)?.let { PaintedEyes.apply(s, it) } ?: return@getOrPut null
                val img = ImageIO.read(zip.getInputStream(zip.getEntry(tex)))
                Model(ModelRender(json), geo, img.getRGB(0, 0, img.width, img.height, null, 0, img.width), img.width, img.height)
            }

            fun page(file: String, title: String, subtitle: String, rows: List<Pair<String?, List<Cell>>>) {
                val W = 1920; val H = 1080
                val pic = BufferedImage(W, H, BufferedImage.TYPE_INT_RGB)
                val g = pic.createGraphics()
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
                g.paint = GradientPaint(0f, 0f, Color(28, 52, 58), 0f, H.toFloat(), Color(14, 26, 32)); g.fillRect(0, 0, W, H)
                g.color = Color.WHITE; g.font = Font("SansSerif", Font.BOLD, 54); g.drawString(title, 70, 100)
                g.color = Color(170, 205, 200); g.font = Font("SansSerif", Font.PLAIN, 28); g.drawString(subtitle, 72, 146)

                val top = 190; val bottom = H - 50
                val hasRowLabels = rows.any { it.first != null }
                val left = if (hasRowLabels) 250 else 70; val right = W - 70
                val cols = rows.maxOf { it.second.size }
                val rowH = (bottom - top) / rows.size
                val colW = (right - left) / cols
                val size = minOf(colW, rowH - 40) - 12
                for ((ri, row) in rows.withIndex()) {
                    val y0 = top + ri * rowH
                    row.first?.let { g.color = Color.WHITE; g.font = Font("SansSerif", Font.BOLD, 32); g.drawString(it, 70, y0 + rowH / 2) }
                    val rowLeft = left + (cols - row.second.size) * colW / 2
                    for ((ci, cell) in row.second.withIndex()) {
                        val x0 = rowLeft + ci * colW
                        val cx = x0 + (colW - size) / 2
                        g.color = Color(255, 255, 255, 18)
                        g.fill(RoundRectangle2D.Double(x0 + 6.0, y0 + 4.0, colW - 12.0, rowH - 12.0, 26.0, 26.0))
                        g.color = Color(255, 255, 255, 40); g.stroke = BasicStroke(1.5f)
                        g.draw(RoundRectangle2D.Double(x0 + 6.0, y0 + 4.0, colW - 12.0, rowH - 12.0, 26.0, 26.0))
                        val m = load(cell.species)
                        if (m != null) {
                            val painted = Painter.paint(m.src, m.w, m.h, m.geo, cell.look)
                            val big = m.render.render(painted, m.w, m.h, cell.yaw, 15.0, size * 2)
                            g.drawImage(big, cx, y0 + 8, size, size, null)
                        }
                        g.color = Color(225, 240, 236); g.font = Font("SansSerif", Font.PLAIN, 25)
                        val tw = g.fontMetrics.stringWidth(cell.label)
                        g.drawString(cell.label, x0 + (colW - tw) / 2, y0 + rowH - 22)
                    }
                }
                g.dispose(); ImageIO.write(pic, "png", File(dir, file))
            }

            val coats = listOf("Normal" to CoatPhenotype.NORMAL, "Albino" to CoatPhenotype.ALBINO, "Red" to CoatPhenotype.RED,
                "Yellow" to CoatPhenotype.YELLOW, "Brown" to CoatPhenotype.BROWN, "Black" to CoatPhenotype.BLACK)
            fun coatRow(s: String, label: String) = label to coats.map { (n, c) -> Cell(s, n, coat(s, c)) }

            page("1_coats.png", "Five coat genes", "Albino, red, yellow, brown and black, inherited like real melanin genes",
                listOf(coatRow("eevee", "Eevee"), coatRow("vulpix", "Vulpix"), coatRow("growlithe", "Growlithe")))

            page("2_patterns.png", "Piebald, white and blue eyes", "Every piebald Pokémon's patches are its own",
                listOf(
                    null to listOf(
                        Cell("eevee", "Piebald", Look(piebald = 1, piebaldSeed = 11)),
                        Cell("eevee", "Heavy piebald", Look(piebald = 2, piebaldSeed = 4)),
                        Cell("eevee", "Brown piebald", Look(CoatPhenotype.BROWN, piebald = 1, piebaldSeed = 7)),
                        Cell("eevee", "Black, blue eyes", Look(CoatPhenotype.BLACK, blueEyes = true)),
                    ),
                    null to listOf(
                        Cell("pikachu", "Heavy piebald", Look(piebald = 2, piebaldSeed = 3)),
                        Cell("vulpix", "Black piebald", Look(CoatPhenotype.BLACK, piebald = 1, piebaldSeed = 5)),
                        Cell("growlithe", "Growlithe", Look()),
                        Cell("growlithe", "Extra white", Look(white = 8)),
                    ),
                ))

            fun colorful(s: String, label: String) = label to listOf("Normal" to CoatPhenotype.NORMAL, "Albino" to CoatPhenotype.ALBINO,
                "Black" to CoatPhenotype.BLACK, "Red" to CoatPhenotype.RED, "Yellow" to CoatPhenotype.YELLOW).map { (n, c) -> Cell(s, n, coat(s, c)) }
            page("3_colorful.png", "Colorful Pokémon stay colorful", "Accents and plant parts get their own color on every coat",
                listOf(colorful("tentacruel", "Tentacruel"), colorful("oddish", "Oddish"), colorful("gloom", "Gloom")))

            fun drift(s: String, name: String) = listOf(Cell(s, name, Look()), Cell(s, "Indigo drift", Look(hueDrift = 1)),
                Cell(s, "Verdant drift", Look(hueDrift = -1)))
            page("4_hue_drift.png", "Hue drift", "Rare genes turn blue, green and purple Pokémon around the color wheel",
                listOf(null to drift("squirtle", "Squirtle") + drift("ekans", "Ekans"),
                    null to drift("treecko", "Treecko") + drift("zubat", "Zubat")))

            // Shifts as the client works them out: from the species' natural colour (warm species follow the pigment path).
            fun natural(s: String) = Painter.naturalColour(load(s)!!.src)
            fun shiftOf(s: String, deltas: List<Int>) = natural(s).let { own -> ColourShift.of(own, deltas.map { own to it }).quantized() }
            val shifts = listOf(-50 to "−50°", -25 to "−25°", 0 to "Species color", 25 to "+25°", 50 to "+50°")
            page("5_color_genes.png", "Color and shade genes", "Breed the reddest together and the line gets redder, generation after generation",
                listOf("eevee" to "Eevee", "rattata" to "Rattata").map { (s, n) ->
                    n to shifts.map { (d, l) -> Cell(s, l, if (d == 0) Look() else Look(shift = shiftOf(s, List(12) { d }))) }
                } + listOf("Shade" to listOf(-4 to "Darkest", -2 to "Darker", 0 to "Species shade", 2 to "Lighter", 4 to "Lightest")
                    .map { (d, l) -> Cell("eevee", l, Look(shade = d)) }))

            page("6_sunbleach.png", "Sunbleach", "Black and brown coats fade in the sun, and darken again in the ball",
                listOf("eevee" to "Eevee", "growlithe" to "Growlithe").map { (s, n) ->
                    n to listOf(Cell(s, "Black", coat(s, CoatPhenotype.BLACK)), Cell(s, "Sunbleached", coat(s, CoatPhenotype.BLACK, 4)),
                        Cell(s, "Brown", coat(s, CoatPhenotype.BROWN)), Cell(s, "Sunbleached", coat(s, CoatPhenotype.BROWN, 4)))
                })

            // Wild Pokémon as the game rolls them: colour copies from Genetics.wild, averaged like the client does.
            val rules = config.rules()
            val random = java.util.SplittableRandom(2026)
            fun wildCell(s: String): Cell {
                val g = com.carisoul.genetics.core.Genetics.wild(s, false, 0.0, rules, random)
                val shift = shiftOf(s, g.colour.map { it.delta })
                val shade = com.carisoul.genetics.core.Genetics.shade(g)
                val label = ("%+d°".format(shift.hueDegrees.toInt()) + if (shade != 0) ", shade %+d".format(shade) else "").replace("-", "−")
                return Cell(s, label, Look(shift = shift, shade = shade))
            }
            page("7_wild.png", "Every wild Pokémon is a little different", "Six random wild Pokémon of each species, straight from the spawn rules",
                listOf("eevee" to "Eevee", "vulpix" to "Vulpix").map { (s, n) -> n to List(6) { wildCell(s) } })
        }
    }
}
