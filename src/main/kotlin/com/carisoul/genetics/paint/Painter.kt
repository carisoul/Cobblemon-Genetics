/*
 * Texture painter: turns a Pokémon texture into its genetic look.
 *
 * The coat recolours (albino, red, black and their luma/hue/chroma maths) are ported from genetics_palette.c in
 * "Pokémon Emerald: Real Genetics" by Ivan Kuria (MIT License, see THIRD_PARTY_LICENSES.md), changed from 16-colour
 * GBA palettes to full textures. Yellow, brown, the colour/white genes, piebald and red albino eyes are new here.
 *
 * Pure code on ARGB pixel arrays, so it runs in unit tests as well as in the game.
 */
package com.carisoul.genetics.paint

import com.carisoul.genetics.core.CoatPhenotype
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** What a Pokémon looks like, as far as the painter cares. */
data class Look(
    val coat: CoatPhenotype = CoatPhenotype.NORMAL,
    val piebald: Int = 0,
    val piebaldSeed: Long = 0,
    val white: Int = 0,
    /** Sunbleach, 0 (none) to 4 (full): black and brown coats fade warmer and lighter. Not genetic. */
    val sun: Int = 0,
    /** An albino that keeps its yellow, orange and red (reptiles, amphibians, fish, birds, insects). */
    val albinoKeepsYellow: Boolean = false,
    val shift: ColourShift? = null,
    /** An albino with pale blue eyes instead of red (cats, dogs and foxes, which keep some pigment in the iris). */
    val albinoBlueEyes: Boolean = false,
    /**
     * The species' white fur is its coat, not a white marking (Furfrou's outer coat), so black, brown, red and yellow
     * coats colour it too.
     */
    val whiteIsCoat: Boolean = false,
    /** The blue-eye gene: blue eyes on any coat. */
    val blueEyes: Boolean = false,
    /**
     * The hue-drift genes: +1 indigo drift (green to blue, blue to purple, purple to magenta), -1 verdant drift (the
     * other way). Only blue, green and purple species show it, and only on a normal coat.
     */
    val hueDrift: Int = 0,
    /** The species' colourful markings are dye (Furfrou's trims): coats keep them and only change the fur. */
    val keepsDye: Boolean = false,
    /** A red or yellow coat over two brown copies: the nose is liver brown instead of dark. */
    val liverNose: Boolean = false,
    /** The shade genes: -4 (darkest) .. +4 (lightest), 0 = the species' own shade. */
    val shade: Int = 0,
) {
    val isPlain get() = coat == CoatPhenotype.NORMAL && piebald == 0 && white == 0 && !blueEyes && hueDrift == 0 && shade == 0 && (shift == null || shift.isNone)
}

/** A species' natural body colour: a hue (degrees) and how colourful it is (chroma 0..255). */
data class NaturalColour(val hue: Double, val chroma: Double) {
    val a get() = cos(Math.toRadians(hue)) * chroma
    val b get() = sin(Math.toRadians(hue)) * chroma
}

/** Turn every colour by [hueDegrees] and scale its colourfulness by [chromaScale]. */
data class ColourShift(
    val hueDegrees: Double, val chromaScale: Double, val tintHue: Double = 0.0, val tintChroma: Double = 0.0,
    /**
     * A warm (red, orange, brown, yellow) species: its fur colour is pigment, which only varies along one path, from
     * pale cream through gold and orange to deep red-brown. The shift moves along that path instead of round the
     * colour wheel: towards yellow is lighter and paler, towards red darker and richer.
     */
    val pigment: Boolean = false,
) {
    val isNone get() = kotlin.math.abs(hueDegrees) < 2.0 && kotlin.math.abs(chromaScale - 1.0) < 0.05 && tintChroma < 1.0

    /**
     * Rounded to steps too small to see (4° of hue, 5% colourfulness), so Pokémon with nearly the same colour share
     * one painted texture instead of each getting its own.
     */
    fun quantized() = ColourShift(
        step(hueDegrees, HUE_STEP), step(chromaScale, CHROMA_STEP), step(tintHue, TINT_HUE_STEP), step(tintChroma, TINT_CHROMA_STEP), pigment,
    )

    companion object {
        const val HUE_STEP = 4.0
        const val CHROMA_STEP = 0.05
        const val TINT_HUE_STEP = 6.0
        const val TINT_CHROMA_STEP = 3.0
        /** Species whose natural colour is in this hue range (degrees: red 0, yellow 60) are pigment-coloured. */
        const val WARM_LO = -15.0
        const val WARM_HI = 65.0
        private fun step(v: Double, s: Double) = Math.round(v / s) * s

        /**
         * The look of a Pokémon whose own species' colour is [own] and whose colour copies are [copies] (each the natural
         * colour of its origin species, turned by its delta). The copies are averaged as colour vectors, so a grey copy
         * mutes the colour and opposite colours cancel out.
         */
        fun of(own: NaturalColour, copies: List<Pair<NaturalColour, Int>>): ColourShift {
            if (copies.isEmpty()) return ColourShift(0.0, 1.0)
            var a = 0.0; var b = 0.0
            for ((c, delta) in copies) {
                val h = Math.toRadians(c.hue + delta)
                a += cos(h) * c.chroma; b += sin(h) * c.chroma
            }
            a /= copies.size; b /= copies.size
            val chroma = hypot(a, b)
            val hue = Math.toDegrees(atan2(b, a))
            if (own.chroma < 12.0) {
                // A grey species can't be "turned": tint it instead.
                return ColourShift(0.0, 1.0, hue, chroma * 0.7)
            }
            var dh = hue - own.hue
            while (dh > 180) dh -= 360
            while (dh < -180) dh += 360
            return ColourShift(dh, (chroma / own.chroma).coerceIn(0.25, 1.8), pigment = own.hue in WARM_LO..WARM_HI)
        }
    }
}

object Painter {
    private const val OUTLINE_Y = 40
    private const val OUTLINE_CHROMA = 16
    private const val WHITE_Y = 200
    private const val WHITE_CHROMA = 48
    private const val LIGHT_Y = 135           // light areas (white fur and its shading, pastel bodies) are judged as a whole
    private const val LIGHT_CHROMA = 60
    private const val LIGHT_STEP = 32         // neighbouring light pixels this close in colour belong to one area
    private const val PASTEL_CHROMA = 30      // a light area this tinted on average is a pastel body, not white
    private const val SPECK = 6               // pigment specks this small, white all round, are white
    private const val ALBINO_LO = 185         // darkest fur's shade: high, so black-bodied species (Houndoom) still read white
    private const val EYE_RING_Y = 80         // grey this dark or darker next to an eye: its outline, kept on albinos
    private const val ALBINO_LINE_Y = 150    // black lines on an albino: soft grey from here
    private const val ALBINO_HI = 248
    private const val ALBINO_HUE = 160
    private const val ALBINO_CHROMA = 26
    private const val SKIN_REL = 0.68         // darker than this relative to the coat: could be skin (a nose)
    private const val PINK_HUE = 1450         // rose: red with some blue
    private const val PINK_CHROMA = 80
    private const val PINK_LO = 150
    private const val PINK_HI = 195
    private const val LIVER_HUE = 60          // liver nose: reddish brown, redder than a chocolate coat
    private const val LIVER_CHROMA = 70
    private const val LIVER_LO = 50
    private const val LIVER_HI = 110
    private const val CAROT_CHROMA_LO = 28.0  // warm colours this dull or duller go white ...
    private const val CAROT_CHROMA_HI = 70.0  // ... this colourful or more stay
    private const val CAROT_LUMA_LO = 95.0    // warm colours this dark or darker are brown (melanin) and go ...
    private const val CAROT_LUMA_HI = 150.0   // ... this light or lighter stay
    private const val CAROT_PALER = 0.18      // kept colours get this much lighter
    private const val CAROT_SAT_LO = 0.40     // browns and tans are less saturated than ...
    private const val CAROT_SAT_HI = 0.58     // ... carotenoid yellows, oranges and reds
    private const val CAROT_CHROMA_KEEP = 0.85

    /** 1 for red, orange and yellow (pigments albinism leaves), fading to 0 towards magenta and green. */
    private fun warmHueWeight(h: Int): Double {
        val d = if (h > 768) h - 1536 else h          // -768..768, 0 = red, 256 = yellow
        return when {
            d in -40..280 -> 1.0
            d in -90 until -40 -> (d + 90) / 50.0
            d in 281..330 -> (330 - d) / 50.0
            else -> 0.0
        }
    }
    private const val RED_HUE_SPAN = 80
    private const val RED_HUE_LUMA = 120
    private const val RED_CHROMA_MIN = 120
    private const val YELLOW_HUE_BASE = 150
    private const val YELLOW_HUE_SPAN = 60
    private const val BLACK_LO = 14
    private const val BLACK_HI = 62        // the lightest fur: dark charcoal, not grey
    private const val BLACK_GAMMA = 1.35   // most fur sits near black; the lighter areas lift, so shading shows
    private const val BLACK_GHOST = 0.10   // how much of a stripe or spot still shows through black
    private const val BLACK_KEEP = 0.60    // how much of the other colour differences in the coat stay
    private const val BLACK_SURROUND = 3   // pixels around a mark to take its fur shade from
    private const val BLACK_HUE = 990      // steel blue: blue leaning slightly to cyan, never purple
    private const val BLACK_CHROMA_LO = 10 // tint in the shadows
    private const val BLACK_CHROMA_HI = 22 // tint in the highlights (the sheen)
    private const val BLACK_SUN_HUE = 70   // sunbleached black: a warm brown-black
    private const val BLACK_SUN_CHROMA = 15
    private const val BLACK_SUN_LIFT_LO = 3  // sunbleach lightens shadows a little ...
    private const val BLACK_SUN_LIFT_HI = 12 // ... and the lightest fur most
    private const val BROWN_SUN_LIFT = 28    // sunbleached brown: this much lighter
    private const val BROWN_SUN_HUE = 28     // and this much more orange (rusty)
    private const val BROWN_HUE = 105        // chocolate: orange-brown, not red (red coats sit near 0-60)
    private const val BROWN_LO = 32
    private const val BROWN_HI = 108
    private const val BROWN_CHROMA_LO = 34   // muted, like cocoa: a saturated brown reads as rust or red
    private const val BROWN_CHROMA_HI = 52

