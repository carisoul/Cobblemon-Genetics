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

/** Every Furfrou trim in every coat: build/previews/furfrou_1.png and furfrou_2.png (rows = trims, columns = coats). */
class FurfrouViewTest {
    @Test
    fun render() {
        val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar"); if (!jar.exists()) return
        val config = GeneticsConfig()
        val coats = listOf(
            "normal" to Look(),
            "albino" to Look(CoatPhenotype.ALBINO, albinoBlueEyes = config.albinoBlueEyes("furfrou"), keepsDye = true),
            "black" to Look(CoatPhenotype.BLACK, whiteIsCoat = config.whiteIsCoat("furfrou"), keepsDye = true),
            "brown" to Look(CoatPhenotype.BROWN, whiteIsCoat = config.whiteIsCoat("furfrou"), keepsDye = true),
            "red" to Look(CoatPhenotype.RED, whiteIsCoat = config.whiteIsCoat("furfrou"), keepsDye = true),
            "yellow" to Look(CoatPhenotype.YELLOW, whiteIsCoat = config.whiteIsCoat("furfrou"), keepsDye = true),
        )
        val trims = listOf("natural", "heart", "star", "diamond", "debutante", "matron", "dandy", "lareine",
            "kabuki", "pharaoh", "cinnamon", "crusader", "lavender", "matcha", "mourner", "rocker")
        val base = "assets/cobblemon"
        val cell = 170
        ZipFile(jar).use { zip ->
            fun bytes(path: String) = zip.getEntry(path)?.let { zip.getInputStream(it).readBytes() }
            trims.chunked(8).forEachIndexed { part, chunk ->
                val pic = BufferedImage(90 + coats.size * cell, 16 + chunk.size * cell, BufferedImage.TYPE_INT_RGB)
                val g = pic.createGraphics(); g.color = Color(40, 90, 90); g.fillRect(0, 0, pic.width, pic.height)
                g.color = Color.WHITE
                for ((ci, c) in coats.withIndex()) g.drawString(c.first, 90 + ci * cell + 4, 12)
                for ((ri, trim) in chunk.withIndex()) {
                    val suffix = if (trim == "natural") "" else "_$trim"
                    val texPath = if (trim == "natural") "$base/textures/pokemon/0676_furfrou/furfrou.png" else "$base/textures/pokemon/0676_furfrou/$trim/furfrou_$trim.png"
                    val json = bytes("$base/bedrock/pokemon/models/0676_furfrou/furfrou$suffix.geo.json")?.decodeToString() ?: continue
                    val img = bytes(texPath)?.let { ImageIO.read(it.inputStream()) } ?: continue
                    val geo = Geometry.parse(json)?.let { PaintedEyes.apply("furfrou$suffix", it) } ?: continue
                    val model = ModelRender(json)
                    val w = img.width; val h = img.height
                    val src = img.getRGB(0, 0, w, h, null, 0, w)
                    g.color = Color.WHITE; g.drawString(trim, 6, 16 + ri * cell + cell / 2)
                    for ((ci, c) in coats.withIndex()) {
                        val painted = Painter.paint(src, w, h, geo, c.second)
                        g.drawImage(model.render(painted, w, h, 150.0, 15.0, cell), 90 + ci * cell, 16 + ri * cell, null)
                    }
                }
                g.dispose(); ImageIO.write(pic, "png", File("build/previews/furfrou_${part + 1}.png"))
            }
        }
    }
}
