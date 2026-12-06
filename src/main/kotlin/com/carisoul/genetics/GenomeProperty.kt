package com.carisoul.genetics

import com.carisoul.genetics.core.Genetics
import com.carisoul.genetics.core.Genome
import com.cobblemon.mod.common.api.pokemon.PokemonProperties
import com.cobblemon.mod.common.api.properties.CustomPokemonProperty
import com.cobblemon.mod.common.api.properties.CustomPokemonPropertyType
import com.cobblemon.mod.common.pokemon.Pokemon

/**
 * `cg_genome=<base64>` in a PokemonProperties string. Cobbreeding stores an egg as PokemonProperties text (encrypted by
 * default), so the baby's genome rides along inside the egg and is applied when it hatches.
 */
class GenomeProperty(val genome: Genome) : CustomPokemonProperty {
    override fun asString() = "$KEY=${Genetics.toProperty(genome)}"
    override fun apply(pokemon: Pokemon) = PokemonGenes.set(pokemon, genome.copy())
    override fun matches(pokemon: Pokemon) = PokemonGenes.peek(pokemon) == genome

    companion object Type : CustomPokemonPropertyType<GenomeProperty> {
        const val KEY = "cg_genome"
        override val keys = listOf(KEY)
        override val needsKey = true
        override fun fromString(value: String?): GenomeProperty? = value?.let(Genetics::fromProperty)?.let(::GenomeProperty)
        override fun examples(): Collection<String> = emptyList()

        fun find(properties: PokemonProperties): Genome? =
            properties.customProperties.filterIsInstance<GenomeProperty>().firstOrNull()?.genome

        fun put(properties: PokemonProperties, genome: Genome) {
            properties.customProperties = (properties.customProperties.filterNot { it is GenomeProperty } + GenomeProperty(genome)).toMutableList()
        }
    }
}
