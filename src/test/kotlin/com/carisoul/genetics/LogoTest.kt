package com.carisoul.genetics

import com.carisoul.genetics.paint.Geometry
import com.carisoul.genetics.paint.Look
import com.carisoul.genetics.paint.PaintedEyes
import com.carisoul.genetics.paint.Painter
import java.awt.image.BufferedImage
import java.io.File
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * Logo candidates: a piebald Eevee's face, transparent background, into build/previews/logo. Runs only when
 * build/previews/logo.txt exists. Each line of that file: seed yaw pitch (defaults 11 180 8).
 */
class LogoTest {
    @Test
    fun render() {
        val jar = File("../fabric-libs/Cobblemon-fabric-1.8.4+1.21.1.jar")
        val list = File("build/previews/logo.txt"); if (!jar.exists() || !list.exists()) return
        val dir = File("build/previews/logo").apply { mkdirs() }
        ZipFile(jar).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            val tex = names.first { Regex("assets/cobblemon/textures/pokemon/\\d+_eevee/eevee\\.png").matches(it) }
            val geoName = names.first { Regex("assets/cobblemon/bedrock/pokemon/models/\\d+_eevee/eevee(_male|_female)?\\.geo\\.json").matches(it) }
            val json = zip.getInputStream(zip.getEntry(geoName)).readBytes().decodeToString()
            val geo = Geometry.parse(json)!!.let { PaintedEyes.apply("eevee", it) }
            val img = ImageIO.read(zip.getInputStream(zip.getEntry(tex)))
            val w = img.width; val h = img.height
            val src = img.getRGB(0, 0, w, h, null, 0, w)
            val model = ModelRender(json)
            for (line in list.readLines().map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("11 180 8") }) {
                val (seed, yaw, pitch) = line.split(Regex("\\s+")).let { Triple(it[0].toLong(), it.getOrElse(1) { "180" }.toDouble(), it.getOrElse(2) { "8" }.toDouble()) }
                val painted = Painter.paint(src, w, h, geo, Look(piebald = 1, piebaldSeed = seed))
                val full = model.render(painted, w, h, yaw, pitch, 1600)
                ImageIO.write(full, "png", File(dir, "eevee_${seed}_${yaw.toInt()}_${pitch.toInt()}.png"))
            }
            // The chosen logo: seed 7, straight on, bright flat light. Face = head and ears (cut where the ruff starts);
            // bust = head and ruff.
            val painted = Painter.paint(src, w, h, geo, Look(piebald = 1, piebaldSeed = 7))
            val full = model.render(painted, w, h, 180.0, 8.0, 1600, ambient = 0.85)
            val head = ModelRender(json, onlyUnder = "head")
            ImageIO.write(trim(head.render(painted, w, h, 180.0, 8.0, 1600, ambient = 0.85), 8), "png", File(dir, "logo_face.png"))
            ImageIO.write(trim(head.render(painted, w, h, 155.0, 10.0, 1600, ambient = 0.85), 8), "png", File(dir, "logo_face_angle.png"))
            ImageIO.write(trim(full.getSubimage(0, 0, 1600, 1135), 8), "png", File(dir, "logo_bust.png"))
        }
    }

    companion object {
        /** Crops [img] to its opaque pixels plus [pad]. */
        fun trim(img: BufferedImage, pad: Int): BufferedImage {
            var x0 = img.width; var y0 = img.height; var x1 = -1; var y1 = -1
            for (y in 0 until img.height) for (x in 0 until img.width) if (img.getRGB(x, y) ushr 24 != 0) {
                x0 = minOf(x0, x); y0 = minOf(y0, y); x1 = maxOf(x1, x); y1 = maxOf(y1, y)
            }
            if (x1 < 0) return img
            return img.getSubimage(maxOf(0, x0 - pad), maxOf(0, y0 - pad), minOf(img.width, x1 + pad + 1) - maxOf(0, x0 - pad), minOf(img.height, y1 + pad + 1) - maxOf(0, y0 - pad))
        }
    }
}