    /**
     * Paints [src] (ARGB, row-major, [width] x [height]) into a new array. [geometry] (may be null) places piebald
     * patches on the 3D body and finds the eyes; [layer] = an overlay layer (glow etc.), which gets no patches or eyes.
     * [glow]: pixels that are opaque in the species' emissive layer (they keep their colours).
     */
    fun paint(src: IntArray, width: Int, height: Int, geometry: Geometry?, look: Look, layer: Boolean = false, glow: BooleanArray? = null): IntArray {
        val out = src.copyOf()
        if (look.isPlain) return out
        if (!layer) geometry?.resolveEyes(src, width, height) { p ->
            (p ushr 24) != 0 && kind(luma((p shr 16) and 255, (p shr 8) and 255, p and 255), max3((p shr 16) and 255, (p shr 8) and 255, p and 255) - min3((p shr 16) and 255, (p shr 8) and 255, p and 255)) != KIND_WHITE
        }

        // 1. Colour genes (an albino has no pigment to colour).
        val shift = look.shift
        if (shift != null && !shift.isNone && look.coat != CoatPhenotype.ALBINO) {
            for (i in out.indices) out[i] = shiftColour(out[i], shift)
        }
        // 2. White-amount genes: pale areas spread and turn white.
        // Which pixels are pale is judged on the species' own colours; on a coat colour the lightening is applied after
        // the coat is painted, so the coat covers the whole body first (otherwise pale fur the white genes had touched
        // kept the species' colour: a brown Jigglypuff with pink blotches).
        val whiteness = if (look.white > 0) whiteness(out, look.white) else null
        if (whiteness != null && look.coat == CoatPhenotype.NORMAL) applyWhite(out, whiteness)
        val regions by lazy { Regions.of(src, width, height, if (layer) null else geometry, glow) }
        // 3. Coat colour.
        if (look.coat != CoatPhenotype.NORMAL) {
            coat(out, src, look.coat, regions, look.sun.coerceIn(0, 4) / 4.0, look.albinoKeepsYellow, look.whiteIsCoat && look.coat != CoatPhenotype.ALBINO, look.keepsDye, look.liverNose)
            if (whiteness != null) applyWhite(out, whiteness)
        }
        // 3b. Hue drift: a blue, green or purple species' main colour turns 60 degrees, its plant parts a little (accents
        // and other colours stay).
        else if (look.hueDrift != 0 && !look.keepsDye && !layer && geometry != null && regions.cool) {
            val rgb = IntArray(3)
            for (i in out.indices) {
                val turn = when (regions.kinds[i]) { KIND_PIGMENT -> HUE_SHIFT; KIND_PLANT -> PLANT_DRIFT; else -> continue }
                val p = out[i]; val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
                val c = max3(r, g, b) - min3(r, g, b)
                if (c < 8) continue
                fromLumaHueChroma(luma(r, g, b), hue(r, g, b) + look.hueDrift.coerceIn(-1, 1) * turn, c, rgb)
                out[i] = argb(p ushr 24, rgb)
            }
        }
        // 3c. Shade genes: the fur (not white, eyes, outlines or parts that aren't fur) a step lighter or darker each.
        if (look.shade != 0 && look.coat != CoatPhenotype.ALBINO) shade(out, regions, look.shade.coerceIn(-4, 4))
        // 4. Piebald patches, laid out on the 3D body.
        if (!layer && look.piebald > 0 && geometry != null) piebald(out, src, regions, width, height, geometry, look.piebald, look.piebaldSeed)
        // 5. Eyes: the blue-eye gene makes them blue on any coat; otherwise albino eyes are red, or pale blue for cats
        // and dogs.
        if (!layer && geometry != null) {
            if (look.blueEyes) eyes(src, out, width, height, geometry, EyeColour.BLUE, regions)
            else if (look.coat == CoatPhenotype.ALBINO) eyes(src, out, width, height, geometry, if (look.albinoBlueEyes) EyeColour.PALE_BLUE else EyeColour.RED, regions)
        }
        return out
    }

    /** An opaque RGB swatch for a colour (hue in degrees, chroma 0..255), for the Genes tab. */
    fun swatch(hueDegrees: Double, chroma: Double, luma: Int = 150): Int {
        val out = IntArray(3)
        fromLumaHueChroma(luma, (hueDegrees * 1536 / 360).roundToInt(), chroma.roundToInt(), out)
        return argb(255, out)
    }

    /** The natural colour of a texture: the average of its colourful pixels as colour vectors. */
    fun naturalColour(src: IntArray): NaturalColour {
        var a = 0.0; var b = 0.0; var n = 0.0
        for (p in src) {
            if ((p ushr 24) < 128) continue
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val bl = p and 255
            val y = luma(r, g, bl); val c = max3(r, g, bl) - min3(r, g, bl)
            if (y < OUTLINE_Y || c < 20) { n += 1.0; continue }
            val h = Math.toRadians(hue(r, g, bl) * 360.0 / 1536.0)
            a += cos(h) * c; b += sin(h) * c; n += 1.0
        }
        if (n == 0.0) return NaturalColour(0.0, 0.0)
        a /= n; b /= n
        // Use the dominant direction but the typical colourfulness of coloured pixels.
        return NaturalColour(Math.toDegrees(atan2(b, a)), hypot(a, b).coerceAtMost(255.0) * 1.6)
    }

    // ---------------------------------------------------------------------------------------------------------------

    private fun shiftColour(p: Int, s: ColourShift): Int {
        val alpha = p ushr 24
        if (alpha == 0) return p
        val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
        val y = luma(r, g, b); val c = max3(r, g, b) - min3(r, g, b)
        if (y < OUTLINE_Y) return p
        val out = IntArray(3)
        if (s.tintChroma >= 1.0) {
            if (y >= WHITE_Y && c < WHITE_CHROMA / 2) return p
            fromLumaHueChroma(y, (s.tintHue * 1536 / 360).roundToInt(), (c + s.tintChroma).roundToInt(), out)
            return argb(alpha, out)
        }
        if (c < 10) return p
        val h = hue(r, g, b)
        fromLumaHueChroma(y, h + (s.hueDegrees * 1536 / 360).roundToInt(), (c * s.chromaScale).roundToInt(), out)
        if (s.pigment) {
            // Warm pixels move along the pigment path; other colours on a warm species (gems, markings) turn as usual.
            val w = warmHueWeight(h)
            if (w > 0.0) {
                val k = (s.hueDegrees / PIGMENT_RANGE).coerceIn(-1.0, 1.0)
                val hs = if (h > 768) h - 1536 else h
                var nh = hs + (s.hueDegrees * PIGMENT_HUE * 1536 / 360).roundToInt()
                // Stay between deep red and gold (a pixel already past the end isn't pulled back).
                nh = if (k > 0) minOf(nh, maxOf(hs, PIGMENT_HUE_HI)) else maxOf(nh, minOf(hs, PIGMENT_HUE_LO))
                val ny = if (k > 0) y + (255 - y) * PIGMENT_LIGHTEN * k else y * (1 + PIGMENT_DARKEN * k)
                val nc = c * s.chromaScale * (if (k > 0) 1 - PIGMENT_PALER * k else 1 - PIGMENT_RICHER * k)
                val pig = IntArray(3)
                fromLumaHueChroma(ny.roundToInt(), Math.floorMod(nh, 1536), nc.roundToInt(), pig)
                for (j in 0..2) out[j] = lerp(out[j].coerceIn(0, 255), pig[j], w)
            }
        }
        // Pale fur (Eevee's ruff, cream bellies) is nearly the same whatever the body colour: it shifts much less.
        val pale = smoothstep(PALE_Y_LO, PALE_Y_HI, y.toDouble()) * (1 - smoothstep(PALE_CHROMA_LO, PALE_CHROMA_HI, c.toDouble()))
        val amount = 1 - PALE_KEEP * pale
        if (amount < 1.0) for (j in 0..2) out[j] = lerp(intArrayOf(r, g, b)[j], out[j].coerceIn(0, 255), amount)
        return argb(alpha, out)
    }

    /** The shade genes: each step lightens (towards cream) or darkens (richer, deeper) the fur a little. */
    private fun shade(px: IntArray, regions: Regions, step: Int) {
        val out = IntArray(3)
        for (i in px.indices) {
            val p = px[i]; val alpha = p ushr 24
            if (alpha == 0 || regions.kinds[i] != KIND_PIGMENT || regions.nose[i]) continue
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
            val y = luma(r, g, b); val c = max3(r, g, b) - min3(r, g, b)
            val ny = if (step > 0) y + (255 - y) * SHADE_LIGHTEN * step else y * (1 + SHADE_DARKEN * step)
            val nc = c * (if (step > 0) 1 - SHADE_PALER * step else 1 - SHADE_RICHER * step)
            // Warm fur also moves a little along the pigment path: lighter is more golden, darker redder.
            val h = hue(r, g, b)
            fromLumaHueChroma(ny.roundToInt(), Math.floorMod(h + (warmHueWeight(h) * SHADE_HUE * step).roundToInt(), 1536), nc.roundToInt(), out)
            px[i] = argb(alpha, out)
        }
    }

