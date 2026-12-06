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
 * Eye bones whose painted pixels are mostly body colours (the exact colour is common on non-eye fur), so an albino
 * or blue-eyed look recolours body as eye. Writes build/previews/eye_body.txt, worst first.
 */
class EyeBodyAuditTest {
    @Test
    fun audit() {
        val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar"); if (!jar.exists()) return
        val lines = ArrayList<Pair<Double, String>>()
        class Tile(val s: String, val src: IntArray, val red: IntArray, val w: Int, val x0: Int, val y0: Int, val cw: Int, val ch: Int, val flagged: Set<Int>)
        val tiles = ArrayList<Tile>()
        ZipFile(jar).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            val texRe = Regex("assets/cobblemon/textures/pokemon/\\d+_([a-z0-9_]+)/\\1\\.png")
            for ((s, tex) in names.mapNotNull { n -> texRe.matchEntire(n)?.let { it.groupValues[1] to n } }.toMap().toSortedMap()) {
                val geoName = names.firstOrNull { Regex("assets/cobblemon/bedrock/pokemon/models/\\d+_$s/$s(_male|_female)?\\.geo\\.json").matches(it) } ?: continue
                val geo = Geometry.parse(zip.getInputStream(zip.getEntry(geoName)).readBytes().decodeToString())?.let { PaintedEyes.apply(s, it) } ?: continue
                val img = ImageIO.read(zip.getInputStream(zip.getEntry(tex))) ?: continue
                val w = img.width; val h = img.height
                val src = img.getRGB(0, 0, w, h, null, 0, w)
                val red = Painter.paint(src, w, h, geo, Look(CoatPhenotype.ALBINO))
                val plain = Painter.paint(src, w, h, geo, Look(CoatPhenotype.BLACK))
                val kinds = Painter.Regions.of(src, w, h, geo).kinds
                // pixels the eye step recoloured
                val sx = w / geo.textureWidth.toDouble(); val sy = h / geo.textureHeight.toDouble()
                val eyePx = HashMap<String, MutableSet<Int>>()
                for (f in geo.faces) if (f.isEye && !f.isEyeHighlight) {
                    for (y in (f.v * sy).toInt() until kotlin.math.ceil((f.v + f.h) * sy).toInt()) for (x in (f.u * sx).toInt() until kotlin.math.ceil((f.u + f.w) * sx).toInt()) {
                        if (x !in 0 until w || y !in 0 until h) continue
                        val i = y * w + x
                        if ((src[i] ushr 24) != 0 && kinds[i] == 3 && plain[i] == src[i]) eyePx.getOrPut(f.bone) { HashSet() } += i
                    }
                }
                val allEye = eyePx.values.flatten().toSet()
                val inEye = HashMap<Int, Int>(); for (i in allEye) inEye.merge(src[i] and 0xFFFFFF, 1, Int::plus)
                val body = HashMap<Int, Int>()
                for (i in src.indices) if ((src[i] ushr 24) != 0 && i !in allEye && (kinds[i] == 2)) body.merge(src[i] and 0xFFFFFF, 1, Int::plus)
                val flagged = HashSet<Int>()
                for ((bone, px) in eyePx) {
                    if (px.size < 6) continue
                    val bodyish = px.count { val p = src[it]; Painter.luma((p shr 16) and 255, (p shr 8) and 255, p and 255) >= 90 && (body[p and 0xFFFFFF] ?: 0) >= maxOf(3, 2 * (inEye[p and 0xFFFFFF] ?: 0)) }
                    val share = bodyish * 100.0 / px.size
                    if (share >= 50) { lines += share to "%-18s %-24s %5.1f%% of %d px".format(s, bone, share, px.size); flagged += px }
                }
                if (flagged.isNotEmpty()) {
                    val x0 = maxOf(0, flagged.minOf { it % w } - 4); val x1 = minOf(w, flagged.maxOf { it % w } + 5)
                    val y0 = maxOf(0, flagged.minOf { it / w } - 4); val y1 = minOf(h, flagged.maxOf { it / w } + 5)
                    tiles += Tile(s, src, red, w, x0, y0, minOf(x1 - x0, 40), minOf(y1 - y0, 24), flagged)
                }
            }
        }
        // contact sheets: original | albino, flagged eye pixels outlined
        val sc = 6; val colW = 2 * 40 * sc + 24; val rowH = 24 * sc + 18; val cols = 3; val rowsPer = 6
        tiles.chunked(cols * rowsPer).forEachIndexed { n, chunk ->
            val pic = java.awt.image.BufferedImage(cols * colW, rowsPer * rowH, java.awt.image.BufferedImage.TYPE_INT_RGB)
            val g = pic.createGraphics(); g.color = java.awt.Color(40, 90, 90); g.fillRect(0, 0, pic.width, pic.height)
            chunk.forEachIndexed { k, t ->
                val ox = (k % cols) * colW; val oy = (k / cols) * rowH
                g.color = java.awt.Color.WHITE; g.drawString(t.s, ox + 4, oy + 13)
                for ((side, arr) in listOf(t.src, t.red).withIndex()) for (y in 0 until t.ch) for (x in 0 until t.cw) {
                    val i = (t.y0 + y) * t.w + t.x0 + x; if (i >= arr.size || (arr[i] ushr 24) == 0) continue
                    val px = ox + side * (t.cw * sc + 8) + x * sc; val py = oy + 16 + y * sc
                    g.color = java.awt.Color(arr[i]); g.fillRect(px, py, sc, sc)
                    if (side == 0 && i in t.flagged) { g.color = java.awt.Color.MAGENTA; g.drawRect(px, py, sc - 1, sc - 1) }
                }
            }
            g.dispose(); ImageIO.write(pic, "png", File("build/previews/eye_body_%02d.png".format(n)))
        }
        File("build/previews/eye_body.txt").writeText(lines.sortedByDescending { it.first }.joinToString("\n") { it.second })
    }
}
