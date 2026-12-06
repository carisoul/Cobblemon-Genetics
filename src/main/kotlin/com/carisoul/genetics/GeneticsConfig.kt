package com.carisoul.genetics

import com.carisoul.genetics.core.GeneticsRules
import com.google.gson.GsonBuilder
import com.google.gson.annotations.SerializedName
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import kotlin.math.sqrt

/**
 * config/cobblemon_genetics.json. Read on the server (and in single player). Missing fields keep their defaults and
 * the file is rewritten with every field, so new options show up after an update.
 */
class GeneticsConfig {
    /** IVs come from genes (11 possible values). Off = normal Cobblemon / Cobbreeding IVs and items. */
    var ivGenes = true
    /** A Ditto egg is an exact genetic copy of the other parent. Off = Ditto passes its own genes. */
    var dittoClones = true
    /**
     * Inbreeding penalty: eggs with two copies of the same broken gene never hatch, so breeding close relatives loses
     * more eggs. ("lethalGenes" in older config files.)
     */
    @field:SerializedName(value = "inbreedingPenalty", alternate = ["lethalGenes"])
    var inbreedingPenalty = false
    /** The baby is the mother's or the father's species, 50/50. Off = always the mother's (Cobbreeding default). */
    var speciesFromEitherParent = true

    /** Each base coat colour (albino, red, black, brown) is 1 in this many wild Pokémon. */
    var coatColourRarity = 20000.0
    /** Yellow (recessive, only shows on red) allele frequency: common as hidden copies. */
    var modifierAlleleFrequency = 0.3
    var piebaldAlleleFrequency = 0.005
    var whiteAlleleFrequency = 0.08
    /** How far each wild Pokémon's colour sits from its species' colour (standard deviation, degrees; shared by its copies). */
    var wildIndividualColourSpreadDegrees = 15.0
    /** How far each of its colour copies sits from that (standard deviation, degrees). */
    var wildColourSpreadDegrees = 6.0
    var wildFarColourChance = 0.01
    var colourMutationChance = 0.002
    /** Inbreeding penalty: average number of hidden broken genes a wild Pokémon carries. ("lethalLoad" in older files.) */
    @field:SerializedName(value = "brokenGeneLoad", alternate = ["lethalLoad"])
    var brokenGeneLoad = 0.58
    /** Blue-eye gene (recessive) allele frequency; blue-eyed wild Pokémon are about this squared (0.1 = 1 in 100). */
    var blueEyeAlleleFrequency = 0.1
    /**
     * Hue-drift genes (indigo, verdant; recessive) allele frequency. Two copies turn a blue, green or purple Pokémon's
     * body colour 60 degrees: indigo green to blue, blue to purple, purple to magenta; verdant the other way.
     */
    var hueDriftAlleleFrequency = 0.1
    /** "Light" allele frequency at each of the four shade loci (0.5 = wild Pokémon mostly near their species' shade). */
    var shadeAlleleFrequency = 0.5

    /**
     * Albinos of these egg groups keep their yellow, orange and red (only melanin goes), like albino reptiles,
     * amphibians, fish, birds and insects. Other albinos turn fully white, like mammals. Egg group ids as Cobblemon
     * writes them (water1, human_like ...); a Pokémon with any listed group keeps them.
     */
    var albinoKeepsYellowEggGroups: MutableList<String> = mutableListOf("dragon", "water1", "water2", "water3", "flying", "bug")
    /** Species whose albinos keep yellow/orange/red whatever their egg groups (reptiles in Field or Monster). */
    var albinoKeepsYellow: MutableList<String> = DEFAULT_KEEPS_YELLOW.toMutableList()
    /** Species whose albinos turn fully white whatever their egg groups. */
    var albinoFullWhite: MutableList<String> = mutableListOf()

    fun albinoKeepsYellow(speciesId: String, eggGroups: Collection<String>): Boolean {
        val path = speciesId.substringAfter(':')
        fun listed(list: List<String>) = list.any { it == speciesId || it == path }
        if (listed(albinoFullWhite)) return false
        if (listed(albinoKeepsYellow)) return true
        val groups = albinoKeepsYellowEggGroups.map(::normaliseGroup).toSet()
        return eggGroups.any { normaliseGroup(it) in groups }
    }

    private fun normaliseGroup(g: String) = g.lowercase().filter { it.isLetterOrDigit() }

    /**
     * Species whose albinos have pale blue eyes instead of red: cats, dogs, foxes and horses, whose albinism usually leaves a
     * little pigment in the iris. Species ids, namespace optional.
     */
    var albinoBlueEyes: MutableList<String> = DEFAULT_BLUE_EYES.toMutableList()

    /** Which upgrades this file has had (see migrate). Don't edit. */
    var configVersion = 0

    /** Brings a file written by an older version up to date without undoing the player's own edits. */
    fun migrate() {
        if (configVersion < 1) HORSES.forEach { if (it !in albinoBlueEyes) albinoBlueEyes.add(it) }
        configVersion = CONFIG_VERSION
    }

    /**
     * Species whose white fur is their coat, not a white marking (Furfrou's outer coat): black, brown, red and yellow
     * coats colour it as well. Species ids, namespace optional.
     */
    var whiteIsCoat: MutableList<String> = mutableListOf("furfrou")

