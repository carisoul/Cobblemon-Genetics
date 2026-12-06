package com.carisoul.genetics

import com.carisoul.genetics.core.Coat
import com.carisoul.genetics.core.CoatPhenotype
import com.carisoul.genetics.core.ColourAllele
import com.carisoul.genetics.core.Genetics
import com.carisoul.genetics.core.Genome
import com.cobblemon.mod.common.Cobblemon
import com.cobblemon.mod.common.pokemon.Pokemon
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import ludichat.cobbreeding.BreedingUtilities
import ludichat.cobbreeding.EggUtilities
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.commands.Commands.literal
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.network.chat.Component

/**
 * Operator commands for testing (permission level 2). Party slots are 1..6.
 *  /genetics inspect <slot>                       print the full genome
 *  /genetics coat <slot> <normal|albino|red|yellow|black|brown>
 *  /genetics piebald <slot> <0..2>
 *  /genetics white <slot> <0..8>
 *  /genetics color <slot> <degrees>               all color copies = own species turned by <degrees>
 *  /genetics shiny <slot> <0..2>                  number of shiny copies
 *  /genetics hue <slot> <none|indigo|verdant>      hue-drift genes (blue, green and purple species)
 *  /genetics breed <slot> <slot>                  an egg from these two, like a pasture would make (hatches fast)
 *  /genetics spawn <count> [species]               wild Pokémon around you with random looks (see WildCommands)
 *  /genetics clearwild [radius]                    removes wild Pokémon
 */