    private const val PIGMENT_RANGE = 50.0      // a shift this big (degrees) goes all the way along the pigment path
    private const val PIGMENT_HUE = 0.6         // the hue moves this much of the shift
    private const val PIGMENT_HUE_LO = 30       // chestnut red, about 7 degrees (1536 scale: 256 = 60 degrees)
    private const val PIGMENT_HUE_HI = 180      // gold, about 42 degrees (pure yellow at mid lightness reads olive)
    private const val PIGMENT_LIGHTEN = 0.50    // at full shift towards yellow: this much of the way to white
    private const val PIGMENT_DARKEN = 0.38     // at full shift towards red: this much darker
    private const val PIGMENT_PALER = 0.25
    private const val PIGMENT_RICHER = 0.0
    private const val PALE_Y_LO = 120.0
    private const val PALE_Y_HI = 190.0
    private const val PALE_CHROMA_LO = 45.0
    private const val PALE_CHROMA_HI = 110.0
    private const val PALE_KEEP = 0.85          // pale fur keeps this much of its own colour
    private const val SHADE_LIGHTEN = 0.08      // per step: this much of the way to white
    private const val SHADE_DARKEN = 0.07       // per step: this much darker
    private const val SHADE_PALER = 0.04
    private const val SHADE_RICHER = 0.03
    private const val SHADE_HUE = 7             // per step, on warm fur (1536 scale)

    /** How much the white genes lighten each pixel (0 = not at all) and towards which white, from its own colour. */
    private class Whiteness(val t: DoubleArray, val target: IntArray)

    private fun whiteness(px: IntArray, level: Int): Whiteness {
        val threshold = 200 - level * 12           // more white genes = more of the body counts as "pale"
        val strength = 0.35 + level * 0.08
        val out = Whiteness(DoubleArray(px.size), IntArray(px.size))
        for (i in px.indices) {
            val p = px[i]; val alpha = p ushr 24
            if (alpha == 0) continue
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
            val y = luma(r, g, b)
            if (y < threshold) continue
            val t = (strength * ((y - threshold).toDouble() / (255 - threshold).coerceAtLeast(1)).coerceIn(0.3, 1.0)).coerceAtMost(1.0)
            out.t[i] = t
            out.target[i] = 235 + (y - 200) / 8
        }
        return out
    }

    /** The white genes: pale areas spread and turn white. */
    private fun applyWhite(px: IntArray, w: Whiteness) {
        for (i in px.indices) {
            val t = w.t[i]; if (t <= 0.0) continue
            val p = px[i]; val alpha = p ushr 24
            if (alpha == 0) continue
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
            val target = w.target[i]
            px[i] = argb(alpha, intArrayOf(lerp(r, target, t), lerp(g, target, t), lerp(b, target - 4, t)))
        }
    }

    private fun coat(px: IntArray, src: IntArray, coat: CoatPhenotype, regions: Regions, sun: Double = 0.0, keepsYellow: Boolean = false, whiteIsCoat: Boolean = false, keepsDye: Boolean = false, liverNose: Boolean = false) {
        // What a pixel is: a pixel the earlier steps turned white stays white; otherwise its kind on the original texture
        // (decided per light area, so pastel bodies are coat and white fur with shading stays white as a whole).
        // When white fur is the coat (Furfrou), white counts as the lightest pigment, so it joins the coat's shading ramp
        // (eye whites stay: they are eyes).
        fun kindAt(i: Int): Int {
            val p = px[i]; val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
            var base = regions.kinds[i]
            // Dyed species (Furfrou's trims): colourful pixels are dye and stay; everything else is plain fur or skin.
            if (keepsDye && (base == KIND_PIGMENT || base == KIND_SECOND || base == KIND_ACCENT || base == KIND_PLANT)) {
                val o = src[i]; val orr = (o shr 16) and 255; val og = (o shr 8) and 255; val ob = o and 255
                base = if (max3(orr, og, ob) - min3(orr, og, ob) >= DYE_CHROMA && luma(orr, og, ob) >= DYE_MIN_Y) KIND_KEEP else KIND_PIGMENT
            }
            // Earlier changes (a colour shift lightening a gold Eevee) don't make fur white: it is still coat. The white
            // genes come after the coat (see paint).
            val white = base == KIND_WHITE
            if (whiteIsCoat && (white || base == KIND_WHITE) && base != KIND_EYE && base != KIND_KEEP) return KIND_PIGMENT
            return if (white) KIND_WHITE else base
        }
        // The pigment luma range across the whole texture, so the shading ramp survives on dark and light species.
        var lo = 255; var hi = 0
        for (i in px.indices) {
            val p = px[i]
            if ((p ushr 24) == 0 || kindAt(i) != KIND_PIGMENT) continue
            val y = luma((p shr 16) and 255, (p shr 8) and 255, p and 255)
            if (y < lo) lo = y; if (y > hi) hi = y
        }
        val span = if (hi > lo) hi - lo else 0
        val blackT = if (coat == CoatPhenotype.BLACK) blackRamp(px, regions, ::kindAt, lo, span) else null
        val out = IntArray(3)
        for (i in px.indices) {
            val p = px[i]; val alpha = p ushr 24
            if (alpha == 0) continue
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
            val y = luma(r, g, b); val c = max3(r, g, b) - min3(r, g, b)
            val k = kindAt(i)
            // Eyes keep their colour (albino eyes are done later), and so do parts that aren't fur or skin (flames, orbs).
            if (k == KIND_WHITE || k == KIND_EYE || k == KIND_KEEP || k == KIND_SECOND) continue
            if (k == KIND_PLANT) { px[i] = plantTint(p, coat); continue }
            if (k == KIND_ACCENT) {
                // Albinos that keep carotenoids keep a warm accent as it is.
                if (coat == CoatPhenotype.ALBINO && keepsYellow && warmHueWeight(hue(r, g, b)) > 0.5) continue
                val (ah, ac) = ACCENT_COLOURS[coat] ?: continue
                val lift = if (coat == CoatPhenotype.ALBINO) 0.45 else 0.25
                fromLumaHueChroma(lerp(maxOf(y, ACCENT_MIN_Y), 235, lift), ah, ac, out)
                px[i] = argb(alpha, out)
                continue
            }
            if (liverNose && regions.nose[i] && (coat == CoatPhenotype.RED || coat == CoatPhenotype.YELLOW)) {
                // Liver: a warm reddish brown, keeping the nose's own shading.
                val tn = ((y - regions.noseLo).toDouble() / (regions.noseHi - regions.noseLo).coerceAtLeast(1)).coerceIn(0.0, 1.0)
                fromLumaHueChroma(LIVER_LO + (tn * (LIVER_HI - LIVER_LO)).roundToInt(), LIVER_HUE, LIVER_CHROMA, out)
                px[i] = argb(alpha, out)
                continue
            }
            val t =if (span > 0) (if (k == KIND_PIGMENT) ((y - lo) * 255) / span else 0) else y
            when (coat) {
                CoatPhenotype.ALBINO -> {
                    // The dark ring around an eye stays (black or dark grey): without it the eye loses its shape.
                    if (y < EYE_RING_Y && c < OUTLINE_CHROMA && regions.touchesEye(i)) continue
                    if (k == KIND_OUTLINE) {
                        // An albino has no melanin anywhere, so black lines and thin black markings (Houndoom's rib
                        // stripes) can't stay black: they become a soft warm grey that still shows the shape.
                        fromLumaHueChroma(ALBINO_LINE_Y + y / 2, ALBINO_HUE, ALBINO_CHROMA, out)
                        px[i] = argb(alpha, out)
                        continue
                    }
                    if (regions.nose[i]) {
                        // The nose is bare skin: pink, keeping its shading.
                        val tn = ((y - regions.noseLo).toDouble() / (regions.noseHi - regions.noseLo).coerceAtLeast(1)).coerceIn(0.0, 1.0)
                        fromLumaHueChroma(PINK_LO + (tn * (PINK_HI - PINK_LO)).roundToInt(), PINK_HUE, PINK_CHROMA, out)
                    } else {
                        fromLumaHueChroma(ALBINO_LO + (t * (ALBINO_HI - ALBINO_LO)) / 255, ALBINO_HUE, ALBINO_CHROMA, out)
                        val rgb = intArrayOf(r, g, b)
                        for (j in 0..2) { val d = rgb[j] - y; out[j] += if (d >= 0) d shr 3 else -((-d) shr 3) }
                        // Reptiles, amphibians, fish, birds and insects keep their yellow, orange and red pigments
                        // (only melanin goes): bright warm colours stay, a little paler. Browns are melanin, so dark
                        // and dull warm colours still go white.
                        if (keepsYellow) {
                            val h = hue(r, g, b)
                            // Saturation (colour relative to brightness) tells carotenoid orange from melanin brown.
                            val sat = c.toDouble() / max3(r, g, b).coerceAtLeast(1)
                            val w = warmHueWeight(h) * smoothstep(CAROT_CHROMA_LO, CAROT_CHROMA_HI, c.toDouble()) * smoothstep(CAROT_SAT_LO, CAROT_SAT_HI, sat) *
                                smoothstep(CAROT_LUMA_LO, CAROT_LUMA_HI, y.toDouble())
                            if (w > 0.0) {
                                val kept = IntArray(3)
                                fromLumaHueChroma(lerp(y, 255, CAROT_PALER), h, (c * CAROT_CHROMA_KEEP).roundToInt(), kept)
                                for (j in 0..2) out[j] = lerp(out[j].coerceIn(0, 255), kept[j], w)
                            }
                        }
                    }
                }
                CoatPhenotype.RED -> {
                    // Red and yellow only swap the fur's pigment: the nose (like the eyes) keeps its dark eumelanin.
                    if (k == KIND_OUTLINE || regions.nose[i]) continue
                    // White fur that is the coat would only turn pastel at its own brightness: cap it to a full red.
                    val ry = if (whiteIsCoat) minOf(y, RED_COAT_MAX_Y) else y
                    fromLumaHueChroma(ry, (hue(r, g, b) * RED_HUE_SPAN) / 1536 + (ry * RED_HUE_LUMA) / 255, maxOf(c, RED_CHROMA_MIN), out)
                }
                CoatPhenotype.YELLOW -> {
                    if (k == KIND_OUTLINE || regions.nose[i]) continue
                    // Pale phaeomelanin: cream to golden, lighter than red.
                    val ly = 120 + (t * 125) / 255
                    fromLumaHueChroma(ly, YELLOW_HUE_BASE + (hue(r, g, b) * YELLOW_HUE_SPAN) / 1536 + (t * 40) / 255, maxOf(c * 2 / 3, 70), out)
                }
                CoatPhenotype.BLACK -> {
                    if (k == KIND_OUTLINE) fromLumaHueChroma(y / 3, BLACK_HUE, BLACK_CHROMA_LO, out)
                    else {
                        // Black is painted with a tint, never neutral grey: cool blue-black, with more blue in the
                        // highlights for a sheen. A sunbleached coat turns a warm brown-black, lightest where the
                        // fur is lightest (the sun bleaches the tips and tops most).
                        val s = Math.pow(blackT!![i] / 255.0, BLACK_GAMMA)
                        val ly = BLACK_LO + (s * (BLACK_HI - BLACK_LO)).roundToInt()
                        fromLumaHueChroma(ly, BLACK_HUE, (BLACK_CHROMA_LO + s * (BLACK_CHROMA_HI - BLACK_CHROMA_LO)).roundToInt(), out)
                        if (sun > 0) {
                            val warm = IntArray(3)
                            fromLumaHueChroma(ly + (sun * (BLACK_SUN_LIFT_LO + s * (BLACK_SUN_LIFT_HI - BLACK_SUN_LIFT_LO))).roundToInt(),
                                BLACK_SUN_HUE, (BLACK_SUN_CHROMA * (0.6 + 0.4 * s)).roundToInt(), warm)
                            for (j in 0..2) out[j] = lerp(out[j], warm[j], sun)
                        }
                    }
                }
                CoatPhenotype.BROWN -> {
                    if (k == KIND_OUTLINE) continue
                    // Brown eumelanin: chocolate, a warm dark ramp. Sunbleached: lighter and more rusty.
                    fromLumaHueChroma(BROWN_LO + (t * (BROWN_HI - BROWN_LO)) / 255 + (sun * BROWN_SUN_LIFT).roundToInt(),
                        BROWN_HUE + (sun * BROWN_SUN_HUE).roundToInt(),
                        BROWN_CHROMA_LO + (t * (BROWN_CHROMA_HI - BROWN_CHROMA_LO)) / 255 + (sun * 30).roundToInt(), out)
                }
                CoatPhenotype.NORMAL -> return
            }
            px[i] = argb(alpha, out)
        }
    }

