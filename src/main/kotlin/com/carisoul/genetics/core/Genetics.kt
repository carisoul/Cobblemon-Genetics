/*
 * Inheritance and phenotype rules. Ported in part from "Pokémon Emerald: Real Genetics" by Ivan Kuria (MIT License,
 * see THIRD_PARTY_LICENSES.md): GenerateWildGenome, InheritGenome, CloneGenome, GenomeFromIVs, GenomeCoat, GenomeIV.
 */
package com.carisoul.genetics.core

import java.util.HexFormat
import java.util.random.RandomGenerator
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The numbers the rules use. Built from the config file; defaults are the values the mod ships with. */
data class GeneticsRules(
    /** Each base coat colour (albino, red, black, brown) is about 1 in 20,000 in the wild, as in the original hack. */
    val coatAlleleFrequency: Double = 1.0 / sqrt(20000.0),
    /** The yellow modifier is common but only shows on a red Pokémon. */
    val modifierAlleleFrequency: Double = 0.3,
    /** Piebald (KIT) allele frequency. One copy = a few white patches, two = mostly white. */
    val piebaldAlleleFrequency: Double = 0.005,
    /** "More white" allele frequency at each of the white-amount loci. */
    val whiteAlleleFrequency: Double = 0.08,
    /**
     * Standard deviation, in degrees, of a wild Pokémon's own colour offset from its species' natural colour, shared by
     * all its copies (as if each came from its own local population). This is what makes wild Pokémon visibly differ:
     * independent copies would average out.
     */
    val wildIndividualColourSpread: Double = 15.0,
    /** Standard deviation, in degrees, of how far each wild colour copy sits from that Pokémon's own offset. */
    val wildColourSpread: Double = 6.0,
    /** Chance that a wild colour copy is far off (anywhere on the colour wheel). */
    val wildFarColourChance: Double = 0.01,
    /** Chance per copy per egg that a colour copy mutates to a random colour. */
    val colourMutationChance: Double = 0.002,
    /** Lethal recessives: average number carried by a wild Pokémon (Poisson), and how many loci there are. */
    val lethalLoad: Double = 0.58,
    /** Blue-eye allele frequency: two copies give blue eyes (about 1 in 100 wild Pokémon at 0.1). */
    val blueEyeAlleleFrequency: Double = 0.1,
    /** Each hue-drift allele (indigo, verdant): two copies show, so about 1 in 100 blue, green or purple Pokémon each at 0.1. */
    val hueDriftAlleleFrequency: Double = 0.1,
    /** "Light" allele frequency at each shade locus. 0.5 = most wild Pokémon within a step or two of their species' shade. */
    val shadeAlleleFrequency: Double = 0.5,
    val lethalLoci: Int = 2000,
)

object Genetics {
    // -----------------------------------------------------------------------------------------------------------
    // creation
    // -----------------------------------------------------------------------------------------------------------

    /**
     * A wild genome for a Pokémon of [species]. [shiny] is the shininess Cobblemon already rolled (so the shiny rate,
     * Shiny Charm and other mods keep working); [shinyAlleleFrequency] is 1 / sqrt(shiny rate).
     */
    fun wild(species: String, shiny: Boolean, shinyAlleleFrequency: Double, rules: GeneticsRules, random: RandomGenerator): Genome {
        val g = Genome()
        for (stat in 0 until Genome.NUM_STATS) for (locus in 0 until Genome.IV_LOCI) g.iv[stat][locus] = random.nextInt(4)
        for (locus in 0 until Genome.COAT_LOCI) {
            val q = when (locus) {
                Coat.INTENSITY -> rules.modifierAlleleFrequency
                Coat.INDIGO, Coat.VERDANT -> rules.hueDriftAlleleFrequency
                else -> rules.coatAlleleFrequency
            }
            g.coat[locus] = diploid(q, random)
        }
        g.shiny = matchShiny(diploid(shinyAlleleFrequency, random), shiny, random)
        g.kit = diploid(rules.piebaldAlleleFrequency, random)
        g.blue = diploid(rules.blueEyeAlleleFrequency, random)
        for (locus in 0 until Genome.WHITE_LOCI) g.white[locus] = diploid(rules.whiteAlleleFrequency, random)
        for (locus in 0 until Genome.SHADE_LOCI) g.shade[locus] = diploid(rules.shadeAlleleFrequency, random)
        val offset = random.nextGaussian() * rules.wildIndividualColourSpread
        for (i in 0 until Genome.COLOUR_COPIES) g.colour[i] = wildColour(species, offset, rules, random)
        val load = poisson(rules.lethalLoad, random)
        repeat(load) { g.lethal.add(random.nextInt(rules.lethalLoci) + 1) }
        return g
    }

