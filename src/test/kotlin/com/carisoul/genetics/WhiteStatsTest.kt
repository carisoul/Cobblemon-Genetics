package com.carisoul.genetics

import com.carisoul.genetics.paint.Geometry
import com.carisoul.genetics.paint.PaintedEyes
import com.carisoul.genetics.paint.Painter
import java.io.File
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.test.Test

/** Light-area statistics per species (for tuning white vs pastel): build/previews/white_stats.txt. */
class WhiteStatsTest {
    @Test
    fun stats() {
        val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar"); if (!jar.exists()) return
        val list = ("cascoon silcoon hatenna hattrem munna whismur inkay sliggoo pyukumuku tinkatink jigglypuff happiny " +
            "eldegoss whimsicott fidough wooloo yamper drampa duraludon togedemaru swirlix milcery wiglett " +
            "furfrou avalugg togekiss absol arcanine snom vanillite cetoddle zangoose seel lugia").split(" ")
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
                val kinds = Painter.Regions.of(src, w, h, geo).kinds
                val hist = IntArray(7)   // chroma buckets of WHITE pixels: <8 <16 <24 <32 <40 <48
                var light = 0; var white = 0
                for (i in src.indices) {
                    if ((src[i] ushr 24) == 0) continue
                    val r = (src[i] shr 16) and 255; val g = (src[i] shr 8) and 255; val b = src[i] and 255
                    val c = maxOf(r, g, b) - minOf(r, g, b); val y = Painter.luma(r, g, b)
                    if (y >= 150 && c < 60) light++
                    if (kinds[i] == 1) { white++; hist[minOf(6, c / 8)]++ }
                }
                sb.appendLine("%-12s white %5d light %5d  chroma<8,16,24,32,40,48: %s".format(s, white, light, hist.take(6).joinToString(" ") { "%4d".format(it) }))
            }
        }
        File("build/previews/white_stats.txt").writeText(sb.toString())
    }
}
