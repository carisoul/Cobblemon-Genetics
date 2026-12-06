package com.carisoul.genetics.client

import com.carisoul.genetics.GeneticsMod
import com.carisoul.genetics.PokemonGenes
import com.carisoul.genetics.core.CoatPhenotype
import com.carisoul.genetics.paint.ColourShift
import com.carisoul.genetics.paint.Geometry
import com.carisoul.genetics.paint.Look
import com.carisoul.genetics.paint.NaturalColour
import com.carisoul.genetics.paint.Painter
import com.cobblemon.mod.common.client.render.ModelLayer
import com.cobblemon.mod.common.client.render.ModelTextureSupplier
import com.cobblemon.mod.common.client.render.VaryingRenderableResolver
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository
import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.ResourceLocation
import com.carisoul.genetics.GeneticsConfig
import java.util.WeakHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Generates the recoloured textures in the game, on each player's computer. Nothing is shipped: the mod only reads the
 * textures Cobblemon (or an add-on) already loaded and paints copies, cached per texture and look.
 */
object CoatTextures {
    /** A painted texture in the cache, with its size for the memory cap. */
    private class Entry(val id: ResourceLocation, val bytes: Long)

    /** Painted textures, least recently seen first (access order), all touched only on the render thread. */
    private val generated = LinkedHashMap<String, Entry>(64, 0.75f, true)
    private var cachedBytes = 0L
    private val pending = HashSet<String>()
    private val failed = HashSet<String>()
    private val naturalColours = HashMap<String, NaturalColour?>()
    private val geometries = HashMap<ResourceLocation, Geometry?>()
    private var geometryFiles: Map<String, ResourceLocation>? = null
    private var counter = 0

    /** Bumped by [clear]: paintings that finish after a resource reload belong to the old textures and are dropped. */
    private var epoch = 0

