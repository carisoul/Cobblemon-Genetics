package com.carisoul.genetics.mixin.client;

import com.carisoul.genetics.client.CoatTextures;
import com.cobblemon.mod.common.client.render.ModelLayer;
import com.cobblemon.mod.common.client.render.VaryingRenderableResolver;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every Pokémon texture (world, party, summary, PC) is picked here: swap in the genetically painted copy. */
@Mixin(value = VaryingRenderableResolver.class, remap = false)
public abstract class VaryingRenderableResolverMixin {
    @Inject(method = "getResolvedTexture", at = @At("RETURN"), cancellable = true)
    private void cg$paintTexture(PosableState state, CallbackInfoReturnable<ResourceLocation> cir) {
        cir.setReturnValue(CoatTextures.texture(cir.getReturnValue(), (VaryingRenderableResolver) (Object) this, state, false));
    }

    @Inject(method = "getResolvedLayers", at = @At("RETURN"), cancellable = true)
    private void cg$paintLayers(PosableState state, CallbackInfoReturnable<Iterable<ModelLayer>> cir) {
        cir.setReturnValue(CoatTextures.layers(cir.getReturnValue(), (VaryingRenderableResolver) (Object) this, state));
    }
}
