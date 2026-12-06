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

/** Whole textures, original | albino | black, eye pixels outlined: build/previews/eye_view/<species>.png. */
class EyeViewTest {
    @Test
    fun view() {
        val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar"); if (!jar.exists()) return
        val want = File("build/previews/eye_view_list.txt").takeIf { it.exists() }?.readText()?.split(Regex("[,\\s]+"))?.filter { it.isNotBlank() } ?: return
        val dir = File("build/previews/eye_view").apply { deleteRecursively(); mkdirs() }
        ZipFile(jar).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            for (s in want) {
                val tex = names.firstOrNull { Regex("assets/cobblemon/textures/pokemon/\\d+_$s/$s\\.png").matches(it) } ?: continue
                val geoName = names.firstOrNull { Regex("assets/cobblemon/bedrock/pokemon/models/\\d+_$s/$s(_male|_female)?\\.geo\\.json").matches(it) } ?: continue
                val geo = Geometry.parse(zip.getInputStream(zip.getEntry(geoName)).readBytes().decodeToString())?.let { PaintedEyes.apply(s, it) } ?: continue
                val img = ImageIO.read(zip.getInputStream(zip.getEntry(tex)))
                val w = img.width; val h = img.height
                val src = img.getRGB(0, 0, w, h, null, 0, w)
                val albino = Painter.paint(src, w, h, geo, Look(CoatPhenotype.ALBINO))
                val black = Painter.paint(src, w, h, geo, Look(CoatPhenotype.BLACK))
                val kinds = Painter.Regions.of(src, w, h, geo).kinds
                val sc = (768 / maxOf(w, h)).coerceIn(1, 12)
                val pic = BufferedImage(3 * (w * sc + 8), h * sc, BufferedImage.TYPE_INT_RGB)
                val g = pic.createGraphics(); g.color = Color(40, 90, 90); g.fillRect(0, 0, pic.width, pic.height)
                for ((k, arr) in listOf(src, albino, black).withIndex()) for (i in arr.indices) {
                    if ((arr[i] ushr 24) == 0) continue
                    val px = k * (w * sc + 8) + (i % w) * sc; val py = (i / w) * sc
                    g.color = Color(arr[i]); g.fillRect(px, py, sc, sc)
                    if (k == 0 && kinds[i] == 3) { g.color = Color.MAGENTA; g.drawRect(px, py, sc - 1, sc - 1) }
                }
                g.dispose(); ImageIO.write(pic, "png", File(dir, "$s.png"))
            }
        }
    }
}