    /**
     * The shade (0..255 on the coat's ramp) each pixel gets in a black coat. Black hides coat patterns, as it does in
     * real animals: a stripe or spot takes the shade of the fur around it and keeps only a faint ghost of itself.
     * Other colour differences in the coat (light markings the pattern check misses) are squeezed together too, while
     * the model's own light-to-dark shading stays.
     */
    private fun blackRamp(px: IntArray, regions: Regions, kindAt: (Int) -> Int, lo: Int, span: Int): IntArray {
        val n = px.size
        val t = IntArray(n) { i ->
            val p = px[i]
            if (span > 0) (((luma((p shr 16) and 255, (p shr 8) and 255, p and 255) - lo) * 255) / span).coerceIn(0, 255) else 128
        }
        // The coat's typical shade, from fur that isn't a pattern.
        val hist = IntArray(256); var count = 0
        for (i in 0 until n) if (px[i] ushr 24 != 0 && kindAt(i) == KIND_PIGMENT && !regions.pattern[i]) { hist[t[i]]++; count++ }
        var typical = 128
        if (count > 0) { var seen = 0; for (v in 0 until 256) { seen += hist[v]; if (seen * 2 >= count) { typical = v; break } } }

        val w = textureWidthOf(n, regions)
        val out = IntArray(n)
        for (i in 0 until n) {
            if (px[i] ushr 24 == 0 || kindAt(i) != KIND_PIGMENT) { out[i] = t[i]; continue }
            out[i] = if (regions.pattern[i]) {
                // The fur around the mark: non-pattern pigment within a few pixels, or the coat's typical shade.
                var sum = 0; var k = 0
                val x = i % w; val y = i / w; val h = n / w
                for (dy in -BLACK_SURROUND..BLACK_SURROUND) for (dx in -BLACK_SURROUND..BLACK_SURROUND) {
                    val xx = x + dx; val yy = y + dy
                    if (xx !in 0 until w || yy !in 0 until h) continue
                    val j = yy * w + xx
                    if (px[j] ushr 24 != 0 && kindAt(j) == KIND_PIGMENT && !regions.pattern[j]) { sum += t[j]; k++ }
                }
                val around = if (k > 0) sum / k else typical
                lerp(around, t[i], BLACK_GHOST)
            } else lerp(typical, t[i], BLACK_KEEP)
        }
        // Spread the shades over the whole black ramp, mostly by rank (histogram equalisation), partly linearly: otherwise
        // a few light pixels elsewhere on the texture push a dark body (Gloom) to the very bottom and its shading is lost.
        val shades = IntArray(256); var m = 0
        for (i in 0 until n) if (px[i] ushr 24 != 0 && kindAt(i) == KIND_PIGMENT) { shades[out[i]]++; m++ }
        if (m >= 20) {
            val rank = IntArray(256); var below = 0
            for (v in 0 until 256) { rank[v] = ((below + shades[v] / 2.0) * 255 / m).roundToInt(); below += shades[v] }
            fun pct(q: Double): Int { var seen = 0; for (v in 0 until 256) { seen += shades[v]; if (seen >= m * q) return v }; return 255 }
            val a = pct(0.03); val b = pct(0.97)
            if (b - a >= 4) for (i in 0 until n) if (px[i] ushr 24 != 0 && kindAt(i) == KIND_PIGMENT) {
                val linear = ((out[i] - a) * 255 / (b - a)).coerceIn(0, 255)
                out[i] = (rank[out[i]] * 3 + linear) / 4
            }
        }
        return out
    }

    private fun textureWidthOf(n: Int, regions: Regions) = regions.width.takeIf { it > 0 } ?: n

    /**
     * White patches. Shading, outlines and dark features are judged on the [original] texture, so a black or albino
     * coat painted first doesn't flatten the whites or leave dark specks in them.
     */
    private fun piebald(px: IntArray, original: IntArray, regions: Regions, width: Int, height: Int, geo: Geometry, copies: Int, seed: Long) {
        val sx = width.toDouble() / geo.textureWidth
        val sy = height.toDouble() / geo.textureHeight
        val threshold = if (copies >= 2) 0.42 else 0.58   // noise values above this turn white
        val freq = 0.16
        val body = bodyLuma(original)
        val (lo, hi) = shadeRange(original)
        for (f in geo.faces) {
            if (f.isEye) continue
            val x0 = floor(f.u * sx).toInt(); val y0 = floor(f.v * sy).toInt()
            val x1 = kotlin.math.ceil((f.u + f.w) * sx).toInt(); val y1 = kotlin.math.ceil((f.v + f.h) * sy).toInt()
            for (ty in y0 until y1) for (tx in x0 until x1) {
                if (tx !in 0 until width || ty !in 0 until height) continue
                val s = ((tx + 0.5) / sx - f.u) / f.w
                val t = ((ty + 0.5) / sy - f.v) / f.h
                val x = f.p0[0] + s * f.ds[0] + t * f.dt[0]
                val y = f.p0[1] + s * f.ds[1] + t * f.dt[1]
                val z = f.p0[2] + s * f.ds[2] + t * f.dt[2]
                val n = 0.65 * noise(x * freq, y * freq, z * freq, seed) + 0.35 * noise(x * freq * 2.3, y * freq * 2.3, z * freq * 2.3, seed + 17)
                if (n < threshold) continue
                val i = ty * width + tx
                val p = px[i]; val alpha = p ushr 24
                if (alpha == 0) continue
                val o = original[i]
                val yo = luma((o shr 16) and 255, (o shr 8) and 255, o and 255)
                if (regions.kinds[i] == KIND_OUTLINE || regions.kinds[i] == KIND_EYE || regions.kinds[i] == KIND_KEEP) continue
                val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
                val white = piebaldWhite(r, g, b, yo, body, lo, hi, regions.pattern[i])
                // The patch edge: a short soft ring where the white only partly covers, instead of a hard paint line.
                val edge = ((n - threshold) / PIE_EDGE).coerceIn(0.0, 1.0)
                val k = 0.55 + 0.45 * edge
                px[i] = argb(alpha, intArrayOf(lerp(r, white[0], k), lerp(g, white[1], k), lerp(b, white[2], k)))
            }
        }
    }

