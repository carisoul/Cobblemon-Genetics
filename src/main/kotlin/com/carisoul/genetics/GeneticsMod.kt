package com.carisoul.genetics

import com.carisoul.genetics.core.Genetics
import com.cobblemon.mod.common.api.Priority
import com.cobblemon.mod.common.api.events.CobblemonEvents
import com.cobblemon.mod.common.api.properties.CustomPokemonProperty
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents
import net.minecraft.ChatFormatting
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.CreativeModeTabs
import net.minecraft.world.item.Item
import org.slf4j.LoggerFactory

object GeneticsMod : ModInitializer {
    const val MOD_ID = "cobblemon_genetics"
    val LOGGER = LoggerFactory.getLogger("Cobblemon Genetics")

    lateinit var DNA_SWAB_TEST: DnaSwabItem
        private set
    lateinit var GENE_WAND: GeneWandItem
        private set

    override fun onInitialize() {
        GeneticsConfig.load()
        GuideBook.setFlags(GeneticsConfig.instance)
        CustomPokemonProperty.register(GenomeProperty.Type)

        DNA_SWAB_TEST = Registry.register(
            BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(MOD_ID, "dna_swab_test"),
            DnaSwabItem(Item.Properties().stacksTo(16)),
        )
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register { it.accept(DNA_SWAB_TEST) }
        // Gene Wand: creative only (no recipe; works only in creative mode or for operators).
        GENE_WAND = Registry.register(
            BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(MOD_ID, "gene_wand"),
            GeneWandItem(Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC)),
        )
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register { it.accept(GENE_WAND) }
        GeneWandItem.register()

        GeneticsNetwork.register()
        registerEvents()
        CommandRegistrationCallback.EVENT.register { dispatcher, _, _ -> GeneticsCommands.register(dispatcher) }
        LOGGER.info("Cobblemon Genetics loaded")
    }

    private fun registerEvents() {
        // Sunbleaching: count sun exposure of owned Pokémon that are out of their balls (sent out or in a pasture).
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_WORLD_TICK.register { level ->
            if (level.gameTime % Sunbleach.STEP == 0L) Sunbleach.tick(level)
        }
        // Wild Pokémon get random wild genes. Cobblemon has already rolled shininess, so its shiny rate still holds.
        CobblemonEvents.POKEMON_ENTITY_SPAWN.subscribe(Priority.LOW) { event ->
            val pokemon = event.entity.pokemon
            if (!PokemonGenes.has(pokemon)) PokemonGenes.set(pokemon, PokemonGenes.wild(pokemon))
        }
        CobblemonEvents.POKEMON_CAPTURED.subscribe(Priority.NORMAL) { PokemonGenes.get(it.pokemon) }
        CobblemonEvents.EVOLUTION_COMPLETE.subscribe(Priority.NORMAL) { PokemonGenes.refresh(it.pokemon) }

        // Inbreeding penalty: an egg with two copies of the same broken gene never hatches; Cobbreeding then removes it.
        CobblemonEvents.HATCH_EGG_PRE.subscribe(Priority.HIGH) { event ->
            val genome = GenomeProperty.find(event.egg) ?: return@subscribe
            if (GeneticsConfig.instance.inbreedingPenalty && Genetics.isLethal(genome)) {
                event.cancel()
                event.player.sendSystemMessage(Component.translatable("message.cobblemon_genetics.egg_died").withStyle(ChatFormatting.GRAY))
            }
        }
        CobblemonEvents.HATCH_EGG_POST.subscribe(Priority.NORMAL) { PokemonGenes.get(it.pokemon) }
    }
}
