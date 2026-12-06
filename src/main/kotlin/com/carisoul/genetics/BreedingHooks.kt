package com.carisoul.genetics

import com.carisoul.genetics.core.Genetics
import com.carisoul.genetics.mixin.BreedingUtilitiesInvoker
import com.cobblemon.mod.common.api.pokemon.PokemonProperties
import com.cobblemon.mod.common.api.pokemon.egg.EggGroup
import com.cobblemon.mod.common.pokemon.IVs
import com.cobblemon.mod.common.pokemon.Pokemon
import ludichat.cobbreeding.BreedingUtilities
import java.util.SplittableRandom

/**
 * Runs right after Cobbreeding has built an egg (BreedingUtilities.chooseEgg). Cobbreeding passes the parents as
 * Pair(father or Ditto, mother).
 */
object BreedingHooks {
    private val random = SplittableRandom()

    private fun isDitto(pokemon: Pokemon) = EggGroup.DITTO in pokemon.form.eggGroups

    @JvmStatic
    fun afterChooseEgg(properties: PokemonProperties?, parents: kotlin.Pair<Pokemon, Pokemon>?) {
        if (properties == null || parents == null || properties.species == "random") return
        val config = GeneticsConfig.instance
        val father = parents.first
        val mother = parents.second
        val fatherDitto = isDitto(father)
        val motherDitto = isDitto(mother)
        if (fatherDitto && motherDitto) return

        // The baby is the mother's or the father's species, 50/50. Ability, ball and egg moves then come from the
        // parent whose species the baby is: Cobbreeding takes those from the second parent, so swap the pair.
        if (config.speciesFromEitherParent && !fatherDitto && !motherDitto && random.nextBoolean()) {
            val baby = runCatching<com.cobblemon.mod.common.pokemon.FormData?> { BreedingUtilities.getBaby(father.form) }.getOrNull()
            if (baby != null && (baby.species.showdownId() != properties.species || baby.formOnlyShowdownId() != properties.form)) {
                val swapped = kotlin.Pair(mother, father)
                val invoker = (BreedingUtilities as Any) as BreedingUtilitiesInvoker
                properties.species = baby.species.showdownId()
                properties.form = baby.formOnlyShowdownId()
                runCatching { properties.moves = invoker.`cg$calcEggMoves`(swapped, baby) }
                runCatching { properties.ability = invoker.`cg$calcAbility`(baby, swapped) }
                runCatching { properties.pokeball = invoker.`cg$calcBall`(swapped) }
            }
        }

        val child = when {
            (fatherDitto || motherDitto) && config.dittoClones ->
                Genetics.clone(PokemonGenes.get(if (fatherDitto) mother else father))
            else -> Genetics.inherit(PokemonGenes.get(mother), PokemonGenes.get(father), config.rules(), random)
        }

        properties.shiny = Genetics.isShiny(child)
        if (config.ivGenes) {
            val ivs = IVs()
            Genetics.ivs(child).forEachIndexed { i, v -> ivs[PokemonGenes.STATS[i]] = v }
            properties.ivs = ivs
        }
        GenomeProperty.put(properties, child)
    }
}
