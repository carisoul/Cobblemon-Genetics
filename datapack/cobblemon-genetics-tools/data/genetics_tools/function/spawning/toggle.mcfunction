# Reads Cobblemon's doPokemonSpawning gamerule and flips it.
execute store result score #spawning gt_state run gamerule doPokemonSpawning
execute if score #spawning gt_state matches 1 run function genetics_tools:spawning/off
execute if score #spawning gt_state matches 0 run function genetics_tools:spawning/on