    /** The 5th and 95th percentile luma of the texture's fur (not outlines or whites), for the shading ramp. */
    private fun shadeRange(px: IntArray): Pair<Int, Int> {
        val hist = IntArray(256); var n = 0
        for (p in px) {
            if (p ushr 24 == 0) continue
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
            val y = luma(r, g, b)
            if (kind(y, max3(r, g, b) - min3(r, g, b)) != KIND_PIGMENT) continue
            hist[y]++; n++
        }
        if (n < 20) return 60 to 200
        fun pct(q: Double): Int { var seen = 0; for (y in 0 until 256) { seen += hist[y]; if (seen >= n * q) return y }; return 255 }
        val lo = pct(0.05); val hi = pct(0.95)
        return if (hi - lo < 12) (lo - 6) to (hi + 6) else lo to hi
    }

    /**
     * The white a piebald patch gives one pixel ([y] = its original luma). The fur's whole shading range is spread
     * over the whites, so each pixel's detail survives even on a dark or flat coat. Features clearly darker than the
     * body (noses, inner ears, markings) only lighten partway and keep their hue, so they stay recognisable.
     */
    private fun piebaldWhite(r: Int, g: Int, b: Int, y: Int, body: Int, lo: Int, hi: Int, isPattern: Boolean): IntArray {
        val t = ((y - lo).toDouble() / (hi - lo)).coerceIn(0.0, 1.0)
        val v = (PIE_WHITE_LO + t * (PIE_WHITE_HI - PIE_WHITE_LO)).roundToInt()
        val white = intArrayOf(v, v, (v - 4).coerceAtLeast(0))
        if (isPattern) return white   // stripes and spots are coat: a white patch covers them
        val rel = y.toDouble() / body.coerceAtLeast(1)
        val k = smoothstep(PIE_FEATURE_LO, PIE_FEATURE_HI, rel)   // 0 = dark feature, 1 = ordinary fur
        if (k >= 1.0) return white
        // A dark feature: lighten it towards a pale tint of itself, never to white, keeping it darker than the fur.
        val lift = 0.35 + 0.65 * k
        val tint = intArrayOf(lerp(r, 255, 0.45), lerp(g, 255, 0.45), lerp(b, 255, 0.45))
        return intArrayOf(lerp(r, lerp(tint[0], white[0], k), lift), lerp(g, lerp(tint[1], white[1], k), lift), lerp(b, lerp(tint[2], white[2], k), lift))
    }

    /** The body's main shade: the median luma of opaque pixels that are neither outline nor already white. */
    private fun bodyLuma(px: IntArray): Int {
        val hist = IntArray(256); var n = 0
        for (p in px) {
            if (p ushr 24 == 0) continue
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
            val y = luma(r, g, b); val c = max3(r, g, b) - min3(r, g, b)
            if (y < OUTLINE_Y || kind(y, c) == KIND_WHITE) continue
            hist[y]++; n++
        }
        if (n == 0) return 160
        var seen = 0
        for (y in 0 until 256) { seen += hist[y]; if (seen * 2 >= n) return y }
        return 160
    }

    private fun smoothstep(lo: Double, hi: Double, x: Double): Double {
        val t = ((x - lo) / (hi - lo)).coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }

    private const val PIE_FEATURE_LO = 0.45   // this dark relative to the body or darker: barely lightened
    private const val PIE_FEATURE_HI = 0.80   // this light or lighter: full white
    private const val PIE_WHITE_LO = 192      // whites span this range, darkest fur to lightest
    private const val PIE_WHITE_HI = 250
    private const val PIE_EDGE = 0.035        // noise width of the soft ring at a patch edge
    private const val RED_COAT_MAX_Y = 130    // red on white-is-coat fur (Furfrou): no lighter than this
    private const val ALBINO_BLUE_HUE = 970   // pale sky blue (same hue scale as the steel-blue black tint, 990)
    private const val ALBINO_BLUE_CHROMA = 110
    private const val GENE_BLUE_HUE = 990     // blue-eye gene: a clear mid blue
    private const val GENE_BLUE_CHROMA = 150

    private enum class EyeColour { RED, PALE_BLUE, BLUE }

    /** Recolours the eyes' pupils and irises (eye whites and highlights stay), keeping their shading. */
    private fun eyes(original: IntArray, px: IntArray, width: Int, height: Int, geo: Geometry, colour: EyeColour, regions: Regions) {
        val sx = width.toDouble() / geo.textureWidth
        val sy = height.toDouble() / geo.textureHeight
        val out = IntArray(3)
        for (f in geo.faces) {
            if (!f.isEye || f.isEyeHighlight) continue
            val x0 = floor(f.u * sx).toInt(); val y0 = floor(f.v * sy).toInt()
            val x1 = kotlin.math.ceil((f.u + f.w) * sx).toInt(); val y1 = kotlin.math.ceil((f.v + f.h) * sy).toInt()
            for (ty in y0 until y1) for (tx in x0 until x1) {
                if (tx !in 0 until width || ty !in 0 until height) continue
                val i = ty * width + tx
                val p = original[i]; val alpha = p ushr 24
                if (alpha == 0) continue
                val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
                val y = luma(r, g, b); val c = max3(r, g, b) - min3(r, g, b)
                if (kind(y, c) == KIND_WHITE) continue   // eye whites and highlights stay
                if (geo.bodyColouredEyes && regions.kinds[i] != KIND_EYE) continue   // body skin on an eye bone
                when (colour) {
                    // Albino: darker pixels deep red, lighter ones pink-red.
                    EyeColour.RED -> fromLumaHueChroma((60 + y * 3 / 4).coerceAtMost(170), 1530, 200, out)
                    // Blue-eyed albinos (cats, dogs): a pale icy blue.
                    EyeColour.PALE_BLUE -> fromLumaHueChroma((85 + y * 3 / 4).coerceAtMost(200), ALBINO_BLUE_HUE, ALBINO_BLUE_CHROMA, out)
                    // The blue-eye gene: a deeper, richer blue, so even all-black pixel eyes read as blue.
                    EyeColour.BLUE -> fromLumaHueChroma((45 + y * 3 / 4).coerceAtMost(175), GENE_BLUE_HUE, GENE_BLUE_CHROMA, out)
                }
                px[i] = argb(alpha, out)
            }
        }
    }

    // --------------------------------------------------------------------------------------------------------------
    // colour maths (from genetics_palette.c)
    // --------------------------------------------------------------------------------------------------------------

    private const val KIND_OUTLINE = 0
    private const val KIND_WHITE = 1
    private const val KIND_PIGMENT = 2
    private const val KIND_EYE = 3
    private const val KIND_NONE = 4
    private const val KIND_KEEP = 5       // not fur or skin: flames, glowing orbs, gems, cheek sacs, hats
    private const val DARK_BODY_Y = 70    // a body whose median luma is below this is dark (Umbreon): solid dark patches are fur
    private const val GLOW_MATCH_CHROMA = 40  // glowing colours this vivid mark the same part elsewhere on the texture
    private const val KIND_SECOND = 6     // a cool species' other colours (Tentacruel's tentacles): coats leave them
    private const val KIND_ACCENT = 7     // small vivid parts in another hue: coats give them an accent colour
    private const val KIND_PLANT = 8      // leaves, bulbs, petals, mushrooms: each coat tints them a little (see [plantTint])
    private const val PLANT_DRIFT = 107       // the hue-drift genes turn plant parts 25 degrees (the body 60)
    private const val GREEN_LO = 320          // 75 degrees ...
    private const val GREEN_HI = 704          // ... to 165: leaf green

    /**
     * A plant part on a coat: the same plant, a natural-looking variant of it, like leaf colour varieties. Albino pale
     * and washed out; black darker and bluer; brown an autumn olive; red warmer (green to yellow-green, red petals to
     * rose); yellow a lighter yellow-green.
     */
    private fun plantTint(p: Int, coat: CoatPhenotype): Int {
        val alpha = p ushr 24
        val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
        val y = luma(r, g, b); val c = max3(r, g, b) - min3(r, g, b); val h = hue(r, g, b)
        if (y < OUTLINE_Y && c < OUTLINE_CHROMA) return p
        // hue turn (1536 = 360 degrees), chroma scale, luma
        val (dh, cs, ly) = when (coat) {
            CoatPhenotype.ALBINO -> Triple(40, 0.45, lerp(y, 240, 0.40))
            CoatPhenotype.BLACK -> Triple(90, 0.85, (y * 0.68).roundToInt())
            CoatPhenotype.BROWN -> Triple(-150, 0.70, (y * 0.88).roundToInt())
            CoatPhenotype.RED -> Triple(-190, 1.05, y)
            CoatPhenotype.YELLOW -> Triple(-90, 0.90, lerp(y, 255, 0.15))
            CoatPhenotype.NORMAL -> return p
        }
        val out = IntArray(3)
        fromLumaHueChroma(ly, h + dh, (c * cs).roundToInt(), out)
        return argb(alpha, out)
    }

    private const val HUE_BINS = 36
    private const val MAIN_WINDOW_BINS = 3      // +-30 degrees
    private const val MAIN_CHROMA = 40          // colourful enough to count towards the main hue
    private const val MAIN_SPAN = 213           // within 50 degrees of the main hue: main colour (1536 = 360 degrees)
    private const val COOL_LO = 320             // 75 degrees: green ...
    private const val COOL_HI = 1365            // ... to 320 degrees: purple and violet
    private const val ACCENT_HUE = 256          // 60 degrees or more from the main hue
    private const val ACCENT_CHROMA = 55        // accent seeds on cool species
    private const val ACCENT_CHROMA_WARM = 75   // and on others, where only really vivid parts count
    private const val ACCENT_GROW_CHROMA = 25   // an accent's own shading
    private const val ACCENT_MAX_SHARE = 30     // accents are at most this % of the body: more is a second body colour
    private const val GREY_CHROMA = 16          // greyer than this has no reliable hue
    private const val SECOND_MIN = 8            // other-coloured areas at least this big stay (smaller ones are shading)
    private const val HUE_SHIFT = 256           // the hue-drift genes turn the main colour 60 degrees
    private const val ACCENT_MIN_Y = 70         // accents are lifted at least this light, so they read on dark coats
    private const val DYE_CHROMA = 40           // dyed species: this colourful is dye ...
    private const val DYE_MIN_Y = 45            // ... unless darker than this (dark skin)

