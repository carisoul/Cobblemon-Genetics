package com.carisoul.genetics

import com.cobblemon.mod.common.api.item.PokemonSelectingItem
import com.cobblemon.mod.common.item.battle.BagItem
import com.cobblemon.mod.common.pokemon.Pokemon
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.Level

/**
 * DNA Swab Test: pick a Pokémon from your party, the way Potions work. Used up; that Pokémon's full set of genes stays
 * visible in its Genes tab from then on. Eggs are items in Cobbreeding, not Pokémon, so they can't be swabbed.
 */
class DnaSwabItem(properties: Properties) : Item(properties), PokemonSelectingItem {
    override val bagItem: BagItem? = null

    override fun canUseOnPokemon(stack: ItemStack, pokemon: Pokemon): Boolean = !PokemonGenes.isSwabbed(pokemon)

    override fun applyToPokemon(player: ServerPlayer, stack: ItemStack, pokemon: Pokemon): InteractionResultHolder<ItemStack> {
        if (PokemonGenes.isSwabbed(pokemon)) {
            player.sendSystemMessage(Component.translatable("item.cobblemon_genetics.dna_swab_test.already", pokemon.getDisplayName(false)))
            return InteractionResultHolder.fail(stack)
        }
        PokemonGenes.get(pokemon)
        PokemonGenes.setSwabbed(pokemon)
        if (!player.isCreative) stack.shrink(1)
        player.level().playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 1.2f)
        player.sendSystemMessage(Component.translatable("item.cobblemon_genetics.dna_swab_test.done", pokemon.getDisplayName(false)))
        GeneticsNetwork.sendGenes(player, pokemon)
        return InteractionResultHolder.success(stack)
    }

    override fun use(level: Level, player: Player, hand: InteractionHand): InteractionResultHolder<ItemStack> {
        val stack = player.getItemInHand(hand)
        if (player is ServerPlayer) return use(player, stack)
        return InteractionResultHolder.success(stack)
    }

    override fun appendHoverText(stack: ItemStack, context: TooltipContext, tooltip: MutableList<Component>, flag: TooltipFlag) {
        tooltip += Component.translatable("item.cobblemon_genetics.dna_swab_test.tooltip").withStyle(net.minecraft.ChatFormatting.GRAY)
    }
}
