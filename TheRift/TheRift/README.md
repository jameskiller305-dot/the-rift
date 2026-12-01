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
