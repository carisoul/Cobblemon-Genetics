package com.carisoul.genetics.mixin;

import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Pokemon;
import kotlin.Pair;
import ludichat.cobbreeding.BreedingUtilities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/** Cobbreeding's private egg helpers, used when the baby takes the father's species. */
@Mixin(value = BreedingUtilities.class, remap = false)
public interface BreedingUtilitiesInvoker {
    @Invoker("calcEggMoves")
    List<String> cg$calcEggMoves(Pair<? extends Pokemon, ? extends Pokemon> parents, FormData child);

    @Invoker("calcAbility")
    String cg$calcAbility(FormData child, Pair<? extends Pokemon, ? extends Pokemon> parents);

    @Invoker("calcBall")
    String cg$calcBall(Pair<? extends Pokemon, ? extends Pokemon> parents);
}