    /** Each coat's accent colour (hue on the 0..1535 scale, chroma): picked to stand out against that coat. */
    private val ACCENT_COLOURS = mapOf(
        CoatPhenotype.ALBINO to (1450 to 110),   // rose pink
        CoatPhenotype.BLACK to (190 to 190),     // gold
        CoatPhenotype.BROWN to (740 to 140),     // turquoise
        CoatPhenotype.RED to (830 to 150),       // sky cyan
        CoatPhenotype.YELLOW to (1160 to 150),   // violet
    )

    /** Words in a bone name that mark a part that isn't fur or skin, so coat colours and piebald leave it alone. */
    private val NON_FUR_WORDS = setOf(
        "fire", "flame", "flames", "ember", "glow", "light", "lit", "unlit", "on", "off", "orb", "orbs", "gem", "gems",
        "jewel", "crystal", "spark", "sparks", "sparkles", "candle", "cheek", "cheeks", "hat", "captain", "brim", "bulb",
    )
    private val FUR_WORDS = setOf("fluff", "fur", "tuft", "hair")
    private val GEM_WORDS = setOf("gem", "gems", "jewel", "jewels")
    /** Bone words for plant parts. Vines are handled apart: on Bulbasaur's line they can be the body's own skin. */
    private val PLANT_WORDS = setOf(
        "bulb", "leaf", "leaves", "foliage", "flower", "flowers", "petal", "petals", "plant", "bush", "tree", "twig",
        "bud", "bloom", "blossom", "berry", "berries", "mushroom", "mushrooms", "moss", "fern", "sprout", "frond", "fronds",
    )

    fun isNonFurBone(name: String): Boolean {
        val words = name.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
        return words.none { it in FUR_WORDS } && words.any { it in NON_FUR_WORDS }
    }

    /**
     * What each pixel of the original texture is, worked out once per paint:
     * - [kinds]: outline, white, pigment or eye. Big dark areas (Furfrou's body) are pigment, not outline: only thin
     *   dark lines and small dark specks count as outlines.
     * - [pattern]: dark markings that are part of the coat (stripes, spots): long and thin, or repeated around the
     *   body in the same colour. They are never skin.
     * - [nose]: bare skin an albino shows pink. Only one compact dark blob on a nose, snout or muzzle bone (or the
     *   head, when the model has none of those) that isn't a pattern.
     */
    class Regions(val width: Int, val kinds: IntArray, val pattern: BooleanArray, val nose: BooleanArray, val noseLo: Int, val noseHi: Int, val cool: Boolean = false) {
        /** Whether any of the 8 pixels around [i] is an eye pixel. */
        fun touchesEye(i: Int): Boolean {
            val h = kinds.size / width; val x = i % width; val y = i / width
            for (dy in -1..1) for (dx in -1..1) {
                val nx = x + dx; val ny = y + dy
                if ((dx != 0 || dy != 0) && nx in 0 until width && ny in 0 until h && kinds[ny * width + nx] == KIND_EYE) return true
            }
            return false
        }

