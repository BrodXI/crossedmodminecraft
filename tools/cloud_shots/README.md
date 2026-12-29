# Pictures from a real client in the cloud

Never build the script into the mod. Work in a copy of the repository:

1. Copy the working tree to a scratch folder and put `ShotScript.java.txt` there as `src/main/java/com/branrod/crossednomad/population/ShotScript.java`.
2. In that copy, call `com.branrod.crossednomad.population.ShotScript.init();` at the end of `CrossedNomadClient.onInitializeClient`.
3. Set `onboardAccessibility:false`, `skipMultiplayerWarning:true`, `tutorialStep:none`, `soundCategory_master:0.0` in `run/options.txt`.
4. `SHOT_SEED=11 SHOT_LEADER=HUNTER SHOT_SIZE=9 LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a -s "-screen 0 1280x720x24" bash gradlew runClient --args="--width 1280 --height 720"`

It makes a world, finds a plain, settles a band there, takes the pictures listed in `init()` into `run/screenshots` and quits. `SHOT_LEADER` is SCATTERED, PACK, HUNTER or NAMED_CREW. `shot(name, ticks, setup)` adds a picture, `look(from, to)` places the camera, `onto(activity)` finds somebody who does it. It needs `doMobSpawning` on. Rendering is in software and slow: this shows what things look like, not how fast they run.
