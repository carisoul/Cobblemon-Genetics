package com.carisoul.genetics.client

import com.carisoul.genetics.GenesPayload
import com.carisoul.genetics.GenesRequestPayload
import com.carisoul.genetics.core.Coat
import com.carisoul.genetics.core.ColourAllele
import com.carisoul.genetics.core.Genetics
import com.carisoul.genetics.core.Genome
import com.carisoul.genetics.paint.NaturalColour
import com.carisoul.genetics.paint.Painter
import com.cobblemon.mod.common.pokemon.Pokemon
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.client.sounds.SoundManager
import net.minecraft.network.chat.Component
import java.util.UUID

/** Answers from the server, per Pokémon. */
object GenesCache {
    private val answers = HashMap<UUID, GenesPayload>()
    fun put(p: GenesPayload) { answers[p.pokemon] = p }
    fun get(id: UUID): GenesPayload? = answers[id]
    fun request(id: UUID) {
        if (ClientPlayNetworking.canSend(GenesRequestPayload.TYPE)) ClientPlayNetworking.send(GenesRequestPayload(id))
    }
}

/**
 * The Genes tab (134 x 148, the same area as Cobblemon's Info/Moves/Stats screens). Shows visible traits until the
 * Pokémon has been DNA tested; after that, every gene.
 */
