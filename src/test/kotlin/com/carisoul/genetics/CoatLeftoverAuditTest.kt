package com.carisoul.genetics

import com.carisoul.genetics.core.CoatPhenotype
import com.carisoul.genetics.paint.ColourShift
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
 * Coat leftovers: body fur that a coat (brown, black, red, yellow) skipped because earlier genes (white genes, colour
 * shift) changed it, leaving blotches of the species' own colour (the brown Espeon with lilac patches). For every
 * species and combination, a fur pixel is a leftover when the coated picture still has it exactly as the uncoated one
 * with the same genes, and it is coloured. Writes build/previews/coat_leftovers/report.txt and a picture per flagged
 * species (uncoated | coated, leftovers magenta). Runs only when build/previews/coat_leftovers.txt exists.
 */
class CoatLeftoverAuditTest {
    private val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar")
    private val PIGMENT = 2

    @Test
    fun audit() {
        if (!jar.exists() || !File("build/previews/coat_leftovers.txt").exists()) return
        val dir = File("build/previews/coat_leftovers").apply { deleteRecursively(); mkdirs() }
        val coats = listOf(CoatPhenotype.BROWN, CoatPhenotype.BLACK, CoatPhenotype.RED, CoatPhenotype.YELLOW)
        data class Hit(val s: String, val combo: String, val pct: Double)
        val hits = ArrayList<Hit>()
        var audited = 0
        ZipFile(jar).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            val texRe = Regex("assets/cobblemon/textures/pokemon/\\d+_([a-z0-9_]+)/\\1\\.png")
            val textures = names.mapNotNull { n -> texRe.matchEntire(n)?.let { it.groupValues[1] to n } }.toMap()
            for ((s, tex) in textures.toSortedMap()) {
                val geoName = names.firstOrNull { Regex("assets/cobblemon/bedrock/pokemon/models/\\d+_$s/$s(_male|_female)?\\.geo\\.json").matches(it) } ?: continue
                val geo = Geometry.parse(zip.getInputStream(zip.getEntry(geoName)).readBytes().decodeToString())?.let { PaintedEyes.apply(s, it) } ?: continue
                val img = ImageIO.read(zip.getInputStream(zip.getEntry(tex))) ?: continue
                val w = img.width; val h = img.height
                val src = img.getRGB(0, 0, w, h, null, 0, w)
                val kinds = Painter.Regions.of(src, w, h, geo).kinds
                val pig = src.indices.filter { kinds[it] == PIGMENT && (src[it] ushr 24) != 0 }
                if (pig.size < 20) continue
                audited++
                val own = Painter.naturalColour(src)
                fun shift(d: Int) = ColourShift.of(own, List(12) { own to d }).quantized()
                val genes = listOf(
                    "white 2" to Look(white = 2), "white 5" to Look(white = 5), "white 8" to Look(white = 8),
                    "color +50" to Look(shift = shift(50)), "color -50" to Look(shift = shift(-50)),
                    "color +40, white 4" to Look(shift = shift(40), white = 4),
                )
                var worst: Triple<String, IntArray, Pair<IntArray, Set<Int>>>? = null; var worstPct = 0.0
                fun hueOf(p: Int) = Painter.hue((p shr 16) and 255, (p shr 8) and 255, p and 255) * 360.0 / 1536
                fun chromaOf(p: Int) = maxOf((p shr 16) and 255, (p shr 8) and 255, p and 255) - minOf((p shr 16) and 255, (p shr 8) and 255, p and 255)
                fun near(a: Double, b: Double) = Math.abs(((a - b) % 360 + 540) % 360 - 180) < 12
                val plain = coats.associateWith { Painter.paint(src, w, h, geo, Look(it)) }
                for ((gname, base) in genes) {
                    val uncoated = Painter.paint(src, w, h, geo, base)
                    for (c in coats) {
                        val coated = Painter.paint(src, w, h, geo, base.copy(coat = c))
                        val plainCoat = plain.getValue(c)
                        // Left over: still coloured like the species (with these genes) where the plain coat recolours it.
                        val bad = pig.filter { i ->
                            val p = coated[i]
                            chromaOf(p) >= 15 && chromaOf(src[i]) >= 15 && chromaOf(uncoated[i]) >= 10 && chromaOf(plainCoat[i]) >= 10 &&
                                near(hueOf(p), hueOf(uncoated[i])) && !near(hueOf(plainCoat[i]), hueOf(src[i])) &&
                                Math.abs(((hueOf(p) - hueOf(plainCoat[i])) % 360 + 540) % 360 - 180) > 30
                        }.toSet()
                        val pct = bad.size * 100.0 / pig.size
                        if (pct >= 0.5) hits += Hit(s, "${c.id} + $gname", pct)
                        if (pct > worstPct) { worstPct = pct; worst = Triple("${c.id} + $gname", uncoated, coated to bad) }
                    }
                }
                val wst = worst
                if (wst != null && worstPct >= 0.5) {
                    val sc = (512 / maxOf(w, h)).coerceIn(1, 8)
                    val pic = BufferedImage(w * sc * 2 + 8, h * sc, BufferedImage.TYPE_INT_ARGB)
                    val g = pic.createGraphics(); g.color = Color(40, 90, 90); g.fillRect(0, 0, pic.width, pic.height)
                    for ((k, pair) in listOf(wst.second to emptySet<Int>(), wst.third).withIndex()) {
                        val (arr, bad) = pair
                        val ox = k * (w * sc + 8)
                        for (i in arr.indices) {
                            if ((arr[i] ushr 24) == 0) continue
                            g.color = if (i in bad) Color.MAGENTA else Color(arr[i], true)
                            g.fillRect(ox + (i % w) * sc, (i / w) * sc, sc, sc)
                        }
                    }
                    g.dispose()
                    ImageIO.write(pic, "png", File(dir, "%05.1f_%s.png".format(worstPct, s)))
                }
            }
        }
        File(dir, "report.txt").writeText(buildString {
            appendLine("species audited: $audited; flagged combinations (>= 0.5% of fur left uncoated): ${hits.size} in ${hits.map { it.s }.distinct().size} species")
            for (h in hits.sortedByDescending { it.pct }) appendLine("%-20s %-32s %5.1f%%".format(h.s, h.combo, h.pct))
        })
    }
}
