package com.carisoul.genetics.mixin;

import com.carisoul.genetics.BreedingHooks;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Pokemon;
import kotlin.Pair;
import ludichat.cobbreeding.BreedingUtilities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;
import java.util.List;

/**
 * Cobbreeding picks the parent pair inside chooseEgg and passes it to calcEggMoves first: remember it there, then let
 * {@link BreedingHooks} add the genes (and maybe switch species) when chooseEgg returns.
 */
@Mixin(value = BreedingUtilities.class, remap = false)
public abstract class BreedingUtilitiesMixin {
    @Unique
    private static final ThreadLocal<Pair<Pokemon, Pokemon>> cg$parents = new ThreadLocal<>();

    @SuppressWarnings("unchecked")
    @Inject(method = "calcEggMoves", at = @At("HEAD"))
    private void cg$rememberParents(Pair<? extends Pokemon, ? extends Pokemon> parents, FormData child,
                                    CallbackInfoReturnable<List<String>> cir) {
        if (cg$parents.get() == null) cg$parents.set((Pair<Pokemon, Pokemon>) parents);
    }

    @Inject(method = "chooseEgg(Ljava/util/Collection;)Lcom/cobblemon/mod/common/api/pokemon/PokemonProperties;",
            at = @At("HEAD"))
    private static void cg$start(Collection<?> eggs, CallbackInfoReturnable<PokemonProperties> cir) {
        cg$parents.remove();
    }

    @Inject(method = "chooseEgg(Ljava/util/Collection;)Lcom/cobblemon/mod/common/api/pokemon/PokemonProperties;",
            at = @At("RETURN"))
    private static void cg$addGenes(Collection<?> eggs, CallbackInfoReturnable<PokemonProperties> cir) {
        Pair<Pokemon, Pokemon> parents = cg$parents.get();
        cg$parents.remove();
        BreedingHooks.afterChooseEgg(cir.getReturnValue(), parents);
    }
}