    /**
     * The genome of a Pokémon that existed before this mod (or came from somewhere that gave it no genes): it keeps
     * its look. IV loci rebuilt from its IVs, normal coat, its own species' colour, no white, no lethal genes.
     */
    fun legacy(species: String, ivs: IntArray, shiny: Boolean, seed: Long): Genome {
        val g = Genome()
        for (stat in 0 until Genome.NUM_STATS) setIv(g, stat, ivs[stat], seed)
        g.shiny = if (shiny) 3 else 0
        for (i in 0 until Genome.COLOUR_COPIES) g.colour[i] = ColourAllele(species, 0)
        return g
    }

    /** Mendelian inheritance: every locus gets one random copy from each parent. */
    fun inherit(mother: Genome, father: Genome, rules: GeneticsRules, random: RandomGenerator): Genome {
        val c = Genome()
        for (stat in 0 until Genome.NUM_STATS) for (locus in 0 until Genome.IV_LOCI) {
            c.iv[stat][locus] = pass(mother.iv[stat][locus], random) or (pass(father.iv[stat][locus], random) shl 1)
        }
        for (locus in 0 until Genome.COAT_LOCI) c.coat[locus] = pass(mother.coat[locus], random) or (pass(father.coat[locus], random) shl 1)
        c.shiny = pass(mother.shiny, random) or (pass(father.shiny, random) shl 1)
        c.kit = pass(mother.kit, random) or (pass(father.kit, random) shl 1)
        c.blue = pass(mother.blue, random) or (pass(father.blue, random) shl 1)
        for (locus in 0 until Genome.WHITE_LOCI) c.white[locus] = pass(mother.white[locus], random) or (pass(father.white[locus], random) shl 1)
        for (locus in 0 until Genome.SHADE_LOCI) c.shade[locus] = pass(mother.shade[locus], random) or (pass(father.shade[locus], random) shl 1)
        for (locus in 0 until Genome.COLOUR_LOCI) {
            c.colour[locus * 2] = mutate(mother.colour[locus * 2 + random.nextInt(2)], rules, random)
            c.colour[locus * 2 + 1] = mutate(father.colour[locus * 2 + random.nextInt(2)], rules, random)
        }
        // Lethal genes: each carried copy is passed with p = 0.5 (a parent with two copies always passes it).
        val fromMother = passLethal(mother, random)
        val fromFather = passLethal(father, random)
        val both = fromMother intersect fromFather
        c.lethal.addAll(fromMother union fromFather)
        if (both.isNotEmpty()) c.deadLocus = both.first()
        return c
    }

    /** Ditto works like the Amazon molly: the egg is a full genetic copy of the other parent. */
    fun clone(parent: Genome): Genome = parent.copy()

