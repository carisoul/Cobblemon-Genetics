package com.carisoul.genetics.mixin.client;

import com.carisoul.genetics.client.GenesWidget;
import com.cobblemon.mod.common.client.gui.summary.Summary;
import com.cobblemon.mod.common.client.gui.summary.widgets.screens.SummaryTab;
import com.cobblemon.mod.common.pokemon.Pokemon;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Adds a fifth "Genes" tab to Cobblemon's summary screen, after Info, Moves, Stats and Marks. */
@Mixin(Summary.class)
public abstract class SummaryMixin extends Screen {
    @Unique private static final int GENES = 4;
    // Genes tab icon, 17x17 like Cobblemon's own tab icons.
    @Unique private static final ResourceLocation GENES_ICON =
            ResourceLocation.fromNamespaceAndPath("cobblemon_genetics", "textures/gui/summary/summary_tab_icon_genes.png");

    @Shadow(remap = false) private AbstractWidget mainScreen;
    @Shadow(remap = false) private int mainScreenIndex;
    @Shadow(remap = false) private Pokemon selectedPokemon;
    @Shadow(remap = false) @SuppressWarnings("MismatchedQueryAndUpdateOfCollection") private List<SummaryTab> summaryTabs;

    protected SummaryMixin(Component title) { super(title); }

    @Inject(method = "init", at = @At("HEAD"))
    private void cg$beforeInit(CallbackInfo ci) {
        // Cobblemon's init only knows tabs 0..3; reopen on Info and switch back to Genes after.
        if (mainScreenIndex >= GENES) mainScreenIndex = 0;
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void cg$addGenesTab(CallbackInfo ci) {
        int left = (this.width - 331) / 2;
        int top = (this.height - 161) / 2;
        SummaryTab tab = new SummaryTab(left + 78, top - 1, Component.translatable("cobblemon_genetics.ui.genes"), GENES_ICON,
                button -> cg$showGenes());
        summaryTabs.add(tab);
        this.addRenderableWidget(tab);
        // Cobblemon spaces its four 39-wide tabs 31 apart (x 78..210, the width of the dark tab bar). Five tabs fit in
        // the same bar 23 apart: only the selected tab draws its background, so they never cover each other's icons.
        for (int i = 0; i < summaryTabs.size(); i++) summaryTabs.get(i).setX(left + 78 + i * TAB_STEP);
    }

    @Unique private static final int TAB_STEP = 23;

    @Inject(method = "displayMainScreen", at = @At("HEAD"), cancellable = true, remap = false)
    private void cg$displayMainScreen(int index, CallbackInfo ci) {
        if (index != GENES) return;
        cg$showGenes();
        ci.cancel();
    }

    @Unique
    private void cg$showGenes() {
        int left = (this.width - 331) / 2;
        int top = (this.height - 161) / 2;
        if (mainScreen != null) this.removeWidget(mainScreen);
        for (int i = 0; i < summaryTabs.size(); i++) summaryTabs.get(i).toggleTab(i == GENES);
        mainScreenIndex = GENES;
        mainScreen = new GenesWidget(left + 77, top + 12, selectedPokemon);
        this.addRenderableWidget(mainScreen);
    }
}
