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
 * Paints every Cobblemon species with each coat and flags oddities: fur an albino left dark, fur a black coat left
 * light, fur a brown coat didn't change. Writes build/previews/audit/report.txt (worst first) and a picture per flagged
 * species (normal | albino | black | brown, flagged pixels outlined magenta). Skipped without the Cobblemon jar.
 */
class TextureAuditTest {
    private val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar")

    // Painter.Regions kinds (see Painter): outline, white, pigment, eye, none, keep.
    private val PIGMENT = 2

    private fun luma(p: Int) = Painter.luma((p shr 16) and 255, (p shr 8) and 255, p and 255)

    @Test
    fun audit() {
        if (!jar.exists()) return
        val dir = File("build/previews/audit").apply { deleteRecursively(); mkdirs() }
        data class Row(val s: String, val albino: Double, val black: Double, val brown: Double) { val worst get() = maxOf(albino, black, brown) }
        val rows = ArrayList<Row>()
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
                val albino = Painter.paint(src, w, h, geo, Look(CoatPhenotype.ALBINO))
                val black = Painter.paint(src, w, h, geo, Look(CoatPhenotype.BLACK))
                val brown = Painter.paint(src, w, h, geo, Look(CoatPhenotype.BROWN))
                val kinds = Painter.Regions.of(src, w, h, geo).kinds
                val pig = src.indices.filter { kinds[it] == PIGMENT && (src[it] ushr 24) != 0 }
                if (pig.size < 20) continue
                val badAlbino = pig.filter { luma(albino[it]) < 140 }.toSet()
                val badBlack = pig.filter { luma(black[it]) > 100 }.toSet()
                val badBrown = pig.filter { brown[it] == src[it] }.toSet()
                val row = Row(s, badAlbino.size * 100.0 / pig.size, badBlack.size * 100.0 / pig.size, badBrown.size * 100.0 / pig.size)
                rows += row
                if (row.worst >= 1.0) {
                    val sc = (512 / maxOf(w, h)).coerceIn(1, 8)
                    val pic = BufferedImage(w * sc * 4 + 3 * 8, h * sc, BufferedImage.TYPE_INT_ARGB)
                    val g = pic.createGraphics(); g.color = Color(40, 90, 90); g.fillRect(0, 0, pic.width, pic.height)
                    for ((k, pair) in listOf(src to emptySet(), albino to badAlbino, black to badBlack, brown to badBrown).withIndex()) {
                        val (arr, bad) = pair
                        val ox = k * (w * sc + 8)
                        for (i in arr.indices) {
                            if ((arr[i] ushr 24) == 0) continue
                            g.color = Color(arr[i], true); g.fillRect(ox + (i % w) * sc, (i / w) * sc, sc, sc)
                            if (i in bad) { g.color = Color.MAGENTA; if (sc >= 3) g.drawRect(ox + (i % w) * sc, (i / w) * sc, sc - 1, sc - 1) else g.fillRect(ox + (i % w) * sc, (i / w) * sc, sc, sc) }
                        }
                    }
                    g.dispose()
                    ImageIO.write(pic, "png", File(dir, "%05.1f_%s.png".format(row.worst, s)))
                }
            }
        }
        val sorted = rows.sortedByDescending { it.worst }
        File(dir, "report.txt").writeText(buildString {
            appendLine("species audited: ${rows.size}; flagged (any coat >= 1% of fur off): ${rows.count { it.worst >= 1.0 }}")
            appendLine("% of fur pixels: albino left dark | black left light | brown unchanged")
            for (r in sorted.takeWhile { it.worst >= 1.0 }) appendLine("%-20s %5.1f %5.1f %5.1f".format(r.s, r.albino, r.black, r.brown))
        })
    }
}