    /**
     * The Gene Wand (a creative demonstration tool): every look gene of [base] rerolled so each trait has a fair
     * chance to show, unlike a wild roll where nearly everything is normal. IVs, shininess and broken genes are
     * kept, so stats and shininess don't change. Hidden copies are random too, so a tested Pokémon shows carriers.
     */
    fun shuffle(base: Genome, species: String, random: RandomGenerator): Genome {
        val g = base.copy()
        fun hidden() = random.nextInt(3)          // 0, 1 or 2: not two copies
        fun any() = random.nextInt(4)
        fun shows(chance: Double) = if (random.nextDouble() < chance) 3 else hidden()
        for (locus in 0 until Genome.COAT_LOCI) g.coat[locus] = any()
        when (CoatPhenotype.entries[random.nextInt(CoatPhenotype.entries.size)]) {
            CoatPhenotype.NORMAL -> { g.coat[Coat.TYR] = hidden(); g.coat[Coat.MC1R] = hidden(); g.coat[Coat.TYRP1] = hidden(); g.coat[Coat.ASIP] = hidden() }
            CoatPhenotype.ALBINO -> g.coat[Coat.TYR] = 3
            CoatPhenotype.RED -> { g.coat[Coat.TYR] = hidden(); g.coat[Coat.MC1R] = 3; g.coat[Coat.INTENSITY] = hidden() }
            CoatPhenotype.YELLOW -> { g.coat[Coat.TYR] = hidden(); g.coat[Coat.MC1R] = 3; g.coat[Coat.INTENSITY] = 3 }
            CoatPhenotype.BROWN -> { g.coat[Coat.TYR] = hidden(); g.coat[Coat.MC1R] = hidden(); g.coat[Coat.TYRP1] = 3 }
            CoatPhenotype.BLACK -> { g.coat[Coat.TYR] = hidden(); g.coat[Coat.MC1R] = hidden(); g.coat[Coat.TYRP1] = hidden(); g.coat[Coat.ASIP] = 3 }
        }
        // Hue drift: indigo, verdant or neither, a third each (it only shows on blue, green and purple species).
        when (random.nextInt(3)) {
            0 -> { g.coat[Coat.INDIGO] = 3; g.coat[Coat.VERDANT] = hidden() }
            1 -> { g.coat[Coat.VERDANT] = 3; g.coat[Coat.INDIGO] = hidden() }
            else -> { g.coat[Coat.INDIGO] = hidden(); g.coat[Coat.VERDANT] = hidden() }
        }
        g.kit = listOf(0, 0, 1, 2, 3)[random.nextInt(5)]   // none 40%, one copy 40%, two copies 20%
        for (i in g.white.indices) g.white[i] = if (random.nextBoolean()) any() else 0
        g.blue = shows(0.3)
        // Shade: anywhere from darkest to lightest, so the wand shows it more often than the wild does.
        for (i in g.shade.indices) g.shade[i] = any()
        // Colour: one offset for the whole Pokémon, up to about 90 degrees either way, plus a little per copy.
        val offset = random.nextGaussian() * 45.0
        for (i in g.colour.indices) g.colour[i] = ColourAllele(species, ColourAllele.wrap((offset + random.nextGaussian() * 6.0).roundToInt()))
        return g
    }

    // -----------------------------------------------------------------------------------------------------------
    // phenotype
    // -----------------------------------------------------------------------------------------------------------

    fun isShiny(g: Genome) = g.shiny == 3

    /** The egg got two copies of the same lethal gene and never hatches. */
    fun isLethal(g: Genome) = g.deadLocus != 0

    /** Epistasis: albino masks everything; red masks brown and black; brown masks black; yellow only modifies red. */
    fun coat(g: Genome): CoatPhenotype = when {
        g.coat[Coat.TYR] == 3 -> CoatPhenotype.ALBINO
        g.coat[Coat.MC1R] == 3 -> if (g.coat[Coat.INTENSITY] == 3) CoatPhenotype.YELLOW else CoatPhenotype.RED
        g.coat[Coat.TYRP1] == 3 -> CoatPhenotype.BROWN
        g.coat[Coat.ASIP] == 3 -> CoatPhenotype.BLACK
        else -> CoatPhenotype.NORMAL
    }

    /** +1 indigo drift, -1 verdant drift, 0 neither (or both, which cancel out). Recessive: two copies show. */
    fun hueDrift(g: Genome): Int = (if (g.coat[Coat.INDIGO] == 3) 1 else 0) - (if (g.coat[Coat.VERDANT] == 3) 1 else 0)

