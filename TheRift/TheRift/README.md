# The Rift (Paper 1.21.11)

Fall into the void -> take one tick of void damage -> cinematic with dialogue -> teleported to **The Rift**.

## Build
Needs Java 21 + Maven:
    mvn clean package
Jar: target/TheRift-1.0.0.jar -> drop into /plugins.

## The song (resource pack)
The Doors audio is copyrighted, so it is not included. Supply your own clip:

1. Cut 00:58-01:09 (11s):
   ffmpeg -ss 58 -t 11 -i "the_end.mp3" -af "afade=t=in:d=0.5,afade=t=out:st=10:d=1" -c:a libvorbis the_end.ogg
2. Pack layout:
   rift-pack/
     pack.mcmeta            {"pack":{"pack_format":75,"description":"The Rift"}}   (verify the format number for 1.21.11)
     assets/therift/sounds.json   {"the_end":{"sounds":[{"name":"the_end","stream":true}]}}
     assets/therift/sounds/the_end.ogg
3. Zip it, host it, set resource-pack= and resource-pack-sha1= in server.properties.
Without the pack the cutscene still works, just silent.

## Behaviour
- Every void fall (any dimension) triggers the cutscene. Void damage is cancelled while in The Rift (bedrock floor too).
- The Rift = world "the_rift", time locked to night. Other worlds keep normal time.
- /rift enter | /rift leave (op) for testing.

## Castle, boss and Nightshade
- A castle is built automatically in The Rift at x=150, z=150 (change in config.yml). `/rift castle` teleports you to its gate.
- Step inside the keep and **The Nightshade King** awakens (450 HP, 2 phases). Attacks: Shadow Slam, Poison Bolts, Shadow Step,
  Summon Shades, and in phase 2 Abyssal Pull. Bolts never break blocks. Respawns 30 min after death (config).
- He drops **Nightshade** (netherite sword). `/nightshade give [player]` for testing, `/rift boss` to force-spawn him.
- Nightshade: right-click = Shadowstrike (18s) | F / swap-hands = Nightfall (15 player hits, 90s) | passive Poisoned Touch.
- No resource pack needed for the boss: it is a scaled Wither Skeleton in dyed armor plus block-display parts (cape, horns, eyes).
  (A server plugin cannot ship custom textures/models to vanilla clients without a pack.)