    /**
     * Species whose colourful markings are dye, not fur (Furfrou's trims): coats leave those colours as they are and
     * only change the fur. Species ids, namespace optional.
     */
    var keepsDye: MutableList<String> = mutableListOf("furfrou")

    fun keepsDye(speciesId: String): Boolean {
        val path = speciesId.substringAfter(':')
        return keepsDye.any { it == speciesId || it == path }
    }

    fun whiteIsCoat(speciesId: String): Boolean {
        val path = speciesId.substringAfter(':')
        return whiteIsCoat.any { it == speciesId || it == path }
    }

    fun albinoBlueEyes(speciesId: String): Boolean {
        val path = speciesId.substringAfter(':')
        return albinoBlueEyes.any { it == speciesId || it == path }
    }

    /** Client: memory for painted Pokémon textures, in MB. The least recently seen are dropped beyond this. */
    var textureCacheMegabytes = 96

    /** Black and brown coats fade to brown-black when a Pokémon spends a lot of time out of its ball in the sun. */
    var sunbleach = true
    /** Daylight ticks out under open sky for full sunbleach (36000 = about three in-game days). */
    var sunbleachTicks = 36000
    /** Ticks kept in the ball or PC for sunbleach to fade fully (72000 = about six in-game days). */
    var sunbleachFadeTicks = 72000

    /**
     * Pokémon that never express colour genes (coat, colour, white, piebald, blue eyes). Empty by default: every
     * Pokémon has them. Species ids, namespace optional.
     */
    var noColourGenes: MutableList<String> = mutableListOf()

    /**
     * Colour genes only show on Pokémon that can breed: not the Undiscovered egg group (legendaries, mythicals ...),
     * except babies that evolve into breeders. Off = every Pokémon shows them.
     */
    var colourGenesNeedBreeding = true

    fun rules() = GeneticsRules(
        coatAlleleFrequency = 1.0 / sqrt(coatColourRarity.coerceAtLeast(1.0)),
        modifierAlleleFrequency = modifierAlleleFrequency,
        piebaldAlleleFrequency = piebaldAlleleFrequency,
        whiteAlleleFrequency = whiteAlleleFrequency,
        wildIndividualColourSpread = wildIndividualColourSpreadDegrees,
        wildColourSpread = wildColourSpreadDegrees,
        wildFarColourChance = wildFarColourChance,
        colourMutationChance = colourMutationChance,
        lethalLoad = brokenGeneLoad,
        blueEyeAlleleFrequency = blueEyeAlleleFrequency,
        hueDriftAlleleFrequency = hueDriftAlleleFrequency,
        shadeAlleleFrequency = shadeAlleleFrequency,
    )

    fun expressesColour(speciesId: String): Boolean {
        val path = speciesId.substringAfter(':')
        return noColourGenes.none { it == speciesId || it == path }
    }

    companion object {
        /** Reptiles outside the Dragon and Water egg groups. Editable in the config. */
        val DEFAULT_KEEPS_YELLOW = listOf(
            "sandile", "krokorok", "krookodile", "torkoal", "turtwig", "grotle", "torterra",
            "larvitar", "pupitar", "tyranitar", "helioptile", "heliolisk",
        )

        /** Cat, dog and fox Pokémon. Editable in the config. */
        /** Horse-like species, added to albinoBlueEyes in config version 1. */
        val HORSES = listOf("ponyta", "rapidash", "mudbray", "mudsdale", "blitzle", "zebstrika")

        val DEFAULT_BLUE_EYES = listOf(
            // cats
            "meowth", "persian", "perrserker", "skitty", "delcatty", "glameow", "purugly", "purrloin", "liepard",
            "espurr", "meowstic", "litten", "torracat", "incineroar", "sprigatito", "floragato", "meowscarada",
            "shinx", "luxio", "luxray", "litleo", "pyroar",
            // dogs
            "growlithe", "arcanine", "snubbull", "granbull", "houndour", "houndoom", "poochyena", "mightyena",
            "electrike", "manectric", "lillipup", "herdier", "stoutland", "furfrou", "rockruff", "lycanroc",
            "yamper", "boltund", "maschiff", "mabosstiff", "fidough", "dachsbun", "greavard", "houndstone",
            "riolu", "lucario",
            // horses (cremello and perlino horses have blue eyes)
            *HORSES.toTypedArray(),
            // foxes and the Eevee family
            "vulpix", "ninetales", "zorua", "zoroark", "fennekin", "braixen", "delphox", "nickit", "thievul",
            "eevee", "vaporeon", "jolteon", "flareon", "espeon", "umbreon", "leafeon", "glaceon", "sylveon",
        )

        /** Bumped when a change has to reach config files written by older versions (see migrate). */
        const val CONFIG_VERSION = 1

        lateinit var instance: GeneticsConfig
            private set

        private val gson = GsonBuilder().setPrettyPrinting().create()

        fun load() {
            val file = FabricLoader.getInstance().configDir.resolve("cobblemon_genetics.json")
            instance = runCatching {
                if (Files.exists(file)) gson.fromJson(Files.readString(file), GeneticsConfig::class.java) else null
            }.getOrNull() ?: GeneticsConfig()
            instance.migrate()
            runCatching { Files.writeString(file, gson.toJson(instance)) }
        }
    }
}