    /** 0 = no piebald, 1 = a few white patches, 2 = mostly white. */
    fun piebald(g: Genome): Int = copies(g.kit)

    /** Two copies of the blue-eye gene. */
    fun blueEyes(g: Genome): Boolean = g.blue == 3

    /**
     * A red or yellow coat over two brown copies: the fur hides the brown, but the nose shows it (liver instead of
     * black), as in a liver-nosed yellow Labrador.
     */
    fun liverNose(g: Genome): Boolean = g.coat[Coat.TYRP1] == 3 && coat(g).let { it == CoatPhenotype.RED || it == CoatPhenotype.YELLOW }

    /** -4 (darkest) .. +4 (lightest): the shade genes, 0 = the species' own shade. */
    fun shade(g: Genome): Int = g.shade.sumOf { copies(it) } - Genome.SHADE_LOCI

    /** 0..8: how much of the pale areas turn white. */
    fun whiteLevel(g: Genome): Int = g.white.sumOf { copies(it) }

    /** IV = round(31 × (number of "+" copies) / 10), so IVs take 11 values: 0, 3, 6 … 31. */
    fun iv(g: Genome, stat: Int): Int = (31 * statCopies(g, stat) + 5) / 10

    fun ivs(g: Genome): IntArray = IntArray(Genome.NUM_STATS) { iv(g, it) }

    /**
     * Rebuilds the stat's loci with the fewest changes so that [iv] (rounded to the nearest possible value) comes out.
     * A stat already at that value is left untouched, so heredity survives get/set round trips.
     */
    fun setIv(g: Genome, stat: Int, iv: Int, seed: Long) {
        val target = ((20 * iv.coerceIn(0, 31) + 31) / 62)
        var count = statCopies(g, stat)
        val rng = java.util.SplittableRandom(seed xor ((stat + 1) * -0x61c8864680b583ebL))
        while (count != target) {
            val adding = count < target
            var pick = rng.nextInt(if (adding) Genome.IV_COPIES - count else count)
            for (i in 0 until Genome.IV_COPIES) {
                val mask = 1 shl (i and 1)
                val isSet = (g.iv[stat][i shr 1] and mask) != 0
                if (isSet != adding) {
                    if (pick == 0) { g.iv[stat][i shr 1] = g.iv[stat][i shr 1] xor mask; break }
                    pick--
                }
            }
            count += if (adding) 1 else -1
        }
    }

    /** Sets the shiny alleles to agree with a fixed shininess: s/s if shiny, otherwise an s/s becomes a carrier. */
    fun matchShiny(alleles: Int, shiny: Boolean, random: RandomGenerator): Int = when {
        shiny -> 3
        alleles == 3 -> 1 shl random.nextInt(2)
        else -> alleles
    }

    /** Colour copies with no origin yet (old genomes) count as the given species' own colour. */
    fun resolveColour(g: Genome, species: String) {
        for (i in g.colour.indices) if (g.colour[i].isNone) g.colour[i] = ColourAllele(species, 0)
    }

    // -----------------------------------------------------------------------------------------------------------
    // encoding: one compact string, used both in NBT and (hex-encoded) in the egg's PokemonProperties
    // -----------------------------------------------------------------------------------------------------------

    fun encode(g: Genome): String = buildString {
        append(Genome.ENCODING_VERSION).append(';')
        var bits = 0L
        for (stat in 0 until Genome.NUM_STATS) for (locus in 0 until Genome.IV_LOCI) bits = (bits shl 2) or g.iv[stat][locus].toLong()
        append(java.lang.Long.toHexString(bits)).append(';')
        append(g.coat.joinToString("") { it.toString() }).append(';')
        append(g.shiny).append(';').append(g.kit).append(';')
        append(g.white.joinToString("") { it.toString() }).append(';')
        append(g.colour.joinToString(",") { if (it.isNone) "" else "${it.origin}~${it.delta}" }).append(';')
        append(g.lethal.joinToString(",")).append(';')
        append(g.deadLocus).append(';')
        append(g.blue).append(';')
        append(g.shade.joinToString("") { it.toString() })
    }

