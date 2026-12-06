package com.carisoul.genetics

import com.carisoul.genetics.core.ColourAllele
import com.carisoul.genetics.core.Coat
import com.carisoul.genetics.core.CoatPhenotype
import com.carisoul.genetics.core.Genetics
import com.carisoul.genetics.core.GeneticsRules
import com.carisoul.genetics.core.Genome
import java.util.SplittableRandom
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GeneticsTest {
    private val rules = GeneticsRules()
    private val shinyQ = 1.0 / sqrt(8192.0)

    private fun wild(r: SplittableRandom, species: String = "cobblemon:eevee") = Genetics.wild(species, false, shinyQ, rules, r)

    @Test
    fun encodingRoundTrips() {
        val r = SplittableRandom(1)
        repeat(500) {
            val g = wild(r)
            g.deadLocus = if (it % 7 == 0) 42 else 0
            assertEquals(g, Genetics.decode(Genetics.encode(g)))
            assertEquals(g, Genetics.fromProperty(Genetics.toProperty(g)))
            assertTrue(' ' !in Genetics.toProperty(g) && '=' !in Genetics.toProperty(g))
        }
    }

    @Test
    fun ivsTakeElevenValuesAndPerfectParentsBreedTrue() {
        val r = SplittableRandom(2)
        val seen = HashSet<Int>()
        repeat(5000) { val g = wild(r); for (s in 0 until 6) seen.add(Genetics.iv(g, s)) }
        assertEquals(setOf(0, 3, 6, 9, 12, 16, 19, 22, 25, 28, 31), seen)

        val perfect = wild(r).also { for (s in 0 until 6) Genetics.setIv(it, s, 31, 9) }
        repeat(200) { assertTrue(Genetics.ivs(Genetics.inherit(perfect, perfect.copy(), rules, r)).all { it == 31 }) }
    }

    @Test
    fun setIvRoundsAndIsStable() {
        val g = wild(SplittableRandom(3))
        for (iv in 0..31) {
            Genetics.setIv(g, 0, iv, 77)
            val got = Genetics.iv(g, 0)
            assertTrue(abs(got - iv) <= 2, "iv $iv -> $got")
            val before = g.iv[0].copyOf()
            Genetics.setIv(g, 0, got, 99)
            assertTrue(before.contentEquals(g.iv[0]), "setting the current value changes nothing")
        }
    }

    @Test
    fun twoCarriersGiveAboutOneInFourAlbino() {
        val r = SplittableRandom(4)
        val carrier = wild(r).also { it.coat[Coat.TYR] = 1; it.coat[Coat.MC1R] = 0; it.coat[Coat.ASIP] = 0 }
        val n = 40000
        val albino = (0 until n).count { Genetics.coat(Genetics.inherit(carrier, carrier.copy(), rules, r)) == CoatPhenotype.ALBINO }
        assertTrue(abs(albino.toDouble() / n - 0.25) < 0.01, "albino fraction ${albino.toDouble() / n}")
    }

    @Test
    fun blueEyesAreRecessiveAndOldSavesLoad() {
        val r = SplittableRandom(14)
        val carrier = wild(r).also { it.blue = 1 }
        val n = 40000
        val blue = (0 until n).count { Genetics.blueEyes(Genetics.inherit(carrier, carrier.copy(), rules, r)) }
        assertTrue(abs(blue.toDouble() / n - 0.25) < 0.01, "blue-eyed fraction ${blue.toDouble() / n}")
        val wildBlue = (0 until n).count { Genetics.blueEyes(wild(r)) }
        assertTrue(abs(wildBlue.toDouble() / n - 0.01) < 0.003, "wild blue-eyed fraction ${wildBlue.toDouble() / n}")
        // A genome saved before the gene existed (no 10th field) loads with no copies.
        val g = wild(r).also { it.blue = 3 }
        val old = Genetics.encode(g).substringBeforeLast(';').substringBeforeLast(';')
        assertEquals(0, Genetics.decode(old)!!.blue)
        assertEquals(3, Genetics.decode(Genetics.encode(g))!!.blue)
    }

    @Test
    fun shadeIsAdditiveAndOldSavesKeepTheirShade() {
        val r = SplittableRandom(15)
        // Wild: centred on the species' shade, mostly within two steps.
        val shades = List(20000) { Genetics.shade(wild(r)) }
        assertTrue(abs(shades.average()) < 0.05, "mean wild shade ${shades.average()}")
        assertTrue(shades.count { abs(it) <= 2 } > 0.85 * shades.size)
        // Two lightest parents breed true; lightest x darkest gives the middle.
        val light = wild(r).also { it.shade.fill(3) }
        val dark = wild(r).also { it.shade.fill(0) }
        assertEquals(4, Genetics.shade(Genetics.inherit(light, light.copy(), rules, r)))
        assertEquals(0, Genetics.shade(Genetics.inherit(light, dark, rules, r)))
        // Saved before the shade genes (no 11th field): the species' own shade.
        val old = Genetics.encode(light).substringBeforeLast(';')
        assertEquals(0, Genetics.shade(Genetics.decode(old)!!))
        assertEquals(4, Genetics.shade(Genetics.decode(Genetics.encode(light))!!))
    }

    @Test
    fun epistasis() {
        val g = Genome()
        assertEquals(CoatPhenotype.NORMAL, Genetics.coat(g))
        g.coat[Coat.INTENSITY] = 3
        assertEquals(CoatPhenotype.NORMAL, Genetics.coat(g), "yellow alone shows nothing")
        g.coat[Coat.TYRP1] = 3; assertEquals(CoatPhenotype.BROWN, Genetics.coat(g), "brown shows without black")
        g.coat[Coat.ASIP] = 3; assertEquals(CoatPhenotype.BROWN, Genetics.coat(g))
        g.coat[Coat.TYRP1] = 1; assertEquals(CoatPhenotype.BLACK, Genetics.coat(g))
        g.coat[Coat.MC1R] = 3; assertEquals(CoatPhenotype.YELLOW, Genetics.coat(g))
        g.coat[Coat.INTENSITY] = 2; assertEquals(CoatPhenotype.RED, Genetics.coat(g))
        g.coat[Coat.TYR] = 3; assertEquals(CoatPhenotype.ALBINO, Genetics.coat(g))
    }

    @Test
    fun shinyParentsAlwaysBreedShiny() {
        val r = SplittableRandom(5)
        val a = Genetics.wild("cobblemon:eevee", true, shinyQ, rules, r)
        val b = Genetics.wild("cobblemon:eevee", true, shinyQ, rules, r)
        repeat(200) { assertTrue(Genetics.isShiny(Genetics.inherit(a, b, rules, r))) }
    }

    @Test
    fun wildRatesMatchTheRules() {
        val r = SplittableRandom(6)
        val n = 400_000
        var albino = 0; var piebald = 0; var shinyCarrier = 0
        repeat(n) {
            val g = wild(r)
            if (Genetics.coat(g) == CoatPhenotype.ALBINO) albino++
            if (Genetics.piebald(g) > 0) piebald++
            if (g.shiny != 0) shinyCarrier++
        }
        // 1 in 20,000 -> about 20 in 400,000
        assertTrue(albino in 5..45, "albino $albino")
        println("wild: albino $albino/$n, piebald ${piebald.toDouble() / n}, shiny carriers 1 in ${n / shinyCarrier}")
    }

    @Test
    fun dittoClonesAreExact() {
        val g = wild(SplittableRandom(7))
        assertEquals(g, Genetics.clone(g))
    }

    /** Prints the lethal rates (for the README) and checks they stay in the expected range. */
    @Test
    fun lethalRates() {
        val r = SplittableRandom(8)
        val n = 60_000
        var randomDead = 0; var siblingDead = 0
        repeat(n) {
            if (Genetics.isLethal(Genetics.inherit(wild(r), wild(r), rules, r))) randomDead++
            val mother = wild(r); val father = wild(r)
            val a = Genetics.inherit(mother, father, rules, r); val b = Genetics.inherit(mother, father, rules, r)
            if (Genetics.isLethal(a) || Genetics.isLethal(b)) return@repeat
            if (Genetics.isLethal(Genetics.inherit(a, b, rules, r))) siblingDead++
        }
        println("lethal: random pairs 1 in ${if (randomDead == 0) "∞" else (n / randomDead).toString()}, siblings 1 in ${n / siblingDead}")
        assertTrue(siblingDead.toDouble() / n in 0.04..0.10)
        assertTrue(randomDead.toDouble() / n < 0.002)
    }

    /** Selecting the "reddest" babies each generation moves a colour line: prints how many generations it takes. */
    @Test
    fun colourSelectionMovesTheLine() {
        val r = SplittableRandom(9)
        fun shift(g: Genome) = g.colour.sumOf { it.delta }.toDouble() / Genome.COLOUR_COPIES
        var pool = List(20) { wild(r) }
        var gens = 0
        while (pool.maxOf { shift(it) } < 60 && gens < 60) {
            val parents = pool.sortedByDescending { shift(it) }.take(4)
            pool = List(20) { Genetics.inherit(parents[r.nextInt(4)], parents[r.nextInt(4)], rules, r) }
            gens++
        }
        println("colour: selection reached +60° in $gens generations (best ${pool.maxOf { shift(it) }}°)")
        assertTrue(gens < 60)
    }

    @Test
    fun crossSpeciesCopiesKeepTheirOrigin() {
        val r = SplittableRandom(10)
        val rattata = wild(r, "cobblemon:rattata"); val eevee = wild(r, "cobblemon:eevee")
        val baby = Genetics.inherit(eevee, rattata, rules, r)
        for (locus in 0 until Genome.COLOUR_LOCI) {
            assertEquals("cobblemon:eevee", baby.colour[locus * 2].origin)
            assertEquals("cobblemon:rattata", baby.colour[locus * 2 + 1].origin)
        }
        assertEquals(-180, ColourAllele.wrap(180)); assertEquals(179, ColourAllele.wrap(-181))
    }

    @Test
    fun geneWandShuffle() {
        val random = SplittableRandom(5)
        val base = Genetics.wild("cobblemon:eevee", true, 0.05, GeneticsRules(), random)
        base.shiny = 3
        val seen = HashSet<CoatPhenotype>()
        repeat(300) {
            val g = Genetics.shuffle(base, "cobblemon:eevee", random)
            seen += Genetics.coat(g)
            assertTrue(Genetics.isShiny(g), "shininess kept")
            assertTrue(Genetics.ivs(g).contentEquals(Genetics.ivs(base)), "IVs kept")
            assertEquals(base.lethal, g.lethal, "broken genes kept")
        }
        assertEquals(CoatPhenotype.entries.toSet(), seen, "every coat can come up")
    }
}

