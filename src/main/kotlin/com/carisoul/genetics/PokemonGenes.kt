package com.carisoul.genetics

import com.carisoul.genetics.core.CoatPhenotype
import com.carisoul.genetics.core.Genetics
import com.carisoul.genetics.core.Genome
import com.cobblemon.mod.common.Cobblemon
import com.cobblemon.mod.common.api.pokemon.stats.Stats
import com.cobblemon.mod.common.pokemon.Pokemon
import java.util.SplittableRandom
import kotlin.math.sqrt

/**
 * Where a Pokémon's genome lives: a string in Cobblemon's persistent data (saved with the Pokémon, never sent to
 * clients). What the Pokémon looks like is sent to clients as aspects that start with [ASPECT_PREFIX].
 */
object PokemonGenes {
    const val DATA_KEY = "cobblemon_genetics"
    private const val GENOME = "genome"
    private const val SWABBED = "swabbed"

    const val ASPECT_PREFIX = "cg_"
    const val COAT_ASPECT = "cg_coat_"
    const val PIEBALD_ASPECT = "cg_pie_"
    const val WHITE_ASPECT = "cg_white_"
    /** The shade genes, -4 (darkest) to +4 (lightest), when not 0: cg_shade_2, cg_shade_-1. */
    const val SHADE_ASPECT = "cg_shade_"
    const val COLOUR_ASPECT = "cg_col"
    /** An albino that keeps its yellow, orange and red (reptiles, amphibians, fish, birds, insects). */
    const val ALBINO_KEEPS_YELLOW_ASPECT = "cg_albino_yellow"
    const val ALBINO_BLUE_EYES_ASPECT = "cg_albino_blue"
    /** The blue-eye gene (two copies): blue eyes on any coat. */
    const val BLUE_EYES_ASPECT = "cg_blue_eyes"
    /** A red or yellow coat over two brown copies: a liver-brown nose instead of a dark one. */
    const val LIVER_NOSE_ASPECT = "cg_liver_nose"
    const val WHITE_IS_COAT_ASPECT = "cg_whitecoat"
    /** The species' colourful markings are dye (Furfrou's trims): coats keep them. */
    const val DYE_ASPECT = "cg_dyed"
    /** The hue-drift genes on a normal coat: cg_hue_up (indigo) or cg_hue_down (verdant). */
    const val HUE_UP_ASPECT = "cg_hue_up"
    const val HUE_DOWN_ASPECT = "cg_hue_down"

    val config get() = GeneticsConfig.instance

    val STATS = arrayOf(Stats.HP, Stats.ATTACK, Stats.DEFENCE, Stats.SPECIAL_ATTACK, Stats.SPECIAL_DEFENCE, Stats.SPEED)

    fun speciesId(pokemon: Pokemon): String = pokemon.species.resourceIdentifier.toString()

    /**
     * Whether this Pokémon shows colour genes (coat, colour, white, piebald, blue eyes): not one listed in the config,
     * and (unless turned off) one that can breed, or will once it evolves.
     */
    fun expressesColour(pokemon: Pokemon): Boolean =
        config.expressesColour(speciesId(pokemon)) && (!config.colourGenesNeedBreeding || canBreed(pokemon.species))

    private val breeds = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    /**
     * Not in the Undiscovered egg group (legendaries, mythicals, Paradox Pokémon ...), or a baby in it that evolves
     * into a species that can breed (Pichu, Togepi, Riolu ...).
     */
    fun canBreed(species: com.cobblemon.mod.common.pokemon.Species, depth: Int = 0): Boolean =
        breeds.getOrPut(species.resourceIdentifier.toString()) {
            if (com.cobblemon.mod.common.api.pokemon.egg.EggGroup.UNDISCOVERED !in species.eggGroups) return@getOrPut true
            depth < 4 && species.evolutions.any { evo ->
                val next = evo.result.species?.let { com.cobblemon.mod.common.api.pokemon.PokemonSpecies.getByName(it.substringAfter(':')) }
                next != null && next != species && canBreed(next, depth + 1)
            }
        }

    fun shinyAlleleFrequency(): Double = 1.0 / sqrt(Cobblemon.config.shinyRate.toDouble().coerceAtLeast(1.0))

    fun has(pokemon: Pokemon): Boolean = pokemon.persistentData.getCompound(DATA_KEY).contains(GENOME)

    /** The genome, or null if this Pokémon has none yet. */
    fun peek(pokemon: Pokemon): Genome? {
        val text = pokemon.persistentData.getCompound(DATA_KEY).getString(GENOME)
        return if (text.isEmpty()) null else Genetics.decode(text)?.also { Genetics.resolveColour(it, speciesId(pokemon)) }
    }

    /** The genome; a Pokémon that has none gets one that keeps its current look (old saves, commands, trades). */
    fun get(pokemon: Pokemon): Genome = peek(pokemon) ?: legacy(pokemon).also { set(pokemon, it) }

