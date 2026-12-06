/*
 * Mendelian genetics core for Cobblemon Genetics.
 *
 * The diploid inheritance, coat epistasis, recessive shiny, polygenic IVs and lethal-recessive rules are ported from
 * "Pokémon Emerald: Real Genetics" by Ivan Kuria (MIT License, see THIRD_PARTY_LICENSES.md). The brown/yellow
 * modifiers, piebald, colour and white-amount genes are new in this mod.
 *
 * Pure logic: no Minecraft or Cobblemon types, so it can be unit-tested on its own.
 */
package com.carisoul.genetics.core

/**
 * Every locus is diploid. Two-allele loci hold two bits: bit 0 = the copy from the mother, bit 1 = the copy from the
 * father, 1 = the variant allele (recessive coat/shiny variant, "+" IV copy, piebald, extra white).
 */
class Genome(
    /** [stat][locus], stat order = HP, ATK, DEF, SPA, SPD, SPE. */
    val iv: Array<IntArray> = Array(NUM_STATS) { IntArray(IV_LOCI) },
    /** Indexed by [Coat] locus constants. */
    val coat: IntArray = IntArray(COAT_LOCI),
    var shiny: Int = 0,
    /** KIT white spotting: semi-dominant, the number of copies is how much white. */
    var kit: Int = 0,
    /** Additive "how much white" loci. */
    val white: IntArray = IntArray(WHITE_LOCI),
    /** Colour gene copies: index = locus * 2 + copy (0 mother, 1 father). */
    val colour: Array<ColourAllele> = Array(COLOUR_COPIES) { ColourAllele.NONE },
    /** Carried lethal-recessive locus ids (1..LETHAL_LOCI), one copy each. */
    val lethal: MutableSet<Int> = sortedSetOf(),
    /** A locus where this Pokémon has TWO lethal copies: the egg never hatches. 0 = none. */
    var deadLocus: Int = 0,
    /** Blue eyes (like OCA2/HERC2): recessive, two copies = blue eyes on any coat, albinos included. */
    var blue: Int = 0,
    /**
     * Shade loci, additive: each "light" copy lightens the fur a step, each missing one darkens it. Four loci, so
     * 0..8 light copies; 4 (one per locus, the default) is the species' own shade.
     */
    val shade: IntArray = IntArray(SHADE_LOCI) { 1 },
) {
    fun copy(): Genome = Genome(
        Array(NUM_STATS) { iv[it].copyOf() }, coat.copyOf(), shiny, kit, white.copyOf(), colour.copyOf(),
        lethal.toSortedSet(), deadLocus, blue, shade.copyOf(),
    )

    override fun equals(other: Any?): Boolean = other is Genome && Genetics.encode(this) == Genetics.encode(other)
    override fun hashCode(): Int = Genetics.encode(this).hashCode()
    override fun toString(): String = "Genome(${Genetics.encode(this)})"

    companion object {
        const val NUM_STATS = 6
        const val IV_LOCI = 5
        const val IV_COPIES = IV_LOCI * 2
        const val COAT_LOCI = 7
        const val WHITE_LOCI = 4
        const val SHADE_LOCI = 4
        const val COLOUR_LOCI = 6
        const val COLOUR_COPIES = COLOUR_LOCI * 2
        const val ENCODING_VERSION = 1
    }
}

/** Coat locus indices and phenotypes. */
object Coat {
    const val TYR = 0       // c/c albino, masks everything
    const val MC1R = 1      // e/e red (phaeomelanin only), masks brown and black
    const val ASIP = 2      // a/a black (eumelanin only)
    const val TYRP1 = 3     // b/b brown (chocolate eumelanin), masks black
    const val INTENSITY = 4 // i/i turns red phaeomelanin yellow
    const val INDIGO = 5    // n/n indigo drift: a blue, green or purple body turns 60 degrees (green to blue, blue to purple)
    const val VERDANT = 6   // d/d verdant drift: the other way (purple to blue, blue to teal, green to lime); both cancel

    val NAMES = arrayOf("tyr", "mc1r", "asip", "tyrp1", "intensity", "indigo", "verdant")
}

enum class CoatPhenotype(val id: String) {
    NORMAL("normal"), ALBINO("albino"), RED("red"), YELLOW("yellow"), BLACK("black"), BROWN("brown");

    companion object {
        fun byId(id: String): CoatPhenotype? = entries.firstOrNull { it.id == id }
    }
}

/**
 * One copy of a colour gene: the natural colour of species [origin] (a species identifier such as cobblemon:eevee),
 * turned by [delta] degrees around the colour wheel. The client works out the actual colour from the origin
 * species' texture, so the server never needs to know any colours.
 */
data class ColourAllele(val origin: String, val delta: Int) {
    val isNone get() = origin.isEmpty()

    companion object {
        /** Placeholder before a genome is filled in: counts as "the current species' own colour". */
        val NONE = ColourAllele("", 0)

        fun wrap(degrees: Int): Int = Math.floorMod(degrees + 180, 360) - 180
    }
}

/** Two-allele helpers. */
internal fun copies(alleles: Int): Int = (alleles and 1) + ((alleles shr 1) and 1)