class GenesWidget(x: Int, y: Int, private val pokemon: Pokemon) :
    AbstractWidget(x, y, 134, 148, Component.translatable("cobblemon_genetics.ui.genes")) {

    init { GenesCache.request(pokemon.uuid) }

    private val font get() = Minecraft.getInstance().font
    private val scale = 0.62f
    private var cursor = 0f

    override fun renderWidget(g: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
        g.fill(x + 2, y + 2, x + width - 2, y + height - 2, 0xB0181820.toInt())
        cursor = 6f
        val data = GenesCache.get(pokemon.uuid)
        line(g, Component.translatable("cobblemon_genetics.ui.genes").string, 0xFFFFFFFF.toInt(), bold = true)
        if (data == null) { line(g, tr("loading"), 0xFFAAAAAA.toInt()); return }
        if (data.swabbed) full(g, data, Genetics.decode(data.genome)) else visible(g, data)
    }

    /** Sunbleach isn't a gene but is visible, so it shows with or without a test (only on black and brown coats). */
    private fun sunRow(g: GuiGraphics, data: GenesPayload) {
        val level = data.visible.split(';').getOrNull(4)?.toIntOrNull() ?: -1
        if (level < 0) return
        row(g, tr("sunbleach"), when (level) { 0 -> "—"; 1 -> "slight"; 2 -> "some"; 3 -> "strong"; else -> "full" })
    }

    private fun visible(g: GuiGraphics, data: GenesPayload) {
        wrapped(g, tr("not_tested"), 0xFFB8B8C8.toInt())
        cursor += 3
        val f = data.visible.split(';')
        row(g, tr("coat"), Component.translatable("cobblemon_genetics.coat.${f.getOrElse(0) { "normal" }}").string)
        row(g, tr("piebald"), when (f.getOrNull(1)?.toIntOrNull() ?: 0) { 0 -> "—"; 1 -> "patches"; else -> "mostly white" })
        row(g, tr("white"), "${f.getOrNull(2) ?: 0}/8")
        row(g, tr("shade"), com.carisoul.genetics.GeneticsCommands.shadeText(f.getOrNull(7)?.toIntOrNull() ?: 0))
        row(g, tr("shiny"), if (f.getOrNull(3) == "true") "yes" else "no")
        row(g, tr("blue_eyes"), if (f.getOrNull(5) == "true") "yes" else "no")
        hueRow(g, f.getOrNull(6)?.toIntOrNull() ?: 0)
        sunRow(g, data)
        colourRow(g, listOfNotNull(ownColour()))
    }

    private fun full(g: GuiGraphics, data: GenesPayload, genome: Genome?) {
        line(g, tr("tested"), 0xFF7CE0A0.toInt())
        if (genome == null) return
        cursor += 2
        row(g, tr("coat"), Component.translatable("cobblemon_genetics.coat.${Genetics.coat(genome).id}").string)
        for (i in 0 until Genome.COAT_LOCI) {
            row(g, "  " + Component.translatable("cobblemon_genetics.locus.${Coat.NAMES[i]}").string, copies(genome.coat[i]))
        }
        row(g, tr("shiny"), copies(genome.shiny))
        row(g, tr("piebald"), copies(genome.kit))
        row(g, tr("white"), "${Genetics.whiteLevel(genome)}/8")
        row(g, tr("shade"), com.carisoul.genetics.GeneticsCommands.shadeText(Genetics.shade(genome)))
        row(g, tr("blue_eyes"), copies(genome.blue))
        if (Genetics.coat(genome) == com.carisoul.genetics.core.CoatPhenotype.NORMAL) hueRow(g, Genetics.hueDrift(genome))
        sunRow(g, data)
        colourRow(g, genome.colour.map { alleleColour(it) })
        if (data.ivGenes) {
            val ivs = Genetics.ivs(genome)
            row(g, tr("ivs"), ivs.joinToString(" "))
        }
        if (data.inbreedingPenalty) row(g, tr("lethal"), genome.lethal.size.toString())
    }

    // --------------------------------------------------------------------------------------------------------------

    /**
     * Hue drift, on species it shows on (blue, green or purple: the painter decides from the texture, this matches its
     * range on the species' natural colour).
     */
    private fun hueRow(g: GuiGraphics, drift: Int) {
        val own = CoatTextures.naturalColour(pokemon.species.resourceIdentifier.toString()) ?: return
        val h = Math.floorMod(own.hue.toInt(), 360)
        if (h !in 75..320 || own.chroma < 40) return
        row(g, tr("hue_drift"), when (drift) { 1 -> tr("hue_drift.indigo"); -1 -> tr("hue_drift.verdant"); else -> "—" })
    }

    private fun tr(key: String) = Component.translatable("cobblemon_genetics.ui.$key").string
    private fun copies(alleles: Int) = Component.translatable("cobblemon_genetics.ui.copies", (alleles and 1) + ((alleles shr 1) and 1)).string

    private fun ownColour(): Int? {
        val look = CoatTextures.look(pokemon.aspects, pokemon.species.resourceIdentifier.toString())
        val own = CoatTextures.naturalColour(pokemon.species.resourceIdentifier.toString()) ?: return null
        val s = look?.shift ?: return Painter.swatch(own.hue, own.chroma)
        return if (s.tintChroma >= 1.0) Painter.swatch(s.tintHue, s.tintChroma) else Painter.swatch(own.hue + s.hueDegrees, own.chroma * s.chromaScale)
    }

    private fun alleleColour(a: ColourAllele): Int? {
        val origin = if (a.isNone) pokemon.species.resourceIdentifier.toString() else a.origin
        val c: NaturalColour = CoatTextures.naturalColour(origin) ?: return null
        return Painter.swatch(c.hue + a.delta, c.chroma)
    }

    private fun line(g: GuiGraphics, text: String, colour: Int, bold: Boolean = false) {
        val pose = g.pose()
        pose.pushPose()
        pose.translate((x + 7).toFloat(), y + cursor, 0f)
        pose.scale(if (bold) 0.9f else scale, if (bold) 0.9f else scale, 1f)
        g.drawString(font, text, 0, 0, colour, false)
        pose.popPose()
        cursor += if (bold) 10f else 7f
    }

    private fun wrapped(g: GuiGraphics, text: String, colour: Int) {
        val maxWidth = ((width - 14) / scale).toInt()
        for (part in font.split(Component.literal(text), maxWidth)) {
            val pose = g.pose()
            pose.pushPose()
            pose.translate((x + 7).toFloat(), y + cursor, 0f)
            pose.scale(scale, scale, 1f)
            g.drawString(font, part, 0, 0, colour, false)
            pose.popPose()
            cursor += 6.5f
        }
    }

    private fun row(g: GuiGraphics, label: String, value: String) {
        if (cursor > height - 8) return
        val pose = g.pose()
        pose.pushPose()
        pose.translate((x + 7).toFloat(), y + cursor, 0f)
        pose.scale(scale, scale, 1f)
        g.drawString(font, label, 0, 0, 0xFFC8C8D8.toInt(), false)
        val vw = font.width(value)
        g.drawString(font, value, ((width - 14) / scale).toInt() - vw, 0, 0xFFFFFFFF.toInt(), false)
        pose.popPose()
        cursor += 7f
    }

    private fun colourRow(g: GuiGraphics, colours: List<Int?>) {
        if (cursor > height - 10) return
        val pose = g.pose()
        pose.pushPose()
        pose.translate((x + 7).toFloat(), y + cursor, 0f)
        pose.scale(scale, scale, 1f)
        g.drawString(font, tr("colour"), 0, 0, 0xFFC8C8D8.toInt(), false)
        pose.popPose()
        val size = 6
        var sx = x + width - 7 - colours.size * (size + 1)
        for (c in colours) {
            g.fill(sx, (y + cursor).toInt(), sx + size, (y + cursor).toInt() + size, 0xFF000000.toInt())
            if (c != null) g.fill(sx + 1, (y + cursor).toInt() + 1, sx + size - 1, (y + cursor).toInt() + size - 1, c)
            sx += size + 1
        }
        cursor += 8f
    }

    override fun playDownSound(soundManager: SoundManager) {}
    override fun updateWidgetNarration(output: NarrationElementOutput) {}
}
