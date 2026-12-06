package com.carisoul.genetics

import com.carisoul.genetics.core.CoatPhenotype
import com.carisoul.genetics.paint.Geometry
import com.carisoul.genetics.paint.Look
import com.carisoul.genetics.paint.PaintedEyes
import com.carisoul.genetics.paint.Painter
import java.io.File
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.test.Test

/** Luma spread of the body before and after a black coat, for species in build/previews/shade_list.txt: build/previews/shade_stats.txt. */
class ShadeStatsTest {
    @Test
    fun stats() {
        val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar"); if (!jar.exists()) return
        val list = File("build/previews/shade_list.txt").takeIf { it.exists() }?.readText()?.split(Regex("\\s+"))?.filter { it.isNotBlank() } ?: return
        val sb = StringBuilder()
        ZipFile(jar).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            for (s in list) {
                val tex = names.firstOrNull { Regex("assets/cobblemon/textures/pokemon/\\d+_$s/$s\\.png").matches(it) } ?: continue
                val geoName = names.firstOrNull { Regex("assets/cobblemon/bedrock/pokemon/models/\\d+_$s/$s(_male|_female)?\\.geo\\.json").matches(it) } ?: continue
                val geo = Geometry.parse(zip.getInputStream(zip.getEntry(geoName)).readBytes().decodeToString())?.let { PaintedEyes.apply(s, it) } ?: continue
                val img = ImageIO.read(zip.getInputStream(zip.getEntry(tex)))
                val w = img.width; val h = img.height
                val src = img.getRGB(0, 0, w, h, null, 0, w)
                val out = Painter.paint(src, w, h, geo, Look(CoatPhenotype.BLACK))
                val kinds = Painter.Regions.of(src, w, h, geo).kinds
                val before = ArrayList<Int>(); val after = ArrayList<Int>()
                val kindCount = IntArray(16)
                for (i in src.indices) {
                    if (src[i] ushr 24 == 0) continue
                    kindCount[kinds[i]]++
                    if (kinds[i] != 2) continue
                    fun y(p: Int) = Painter.luma((p shr 16) and 255, (p shr 8) and 255, p and 255)
                    before += y(src[i]); after += y(out[i])
                }
                fun q(l: List<Int>, f: Double) = l.sorted().let { if (it.isEmpty()) -1 else it[(f * (it.size - 1)).toInt()] }
                val hb = after.groupingBy { it / 4 * 4 }.eachCount().toSortedMap(); val hs = before.groupingBy { it / 8 * 8 }.eachCount().toSortedMap()
                sb.appendLine("  before $hs").appendLine("  after $hb")
                sb.appendLine("%-12s kinds %s  before 5/50/95 %d/%d/%d  after %d/%d/%d".format(s, kindCount.joinToString(","),
                    q(before, .05), q(before, .5), q(before, .95), q(after, .05), q(after, .5), q(after, .95)))
            }
        }
        File("build/previews/shade_stats.txt").writeText(sb.toString())
    }
}
