# Cobblemon Genetics

Have you ever felt that your Pokemon just aren't…unique enough? Do you love genetics? Want to spice up your breeding practices in the game? This mod may be for you! Cobblemon Genetics adds mendelian and polygenic color genetics along with some breeding mechanic tweaks to the game. _Note: This mod is in **early development**, please report any issues to the Github page [here](https://github.com/carisoul/Cobblemon-Genetics/issues)._ Partially based on the rules of [Pokémon Emerald: Real Genetics](https://github.com/IvanKuria/pokeemerald-real-genetics) by Ivan Kuria.

**Requires:** Cobblemon 1.8.4+, [Cobbreeding](https://modrinth.com/mod/cobbreeding) 2.4.x, Fabric API and Fabric Language Kotlin (bundled with Cobblemon). **Optional:** Patchouli, for the guide book. Install on **both server and client**. Works with species added by AllTheMons and Mega Showdown.

## What it does
Cobblemon looks up every Pokémon's texture in one place, whether the Pokémon is in the world, your party, the summary screen or the PC. Cobblemon Genetics hooks into that spot. Instead of the normal texture, it hands Cobblemon a recolored copy painted to match that Pokémon's genes. To paint it, the mod first works out what every pixel is: fur, white fur, an outline, an eye, a nose, or a part that shouldn't change, like a flame or a gem. It reads this from the texture together with the 3D model, which shows which body part each pixel sits on (head, ear, tail and so on). Each gene then changes the coat in its own way. A brown coat recolors the fur, piebald adds white patches, blue eyes recolors only the eyes. Genes also combine in nearly unlimited combinations: an albino can still be shiny, and a red coat with two brown copies gets a liver nose.
### Coat color

Five recessive melanin genes, as in real animals: 
![](https://media.forgecdn.net/attachments/description/1855572/description_ac6fd476-f350-46f6-b500-53ca2cdd6c65.png)

| Gene               | Two copies give                 | Notes                                                                                                                                   |
| ------------------ | ------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------- |
| Albino (TYR)       | White body, pink nose, red eyes | Hides every other coat gene. Cats, dogs and foxes get pale blue eyes; reptiles, fish, birds and bugs keep their yellow, orange and red. |
| Red (MC1R)         | Rusty orange to deep red        | Hides brown and black.                                                                                                                  |
| Yellow (intensity) | Cream to gold                   | Only shows on red. Common as a hidden copy.                                                                                             |
| Brown (TYRP1)      | Chocolate                       | Hides black.                                                                                                                            |
| Black (ASIP)       | Black with a cool blue sheen    | Stripes and spots fade into the black.                                                                                                  |

Albino, red, brown and black are each about 1 in 20,000 in the wild. Colorful Pokémon keep some of their color on the new coats: accent parts (Tentacruel's orbs, gems) get a new color per coat, and plant parts (Bulbasaur's bulb, Leafeon's leaves) shift a little. Black and brown coats **sunbleach**: a Pokémon left out in the open sun slowly fades to a warm brown-black, and darkens again in its ball.

### Patterns and color

*   **Piebald** (KIT, semi-dominant): one copy gives a few white patches, two give mostly white. The patches are laid out on the 3D model and are different on every Pokémon.
*   **White amount:** four additive genes whiten a Pokémon's pale areas, 0 to 8 steps.
*   **Blue eyes:** recessive, on any coat. ![](https://media.forgecdn.net/attachments/description/1855572/description_c74c5d41-a6b3-4c8b-a24b-f9e07fc2d687.png)
*   **Color genes:** twelve copies that hold real colors. Every wild Pokémon is visibly a little off its species' color, and a few carry far-off copies. Breed the reddest Eevees together and the line gets redder; cross in a Rattata and Eevee babies can come out purple. Copies mutate rarely.
![](https://media.forgecdn.net/attachments/description/1855572/description_ca5aa98f-629c-4be1-9caf-00ea90b18b3a.png)
*   **Hue drift:** two rare recessives turn a blue, green or purple Pokémon's body 60° around the color wheel: indigo drift (green to blue, blue to purple) and verdant drift (purple to blue, blue to teal). ![](https://media.forgecdn.net/attachments/description/1855572/description_cd2e2066-6470-47ff-9f60-6c50fcdbfbcd.png)
*   Furfrou keeps its dyed trims on every coat.

### Breeding

*   **Shiny is a gene.** Recessive. Wild shinies keep Cobblemon's normal rate, but carriers pass it on: two shiny parents always have shiny babies which can work in combination with other genes.
*   **IVs from genes** (config): each stat comes from ten gene copies, so IVs take 11 values (0, 3, 6 … 31). High-IV parents give high-IV eggs, and lines improve over generations.
*   **Either parent's species:** the baby is the mother's or the father's species, 50/50 (config).
*   **Ditto makes clones** (config): a Ditto egg is a genetic copy of its other parent.
*   **Inbreeding penalty** (config, off by default): eggs with two copies of the same broken gene never hatch, so inbreeding has a cost. About 4 in 10 wild Pokémon carry at least one hidden "broken gene". One copy does nothing but an egg that gets the same broken gene from both parents never hatches. There are 2,000 possible broken genes, so unrelated Pokémon almost never share one, while siblings or a parent and child often inherited the same ones and lose a real share of their eggs..

### Tools

*   **DNA Swab Test** (Quick Powder + Paper + Stick, shapeless): use it on a Pokémon to reveal all its genes in the new **Genes** tab of the summary screen. Without a test, the tab shows visible traits only.
*   **A Breeder's Guide to Genetics** (Book + Quick Powder, shapeless; needs Patchouli): an in-game book explaining every gene. Entries for options you've turned off are hidden.

Non-living Pokémon (Magnemite, Porygon, Golett, Klink …) don't express color genes, and Legendaries and others that can't breed look as normal; both are configurable. You can make the mod apply to legendaries by changing **colourGenesNeedBreeding: false** to true.

## Config

`config/cobblemon_genetics.json` (server side): `ivGenes`, `dittoClones`, `lethalGenes`, `speciesFromEitherParent`, `sunbleach`, rarities and allele frequencies, color numbers, and per-species lists such as `noColourGenes` and `keepsDye`.

## Commands (operators)

`/genetics inspect <slot>`, `/genetics coat|piebald|white|colour|shiny|hue <slot> <value>`, `/genetics breed <slot> <slot>` (makes an egg from two party Pokémon, for testing).

## Building

Put `Cobblemon-fabric-1.8.4+1.21.1.jar` and `Cobbreeding-fabric-2.4.1.jar` in `../fabric-libs/`, then `./gradlew build`. `./gradlew test` runs the genetics tests and renders previews into `build/previews/`; `./gradlew runPackClient` starts a production-style client with the modpack's jars.

## Credits and license

*   Genetics rules and coat color maths: Ivan Kuria, _Pokémon Emerald: Real Genetics_ (MIT, see [THIRD\_PARTY\_LICENSES.md](THIRD_PARTY_LICENSES.md)).
*   Breeding: Cobbreeding by Ludichat and Fuzuki (not included, required).

Licensed under the [Apache License 2.0](LICENSE).

## AI disclosure

Cobblemon Genetics was designed and directed by carisoul. Its code was written with AI assistance (Claude by Anthropic), and every feature was specified, reviewed and tested by the author. No AI-generated images are used: the mod's own code recolors Cobblemon's existing textures in-game, pixel by pixel, following fixed rules for each gene. Any mod-specific items and icons are hand-drawn by the author or use already existing vanilla or Cobblemon assets.