object GeneticsCommands {
    fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        dispatcher.register(
            WildCommands.add(literal("genetics").requires { it.hasPermission(2) })
                .then(literal("inspect").then(argument("slot", IntegerArgumentType.integer(1, 6)).executes { inspect(it) }))
                .then(literal("coat").then(argument("slot", IntegerArgumentType.integer(1, 6))
                    .then(argument("coat", StringArgumentType.word())
                        .suggests { _, b -> SharedSuggestionProvider.suggest(CoatPhenotype.entries.map { it.id }, b) }
                        .executes { edit(it) { g -> setCoat(g, CoatPhenotype.byId(StringArgumentType.getString(it, "coat")) ?: CoatPhenotype.NORMAL) } })))
                .then(literal("piebald").then(argument("slot", IntegerArgumentType.integer(1, 6))
                    .then(argument("copies", IntegerArgumentType.integer(0, 2))
                        .executes { edit(it) { g -> g.kit = (1 shl IntegerArgumentType.getInteger(it, "copies")) - 1 } })))
                .then(literal("blueeyes").then(argument("slot", IntegerArgumentType.integer(1, 6))
                    .then(argument("copies", IntegerArgumentType.integer(0, 2))
                        .executes { edit(it) { g -> g.blue = (1 shl IntegerArgumentType.getInteger(it, "copies")) - 1 } })))
                .then(literal("hue").then(argument("slot", IntegerArgumentType.integer(1, 6))
                    .then(argument("drift", StringArgumentType.word())
                        .suggests { _, b -> SharedSuggestionProvider.suggest(listOf("none", "indigo", "verdant"), b) }
                        .executes { edit(it) { g ->
                            val d = StringArgumentType.getString(it, "drift")
                            g.coat[Coat.INDIGO] = if (d == "indigo") 3 else 0
                            g.coat[Coat.VERDANT] = if (d == "verdant") 3 else 0
                        } })))
                .then(literal("shiny").then(argument("slot", IntegerArgumentType.integer(1, 6))
                    .then(argument("copies", IntegerArgumentType.integer(0, 2))
                        .executes { edit(it) { g -> g.shiny = (1 shl IntegerArgumentType.getInteger(it, "copies")) - 1 } })))
                .then(literal("white").then(argument("slot", IntegerArgumentType.integer(1, 6))
                    .then(argument("level", IntegerArgumentType.integer(0, 8))
                        .executes { edit(it) { g ->
                            var left = IntegerArgumentType.getInteger(it, "level")
                            for (i in g.white.indices) { val c = minOf(2, left); g.white[i] = (1 shl c) - 1; left -= c }
                        } })))
                .then(literal("shade").then(argument("slot", IntegerArgumentType.integer(1, 6))
                    .then(argument("level", IntegerArgumentType.integer(-4, 4))
                        .executes { edit(it) { g ->
                            // Light copies = level + 4, spread over the loci as evenly as possible.
                            var left = IntegerArgumentType.getInteger(it, "level") + Genome.SHADE_LOCI
                            for (i in g.shade.indices) { val c = minOf(2, (left + (g.shade.size - i) - 1) / (g.shade.size - i)); g.shade[i] = (1 shl c) - 1; left -= c }
                        } })))
                .then(literal("color").then(argument("slot", IntegerArgumentType.integer(1, 6))
                    .then(argument("degrees", IntegerArgumentType.integer(-180, 180))
                        .executes { ctx -> edit(ctx) { g, p ->
                            val d = ColourAllele.wrap(IntegerArgumentType.getInteger(ctx, "degrees"))
                            for (i in g.colour.indices) g.colour[i] = ColourAllele(PokemonGenes.speciesId(p), d)
                        } })))
                .then(literal("sun").then(argument("slot", IntegerArgumentType.integer(1, 6))
                    .then(argument("level", IntegerArgumentType.integer(0, Sunbleach.LEVELS)).executes { ctx ->
                        val pokemon = party(ctx, "slot") ?: return@executes fail(ctx, "No Pokémon in that slot.")
                        Sunbleach.set(pokemon, IntegerArgumentType.getInteger(ctx, "level"))
                        ctx.source.sendSuccess({ Component.literal("${pokemon.species.name}: sunbleach ${Sunbleach.level(pokemon)}/${Sunbleach.LEVELS}") }, false)
                        1
                    })))
                .then(literal("breed").then(argument("a", IntegerArgumentType.integer(1, 6))
                    .then(argument("b", IntegerArgumentType.integer(1, 6)).executes { breed(it) })))
        )
    }

    private fun party(ctx: CommandContext<CommandSourceStack>, name: String): Pokemon? {
        val player = ctx.source.playerOrException
        return Cobblemon.storage.getParty(player).get(IntegerArgumentType.getInteger(ctx, name) - 1)
    }

    private fun setCoat(g: Genome, coat: CoatPhenotype) {
        for (i in 0..Coat.TYRP1) g.coat[i] = 0
        when (coat) {
            CoatPhenotype.ALBINO -> g.coat[Coat.TYR] = 3
            CoatPhenotype.RED -> { g.coat[Coat.MC1R] = 3; g.coat[Coat.INTENSITY] = 0 }
            CoatPhenotype.YELLOW -> { g.coat[Coat.MC1R] = 3; g.coat[Coat.INTENSITY] = 3 }
            CoatPhenotype.BLACK -> { g.coat[Coat.ASIP] = 3; g.coat[Coat.TYRP1] = 0 }
            CoatPhenotype.BROWN -> g.coat[Coat.TYRP1] = 3
            CoatPhenotype.NORMAL -> {}
        }
    }

    private fun edit(ctx: CommandContext<CommandSourceStack>, change: (Genome) -> Unit): Int = edit(ctx) { g, _ -> change(g) }

    private fun edit(ctx: CommandContext<CommandSourceStack>, change: (Genome, Pokemon) -> Unit): Int {
        val pokemon = party(ctx, "slot") ?: return fail(ctx, "No Pokémon in that slot")
        val genome = PokemonGenes.get(pokemon)
        change(genome, pokemon)
        PokemonGenes.set(pokemon, genome)
        ctx.source.sendSuccess({ Component.literal("Updated ${pokemon.species.name}: ${describe(pokemon, genome)}") }, false)
        return 1
    }

    private fun inspect(ctx: CommandContext<CommandSourceStack>): Int {
        val pokemon = party(ctx, "slot") ?: return fail(ctx, "No Pokémon in that slot")
        val g = PokemonGenes.get(pokemon)
        val lines = listOf(
            "${pokemon.species.name}: ${describe(pokemon, g)}",
            "coat loci " + Coat.NAMES.indices.joinToString(" ") { "${Coat.NAMES[it]}=${copiesText(g.coat[it])}" },
            "shiny ${copiesText(g.shiny)}, piebald ${copiesText(g.kit)}, blue eyes ${copiesText(g.blue)}, white level ${Genetics.whiteLevel(g)}, shade ${shadeText(Genetics.shade(g))}",
            "IVs " + Genetics.ivs(g).joinToString("/"),
            "color " + g.colour.joinToString(" ") { "${it.origin.substringAfter(':')}${if (it.delta >= 0) "+" else ""}${it.delta}" },
            "lethal carried ${g.lethal.size}${if (g.deadLocus != 0) " (DEAD at ${g.deadLocus})" else ""}, swabbed ${PokemonGenes.isSwabbed(pokemon)}",
        )
        lines.forEach { l -> ctx.source.sendSuccess({ Component.literal(l) }, false) }
        return 1
    }

    private fun breed(ctx: CommandContext<CommandSourceStack>): Int {
        val a = party(ctx, "a") ?: return fail(ctx, "No Pokémon in the first slot")
        val b = party(ctx, "b") ?: return fail(ctx, "No Pokémon in the second slot")
        val properties = BreedingUtilities.chooseEgg(listOf(a, b)) ?: return fail(ctx, "Those two can't breed")
        val egg = EggUtilities.getEggFromPokemonProperties(properties, 100) ?: return fail(ctx, "Couldn't make the egg")
        ctx.source.playerOrException.inventory.add(egg)
        ctx.source.sendSuccess({ Component.literal("Egg: ${properties.species} (hatches in a few seconds)") }, false)
        return 1
    }

    fun describe(pokemon: Pokemon, g: Genome): String {
        val parts = mutableListOf(Genetics.coat(g).id)
        if (Genetics.piebald(g) > 0) parts += "piebald ×${Genetics.piebald(g)}"
        if (Genetics.whiteLevel(g) > 0) parts += "white ${Genetics.whiteLevel(g)}"
        if (Genetics.blueEyes(g)) parts += "blue eyes"
        if (Genetics.liverNose(g)) parts += "liver nose"
        if (Genetics.shade(g) != 0 && Genetics.coat(g) != CoatPhenotype.ALBINO) parts += "shade ${shadeText(Genetics.shade(g))}"
        when (Genetics.hueDrift(g)) { 1 -> parts += "indigo drift"; -1 -> parts += "verdant drift" }
        if (Genetics.isShiny(g)) parts += "shiny"
        if (!PokemonGenes.expressesColour(pokemon)) parts += "(color genes not shown: this species can't breed)"
        return parts.joinToString(", ")
    }

    /** -4..+4 as "+2 (lighter)", "-1 (darker)" or "0". */
    fun shadeText(shade: Int) = when {
        shade > 0 -> "+$shade (lighter)"
        shade < 0 -> "$shade (darker)"
        else -> "0"
    }

    private fun copiesText(alleles: Int) = when (alleles) { 0 -> "0"; 3 -> "2"; else -> "1" }

    private fun fail(ctx: CommandContext<CommandSourceStack>, message: String): Int {
        ctx.source.sendFailure(Component.literal(message)); return 0
    }
}
