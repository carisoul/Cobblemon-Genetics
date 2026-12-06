package com.carisoul.genetics

import com.carisoul.genetics.paint.Geometry
import com.carisoul.genetics.paint.PaintedEyes
import com.carisoul.genetics.paint.Painter
import java.io.File
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.test.Test

/** Lists eye faces (bone, rect, colours) for a few species: build/previews/eye_faces.txt. */
class EyeFaceDumpTest {
    @Test
    fun dump() {
        val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar"); if (!jar.exists()) return
        val want = (System.getProperty("species") ?: "honedge,baltoy,salandit").split(",")
        val sb = StringBuilder()
        ZipFile(jar).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            for (s in want) {
                val tex = names.first { Regex("assets/cobblemon/textures/pokemon/\\d+_$s/$s\\.png").matches(it) }
                val geoName = names.first { Regex("assets/cobblemon/bedrock/pokemon/models/\\d+_$s/$s\\.geo\\.json").matches(it) }
                val geo = PaintedEyes.apply(s, Geometry.parse(zip.getInputStream(zip.getEntry(geoName)).readBytes().decodeToString())!!)
                val img = ImageIO.read(zip.getInputStream(zip.getEntry(tex)))
                val w = img.width; val h = img.height
                val src = img.getRGB(0, 0, w, h, null, 0, w)
                Painter.paint(src, w, h, geo, com.carisoul.genetics.paint.Look(com.carisoul.genetics.core.CoatPhenotype.ALBINO))
                sb.appendLine("== $s ${w}x$h tex ${geo.textureWidth}x${geo.textureHeight}")
                for (f in geo.faces) if (f.onEyeBone) {
                    val cols = LinkedHashMap<Int, Int>()
                    val sx = w / geo.textureWidth.toDouble(); val sy = h / geo.textureHeight.toDouble()
                    for (y in (f.v * sy).toInt() until ((f.v + f.h) * sy).toInt()) for (x in (f.u * sx).toInt() until ((f.u + f.w) * sx).toInt())
                        if (x in 0 until w && y in 0 until h && (src[y * w + x] ushr 24) != 0) cols.merge(src[y * w + x] and 0xFFFFFF, 1, Int::plus)
                    sb.appendLine("  ${f.bone} u=${f.u} v=${f.v} ${f.w}x${f.h} isEye=${f.isEye} eyeFace=${f.eyeFace} all=${f.allFacesEye} " +
                        cols.entries.sortedByDescending { it.value }.take(5).joinToString(" ") { "%06X×%d".format(it.key, it.value) })
                }
            }
        }
        File("build/previews/eye_faces.txt").writeText(sb.toString())
    }
}
