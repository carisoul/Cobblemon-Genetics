package com.carisoul.genetics

import net.fabricmc.loader.api.FabricLoader

/**
 * The Patchouli guide book (A Breeder's Guide to Genetics). Patchouli is optional: without it the book and its recipe
 * simply don't load. Its entries on IV genes, Ditto clones, the inbreeding penalty and breeding-only color genes are hidden when
 * those options are off, through Patchouli config flags set here (by reflection, so there is no compile dependency).
 *
 * The flags come from the config this game reads at start-up: right in single player; on a server with different
 * settings the book may show an entry the server has turned off.
 */
object GuideBook {
    fun setFlags(config: GeneticsConfig) {
        if (!FabricLoader.getInstance().isModLoaded("patchouli")) return
        runCatching {
            val api = Class.forName("vazkii.patchouli.api.PatchouliAPI").getMethod("get").invoke(null)
            val set = Class.forName("vazkii.patchouli.api.PatchouliAPI\$IPatchouliAPI")
                .getMethod("setConfigFlag", String::class.java, Boolean::class.javaPrimitiveType)
            fun flag(name: String, value: Boolean) = set.invoke(api, "${GeneticsMod.MOD_ID}:$name", value)
            flag("iv_genes", config.ivGenes)
            flag("ditto_clones", config.dittoClones)
            flag("inbreeding_penalty", config.inbreedingPenalty)
            flag("color_needs_breeding", config.colourGenesNeedBreeding)
        }.onFailure { GeneticsMod.LOGGER.warn("Couldn't set the guide book's Patchouli flags", it) }
    }
}
