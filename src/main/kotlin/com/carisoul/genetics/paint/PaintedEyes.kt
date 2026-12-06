package com.carisoul.genetics.paint

/**
 * Eyes drawn straight onto a head texture, in models that have no eye bone: rectangles (x, y, width, height, in the
 * model's texture units) mapped by hand on Cobblemon's default textures. They count as eyes like an eye bone would,
 * so albino and blue-eyed Pokémon of these species get coloured eyes too. White pixels inside them stay white.
 *
 * Not listed because there is no eye to colour in Cobblemon's model: Staryu, Starmie, Clamperl, Piloswine, Zweilous,
 * Woobat, Hatenna, Greavard, Houndstone and Zubat (eyes hidden or absent), Dartrix (eyes under its hood), Stonjourner (white eyes), Spiritomb and
 * Eternatus (faces drawn on the glowing layer).
 */
object PaintedEyes {
    private val RECTS: Map<String, List<IntArray>> = mapOf(
        "carvanha" to listOf(intArrayOf(3, 20, 5, 3), intArrayOf(15, 20, 5, 3)),
        "quagsire" to listOf(intArrayOf(10, 27, 1, 1), intArrayOf(17, 27, 1, 1)),
        "skrelp" to listOf(intArrayOf(0, 0, 7, 4)),
        "ledian" to listOf(intArrayOf(4, 12, 8, 3), intArrayOf(16, 12, 8, 3)),
        "pineco" to listOf(intArrayOf(45, 12, 2, 3), intArrayOf(29, 33, 2, 3)),
        "tangela" to listOf(intArrayOf(33, 25, 1, 1), intArrayOf(36, 25, 1, 1)),
        "naganadel" to listOf(intArrayOf(3, 77, 1, 1), intArrayOf(10, 77, 1, 1)),
    )

    /**
     * Models whose eye bones also carry body-coloured skin, found by auditing every species: only the eye bone pixels
     * in colours the plain body doesn't have are eye (Crustle's black pupil, not its orange stalk).
     */
    private val BODY_COLOURED_EYES = setOf(
        "baltoy", "dhelmise", "crustle", "dwebble", "shedinja", "smeargle", "ariados", "silicobra", "sandaconda",
        "dreepy", "drakloak", "dragapult", "cryogonal", "eldegoss", "torkoal",
    )

    /** The species' default model name ("carvanha", from cobblemon:carvanha.geo) with its painted eyes added. */
    fun apply(modelName: String, geo: Geometry): Geometry {
        val name = modelName.substringAfter(':').substringAfterLast('/').removeSuffix(".geo")
        val rects = RECTS[name]
        val out = if (rects == null) geo else {
            val zero = DoubleArray(3)
            val eyes = rects.map { r -> Geometry.Face(r[0].toDouble(), r[1].toDouble(), r[2].toDouble(), r[3].toDouble(), zero, zero, zero, "eye_painted") }
            Geometry(geo.textureWidth, geo.textureHeight, geo.faces + eyes)
        }
        if (name in BODY_COLOURED_EYES) out.bodyColouredEyes = true
        return out
    }
}