        companion object {
            fun of(src: IntArray, w: Int, h: Int, geo: Geometry?, glow: BooleanArray? = null): Regions {
                val n = src.size
                val lum = IntArray(n); val kinds = IntArray(n)
                var opaque = 0
                for (i in 0 until n) {
                    val p = src[i]
                    if (p ushr 24 == 0) { kinds[i] = KIND_NONE; continue }
                    opaque++
                    val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
                    lum[i] = luma(r, g, b); kinds[i] = kind(lum[i], max3(r, g, b) - min3(r, g, b))
                }
                val faceOf = arrayOfNulls<Geometry.Face>(n)
                if (geo != null) forFacePixels(geo, w, h) { f, i -> if (kinds[i] != KIND_NONE) { faceOf[i] = f; if (f.isEye) kinds[i] = KIND_EYE else if (isNonFurBone(f.bone)) kinds[i] = KIND_KEEP } }
                // A "hat", "cheek" or "brim" bone painted in the body's own colours is body (Mismagius's hat,
                // Toxel's cheeks, Tentacruel's flaps): it keeps its colours only when most of it is unlike the body
                // (Pikachu's red cheeks, flames, gems).
                if (geo != null) {
                    fun q(p: Int) = ((p shr 19) and 31 shl 10) or ((p shr 11) and 31 shl 5) or ((p shr 3) and 31)
                    val body = HashMap<Int, Int>()
                    for (i in 0 until n) if (kinds[i] == KIND_PIGMENT) body.merge(q(src[i]), 1, Int::plus)
                    val common = maxOf(3, body.values.sum() / 150)   // a colour the body is really painted in, not a few cheek pixels on the head
                    val total = HashMap<String, Int>(); val bodyLike = HashMap<String, Int>()
                    for (i in 0 until n) if (kinds[i] == KIND_KEEP) {
                        val b = faceOf[i]!!.bone
                        total.merge(b, 1, Int::plus)
                        if ((body[q(src[i])] ?: 0) >= common) bodyLike.merge(b, 1, Int::plus)
                    }
                    val demoted = total.keys.filter { (bodyLike[it] ?: 0) * 2 >= total[it]!! }.toSet()
                    if (demoted.isNotEmpty()) for (i in 0 until n) if (kinds[i] == KIND_KEEP && faceOf[i]!!.bone in demoted) {
                        val p = src[i]; val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
                        kinds[i] = kind(lum[i], max3(r, g, b) - min3(r, g, b))
                    }
                }
                // A dark-bodied species (Umbreon, Houndour): its darkest fur shading is as dark and grey as a line, so
                // its "outlines" are fur, and coats paint them instead of leaving black specks. Lines around the eyes stay.
                run {
                    val bodyY = (0 until n).filter { kinds[it] == KIND_PIGMENT }.map { lum[it] }.sorted()
                    if (bodyY.size >= 20 && bodyY[bodyY.size / 2] < DARK_BODY_Y) {
                        val dark = (0 until n).filter { i ->
                            kinds[i] == KIND_OUTLINE && (-1..1).none { dy -> (-1..1).any { dx ->
                                val x = i % w + dx; val y = i / w + dy
                                x in 0 until w && y in 0 until h && kinds[y * w + x] == KIND_EYE
                            } }
                        }
                        dark.forEach { kinds[it] = KIND_PIGMENT }
                    }
                }
                // Parts that glow (opaque in the species' emissive layer: Umbreon's rings) keep their colours. The glow
                // layer often covers only some copies of a part (one side of Umbreon's rings), so pixels painted in the
                // same vivid colours keep theirs too (at most twice the glow's own size, so a glowing body can't spread).
                if (glow != null && glow.size == n) {
                    val glowColours = HashSet<Int>()
                    for (i in 0 until n) if (glow[i] && kinds[i] != KIND_NONE) {
                        kinds[i] = KIND_KEEP
                        if (chroma(src[i]) >= GLOW_MATCH_CHROMA) glowColours += src[i] and 0xFFFFFF
                    }
                    val same = (0 until n).filter { i ->
                        !glow[i] && (kinds[i] == KIND_PIGMENT || kinds[i] == KIND_WHITE) && (src[i] and 0xFFFFFF) in glowColours
                    }
                    if (same.size <= 2 * glow.count { it }) same.forEach { kinds[it] = KIND_KEEP }
                }
                // Body skin on eye bones: an eye pixel in a colour the plain body has (3 or more pixels) is body.
                if (geo != null && geo.bodyColouredEyes) {
                    val body = HashMap<Int, Int>()
                    for (i in 0 until n) if (kinds[i] == KIND_PIGMENT) body.merge(src[i] and 0xFFFFFF, 1, Int::plus)
                    for (i in 0 until n) if (kinds[i] == KIND_EYE && (body[src[i] and 0xFFFFFF] ?: 0) >= 3) {
                        val p = src[i]; val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
                        kinds[i] = kind(lum[i], max3(r, g, b) - min3(r, g, b))
                    }
                }

                // Light areas are white or coat as a whole, not pixel by pixel: a patch of light, greyish pixels of
                // similar colour is white fur when most of it is white and it isn't tinted (its shading stays white too,
                // so black coats don't speckle Eldegoss's cotton); a tinted one is a pastel body (Cascoon, Jigglypuff's
                // pink) and takes the coat.
                run {
                    fun light(i: Int) = (kinds[i] == KIND_WHITE || kinds[i] == KIND_PIGMENT) && lum[i] >= LIGHT_Y &&
                        chroma(src[i]) < LIGHT_CHROMA
                    val seen = BooleanArray(n); val stack = IntArray(n); val comp = IntArray(n)
                    for (start in 0 until n) {
                        if (seen[start] || !light(start)) continue
                        var top = 0; var size = 0; seen[start] = true; stack[top++] = start
                        while (top > 0) {
                            val i = stack[--top]; comp[size++] = i
                            for (j in neighbours(i, w, h)) if (j >= 0 && !seen[j] && light(j) && rgbDistance(src[i], src[j]) < LIGHT_STEP) {
                                seen[j] = true; stack[top++] = j
                            }
                        }
                        var whites = 0; var chromaSum = 0L
                        for (k in 0 until size) { val i = comp[k]; if (kinds[i] == KIND_WHITE) whites++; chromaSum += chroma(src[i]) }
                        if (whites == 0) continue
                        val white = whites * 2 >= size && chromaSum < PASTEL_CHROMA.toLong() * size
                        for (k in 0 until size) kinds[comp[k]] = if (white) KIND_WHITE else KIND_PIGMENT
                    }
                    // Specks of darker shading inside white fur (a few pixels, white all round) are white too.
                    for (c in components(w, h) { kinds[it] == KIND_PIGMENT }) {
                        if (c.size > SPECK) continue
                        var enclosed = true
                        loop@ for (i in c) for (j in neighbours(i, w, h)) if (j >= 0 && kinds[j] != KIND_PIGMENT && kinds[j] != KIND_WHITE && kinds[j] != KIND_NONE || j >= 0 && kinds[j] == KIND_NONE) { enclosed = false; break@loop }
                        if (enclosed && c.all { i -> neighbours(i, w, h).any { j -> j >= 0 && kinds[j] == KIND_WHITE } }) c.forEach { kinds[it] = KIND_WHITE }
                    }
                }

                // Big, thick dark-grey areas are body colour, not lines.
                val minArea = maxOf(24, opaque / 250)
                for (comp in components(w, h) { kinds[it] == KIND_OUTLINE }) {
                    val interior = comp.count { i -> neighbours(i, w, h).all { j -> j >= 0 && kinds[j] == KIND_OUTLINE } }
                    if (comp.size >= minArea && interior * 4 >= comp.size) comp.forEach { kinds[it] = KIND_PIGMENT }
                }

                // Dark marks: candidates for patterns or a nose.
                val body = median(lum, kinds)
                val dark = BooleanArray(n) { i -> (kinds[i] == KIND_PIGMENT || kinds[i] == KIND_OUTLINE) && (lum[i] < body * SKIN_REL || lum[i] < 60) }
                val marks = components(w, h) { dark[it] }
                val pattern = BooleanArray(n)
                val avg = marks.map { c -> averageRgb(src, c) }
                val shaped = BooleanArray(marks.size)   // long, thin or scattered: always a pattern
                for ((k, c) in marks.withIndex()) {
                    var x0 = w; var x1 = 0; var y0 = h; var y1 = 0
                    for (i in c) { val x = i % w; val y = i / w; x0 = minOf(x0, x); x1 = maxOf(x1, x); y0 = minOf(y0, y); y1 = maxOf(y1, y) }
                    val bw = x1 - x0 + 1; val bh = y1 - y0 + 1
                    val thin = maxOf(bw, bh) >= 3 * minOf(bw, bh) && maxOf(bw, bh) >= 4
                    val sparse = c.size >= 6 && c.size * 2 < bw * bh
                    // The same colour turning up as several separate marks: a coat pattern (Arcanine's stripes).
                    val repeats = marks.indices.count { m -> m != k && marks[m].size >= 2 && rgbDistance(avg[m], avg[k]) < 28 }
                    shaped[k] = thin || sparse
                    if (thin || sparse || repeats >= 2) c.forEach { pattern[it] = true }
                }

                // The nose.
                val nose = BooleanArray(n)
                fun boneOf(i: Int) = faceOf[i]?.bone?.lowercase() ?: ""
                val snoutWords = listOf("nose", "snout", "muzzle")
                val hasSnout = geo != null && geo.faces.any { f -> snoutWords.any { it in f.bone.lowercase() } }
                val maxNose = maxOf(6, opaque * 6 / 1000)
                if (geo != null) for ((k, c) in marks.withIndex()) {
                    // A compact blob can still be the nose when its colour repeats elsewhere (Furfrou's nose matches its
                    // paw pads); a long, thin or scattered mark never is.
                    if (shaped[k]) continue
                    val onNose = c.filter { i -> "nose" in boneOf(i) }
                    val onSnout = c.any { i -> val b = boneOf(i); if (hasSnout) snoutWords.any { it in b } else b.startsWith("head") }
                    // A model with a nose bone: only that bone's pixels are the nose. The dark muzzle around it
                    // (Furfrou's face) is joined to it in the texture but is fur, so it goes white.
                    val skin = if (onNose.isNotEmpty()) onNose else if (onSnout && c.size <= maxNose) c.toList() else emptyList<Int>()
                    skin.forEach { nose[it] = true; pattern[it] = false; if (kinds[it] == KIND_OUTLINE) kinds[it] = KIND_PIGMENT }
                }
                var lo = 255; var hi = 0
                for (i in 0 until n) if (nose[i]) { lo = minOf(lo, lum[i]); hi = maxOf(hi, lum[i]) }
                // Gems and jewels (Mismagius's necklace) are accents too. Orbs and crystals often glow, so they stay.
                val gem = BooleanArray(n) { i -> kinds[i] == KIND_KEEP && faceOf[i]?.bone?.lowercase()?.split(Regex("[^a-z]+"))?.any { it in GEM_WORDS } == true }
                val cool = if (geo != null) colourParts(src, w, h, lum, kinds, nose, gem) else false
                // Plant parts: whatever the colour analysis made of them (kept, accent, other colour or body), they get a
                // plant tint, so a coat changes them a little instead of leaving them or painting them like fur.
                if (geo != null) for (i in 0 until n) {
                    val k = kinds[i]
                    if (k != KIND_PIGMENT && k != KIND_KEEP && k != KIND_SECOND && k != KIND_ACCENT) continue
                    if (nose[i]) continue
                    val words = faceOf[i]?.bone?.lowercase()?.split(Regex("[^a-z]+")) ?: continue
                    // A green accent is a leaf, wherever it grows (Leafeon's ears and tail).
                    if (k == KIND_ACCENT) {
                        val p = src[i]
                        if (hue((p shr 16) and 255, (p shr 8) and 255, p and 255) in GREEN_LO..GREEN_HI) { kinds[i] = KIND_PLANT; continue }
                    }
                    // Vines are plant parts too, unless they are painted in the body's own colour (Bulbasaur's skin).
                    if (words.any { it in PLANT_WORDS } || (k != KIND_PIGMENT && words.any { it == "vine" || it == "vines" })) kinds[i] = KIND_PLANT
                }
                // Accent bits touching a plant part (a leaf's pale tip or vein) belong to the plant.
                if (geo != null) for (c in components(w, h) { kinds[it] == KIND_ACCENT }) {
                    if (c.any { i -> neighbours(i, w, h).any { j -> j >= 0 && kinds[j] == KIND_PLANT } }) c.forEach { kinds[it] = KIND_PLANT }
                }
                return Regions(w, kinds, pattern, nose, lo, hi, cool)
            }

            /**
             * The species' colour parts. The main colour is the hue most of the colourful body has. Small, vivid parts in
             * a clearly different hue (Tentacruel's red orbs, Mismagius's red gems) are accents: coats give them a colour
             * of their own instead of flattening them. A blue, green or purple species ([cool], returned) also keeps its
             * other colours as they are (Tentacruel's grey-brown tentacles): only the main colour takes the coat.
             */
            private fun colourParts(src: IntArray, w: Int, h: Int, lum: IntArray, kinds: IntArray, nose: BooleanArray, gem: BooleanArray): Boolean {
                val n = src.size
                val hueOf = IntArray(n); val chromaOf = IntArray(n)
                var pigment = 0; var chromatic = 0
                val hist = IntArray(HUE_BINS)
                for (i in 0 until n) {
                    if (kinds[i] != KIND_PIGMENT) continue
                    pigment++
                    val p = src[i]; val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
                    hueOf[i] = hue(r, g, b); chromaOf[i] = max3(r, g, b) - min3(r, g, b)
                    if (chromaOf[i] >= MAIN_CHROMA && lum[i] >= OUTLINE_Y) { chromatic++; hist[hueOf[i] * HUE_BINS / 1536]++ }
                }
                if (pigment < 20 || chromatic * 4 < pigment) return false
                // The main hue: the 60-degree window holding the most colourful pixels, averaged as colour vectors.
                var best = 0; var bestCount = -1
                for (b in 0 until HUE_BINS) {
                    var c = 0
                    for (d in -MAIN_WINDOW_BINS..MAIN_WINDOW_BINS) c += hist[Math.floorMod(b + d, HUE_BINS)]
                    if (c > bestCount) { bestCount = c; best = b }
                }
                val centre = (best * 1536 + 768) / HUE_BINS
                var va = 0.0; var vb = 0.0
                for (i in 0 until n) if (kinds[i] == KIND_PIGMENT && chromaOf[i] >= MAIN_CHROMA && hueDistance(hueOf[i], centre) <= MAIN_SPAN) {
                    val a = hueOf[i] * Math.PI * 2 / 1536; va += cos(a) * chromaOf[i]; vb += sin(a) * chromaOf[i]
                }
                val main = Math.floorMod((Math.atan2(vb, va) * 1536 / (Math.PI * 2)).roundToInt(), 1536)
                val cool = main in COOL_LO..COOL_HI && bestCount * 10 >= chromatic * 4

                // Accents: seeds are vivid pixels far from the main hue; they grow into their own shading.
                fun eligible(i: Int) = kinds[i] == KIND_PIGMENT && !nose[i] && lum[i] >= OUTLINE_Y
                fun far(i: Int) = hueDistance(hueOf[i], main) >= ACCENT_HUE
                val seedChroma = if (cool) ACCENT_CHROMA else ACCENT_CHROMA_WARM
                val accent = BooleanArray(n)
                val stack = IntArray(n); var top = 0
                for (i in 0 until n) if (eligible(i) && far(i) && chromaOf[i] >= seedChroma) { accent[i] = true; stack[top++] = i }
                while (top > 0) {
                    val i = stack[--top]
                    for (j in neighbours(i, w, h)) if (j >= 0 && !accent[j] && eligible(j) && far(j) && chromaOf[j] >= ACCENT_GROW_CHROMA) {
                        accent[j] = true; stack[top++] = j
                    }
                }
                val accents = accent.count { it }
                if (accents in 1..(pigment * ACCENT_MAX_SHARE / 100)) for (i in 0 until n) if (accent[i]) kinds[i] = KIND_ACCENT
                for (i in 0 until n) if (gem[i] && lum[i] >= OUTLINE_Y && chroma(src[i]) >= ACCENT_GROW_CHROMA) kinds[i] = KIND_ACCENT

                // Other colours of a cool species stay: areas (not specks) that aren't the main hue.
                if (cool) {
                    fun other(i: Int) = eligible(i) && (if (chromaOf[i] >= GREY_CHROMA) hueDistance(hueOf[i], main) > MAIN_SPAN else true)
                    for (c in components(w, h) { other(it) }) if (c.size >= SECOND_MIN) c.forEach { kinds[it] = KIND_SECOND }
                }
                return cool
            }

            private fun hueDistance(a: Int, b: Int): Int { val d = Math.floorMod(a - b, 1536); return minOf(d, 1536 - d) }

            private fun median(lum: IntArray, kinds: IntArray): Int {
                val hist = IntArray(256); var c = 0
                for (i in lum.indices) if (kinds[i] == KIND_PIGMENT) { hist[lum[i]]++; c++ }
                if (c == 0) return 160
                var seen = 0
                for (y in 0 until 256) { seen += hist[y]; if (seen * 2 >= c) return y }
                return 160
            }

            private fun neighbours(i: Int, w: Int, h: Int): IntArray {
                val x = i % w; val y = i / w
                return intArrayOf(if (x > 0) i - 1 else -1, if (x < w - 1) i + 1 else -1, if (y > 0) i - w else -1, if (y < h - 1) i + w else -1)
            }

            /** 4-connected groups of pixels where [inside] is true. */
            private fun components(w: Int, h: Int, inside: (Int) -> Boolean): List<IntArray> {
                val seen = BooleanArray(w * h); val out = ArrayList<IntArray>()
                val stack = IntArray(w * h)
                for (start in 0 until w * h) {
                    if (seen[start] || !inside(start)) continue
                    val comp = ArrayList<Int>(); var top = 0
                    stack[top++] = start; seen[start] = true
                    while (top > 0) {
                        val i = stack[--top]; comp += i
                        for (j in neighbours(i, w, h)) if (j >= 0 && !seen[j] && inside(j)) { seen[j] = true; stack[top++] = j }
                    }
                    out += comp.toIntArray()
                }
                return out
            }

            private fun averageRgb(src: IntArray, c: IntArray): IntArray {
                var r = 0L; var g = 0L; var b = 0L
                for (i in c) { val p = src[i]; r += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255 }
                return intArrayOf((r / c.size).toInt(), (g / c.size).toInt(), (b / c.size).toInt())
            }

            private fun rgbDistance(a: Int, b: Int) = maxOf(kotlin.math.abs(((a shr 16) and 255) - ((b shr 16) and 255)), kotlin.math.abs(((a shr 8) and 255) - ((b shr 8) and 255)), kotlin.math.abs((a and 255) - (b and 255)))
            private fun chroma(p: Int): Int { val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255; return maxOf(r, g, b) - minOf(r, g, b) }
            private fun rgbDistance(a: IntArray, b: IntArray) = maxOf(kotlin.math.abs(a[0] - b[0]), kotlin.math.abs(a[1] - b[1]), kotlin.math.abs(a[2] - b[2]))
        }
    }

