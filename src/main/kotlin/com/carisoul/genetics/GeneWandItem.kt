package com.carisoul.genetics

import com.carisoul.genetics.core.Genetics
import com.cobblemon.mod.common.api.item.PokemonSelectingItem
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity
import com.cobblemon.mod.common.item.battle.BagItem
import com.cobblemon.mod.common.pokemon.Pokemon
import net.fabricmc.fabric.api.event.player.UseEntityCallback
import net.minecraft.ChatFormatting
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Rarity
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.Level
import java.util.SplittableRandom

/**
 * Gene Wand: a creative-only demonstration tool. Rerolls every look gene of a Pokémon (coat, patterns, eyes, colour,
 * hue drift), keeping its IVs, shininess and broken genes. Use it on a party Pokémon (pick one, like a Potion) or
 * right-click any Pokémon in the world, wild ones included. Not craftable; it never runs out.
 */
class GeneWandItem(properties: Properties) : Item(properties), PokemonSelectingItem {
    override val bagItem: BagItem? = null

    override fun canUseOnPokemon(stack: ItemStack, pokemon: Pokemon): Boolean = true

    override fun applyToPokemon(player: ServerPlayer, stack: ItemStack, pokemon: Pokemon): InteractionResultHolder<ItemStack> {
        shuffle(player, pokemon)
        return InteractionResultHolder.success(stack)
    }

    override fun use(level: Level, player: Player, hand: InteractionHand): InteractionResultHolder<ItemStack> {
        val stack = player.getItemInHand(hand)
        if (player is ServerPlayer) return use(player, stack)
        return InteractionResultHolder.success(stack)
    }

    override fun appendHoverText(stack: ItemStack, context: TooltipContext, tooltip: MutableList<Component>, flag: TooltipFlag) {
        tooltip += Component.translatable("item.cobblemon_genetics.gene_wand.tooltip").withStyle(ChatFormatting.GRAY)
        tooltip += Component.translatable("item.cobblemon_genetics.gene_wand.tooltip2").withStyle(ChatFormatting.DARK_GRAY)
    }

    override fun isFoil(stack: ItemStack) = true

    companion object {
        /** Creative only: in survival the wand does nothing, unless the player is an operator. */
        fun allowed(player: Player) = player.isCreative || player.hasPermissions(2)

        fun shuffle(player: ServerPlayer, pokemon: Pokemon) {
            if (!allowed(player)) {
                player.sendSystemMessage(Component.translatable("item.cobblemon_genetics.gene_wand.creative_only").withStyle(ChatFormatting.GRAY))
                return
            }
            val genome = Genetics.shuffle(PokemonGenes.get(pokemon), PokemonGenes.speciesId(pokemon), SplittableRandom())
            PokemonGenes.set(pokemon, genome)
            player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 1.4f)
            pokemon.entity?.let { e ->
                (e.level() as? ServerLevel)?.sendParticles(ParticleTypes.HAPPY_VILLAGER, e.x, e.y + e.bbHeight * 0.6, e.z, 12, e.bbWidth * 0.5, e.bbHeight * 0.4, e.bbWidth * 0.5, 0.0)
            }
            player.sendSystemMessage(Component.translatable("item.cobblemon_genetics.gene_wand.done",
                pokemon.getDisplayName(false), GeneticsCommands.describe(pokemon, genome)))
            if (pokemon.getOwnerUUID() == player.uuid) GeneticsNetwork.sendGenes(player, pokemon)
        }

        /** Right-clicking a Pokémon in the world (before Cobblemon's own interaction, which would open its menu). */
        fun register() {
            UseEntityCallback.EVENT.register { player, level, hand, entity, _ ->
                val stack = player.getItemInHand(hand)
                if (stack.item !is GeneWandItem || entity !is PokemonEntity) return@register InteractionResult.PASS
                if (player is ServerPlayer && !level.isClientSide) shuffle(player, entity.pokemon)
                InteractionResult.SUCCESS
            }
        }
    }
}
