# Live Carpet parkour acceptance and crowd-fall regression — 2026-11-05

## Test authorization and isolation

The user requested actual Carpet testing of the 2026-11-05 parkour decision-probe reuse release and authorized installation of further mods if needed. No new download or mod installation was necessary. Used the already available **Fabric Carpet 1.4.147 + Mobius Automata** in a separate Fabric **Minecraft 1.21.1 dedicated server**, launched by `gradlew.bat runServer`, not by the Prism client.

- Disposable source/runtime: `build/carpet-parkour-20261105/` with fresh `run/parkour-isolated-world`; its **239/239 Java/source/resource files hash-equal** the main working source at the time of validation (0 missing/0 mismatches). This tests the release source via the development runtime, not the installed remapped JAR itself.
- Server and RCON bound to 127.0.0.1 only on 25648/25649. Offline mode was limited to the local isolated harness. `mobGriefing=false` and `doMobSpawning=false` prevent construction/ambient entity confounders; test platforms were made of persistent oak leaves at Y=76, with fake Survival players and real persistent Named Crew Crossed at Y=77.
- Players were given Resistance, Saturation and knockback resistance. Carpet fake player logins required an asynchronous wait because Minecraft's offline profile-property lookup raised a **nonfatal** authlib HTML parsing warning before the player appeared.
- No user world, Prism mod installation, other mods, or tracked Java gameplay source was modified. All server processes exited; main Prism JAR SHA256 remained `CBBC367D4D634E2CD8C98F480D9D14991381FEB6EB23E45CB0BEC603AC3E0825`.

## Results

| Scenario | Actual observation | Result |
| --- | --- | --- |
| Five consecutive two-block canopy gaps, one Named, fake player on extended far crown, 16.025 s | Named moved from X=1.50 to X=34.49, with 16 sampled airborne frames and lowest Y=77.0; never fell. 321 ticks/16.025 s = **20.031 observed TPS**; final rolling 100-tick mean **1.0 ms**, P95 1.4/P99 2.6 ms. | **PASS** for physical consecutive gap crossing in this fixture. |
| Missing middle crown for 4 s, then restoration, one Named, 16.148 s | Named paused at X≈51.11 without entering the unsupported gap; after restoring the leaf island it continued to X=73.62, lowest Y=77.0. 323 ticks/16.148 s = **20.002 observed TPS**, final rolling mean **0.9 ms**, P95 1.3/P99 3.7. | **PASS** for grounded hold and fresh post-restoration traversal. |
| **8** individually summoned Named, two 2-block gaps, fake player position bounded, 12.041 s | **8/8 present**, supported, and beyond both gaps at end; sampled minimum Y=77.0, **20.182 observed TPS**. Four target-position corrections. | **PASS** for this crowd density/fixture. |
| **16** individually summoned Named, same gap layout/anchored target, 12.041 s | **15/16 present**, 15 supported beyond both gaps; **one fell through the first gap**, reaching approximately Y=-59.67. **20.015 observed TPS**. Eight fake-player corrections. | **FAIL** safety: real physically missed jump under crowd load. |
| **64** individually summoned Named, target initially ~65–70 blocks away | Nearly no pursuit: outside Named's 48-block follow-range, so the seemingly good 19.973 TPS was idle-mob work. | **INVALID harness**, excluded from chase conclusions. |
| **64** individually summoned Named, player inside range and allowed to be pushed off canopy, 18.194 s | Crowd crossed gaps, player eventually fell from elevated crown to flat world Y=-60. At end **37/64** Named remained detectable, observed **17.753 TPS**, final mean **6.0 ms**/P95 26.5/P99 30.2, and a **41-tick-behind** warning. | **FAIL**, conflates platform pursuit and chasing a falling player; not an isolated parkour-only CPU result. |
| **64** Named, same in-range target but repositioned back onto the crown when displaced, 18.207 s | **52/64 present**, all 52 past both gaps; 12 missing. 13 target repositionings, no target fall. **364 ticks/18.207 s = 19.992 observed TPS**, final rolling mean **2.4 ms**, P95 4.1/P99 4.7; **no catch-up warnings**. | **FAIL** crowd survival, **PASS** for approximately 20 TPS over the sampled anchored-target run. |

The crowd tests intentionally use manually summoned Named entities rather than an organized led Named Crew. A fake-player teleport is used solely in the *anchored-target* conditions; no Crossed is teleported or given extra movement. These controls are not a matched old-build/new-build CPU benchmark. All tick-query means and percentiles are **rolling 100-tick samples**, not whole-run percentiles; short observed TPS can be affected by catch-up, world generation, and target movement. **No statistically proven total-server performance improvement** from the parkour caching change is established by these runs.

## First wrong physical transition confirmed

In the 16-Named test, `PKDensity16Mob5` was still supported on the first island near X=108.22, Y=77.00 at 1.43 s. It became airborne at X=109.57, Y=77.42 (1.79 s), then reached X=110.50, Y=78.02 (2.14 s). Instead of reaching the first supported cell on the next island at **X=111**, it stalled horizontally near **X=110.70, Y=74.93 at 2.50 s** and continued falling (X=110.83, Y=68.63 at 2.85 s; X=111.17, Y=59.53 at 3.20 s). The gap spans the unsupported X=109–110 leaf cells. This is direct in-world evidence of a physically unsuccessful cross-gap leap, not a missing entity lookup or fabricated route-planner state. In this test, mob 5 eventually reached the flat world floor far below the test canopy.

The first wrong transition is **loss of sufficient forward horizontal progress during an actual jump**. The exact cause remains unproven: entity collision pushes, steering, launch alignment, or the physical replay controller may be involved. Do not assume the single-decision parkour probe cache itself caused the fall, and do not weaken live collision checks or teleport Crossed to repair it. A next engineering task should capture this mob's takeoff link, `PlayerParkourReplay` phase, `CrossedMotionModel` prediction, horizontal velocity, neighbor collision impulses and exact landing-edge safety, then add a **required Minecraft GameTest** for 16+ clustered Named traversing two gaps without a death/fall.

## Evidence and limits

- First two scenarios and invalid far-target stress: `build/carpet-parkour-20261105/run/parkour-acceptance-results-first-run.json`, `parkour-acceptance-console-retry.log`.
- 64 unanchored: `run/parkour-64-unanchored-results.json`, `parkour-64-retest-console.log`, `parkour-carpet-server-64-retest.log`.
- 64 anchored: `run/parkour-acceptance-results.json`, `parkour-64-anchored-console.log`, `parkour-carpet-server-64-anchored.log`.
- 8/16 density controls: `run/parkour-density-controls.json`, `parkour-density-console.log`, `parkour-carpet-server-density.log`, and reproducible `parkour_density_controls.py`.
- Original and anchored 64 scripts: `run/parkour_acceptance.py`, `parkour_64_retest.py`. The ignored test workspace retains the isolated world, scripts and receipts. No manual Prism game session, human parkour video, per-method JFR analysis, or paired old-versus-new artifact benchmark was conducted. Vanilla `debug start/stop` recorded tick sampling but did not produce a saved method-level profile.

**Recommendation:** Treat the 2026-11-05 caching change as validated for isolated pursuit/replanning, but **not** proven fall-safe for groups. Prioritize a separately verified 16-/64-mob midair-collision/landing-control regression and a paired CPU benchmark before claiming crowded parkour reliability or broad lag resolution. This testing-only task does not change the deployed mod.
