package com.carisoul.genetics

import com.carisoul.genetics.core.CoatPhenotype
import com.carisoul.genetics.paint.ColourShift
import com.carisoul.genetics.paint.Geometry
import com.carisoul.genetics.paint.Look
import com.carisoul.genetics.paint.NaturalColour
import com.carisoul.genetics.paint.Painter
import java.io.File
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * How long painting one texture takes, on real Cobblemon textures (printed, so it shows in the test log), and that
 * nearly identical colours share one look after rounding. Skipped when the Cobblemon jar isn't next to the repo.
 */
class PaintTimingTest {
    private val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar")

    @Test
    fun nearColoursShareALook() {
        val own = NaturalColour(30.0, 120.0)
        val a = ColourShift.of(own, List(12) { own to 21 }).quantized()
        val b = ColourShift.of(own, List(12) { own to 20 }).quantized()
        assertEquals(a, b)
    }

    @Test
    fun timing() {
        if (!jar.exists()) return
        ZipFile(jar).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            val looks = listOf(
                Look(CoatPhenotype.ALBINO), Look(CoatPhenotype.BLACK), Look(piebald = 2, piebaldSeed = 3),
                Look(CoatPhenotype.ALBINO, piebald = 1, piebaldSeed = 7, albinoKeepsYellow = true),
            )
            val report = StringBuilder()
            var total = 0.0; var count = 0; var worst = 0.0
            for (s in listOf("eevee", "charizard", "arcanine", "snorlax", "gyarados", "dragonite")) {
                val tex = names.firstOrNull { Regex("assets/cobblemon/textures/pokemon/\\d+_$s/$s\\.png").matches(it) } ?: continue
                val geoName = names.firstOrNull { Regex("assets/cobblemon/bedrock/pokemon/models/\\d+_$s/$s(_male)?\\.geo\\.json").matches(it) } ?: continue
                val img = ImageIO.read(zip.getInputStream(zip.getEntry(tex)))
                val geo = Geometry.parse(zip.getInputStream(zip.getEntry(geoName)).readBytes().decodeToString())
                val px = img.getRGB(0, 0, img.width, img.height, null, 0, img.width)
                repeat(3) { looks.forEach { Painter.paint(px, img.width, img.height, geo, it) } }   // warm up
                for (look in looks) {
                    val t0 = System.nanoTime()
                    Painter.paint(px, img.width, img.height, geo, look)
                    val ms = (System.nanoTime() - t0) / 1e6
                    total += ms; count++; worst = maxOf(worst, ms)
                }
                report.append("$s ${img.width}x${img.height}; ")
            }
            if (count > 0) println("paint timing: average %.1f ms, worst %.1f ms over %d paintings (%s)".format(total / count, worst, count, report))
        }
    }
}