    fun decode(text: String): Genome? = runCatching {
        val f = text.split(';')
        require(f[0].toInt() == 1)
        val g = Genome()
        var bits = java.lang.Long.parseUnsignedLong(f[1], 16)
        for (stat in Genome.NUM_STATS - 1 downTo 0) for (locus in Genome.IV_LOCI - 1 downTo 0) {
            g.iv[stat][locus] = (bits and 3).toInt(); bits = bits shr 2
        }
        // Genomes saved before the hue-drift genes have 5 coat loci: the new ones start empty.
        for (i in 0 until Genome.COAT_LOCI) g.coat[i] = (f[2].getOrNull(i)?.digitToInt() ?: 0) and 3
        g.shiny = f[3].toInt() and 3
        g.kit = f[4].toInt() and 3
        for (i in 0 until Genome.WHITE_LOCI) g.white[i] = f[5][i].digitToInt() and 3
        val colours = f[6].split(',')
        for (i in 0 until Genome.COLOUR_COPIES) {
            val c = colours.getOrNull(i).orEmpty()
            g.colour[i] = if (c.isEmpty()) ColourAllele.NONE else c.substringBefore('~').let { ColourAllele(it, ColourAllele.wrap(c.substringAfter('~').toInt())) }
        }
        if (f[7].isNotEmpty()) f[7].split(',').forEach { g.lethal.add(it.toInt()) }
        g.deadLocus = f[8].toInt()
        // Added later: genomes saved before the blue-eye gene have no field 9 and carry none.
        g.blue = (f.getOrNull(9)?.toIntOrNull() ?: 0) and 3
        // Genomes saved before the shade genes have no field 10: one copy at each locus, the species' own shade.
        for (i in 0 until Genome.SHADE_LOCI) g.shade[i] = (f.getOrNull(10)?.getOrNull(i)?.digitToInt() ?: 1) and 3
        g
    }.getOrNull()

    // Hex, not Base64: PokemonProperties parsing may lower-case values.
    fun toProperty(g: Genome): String = HexFormat.of().formatHex(encode(g).toByteArray(Charsets.UTF_8))
    fun fromProperty(text: String): Genome? = runCatching { decode(String(HexFormat.of().parseHex(text.lowercase()), Charsets.UTF_8)) }.getOrNull()

    // -----------------------------------------------------------------------------------------------------------
    // helpers
    // -----------------------------------------------------------------------------------------------------------

    private fun statCopies(g: Genome, stat: Int) = g.iv[stat].sumOf { copies(it) }

    private fun diploid(q: Double, random: RandomGenerator): Int =
        (if (random.nextDouble() < q) 1 else 0) or (if (random.nextDouble() < q) 2 else 0)

    private fun pass(alleles: Int, random: RandomGenerator): Int = (alleles shr random.nextInt(2)) and 1

    private fun passLethal(parent: Genome, random: RandomGenerator): Set<Int> {
        val out = HashSet<Int>()
        for (locus in parent.lethal) if (locus == parent.deadLocus || random.nextBoolean()) out.add(locus)
        return out
    }

    private fun wildColour(species: String, offset: Double, rules: GeneticsRules, random: RandomGenerator): ColourAllele {
        val delta = if (random.nextDouble() < rules.wildFarColourChance) random.nextInt(360) - 180
        else (offset + random.nextGaussian() * rules.wildColourSpread).roundToInt()
        return ColourAllele(species, ColourAllele.wrap(delta))
    }

    private fun mutate(allele: ColourAllele, rules: GeneticsRules, random: RandomGenerator): ColourAllele =
        if (!allele.isNone && random.nextDouble() < rules.colourMutationChance) ColourAllele(allele.origin, random.nextInt(360) - 180) else allele

    private fun poisson(lambda: Double, random: RandomGenerator): Int {
        val l = exp(-lambda)
        var k = 0
        var p = random.nextDouble()
        while (p > l) { k++; p *= random.nextDouble() }
        return k
    }
}
