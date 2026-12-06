package com.carisoul.genetics

import com.carisoul.genetics.core.CoatPhenotype
import com.carisoul.genetics.core.Genetics
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity
import com.cobblemon.mod.common.pokemon.Pokemon
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.entity.EntityTypeTest

/**
 * Sunbleaching: dark coats (black, brown) fade to a warm brown-black when a Pokémon spends a lot of time out of its
 * ball in the sun, sent out or in a pasture. It isn't genetic and isn't inherited. It builds up only in daylight
 * under open sky (not at night, indoors or in rain) and fades again while the Pokémon is kept in its ball or the PC,
 * as new fur grows in.
 */
object Sunbleach {
    const val ASPECT = "cg_sun_"
    const val LEVELS = 4

    private const val SUN = "sun"
    private const val SEEN = "sunSeen"

    /** How often exposure is counted, in ticks. */
    const val STEP = 100

    /** Daylight ticks out under open sky for full sunbleach: about three in-game days. */
    private val full get() = GeneticsConfig.instance.sunbleachTicks.coerceAtLeast(STEP)

    /** Ticks kept in the ball (or out of sight) to fade fully: about six in-game days. */
    private val fade get() = GeneticsConfig.instance.sunbleachFadeTicks.coerceAtLeast(STEP)

    /** 0 (none) to [LEVELS] (fully sunbleached). */
    fun level(pokemon: Pokemon): Int {
        val sun = pokemon.persistentData.getCompound(PokemonGenes.DATA_KEY).getInt(SUN)
        return ((sun.toLong() * LEVELS + full / 2) / full).toInt().coerceIn(0, LEVELS)
    }

    /** Sets the level directly (command). */
    fun set(pokemon: Pokemon, level: Int) {
        val data = pokemon.persistentData.getCompound(PokemonGenes.DATA_KEY)
        data.putInt(SUN, (full.toLong() * level.coerceIn(0, LEVELS) / LEVELS).toInt())
        pokemon.persistentData.put(PokemonGenes.DATA_KEY, data)
        PokemonGenes.refresh(pokemon)
    }

    /** Whether this coat shows sunbleaching (only dark eumelanin coats do). */
    fun shows(coat: CoatPhenotype) = coat == CoatPhenotype.BLACK || coat == CoatPhenotype.BROWN

    fun aspect(pokemon: Pokemon, coat: CoatPhenotype): String? {
        if (!GeneticsConfig.instance.sunbleach || !shows(coat)) return null
        val level = level(pokemon)
        return if (level > 0) ASPECT + level else null
    }

    /** Counts exposure for every owned Pokémon out in [level]. Called every [STEP] ticks. */
    fun tick(level: ServerLevel) {
        if (!GeneticsConfig.instance.sunbleach) return
        val sunny = level.isDay && !level.isRaining
        for (entity in level.getEntities(EntityTypeTest.forClass(PokemonEntity::class.java)) { true }) {
            runCatching { expose(entity, level, sunny) }
        }
    }

    private fun expose(entity: PokemonEntity, level: ServerLevel, sunny: Boolean) {
        val pokemon = entity.pokemon
        if (pokemon.isWild() || entity.isBattling) return
        val genome = PokemonGenes.peek(pokemon) ?: return
        val data = pokemon.persistentData.getCompound(PokemonGenes.DATA_KEY)
        val before = level(pokemon)
        var sun = data.getInt(SUN)
        val now = level.gameTime
        val seen = data.getLong(SEEN)
        // Not seen for a while: it was in its ball (or out of loaded chunks) since, and the bleach faded meanwhile.
        if (seen > 0 && now - seen > STEP * 3) sun -= ((now - seen) * full / fade).toInt()
        if (sunny && level.canSeeSky(entity.blockPosition().above())) sun += STEP
        data.putInt(SUN, sun.coerceIn(0, full))
        data.putLong(SEEN, now)
        pokemon.persistentData.put(PokemonGenes.DATA_KEY, data)
        if (level(pokemon) != before && shows(Genetics.coat(genome))) PokemonGenes.applyPhenotype(pokemon, genome)
    }
}