class NonFurBoneTest {
    @kotlin.test.Test
    fun bones() {
        val p = com.carisoul.genetics.paint.Painter
        for (b in listOf("fire_mane_head2", "tail_end_on", "cheek_active_left", "flame_front_left", "head_crystal", "tail_end_glow", "captain_brim"))
            kotlin.test.assertTrue(p.isNonFurBone(b), b)
        for (b in listOf("head", "tail_end", "cheek_fluff", "neckfur", "hairtuff_left", "eyelid_left", "lighthouse"))
            kotlin.test.assertFalse(p.isNonFurBone(b), b)
    }

    @Test
    fun hueDrift() {
        val c = com.carisoul.genetics.core.Coat
        val g = Genome()
        kotlin.test.assertEquals(0, Genetics.hueDrift(g))
        g.coat[c.INDIGO] = 3; kotlin.test.assertEquals(1, Genetics.hueDrift(g))
        g.coat[c.VERDANT] = 3; kotlin.test.assertEquals(0, Genetics.hueDrift(g))   // both cancel
        g.coat[c.INDIGO] = 1; kotlin.test.assertEquals(-1, Genetics.hueDrift(g))  // one indigo copy doesn't show
        kotlin.test.assertEquals(g, Genetics.decode(Genetics.encode(g)))
        // A genome saved before the hue-drift genes (5 coat loci) still decodes, with no drift.
        val old = Genetics.encode(Genome()).split(';').toMutableList().also { it[2] = "00000" }.joinToString(";")
        val back = Genetics.decode(old)
        kotlin.test.assertNotNull(back)
        kotlin.test.assertEquals(0, Genetics.hueDrift(back))
    }
}