    /** Calls [action] with each texture pixel a model face covers. */
    private fun forFacePixels(geo: Geometry, width: Int, height: Int, action: (Geometry.Face, Int) -> Unit) {
        val sx = width.toDouble() / geo.textureWidth
        val sy = height.toDouble() / geo.textureHeight
        for (f in geo.faces) {
            val x0 = floor(f.u * sx).toInt(); val y0 = floor(f.v * sy).toInt()
            val x1 = kotlin.math.ceil((f.u + f.w) * sx).toInt(); val y1 = kotlin.math.ceil((f.v + f.h) * sy).toInt()
            for (ty in maxOf(0, y0) until minOf(height, y1)) for (tx in maxOf(0, x0) until minOf(width, x1)) action(f, ty * width + tx)
        }
    }

    private fun kind(y: Int, c: Int) = when {
        // Dark and nearly grey: a line. Dark but coloured (Eevee's dark brown inner ears): pigment.
        y < OUTLINE_Y && c < OUTLINE_CHROMA -> KIND_OUTLINE
        y >= WHITE_Y && c < WHITE_CHROMA -> KIND_WHITE
        else -> KIND_PIGMENT
    }

    fun luma(r: Int, g: Int, b: Int) = (r * 77 + g * 150 + b * 29) shr 8
    private fun max3(a: Int, b: Int, c: Int) = maxOf(a, maxOf(b, c))
    private fun min3(a: Int, b: Int, c: Int) = minOf(a, minOf(b, c))
    private fun lerp(a: Int, b: Int, t: Double) = (a + (b - a) * t).roundToInt().coerceIn(0, 255)

    private fun argb(alpha: Int, rgb: IntArray) =
        (alpha shl 24) or (rgb[0].coerceIn(0, 255) shl 16) or (rgb[1].coerceIn(0, 255) shl 8) or rgb[2].coerceIn(0, 255)

    /** Hue on a 0..1535 scale (256 = 60 degrees). */
    fun hue(r: Int, g: Int, b: Int): Int {
        val mx = max3(r, g, b); val c = mx - min3(r, g, b)
        if (c == 0) return 0
        var h = when (mx) {
            r -> if (g >= b) (256 * (g - b)) / c else 1536 - (256 * (b - g)) / c
            g -> if (b >= r) 512 + (256 * (b - r)) / c else 512 - (256 * (r - b)) / c
            else -> if (r >= g) 1024 + (256 * (r - g)) / c else 1024 - (256 * (g - r)) / c
        }
        if (h >= 1536) h -= 1536
        return h
    }

    private fun pureHue(hIn: Int, p: IntArray) {
        val h = Math.floorMod(hIn, 1536)
        val f = h and 255
        when (h shr 8) {
            0 -> { p[0] = 255; p[1] = f; p[2] = 0 }
            1 -> { p[0] = 255 - f; p[1] = 255; p[2] = 0 }
            2 -> { p[0] = 0; p[1] = 255; p[2] = f }
            3 -> { p[0] = 0; p[1] = 255 - f; p[2] = 255 }
            4 -> { p[0] = f; p[1] = 0; p[2] = 255 }
            else -> { p[0] = 255; p[1] = 0; p[2] = 255 - f }
        }
    }

    /** A colour with luma [y], hue [h] and as much of [chromaIn] (0..255) as fits without clipping. */
    private fun fromLumaHueChroma(y: Int, h: Int, chromaIn: Int, out: IntArray) {
        val p = IntArray(3)
        pureHue(h, p)
        val yp = luma(p[0], p[1], p[2])
        var chroma = chromaIn.coerceIn(0, 255)
        for (i in 0..2) {
            val d = p[i] - yp
            val lim = when {
                d > 0 -> ((255 - y) * 255) / d
                d < 0 -> (y * 255) / (-d)
                else -> continue
            }
            if (chroma > lim) chroma = lim
        }
        for (i in 0..2) {
            val d = p[i] - yp
            out[i] = (if (d >= 0) y + (d * chroma) / 255 else y - ((-d) * chroma) / 255).coerceIn(0, 255)
        }
    }

    // --------------------------------------------------------------------------------------------------------------
    // smooth 3D value noise for piebald patches
    // --------------------------------------------------------------------------------------------------------------

    private fun hash(x: Int, y: Int, z: Int, seed: Long): Double {
        var h = seed * 0x9E3779B97F4A7C15uL.toLong() + x * 0x632BE59BD9B4E019L + y * 0x85157AF5L + z * 0x5851F42D4C957F2DL
        h = (h xor (h ushr 31)) * 0x7FB5D329728EA185L
        h = (h xor (h ushr 27)) * -0x7f1d0a4a7e9c2e8bL
        h = h xor (h ushr 33)
        return (h ushr 11).toDouble() / (1L shl 53).toDouble()
    }

    private fun smooth(t: Double) = t * t * (3 - 2 * t)

    fun noise(x: Double, y: Double, z: Double, seed: Long): Double {
        val xi = floor(x).toInt(); val yi = floor(y).toInt(); val zi = floor(z).toInt()
        val xf = smooth(x - xi); val yf = smooth(y - yi); val zf = smooth(z - zi)
        fun c(dx: Int, dy: Int, dz: Int) = hash(xi + dx, yi + dy, zi + dz, seed)
        val x00 = c(0, 0, 0) + (c(1, 0, 0) - c(0, 0, 0)) * xf
        val x10 = c(0, 1, 0) + (c(1, 1, 0) - c(0, 1, 0)) * xf
        val x01 = c(0, 0, 1) + (c(1, 0, 1) - c(0, 0, 1)) * xf
        val x11 = c(0, 1, 1) + (c(1, 1, 1) - c(0, 1, 1)) * xf
        val y0 = x00 + (x10 - x00) * yf
        val y1 = x01 + (x11 - x01) * yf
        return y0 + (y1 - y0) * zf
    }
}
