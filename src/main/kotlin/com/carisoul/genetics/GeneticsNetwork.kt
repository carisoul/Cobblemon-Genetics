package com.carisoul.genetics

import com.carisoul.genetics.core.Genetics
import com.cobblemon.mod.common.Cobblemon
import com.cobblemon.mod.common.pokemon.Pokemon
import io.netty.buffer.ByteBuf
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.core.UUIDUtil
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import java.util.UUID

/** The client asks for one of its own Pokémon's genes (Genes tab). */
data class GenesRequestPayload(val pokemon: UUID) : CustomPacketPayload {
    override fun type() = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<GenesRequestPayload>(ResourceLocation.fromNamespaceAndPath(GeneticsMod.MOD_ID, "genes_request"))
        val CODEC: StreamCodec<ByteBuf, GenesRequestPayload> = UUIDUtil.STREAM_CODEC.map(::GenesRequestPayload, GenesRequestPayload::pokemon)
    }
}

/**
 * The answer. [genome] is the full encoded genome only when the Pokémon has been swabbed; otherwise it is empty and
 * [visible] holds what can be seen without a test ("coat;piebald;white;shiny").
 */
data class GenesPayload(
    val pokemon: UUID,
    val swabbed: Boolean,
    val genome: String,
    val visible: String,
    val ivGenes: Boolean,
    val inbreedingPenalty: Boolean,
) : CustomPacketPayload {
    override fun type() = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<GenesPayload>(ResourceLocation.fromNamespaceAndPath(GeneticsMod.MOD_ID, "genes"))
        val CODEC: StreamCodec<ByteBuf, GenesPayload> = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, GenesPayload::pokemon,
            ByteBufCodecs.BOOL, GenesPayload::swabbed,
            ByteBufCodecs.STRING_UTF8, GenesPayload::genome,
            ByteBufCodecs.STRING_UTF8, GenesPayload::visible,
            ByteBufCodecs.BOOL, GenesPayload::ivGenes,
            ByteBufCodecs.BOOL, GenesPayload::inbreedingPenalty,
            ::GenesPayload,
        )
    }
}

object GeneticsNetwork {
    fun register() {
        PayloadTypeRegistry.playC2S().register(GenesRequestPayload.TYPE, GenesRequestPayload.CODEC)
        PayloadTypeRegistry.playS2C().register(GenesPayload.TYPE, GenesPayload.CODEC)
        ServerPlayNetworking.registerGlobalReceiver(GenesRequestPayload.TYPE) { payload, context ->
            val player = context.player()
            val pokemon = findOwned(player, payload.pokemon) ?: return@registerGlobalReceiver
            sendGenes(player, pokemon)
        }
    }

    fun findOwned(player: ServerPlayer, id: UUID): Pokemon? =
        Cobblemon.storage.getParty(player).find { it.uuid == id }
            ?: Cobblemon.storage.getPC(player).find { it.uuid == id }

    fun sendGenes(player: ServerPlayer, pokemon: Pokemon) {
        val config = GeneticsConfig.instance
        val genome = PokemonGenes.get(pokemon)
        val swabbed = PokemonGenes.isSwabbed(pokemon)
        val expresses = PokemonGenes.expressesColour(pokemon)
        val visible = listOf(
            if (expresses) Genetics.coat(genome).id else "normal",
            if (expresses) Genetics.piebald(genome) else 0,
            if (expresses) Genetics.whiteLevel(genome) else 0,
            Genetics.isShiny(genome),
            if (expresses && config.sunbleach && Sunbleach.shows(Genetics.coat(genome))) Sunbleach.level(pokemon) else -1,
            expresses && Genetics.blueEyes(genome),
            if (expresses && Genetics.coat(genome) == com.carisoul.genetics.core.CoatPhenotype.NORMAL) Genetics.hueDrift(genome) else 0,
            if (expresses && Genetics.coat(genome) != com.carisoul.genetics.core.CoatPhenotype.ALBINO) Genetics.shade(genome) else 0,
        ).joinToString(";")
        ServerPlayNetworking.send(
            player,
            GenesPayload(pokemon.uuid, swabbed, if (swabbed) Genetics.encode(genome) else "", visible, config.ivGenes, config.inbreedingPenalty),
        )
    }
}
