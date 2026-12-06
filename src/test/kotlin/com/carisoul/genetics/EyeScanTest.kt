package com.carisoul.genetics

import com.carisoul.genetics.core.CoatPhenotype
import com.carisoul.genetics.paint.Geometry
import com.carisoul.genetics.paint.Look
import com.carisoul.genetics.paint.Painter
import java.io.File
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * Paints every Cobblemon species albino and lists those whose eyes didn't change colour: no eye bones in the model,
 * or eye bones whose pixels are all white. Written to build/previews/eye_scan.txt. Skipped without the Cobblemon jar.
 */
class EyeScanTest {
    private val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar")

    @Test
    fun scan() {
        if (!jar.exists()) return
        val noEyeBones = ArrayList<String>(); val unchanged = ArrayList<String>(); val few = ArrayList<String>()
        var ok = 0
        ZipFile(jar).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            val texRe = Regex("assets/cobblemon/textures/pokemon/\\d+_([a-z0-9_]+)/\\1\\.png")
            val textures = names.mapNotNull { n -> texRe.matchEntire(n)?.let { it.groupValues[1] to n } }.toMap()
            for ((s, tex) in textures.toSortedMap()) {
                val geoName = names.firstOrNull { Regex("assets/cobblemon/bedrock/pokemon/models/\\d+_$s/$s(_male|_female)?\\.geo\\.json").matches(it) } ?: continue
                val geo = Geometry.parse(zip.getInputStream(zip.getEntry(geoName)).readBytes().decodeToString())?.let { com.carisoul.genetics.paint.PaintedEyes.apply(s, it) } ?: continue
                val img = ImageIO.read(zip.getInputStream(zip.getEntry(tex))) ?: continue
                val src = img.getRGB(0, 0, img.width, img.height, null, 0, img.width)
                val eyeBones = geo.faces.filter { it.isEye }.map { it.bone }.toSortedSet()
                if (eyeBones.isEmpty()) { noEyeBones += "$s  (bones: ${geo.faces.map { it.bone }.distinct().filter { "head" in it || "face" in it }.joinToString()})"; continue }
                val out = Painter.paint(src, img.width, img.height, geo, Look(CoatPhenotype.ALBINO))
                // Count changed pixels on eye faces.
                val sx = img.width.toDouble() / geo.textureWidth; val sy = img.height.toDouble() / geo.textureHeight
                val eyePx = HashSet<Int>()
                for (f in geo.faces) if (f.isEye) {
                    for (ty in (f.v * sy).toInt() until kotlin.math.ceil((f.v + f.h) * sy).toInt())
                        for (tx in (f.u * sx).toInt() until kotlin.math.ceil((f.u + f.w) * sx).toInt())
                            if (tx in 0 until img.width && ty in 0 until img.height && (src[ty * img.width + tx] ushr 24) != 0) eyePx += ty * img.width + tx
                }
                val changed = eyePx.count { out[it] != src[it] }
                when {
                    changed == 0 -> unchanged += "$s  (eye bones: ${eyeBones.joinToString()})"
                    changed < 2 -> few += "$s  ($changed px; ${eyeBones.joinToString()})"
                    else -> ok++
                }
            }
        }
        val report = buildString {
            appendLine("albino eye scan: $ok species OK")
            appendLine(); appendLine("NO EYE BONES (${noEyeBones.size}):"); noEyeBones.forEach { appendLine("  $it") }
            appendLine(); appendLine("EYE BONES BUT NOTHING RECOLOURED (${unchanged.size}):"); unchanged.forEach { appendLine("  $it") }
            appendLine(); appendLine("ONLY 1 PIXEL RECOLOURED (${few.size}):"); few.forEach { appendLine("  $it") }
        }
        File("build/previews").mkdirs()
        File("build/previews/eye_scan.txt").writeText(report)
        println(report.lineSequence().take(3).joinToString(" | "))
    }
}
