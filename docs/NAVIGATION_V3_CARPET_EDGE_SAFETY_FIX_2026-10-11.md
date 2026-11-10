# Navigation V3: Carpet high-edge fall safety fix (2026-10-11)

## Scope and observed failure

Authorized by the user's “go ahead” after the live Carpet AFK report (`docs/NAVIGATION_V3_CARPET_LIVE_TEST_2026-10-11.md`). This fixes a **specific unsafe pursuit** by Named Crew when a player runs off a high unsupported leaf runway and falls far below its safe-drop limit. It does **not** start Phase 5 or modify the intentional jump, climbing, opening, bridge, or gravity mechanics.

The original isolated real Minecraft 1.21.1 Fabric + Carpet 1.4.147 dedicated-server observation is in `build/carpet-afk-live-20261011/edge_samples.json`: Named stood near `(30.12,77,58.50)` after the player dropped to `Y=-60`, then unexpectedly resumed lateral travel beyond the rim and fell to `Y=71.89`. It had no evidence of an intentional certified safe descent in that observation. Its subsequent disappearance was not conclusively classified as death versus despawn/unload.

## Root cause and correction

- `CrossedTraversalGoal` could retire an active unsupported-edge hold merely because the **same moving player changed block coordinates**, even when the edge support/gap had not changed. For Named Crew pursuing that same player on a nonascending target course, the safety lease now follows the same exact target identity, token, dimension and advisory action. All existing grounded support, dangerous gap, no-task, expiration, navigation validity and fresh-probe renewal conditions still decide if the hold is valid. Other objectives and newly higher targets discard it normally.
- Vanilla calls the goal selector before navigation and MoveControl; a new or stale ground `MOVE_TO` after a goal-level hold may otherwise push a stationary mob off the rim. `CrossedGroundMoveControl` now has a bounded, loaded-world low-target edge fence **only for grounded Named Crew**: where its chased Survival player's Y is more than the configured safe planned drop below it, a forward 0.8-block movement probe must have a safe real stand at no greater than the configured planned drop. Without that stand it clears the uncertified ground command and horizontal motion, keeping Y velocity and vanilla gravity untouched. Committed real jumps/climbs/construction landing/opening fall, water and vehicles bypass this fence. No MOVE goal was added.
- An intermediate idea to cancel an owned terminal partial inside the generic goal brake made existing construction/tower GameTests fail. That broad nav interruption was reverted before release. The original generic terminal brake remains otherwise unchanged. Legacy bridging and raised-roof traversal remain covered by the full suite.

## Real dedicated-server Carpet retest

Used a fresh isolated Loom `runServer` with Minecraft 1.21.1, Fabric Loader 0.19.3, Fabric API 0.116.12 and Carpet 1.4.147. Loaded Crossed's current Gradle development classes (not a separate packaged JAR launch). World and logs in `build/carpet-edge-after-fix-20261011/`, localhost-only game/RCON ports `25579/25589`, **both stopped after testing**. Script/measurements `build/carpet-edge-after-fix-20261011/edge_run.py` and `edge_samples.json`.

Replayed the original 39x5 elevated leaf platform with a real Carpet fake Survival player sprinting into the void. Named pursued from x≈1.5 to **x=30.069918, Y=77**, then remained safely stationary on the platform through **10.96 seconds**, even as its target traveled to x≈85, Y=-60. The original unpatched version fell from Y77 below Y73 during the comparable 9.25-second scenario. This verifies the particular physical pursuit regression, **not** every edge, all target despawns, or world layouts.

## Automated verification

- Initial before-fix 329-test attempt: new edge scenario failed under an initially overstrict Y-height oracle; the fixture also showed legitimate bridge construction, so the final oracle was revised to forbid **uncontrolled excessive fall distance** rather than forbid all safe one-block constructed descents.
- Intermediate broad-brake attempt: full suite revealed **two failed legacy tower/mixed-roof construction GameTests**; source was corrected and then retested on stable code. Intermediate failures are historical, not final.
- Final unchanged-source run: `build/carpet-edge-full-validation-final.log`, command `gradlew.bat build runGameTest --no-daemon --max-workers=2 --console=plain`, `JAVA_TOOL_OPTIONS=-XX:ActiveProcessorCount=4`, `GRADLE_OPTS=-Xmx1024m`.
- **329/329 Minecraft GameTests passed** (new required `navigation_v3_live_carpet_high_edge_safety` included); **558/558 JUnit** in 50 suites, zero failures, errors, or skips; **BUILD SUCCESSFUL in 4m 16s**; `git diff --check` exit 0.
- Previous 328/328 GameTests and 558/558 JUnit release remains a verified rollback rather than the current installed build.

## Prism deployment and rollback

Installed in the original `PrismLauncher/instances/crossed/minecraft/mods/crossed-nomad-0.1.0.jar`, after checking no unrelated Java game server/client process. Candidate `build/libs/crossed-nomad-0.1.0.jar` and installed JAR are both **843,898 bytes**, SHA-256:

`5E84C73A31183A9F8137B899864DF574C70FFB927ECB149A21E645AB2C668486`

Exactly **one active Crossed JAR** was verified. Immediately before replacing it, a copy of the previous verified Phase 3C/4A–4C release was saved and SHA-checked at:

`C:\Users\Brandon\AppData\Roaming\PrismLauncher\instances\crossed\crossed-nomad-backups\20261011-221918156-crossed-nomad-0.1.0.jar`

Rollback JAR: **842,773 bytes**, SHA-256 `EDF200D08A04DA1DE8DCB4C24DEE7847938B401A04ACC94C594DAA411E0F20A1`. Older backups, Prism worlds/saves, other mods/instances, Git state and all unrelated dirty/untracked files were retained. No Phase 5 work was undertaken.

## Remaining acceptance boundary

One controlled real Carpet chase and a deterministic regression do not prove every unsafe lip geometry or eventual multiplayer behavior. Test in user worlds for diagonal rim chases, loss of target when falling, construction near edges, legitimate downward routes, and high mob counts. If a fall recurs, capture world position, target position, route/debug state, and first movement-control/ground transition before applying another fix.
