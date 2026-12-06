package com.carisoul.genetics

import com.carisoul.genetics.core.Genetics
import com.cobblemon.mod.common.api.pokemon.PokemonProperties
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.commands.Commands.literal
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.network.chat.Component
import net.minecraft.world.level.entity.EntityTypeTest
import net.minecraft.world.level.levelgen.Heightmap
import java.util.SplittableRandom

/**
 * Demonstration commands (operators), also called by the Cobblemon Genetics Tools datapack:
 *  /genetics spawn <count> [species]   wild Pokémon around you with random look genes, like the Gene Wand
 *  /genetics clearwild [radius]         removes wild Pokémon (not owned ones, not ones in battle)
 */
object WildCommands {
    private const val MAX_SPAWN = 100
    private const val SPAWN_RADIUS = 10

    fun add(root: LiteralArgumentBuilder<CommandSourceStack>): LiteralArgumentBuilder<CommandSourceStack> = root
        .then(literal("spawn").then(argument("count", IntegerArgumentType.integer(1, MAX_SPAWN))
            .executes { spawn(it, null) }
            .then(argument("species", StringArgumentType.word())
                .suggests { _, b -> SharedSuggestionProvider.suggest(breedable().map { it.resourceIdentifier.path }, b) }
                .executes { spawn(it, StringArgumentType.getString(it, "species")) })))
        .then(literal("clearwild")
            .executes { clear(it, null) }
            .then(argument("radius", IntegerArgumentType.integer(1, 1000)).executes { clear(it, IntegerArgumentType.getInteger(it, "radius")) }))

    /** Species that can breed, so their colour genes show (Legendaries and other Undiscovered ones look normal). */
    private fun breedable() = PokemonSpecies.implemented.filter { PokemonGenes.canBreed(it) }

    private fun spawn(ctx: CommandContext<CommandSourceStack>, speciesName: String?): Int {
        val source = ctx.source
        val level = source.level
        val count = IntegerArgumentType.getInteger(ctx, "count")
        val pool = if (speciesName == null) breedable() else listOfNotNull(PokemonSpecies.getByName(speciesName.lowercase()))
        if (pool.isEmpty()) { source.sendFailure(Component.literal("Unknown species: $speciesName")); return 0 }
        val random = SplittableRandom()
        val centre = source.position
        var spawned = 0
        repeat(count) {
            val species = pool[random.nextInt(pool.size)]
            val entity = runCatching {
                PokemonProperties.parse("${species.resourceIdentifier} level=${5 + random.nextInt(26)}").createEntity(level)
            }.getOrNull() ?: return@repeat
            val pokemon = entity.pokemon
            PokemonGenes.set(pokemon, Genetics.shuffle(PokemonGenes.wild(pokemon), PokemonGenes.speciesId(pokemon), random))
            val x = centre.x.toInt() + random.nextInt(-SPAWN_RADIUS, SPAWN_RADIUS + 1)
            val z = centre.z.toInt() + random.nextInt(-SPAWN_RADIUS, SPAWN_RADIUS + 1)
            val y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)
            entity.moveTo(x + 0.5, y.toDouble(), z + 0.5, random.nextFloat() * 360f, 0f)
            if (level.addFreshEntity(entity)) spawned++
        }
        source.sendSuccess({ Component.literal("Spawned $spawned wild Pokémon with random genes") }, true)
        return spawned
    }

    private fun clear(ctx: CommandContext<CommandSourceStack>, radius: Int?): Int {
        val source = ctx.source
        val centre = source.position
        val targets = source.level.getEntities(EntityTypeTest.forClass(PokemonEntity::class.java)) { e ->
            e.pokemon.isWild() && !e.isBattling && (radius == null || e.position().distanceTo(centre) <= radius)
        }
        targets.forEach { it.discard() }
        source.sendSuccess({ Component.literal("Removed ${targets.size} wild Pokémon" + (radius?.let { " within $it blocks" } ?: "")) }, true)
        return targets.size
    }
}