    fun legacy(pokemon: Pokemon): Genome {
        val ivs = IntArray(6) { pokemon.ivs.getOrDefault(STATS[it]) }
        return Genetics.legacy(speciesId(pokemon), ivs, pokemon.shiny, pokemon.uuid.leastSignificantBits)
    }

    fun wild(pokemon: Pokemon): Genome =
        Genetics.wild(speciesId(pokemon), pokemon.shiny, shinyAlleleFrequency(), config.rules(), SplittableRandom())

    /** Stores the genome and makes the Pokémon match it: IVs (when IV genes are on), shininess and look. */
    fun set(pokemon: Pokemon, genome: Genome) {
        val data = pokemon.persistentData.getCompound(DATA_KEY)
        data.putString(GENOME, Genetics.encode(genome))
        pokemon.persistentData.put(DATA_KEY, data)
        applyPhenotype(pokemon, genome)
    }

    fun isSwabbed(pokemon: Pokemon) = pokemon.persistentData.getCompound(DATA_KEY).getBoolean(SWABBED)

    fun setSwabbed(pokemon: Pokemon) {
        val data = pokemon.persistentData.getCompound(DATA_KEY)
        data.putBoolean(SWABBED, true)
        pokemon.persistentData.put(DATA_KEY, data)
    }

    fun applyPhenotype(pokemon: Pokemon, genome: Genome) {
        if (config.ivGenes) {
            val ivs = Genetics.ivs(genome)
            for (i in 0 until 6) if (pokemon.ivs.getOrDefault(STATS[i]) != ivs[i]) pokemon.ivs[STATS[i]] = ivs[i]
        }
        val shiny = Genetics.isShiny(genome)
        if (pokemon.shiny != shiny) pokemon.shiny = shiny

        val aspects = pokemon.forcedAspects.filterNot { it.startsWith(ASPECT_PREFIX) }.toMutableSet()
        aspects += phenotypeAspects(pokemon, genome)
        if (aspects != pokemon.forcedAspects) pokemon.forcedAspects = aspects
    }

    /** Refreshes the look-aspects only (after evolving, the species changed). */
    fun refresh(pokemon: Pokemon) {
        peek(pokemon)?.let { applyPhenotype(pokemon, it) }
    }

    fun phenotypeAspects(pokemon: Pokemon, genome: Genome): Set<String> {
        val species = speciesId(pokemon)
        if (!expressesColour(pokemon)) return emptySet()
        val out = LinkedHashSet<String>()
        val coat = Genetics.coat(genome)
        if (coat != CoatPhenotype.NORMAL) out += COAT_ASPECT + coat.id
        if (coat == CoatPhenotype.ALBINO && config.albinoKeepsYellow(species, pokemon.species.eggGroups.map { it.name }))
            out += ALBINO_KEEPS_YELLOW_ASPECT
        if (coat == CoatPhenotype.ALBINO && config.albinoBlueEyes(species)) out += ALBINO_BLUE_EYES_ASPECT
        if (Genetics.blueEyes(genome)) out += BLUE_EYES_ASPECT
        if (Genetics.liverNose(genome)) out += LIVER_NOSE_ASPECT
        // Hue drift only shows on a normal coat (the client also checks the species is blue, green or purple).
        if (coat == CoatPhenotype.NORMAL) when (Genetics.hueDrift(genome)) { 1 -> out += HUE_UP_ASPECT; -1 -> out += HUE_DOWN_ASPECT }
        if (coat != CoatPhenotype.NORMAL && coat != CoatPhenotype.ALBINO && config.whiteIsCoat(species)) out += WHITE_IS_COAT_ASPECT
        if (config.keepsDye(species)) out += DYE_ASPECT
        Sunbleach.aspect(pokemon, coat)?.let { out += it }
        val pie = Genetics.piebald(genome)
        // The pattern seed comes from the Pokémon's UUID, so every piebald Pokémon has its own patches.
        if (pie > 0) out += "$PIEBALD_ASPECT${pie}_${(pokemon.uuid.mostSignificantBits ushr 40).toString(16)}"
        val white = Genetics.whiteLevel(genome)
        if (white > 0) out += WHITE_ASPECT + white
        // An albino has no pigment to lighten or darken.
        val shade = Genetics.shade(genome)
        if (shade != 0 && coat != CoatPhenotype.ALBINO) out += SHADE_ASPECT + shade
        // Colour copies only need sending when the Pokémon doesn't look like its own species.
        val plain = genome.colour.all { it.origin == species && kotlin.math.abs(it.delta) <= 2 }
        if (!plain) genome.colour.forEachIndexed { i, a -> out += "$COLOUR_ASPECT${i}_${a.delta}_${a.origin}" }
        return out
    }
}
