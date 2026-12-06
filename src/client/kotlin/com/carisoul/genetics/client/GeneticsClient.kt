package com.carisoul.genetics.client

import com.carisoul.genetics.GenesPayload
import com.carisoul.genetics.GeneticsMod
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.fabric.api.resource.ResourceManagerHelper
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener
import net.minecraft.client.Minecraft
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.resources.ResourceManager

object GeneticsClient : ClientModInitializer {
    override fun onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(GenesPayload.TYPE) { payload, _ -> GenesCache.put(payload) }

        // Painted textures are rebuilt from the new resources after a resource reload (F3+T, pack changes).
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(object : SimpleSynchronousResourceReloadListener {
            override fun getFabricId(): ResourceLocation = ResourceLocation.fromNamespaceAndPath(GeneticsMod.MOD_ID, "painted_textures")
            override fun onResourceManagerReload(manager: ResourceManager) {
                Minecraft.getInstance().execute { CoatTextures.clear() }
            }
        })
    }
}
