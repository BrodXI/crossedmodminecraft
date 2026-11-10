# Natural oak tree pursuit: verified raised-step fence fix (2026-11-05)

## What failed

The user prioritized tree pursuit in continued Crossed Nomad development. A fresh, isolated Fabric 1.21.1 + Carpet test reproduced a multi-layer oak with a log trunk, several layers of persistent leaves, and a fake Survival player on the crown. A genuine Named Crew Crossed was spawned on the ground and given normal AI; **the Crossed was never teleported, velocity-set, or forced through blocks**.

In the **unmodified production-source baseline** (build/pursuit-optimization-live-20261105/run/tree-canopy-baseline-20261105/result.json), the Named climbed from Y77 to Y78 by completing a real pillar and adjacent PLACE_STEP. It then froze for the rest of the 50.15-second / 1,012-tick trial, never reaching the player at Y84. The dedicated log recorded a persistently nominally usable vanilla partial path with no actual horizontal progress.

## Root cause and narrowly bounded fix

CrossedGroundMoveControl.isUnsupportedPursuitStep() correctly protected high canopy edges against walking into an unsupported void, including targetless remembered-player search, but only looked for safe stands **at the proposed cell's current Y or below**. When the next path node required walking onto a *solid one-block-raised step*, that destination's current-Y feet block was occupied, so the guard classified the step as unsafe and erased movement velocity. The physical last-chance fence made the same mistake.

The fix preserves the existing downward and rim checks and adds exactly one safe case: the forward probe must be **directly cardinal-adjacent** to the actor's current feet block, that block must be **loaded and full-cube solid**, and the stand **one block above it must be safely body-clear** under CrossedMotionModel.isSafeParkourStand. A gap, diagonal skip, distant raised landing, unsupported edge, missing collision clearance, or unloaded chunk does not qualify. No teleports, unsafe jump certification, new movement owner, terrain-bypass privilege, or global AI cadence change.

Two diagnostic ideas were evaluated **only in the ignored isolated server snapshot**, and deliberately not carried to production because neither solved the problem: a partial-route stall recovery guard and a blocked terrain-source retry guard. The single guard change alone cleared the reproduced failure.

## Real-world and automated validation

- **Before**: 50.15 s, 1,012 game ticks, maximum Named Y78, player Y84; never reached crown.
- **After, with only the one-block step guard changed**: 43.26 s, 886 game ticks, maximum Named **Y84.2**, and stable real feet at Y84 beside the player. Four actual construction actions were observed before a world-certified [CLIMB, WALK] continuation. Dedicated log and JSON: build/pursuit-optimization-live-20261105/run/tree-canopy-step-fence-server.log and run/tree-canopy-step-fence-trial-20261105/result.json.
- **Automated final source**: gradlew.bat test runGameTest --no-daemon --console=plain --max-workers=2 returned BUILD SUCCESSFUL, **359/359 required Minecraft GameTests** and **602/602 JUnit tests across 60 suites**, zero failures, errors, or skips. Full log: build/tree-pursuit-full-20261105.log; git diff --check returned zero.
- Two **new required** GameTests: named_elevated_tree_step_edge_guard proves an actual solid adjacent raised step is permitted by both ground and physical fences while an unsupported lateral edge remains blocked; named_natural_oak_tree_pursuit proves normal AI physically reaches a multilayer natural tree canopy without positional snapping. Existing cliff/parkour/terrain tests remain required and passed.

## Separate 64-Named / one-tree stress: limitation, not a solved feature

The same isolated Fabric/Carpet source ran two **48-second, 64 manually summoned Named** trials in disposable worlds, with one fake Survival player and no Crossed teleport/velocity injection:

1. **Player starts on canopy**: all 64 remained present. At the last full sample (t40.44), seven had risen at least two blocks and one had reached the crown; recorded tick means sampled at 6.6–18.4 ms. Some members were spread away from the tree and may not have acquired a hidden target, so this is **not** evidence of coordinated full-pack pursuit. See run/tree-canopy-64-evidence-20261105/result.json.
2. **Player initially visible on ground, then repositioned onto canopy at t4.21**: all 64 remained present; only one had risen two blocks and **zero reached the crown** by the final t47.78 sample. Server tick means varied from 22.3 to **50.0 ms**, including a temporary can't-keep-up warning, then recovered to 26.8 ms by the last sample. 972 server ticks / 48.08 seconds includes catch-up; that quotient is **not** proof of smooth ticks. Player reposition was test setup rather than natural climbing, and no Crossed was teleported. See run/tree-canopy-64-engaged-evidence-20261105/result.json.

**Important unresolved acceptance:** dense packs crowding an individual tree still make poor coordinated ascent progress, and 64-on-one navigation can approach/exceed the 50 ms tick budget. Do not claim universal forest pursuit, all-64 climb success, 64-on-one performance optimization, or that the already-known crowded airborne collision issue is solved by this local fix.

## Release discipline

Only the CrossedGroundMoveControl one-step exception and the two required GameTests belong to this patch. Previous unrelated modified/untracked files, worlds, debug snapshots, user mods, backup JARs, and Git history remain intact. The temporary [TreeChaseProbe] trace exists **only in the ignored isolated snapshot**, not in the production code.

**Deployment verified:** remapped build/libs/crossed-nomad-0.1.0.jar (897,356 bytes), SHA256 **1DCFCEF9306649708262D05C39723E17E80B083CA33F5EF10681E2E5B29A48C9**, was installed and independently hash-verified at C:/Users/Brandon/AppData/Roaming/PrismLauncher/instances/crossed/minecraft/mods/crossed-nomad-0.1.0.jar. The immediately previous active SHA256 **06ADC4FF2B5DFD386E6DA873718D5B662D8B14EE83DC6E79FA051C01A105D5DA** was first copied and hash-verified at crossed/crossed-nomad-backups/20261105-212924961-crossed-nomad-0.1.0.jar. No Minecraft game was active at installation. Only one active Crossed JAR remains. An initial attempted atomic file replacement failed without altering the old installed JAR; the already hash-verified staged JAR was then installed using ordinary file copy with verified backup/rollback protection, and the staging file was removed. The isolated test server was stopped and its original level-name restored. No user world, other mod, unrelated source, prior backup or Git history was changed; no commit or push.
