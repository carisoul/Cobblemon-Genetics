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

/**
 * Bug Pokémon (Bug type or Bug egg group): paints each brown and black and lists any whose eye-bone pixels change
 * colour (the coat reaching into an eye), plus those with no eye bone at all (eyes painted on the head, to check by
 * eye). Written to build/previews/bug_eyes.txt. Skipped without the Cobblemon jar.
 */
class BugEyeTest {
    private val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar")

    @Test
    fun scan() {
        if (!jar.exists()) return
        val touched = ArrayList<String>(); val noEyes = ArrayList<String>(); var ok = 0
        ZipFile(jar).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            val bugs = names.filter { it.startsWith("data/cobblemon/species/") && it.endsWith(".json") }.mapNotNull { n ->
                val j = zip.getInputStream(zip.getEntry(n)).readBytes().decodeToString()
                val isBug = Regex("\"(primaryType|secondaryType)\":\"bug\"").containsMatchIn(j) || Regex("\"eggGroups\":\\[[^]]*\"bug\"").containsMatchIn(j)
                if (isBug) n.substringAfterLast('/').removeSuffix(".json") else null
            }.sorted()
            for (s in bugs) {
                val tex = names.firstOrNull { Regex("assets/cobblemon/textures/pokemon/\\d+_$s/$s\\.png").matches(it) } ?: continue
                val geoName = names.firstOrNull { Regex("assets/cobblemon/bedrock/pokemon/models/\\d+_$s/$s(_male|_female)?\\.geo\\.json").matches(it) } ?: continue
                val geo = Geometry.parse(zip.getInputStream(zip.getEntry(geoName)).readBytes().decodeToString())?.let { PaintedEyes.apply(s, it) } ?: continue
                val img = ImageIO.read(zip.getInputStream(zip.getEntry(tex))) ?: continue
                val w = img.width; val h = img.height
                val src = img.getRGB(0, 0, w, h, null, 0, w)
                val eyeFaces = geo.faces.filter { it.onEyeBone }
                if (eyeFaces.isEmpty()) { noEyes += s; continue }
                // Pixels on any face of an eye bone (painting resolves which faces really are eye first).
                val sx = w.toDouble() / geo.textureWidth; val sy = h.toDouble() / geo.textureHeight
                val px = HashSet<Int>()
                for (f in eyeFaces) for (ty in (f.v * sy).toInt() until kotlin.math.ceil((f.v + f.h) * sy).toInt())
                    for (tx in (f.u * sx).toInt() until kotlin.math.ceil((f.u + f.w) * sx).toInt())
                        if (tx in 0 until w && ty in 0 until h && (src[ty * w + tx] ushr 24) != 0) px += ty * w + tx
                val changed = listOf(CoatPhenotype.BROWN, CoatPhenotype.BLACK).sumOf { coat ->
                    val out = Painter.paint(src, w, h, geo, Look(coat))
                    px.count { out[it] != src[it] }
                }
                if (changed > 0) {
                    touched += "$s  ($changed px; ${eyeFaces.map { it.bone }.distinct().joinToString()})"
                    // Picture: the eye bones' area, normal | brown, changed pixels outlined in magenta.
                    val out = Painter.paint(src, w, h, geo, Look(CoatPhenotype.BROWN))
                    val x0 = px.minOf { it % w }; val x1 = px.maxOf { it % w }; val y0 = px.minOf { it / w }; val y1 = px.maxOf { it / w }
                    val cw = x1 - x0 + 1; val ch = y1 - y0 + 1; val sc = (12 * 32 / maxOf(cw, ch, 1)).coerceIn(4, 16)
                    val pic = java.awt.image.BufferedImage(cw * sc * 2 + sc, ch * sc, java.awt.image.BufferedImage.TYPE_INT_ARGB)
                    val g = pic.createGraphics(); g.color = java.awt.Color(40, 90, 90); g.fillRect(0, 0, pic.width, pic.height)
                    for (y in y0..y1) for (x in x0..x1) {
                        val i = y * w + x
                        for ((k, arr) in listOf(src, out).withIndex()) {
                            if ((arr[i] ushr 24) == 0) continue
                            g.color = java.awt.Color(arr[i], true); g.fillRect(k * (cw * sc + sc) + (x - x0) * sc, (y - y0) * sc, sc, sc)
                            if (k == 1 && i in px && out[i] != src[i]) { g.color = java.awt.Color.MAGENTA; g.drawRect((cw * sc + sc) + (x - x0) * sc, (y - y0) * sc, sc - 1, sc - 1) }
                        }
                    }
                    g.dispose()
                    File("build/previews/bug_eyes").mkdirs()
                    ImageIO.write(pic, "png", File("build/previews/bug_eyes/$s.png"))
                } else ok++
            }
        }
        val report = buildString {
            appendLine("bug eyes: $ok OK")
            appendLine(); appendLine("COAT CHANGES EYE-BONE PIXELS (${touched.size}):"); touched.forEach { appendLine("  $it") }
            appendLine(); appendLine("NO EYE BONES (${noEyes.size}):"); noEyes.forEach { appendLine("  $it") }
        }
        File("build/previews").mkdirs()
        File("build/previews/bug_eyes.txt").writeText(report)
    }
}