    /** Painting runs on these background threads, so new looks never stall a frame. */
    private val painters: ExecutorService = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "Cobblemon Genetics painter").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }
    }

    private val maxBytes get() = GeneticsConfig.instance.textureCacheMegabytes.coerceAtLeast(8) * 1024L * 1024L

    fun clear() {
        val tm = Minecraft.getInstance().textureManager
        generated.values.forEach { tm.release(it.id) }
        generated.clear(); cachedBytes = 0; pending.clear(); failed.clear()
        naturalColours.clear(); geometries.clear(); geometryFiles = null
        wrappedLayers.clear()
        epoch++
    }

    /**
     * Called with the texture Cobblemon picked; returns the painted texture when the Pokémon has a genetic look. A look
     * that isn't painted yet is queued for the background painters, and the original texture shows until it's ready
     * (usually a frame or two).
     */
    @JvmStatic
    fun texture(original: ResourceLocation?, resolver: VaryingRenderableResolver, state: PosableState, layer: Boolean = false): ResourceLocation? {
        if (original == null) return null
        val aspects = state.currentAspects
        if (aspects.none { it.startsWith(PokemonGenes.ASPECT_PREFIX) }) return original
        return runCatching {
            val look = look(aspects, resolver.name.toString()) ?: return original
            if (look.isPlain) return original
            // A glow layer stays as it is: glowing parts (Umbreon's rings, flames) keep their colours on every coat.
            if (layer && original.path.contains("emissive")) return original
            val model = runCatching { resolver.getResolvedModel(state) }.getOrNull()
            val key = "$original|$model|$layer|${lookKey(look)}"
            generated[key]?.id ?: run {
                if (key !in failed && key !in pending) queue(key, original, model, look, layer)
                original
            }
        }.getOrElse { original }
    }

    private fun queue(key: String, original: ResourceLocation, model: ResourceLocation?, look: Look, layer: Boolean) {
        pending += key
        // Geometry is parsed (once per model) here on the render thread; its cache isn't shared with the painters.
        val geo = model?.let(::geometry)
        val myEpoch = epoch
        painters.execute {
            val image = runCatching { readImage(original) }.getOrNull()
            val painted = image?.let { img ->
                runCatching {
                    val w = img.width; val h = img.height
                    val px = IntArray(w * h) { i -> abgrToArgb(img.getPixelRGBA(i % w, i / w)) }
                    val out = Painter.paint(px, w, h, geo, look, layer, if (layer) null else glowMask(original, w, h))
                    for (i in out.indices) img.setPixelRGBA(i % w, i / w, argbToAbgr(out[i]))
                    img
                }.getOrNull()
            }
            if (painted == null) image?.close()
            Minecraft.getInstance().execute { finish(key, painted, myEpoch) }
        }
    }

    /**
     * The pixels of [original] that glow: opaque in the texture of the same name with "_emissive" (umbreon.png ->
     * umbreon_emissive.png), when there is one of the same size. Null when there isn't.
     */
    private fun glowMask(original: ResourceLocation, w: Int, h: Int): BooleanArray? = runCatching {
        val id = ResourceLocation.fromNamespaceAndPath(original.namespace, original.path.removeSuffix(".png") + "_emissive.png")
        readImage(id)?.use { img ->
            if (img.width != w || img.height != h) null
            else BooleanArray(w * h) { i -> (img.getPixelRGBA(i % w, i / w) ushr 24) >= 128 }
        }
    }.getOrNull()

    /** Back on the render thread: upload the painted image and make room in the cache. */
    private fun finish(key: String, image: NativeImage?, myEpoch: Int) {
        if (myEpoch != epoch) { image?.close(); return }
        pending -= key
        if (image == null) { failed += key; return }
        val id = ResourceLocation.fromNamespaceAndPath(GeneticsMod.MOD_ID, "generated/${counter++}")
        val bytes = image.width.toLong() * image.height * 4
        Minecraft.getInstance().textureManager.register(id, DynamicTexture(image))
        generated[key] = Entry(id, bytes)
        cachedBytes += bytes
        evict()
    }

    /** Drops the least recently seen textures while the cache is over its memory cap. */
    private fun evict() {
        val tm = Minecraft.getInstance().textureManager
        val it = generated.entries.iterator()
        while (cachedBytes > maxBytes && generated.size > 1 && it.hasNext()) {
            val e = it.next().value
            it.remove()
            cachedBytes -= e.bytes
            tm.release(e.id)
        }
    }

    /** How many painted textures are cached and how much memory they use (for /genetics debug and tests). */
    fun stats() = "${generated.size} textures, ${cachedBytes / 1024} KiB, ${pending.size} painting"

    /** Reads aspects like cg_coat_albino, cg_pie_1_ab12, cg_white_3 and cg_col0_-12_cobblemon:eevee. */
    fun look(aspects: Set<String>, species: String): Look? {
        var coat = CoatPhenotype.NORMAL; var pie = 0; var seed = 0L; var white = 0; var sun = 0; var keepsYellow = false; var blueEyes = false; var whiteCoat = false; var geneBlue = false; var drift = 0; var dyed = false; var liver = false; var shade = 0
        val copies = ArrayList<Pair<NaturalColour, Int>>()
        for (a in aspects) when {
            a.startsWith(PokemonGenes.COAT_ASPECT) -> coat = CoatPhenotype.byId(a.removePrefix(PokemonGenes.COAT_ASPECT)) ?: coat
            a.startsWith(PokemonGenes.PIEBALD_ASPECT) -> a.removePrefix(PokemonGenes.PIEBALD_ASPECT).split('_').let {
                pie = it[0].toIntOrNull() ?: 0; seed = it.getOrNull(1)?.toLongOrNull(16) ?: 0
            }
            a.startsWith(PokemonGenes.WHITE_ASPECT) -> white = a.removePrefix(PokemonGenes.WHITE_ASPECT).toIntOrNull() ?: 0
            a.startsWith(PokemonGenes.SHADE_ASPECT) -> shade = a.removePrefix(PokemonGenes.SHADE_ASPECT).toIntOrNull() ?: 0
            a == PokemonGenes.ALBINO_KEEPS_YELLOW_ASPECT -> keepsYellow = true
            a == PokemonGenes.ALBINO_BLUE_EYES_ASPECT -> blueEyes = true
            a == PokemonGenes.WHITE_IS_COAT_ASPECT -> whiteCoat = true
            a == PokemonGenes.BLUE_EYES_ASPECT -> geneBlue = true
            a == PokemonGenes.LIVER_NOSE_ASPECT -> liver = true
            a == PokemonGenes.DYE_ASPECT -> dyed = true
            a == PokemonGenes.HUE_UP_ASPECT -> drift = 1
            a == PokemonGenes.HUE_DOWN_ASPECT -> drift = -1
            a.startsWith(com.carisoul.genetics.Sunbleach.ASPECT) -> sun = a.removePrefix(com.carisoul.genetics.Sunbleach.ASPECT).toIntOrNull() ?: 0
            a.startsWith(PokemonGenes.COLOUR_ASPECT) -> {
                val rest = a.removePrefix(PokemonGenes.COLOUR_ASPECT).split('_', limit = 3)
                if (rest.size == 3) {
                    val delta = rest[1].toIntOrNull() ?: 0
                    naturalColour(rest[2])?.let { copies += it to delta }
                }
            }
        }
        val shift = if (copies.isEmpty()) null else naturalColour(species)?.let { ColourShift.of(it, copies).quantized() }
        return Look(coat, pie, seed, white, sun = sun, albinoKeepsYellow = keepsYellow, shift = shift, albinoBlueEyes = blueEyes, whiteIsCoat = whiteCoat, blueEyes = geneBlue, hueDrift = drift, keepsDye = dyed, liverNose = liver, shade = shade)
    }

    private fun lookKey(l: Look): String =
        "${l.coat.id}/${l.piebald}/${l.piebaldSeed}/${l.white}/${l.sun}/${l.albinoKeepsYellow}/${l.albinoBlueEyes}/${l.whiteIsCoat}/${l.blueEyes}/${l.hueDrift}/${l.keepsDye}/${l.liverNose}/${l.shade}/" +
            (l.shift?.let { "%.0f/%.2f/%.0f/%.0f/%b".format(it.hueDegrees, it.chromaScale, it.tintHue, it.tintChroma, it.pigment) } ?: "-")

    /** A species' natural colour, read from its default texture. */
    fun naturalColour(species: String): NaturalColour? = naturalColours.getOrPut(species) {
        runCatching {
            val resolver = VaryingModelRepository.variations[ResourceLocation.parse(species)] ?: return@runCatching null
            val tex = resolver.getResolvedTexture(FloatingState())
            val image = readImage(tex) ?: return@runCatching null
            image.use { img -> Painter.naturalColour(IntArray(img.width * img.height) { i -> abgrToArgb(img.getPixelRGBA(i % img.width, i / img.width)) }) }
        }.getOrNull()
    }

    private fun geometry(model: ResourceLocation): Geometry? = geometries.getOrPut(model) {
        val files = geometryFiles ?: indexGeometry().also { geometryFiles = it }
        val file = files[model.toString()] ?: files["${model.namespace}:${model.path.removeSuffix(".geo")}"] ?: return@getOrPut null
        runCatching {
            Minecraft.getInstance().resourceManager.getResource(file).orElse(null)?.open()?.use { s ->
                Geometry.parse(s.readBytes().decodeToString())?.let { com.carisoul.genetics.paint.PaintedEyes.apply(model.path, it) }
            }
        }.getOrNull()
    }

    /** Model ids ("cobblemon:eevee.geo") to their .geo.json files, from every loaded resource pack and mod. */
    private fun indexGeometry(): Map<String, ResourceLocation> {
        val out = HashMap<String, ResourceLocation>()
        Minecraft.getInstance().resourceManager.listResources("bedrock") { it.path.endsWith(".geo.json") }.keys.forEach { rl ->
            val name = rl.path.substringAfterLast('/').removeSuffix(".json")
            out.putIfAbsent("${rl.namespace}:$name", rl)
            out.putIfAbsent("${rl.namespace}:${name.removeSuffix(".geo")}", rl)
        }
        return out
    }

    private fun readImage(id: ResourceLocation): NativeImage? = runCatching {
        Minecraft.getInstance().resourceManager.getResource(id).orElse(null)?.open()?.use { NativeImage.read(it) }
    }.getOrNull()

    private fun abgrToArgb(p: Int) = (p and 0xFF00FF00.toInt()) or ((p and 0xFF) shl 16) or ((p shr 16) and 0xFF)
    private fun argbToAbgr(p: Int) = abgrToArgb(p)

    // ---------------------------------------------------------------------------------------------------------------
    // overlay layers (glow, emissive parts): wrapped so their textures get the same colours
    // ---------------------------------------------------------------------------------------------------------------

    private val wrappedLayers = WeakHashMap<ModelLayer, ModelLayer>()
    private val layerFields by lazy { ModelLayer::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.onEach { it.isAccessible = true } }

    @JvmStatic
    fun layers(layers: Iterable<ModelLayer>?, resolver: VaryingRenderableResolver, state: PosableState): Iterable<ModelLayer>? {
        if (layers == null || state.currentAspects.none { it.startsWith(PokemonGenes.ASPECT_PREFIX) }) return layers
        return runCatching { layers.map { wrap(it, resolver) } }.getOrElse { layers }
    }

    private fun wrap(layer: ModelLayer, resolver: VaryingRenderableResolver): ModelLayer = wrappedLayers.getOrPut(layer) {
        val original = layer.texture ?: return@getOrPut layer
        val copy = ModelLayer()
        for (f in layerFields) {
            if (f.name == "texture") f.set(copy, ModelTextureSupplier { s -> val base = original.invoke(s); texture(base, resolver, s, layer = true) ?: base })
            else f.set(copy, f.get(layer))
        }
        copy
    }
}
